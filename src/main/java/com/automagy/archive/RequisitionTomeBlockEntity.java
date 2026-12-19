package com.automagy.archive;

import com.automagy.AMRegistry;
import com.leclowndu93150.thaumaturge.content.device.mirror.BlockEntityMirror;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ObjIntConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import com.automagy.port.ValueInput;
import com.automagy.port.ValueOutput;
import com.automagy.port.ItemResource;
import org.jetbrains.annotations.Nullable;

/**
 * The requisition tome. It lists the whole Inventarium and takes orders, which its core hands to taskmasters. It has
 * three slots: an input slot whose items go through the input mirror, and two attuned crystalline eyes, one on the
 * input mirror (used like a melding mirror's eye) and one on the output mirror dispersing mirrors deliver to. Each
 * order costs some vis from the aura ({@link TomeOrderCost}). A tally box on it counts what is still on order.
 */
public class RequisitionTomeBlockEntity extends ArchiveNodeBlockEntity implements TallySource {
    public static final int INPUT = 0;
    public static final int INPUT_EYE = 1;
    public static final int OUTPUT_EYE = 2;
    private static final Codec<List<InventariumCoreBlockEntity.ItemStackCount>> ORDERS = RecordCodecBuilder.<InventariumCoreBlockEntity.ItemStackCount>create(i -> i.group(
            ItemResource.CODEC.fieldOf("item").forGetter(InventariumCoreBlockEntity.ItemStackCount::item),
            Codec.INT.fieldOf("count").forGetter(InventariumCoreBlockEntity.ItemStackCount::count))
            .apply(i, InventariumCoreBlockEntity.ItemStackCount::new)).listOf();

    private final SimpleContainer slots = new SimpleContainer(3) {
        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return slot == INPUT || stack.is(AMRegistry.CRYSTALLINE_EYE.get());
        }

        @Override
        public void setChanged() {
            super.setChanged();
            RequisitionTomeBlockEntity.this.setChanged();
            sendInput();
        }
    };
    private UUID deliveryId = UUID.randomUUID();
    private boolean reconcileLegacyOrders;
    private boolean legacyDeliveryId;
    private final Map<ItemResource, Integer> onOrder = new HashMap<>();

    public RequisitionTomeBlockEntity(BlockPos pos, BlockState state) {
        super(AMRegistry.REQUISITION_TOME_BE.get(), pos, state);
    }

    protected RequisitionTomeBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public InventariumCoreBlockEntity.Kind kind() {
        return InventariumCoreBlockEntity.Kind.TOME;
    }

    SimpleContainer slots() {
        return slots;
    }

    public @Nullable GlobalPos outputMirror() {
        return slots.getItem(OUTPUT_EYE).get(AMRegistry.LINK.get());
    }

    UUID deliveryId() {
        return deliveryId;
    }

    boolean matchesDelivery(java.util.Optional<UUID> id) {
        return id.map(deliveryId::equals).orElse(legacyDeliveryId);
    }

    Map<ItemResource, Integer> onOrder() {
        if (level instanceof ServerLevel server) {
            for (var receipt : TomeSettlements.of(server).take(worldPosition)) {
                if (matchesDelivery(receipt.tome())) {
                    settled(receipt.item(), receipt.count());
                }
            }
            reconcileLegacyOrders();
        }
        return onOrder;
    }

    /** Old saves may already have lost receipts. Repair the tally once the entire linked queue is readable. */
    private void reconcileLegacyOrders() {
        if (!reconcileLegacyOrders) {
            return;
        }
        InventariumCoreBlockEntity core = core();
        if (core == null) {
            return;
        }
        Map<ItemResource, Integer> queued = new HashMap<>();
        for (BlockPos pos : core.nodes(InventariumCoreBlockEntity.Kind.TASKMASTER)) {
            if (!level.isLoaded(pos)) {
                return;
            }
            if (level.getBlockEntity(pos) instanceof GolemTaskmasterBlockEntity master) {
                master.countQueuedFor(this, queued);
            }
        }
        onOrder.replaceAll((item, count) -> Math.min(count, queued.getOrDefault(item, 0)));
        onOrder.values().removeIf(count -> count <= 0);
        reconcileLegacyOrders = false;
        setChanged();
    }

    /** Puts the input slot's items through the input mirror: out of the partner of the mirror its eye watches. */
    private void sendInput() {
        ItemStack stack = slots.getItem(INPUT);
        GlobalPos watched = slots.getItem(INPUT_EYE).get(AMRegistry.LINK.get());
        if (stack.isEmpty() || watched == null || !(level instanceof ServerLevel server)) {
            return;
        }
        ServerLevel there = server.getServer().getLevel(watched.dimension());
        if (there == null || !there.isLoaded(watched.pos()) || !(there.getBlockEntity(watched.pos()) instanceof BlockEntityMirror mirror)
                || !mirror.linked || mirror.link == null || !mirror.isLinkValid()) {
            return;
        }
        ServerLevel far = server.getServer().getLevel(mirror.link.dimension());
        if (far != null && far.isLoaded(mirror.link.pos())
                && far.getBlockEntity(mirror.link.pos()) instanceof BlockEntityMirror out && out.transportDirect(stack.copy())) {
            slots.setItem(INPUT, ItemStack.EMPTY);
        }
    }

    /** Places an order; the answer says how it went. */
    Component order(Map<ItemResource, Integer> wanted) {
        InventariumCoreBlockEntity core = core();
        if (core == null) {
            return Component.translatable("automagia.tome.unlinked");
        }
        List<GolemTaskmasterBlockEntity> masters = new ArrayList<>();
        for (BlockPos p : core.nodes(InventariumCoreBlockEntity.Kind.TASKMASTER)) {
            if (level.isLoaded(p) && level.getBlockEntity(p) instanceof GolemTaskmasterBlockEntity t && t.core() == core) {
                masters.add(t);
            }
        }
        if (masters.isEmpty()) {
            return Component.translatable("automagia.tome.no_taskmaster");
        }
        if (!TomeOrderCost.of(getBlockState()).pay(level, worldPosition)) {
            return Component.translatable("automagia.tome.vis_low");
        }
        int n = 0;
        for (var e : wanted.entrySet()) {
            int left = e.getValue();
            while (left > 0) {
                int chunk = Math.min(left, e.getKey().getMaxStackSize());
                GolemTaskmasterBlockEntity master = masters.get(n++ % masters.size());
                master.enqueue(this, e.getKey(), chunk, null);
                left -= chunk;
            }
            onOrder.merge(e.getKey(), e.getValue(), Integer::sum);
        }
        setChanged();
        return Component.translatable("automagia.tome.ordered");
    }

    /** An order (or part of one) arrived, or will not come. */
    void settled(ItemResource item, int count) {
        onOrder.computeIfPresent(item, (k, v) -> v - count > 0 ? v - count : null);
        setChanged();
    }

    @Override
    public void tally(ObjIntConsumer<ItemResource> out) {
        onOrder().forEach(out::accept);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level instanceof ServerLevel server) {
            TomeSettlements.of(server).take(pos);
        }
        if (level != null) {
            Containers.dropContents(level, pos, slots);
        }
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag$, net.minecraft.core.HolderLookup.Provider reg$) {
        ValueInput in = ValueInput.of(tag$, reg$);
        super.loadAdditional(in.tag(), in.registries());
        slots.clearContent();
        in.read("slots", ItemStack.OPTIONAL_CODEC.listOf()).ifPresent(list -> {
            for (int i = 0; i < Math.min(list.size(), slots.getContainerSize()); i++) {
                slots.setItem(i, list.get(i));
            }
        });
        var savedId = in.read("delivery_id", UUIDUtil.CODEC);
        deliveryId = savedId.orElse(deliveryId);
        legacyDeliveryId = savedId.isEmpty() || in.getBooleanOr("legacy_delivery_id", false);
        reconcileLegacyOrders = savedId.isEmpty() || in.getBooleanOr("reconcile_legacy_orders", false);
        onOrder.clear();
        in.read("on_order", ORDERS).ifPresent(list -> list.forEach(e -> onOrder.put(e.item(), e.count())));
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag$, net.minecraft.core.HolderLookup.Provider reg$) {
        ValueOutput out = ValueOutput.of(tag$, reg$);
        super.saveAdditional(out.tag(), out.registries());
        List<ItemStack> list = new ArrayList<>();
        for (int i = 0; i < slots.getContainerSize(); i++) {
            list.add(slots.getItem(i));
        }
        out.store("slots", ItemStack.OPTIONAL_CODEC.listOf(), list);
        out.store("delivery_id", UUIDUtil.CODEC, deliveryId);
        out.putBoolean("reconcile_legacy_orders", reconcileLegacyOrders);
        out.putBoolean("legacy_delivery_id", legacyDeliveryId);
        out.store("on_order", ORDERS, onOrder.entrySet().stream()
                .map(e -> new InventariumCoreBlockEntity.ItemStackCount(e.getKey(), e.getValue())).toList());
    }
}
