package com.automagy.archive;

import com.automagy.AMRegistry;
import com.leclowndu93150.thaumaturge.api.golems.GolemHelper;
import com.leclowndu93150.thaumaturge.api.golems.ProvisionRequest;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import com.automagy.port.ValueInput;
import com.automagy.port.ValueOutput;
import com.automagy.port.ItemResource;
import org.jetbrains.annotations.Nullable;

/**
 * The golemic taskmaster. It turns orders from requisition tomes into Thaumaturge provisioning requests, one stack at a
 * time, for golems on Provide seals to fill: at its drop-off (the block its back is on), or at the core's dispersing
 * mirror when there is one and the tome has an output mirror, or on top of the Golem's Workbench a greater requisition
 * tome fetches for. A request that lapses is asked again once, then dropped.
 */
public class GolemTaskmasterBlockEntity extends ArchiveNodeBlockEntity {
    private static final int PERIOD = 20;
    private static final Codec<Order> ORDER = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.fieldOf("tome").forGetter(Order::tome),
            ItemResource.CODEC.fieldOf("item").forGetter(Order::item),
            Codec.INT.fieldOf("count").forGetter(Order::count),
            Codec.INT.optionalFieldOf("tries", 0).forGetter(Order::tries),
            BlockPos.CODEC.optionalFieldOf("dest").forGetter(Order::dest)).apply(i, Order::new));

    private final Deque<Order> queue = new ArrayDeque<>();
    private @Nullable Order active;
    private @Nullable ProvisionRequest request;
    private boolean activeEarmarked;

    public GolemTaskmasterBlockEntity(BlockPos pos, BlockState state) {
        super(AMRegistry.GOLEM_TASKMASTER_BE.get(), pos, state);
    }

    record Order(BlockPos tome, ItemResource item, int count, int tries, java.util.Optional<BlockPos> dest) {
    }

    @Override
    public InventariumCoreBlockEntity.Kind kind() {
        return InventariumCoreBlockEntity.Kind.TASKMASTER;
    }

    void enqueue(BlockPos tome, ItemResource item, int count) {
        queue.add(new Order(tome.immutable(), item, count, 0, java.util.Optional.empty()));
        setChanged();
    }

    /** An order delivered on top of {@code dest} instead of the drop-off. */
    void enqueue(BlockPos tome, ItemResource item, int count, BlockPos dest) {
        queue.add(new Order(tome.immutable(), item, count, 0, java.util.Optional.of(dest.immutable())));
        setChanged();
    }

    /** Orders waiting or in flight. */
    public int queued() {
        return queue.size() + (active == null ? 0 : 1);
    }

    private void settle(Order order) {
        if (level != null && level.isLoaded(order.tome()) && level.getBlockEntity(order.tome()) instanceof RequisitionTomeBlockEntity tome) {
            tome.settled(order.item(), order.count());
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        InventariumCoreBlockEntity core = core();
        if (active != null) {
            if (activeEarmarked && core != null) {
                core.unearmark(active.tome(), active.item(), active.count());
            }
            settle(active);
            active = null;
            request = null;
            activeEarmarked = false;
        }
        while (!queue.isEmpty()) {
            settle(queue.poll());
        }
        super.preRemoveSideEffects(pos, state);
    }

    private void tick(InventariumCoreBlockEntity core) {
        if (active != null && request != null) {
            if (request.isSpent()) {
                settle(active);
            } else if (level.getGameTime() > request.expiresAt()
                    || !GolemHelper.getProvisionRequests(level).contains(request)) {
                if (activeEarmarked) {
                    core.unearmark(active.tome(), active.item(), active.count());
                }
                if (active.tries() < 1) {
                    queue.addFirst(new Order(active.tome(), active.item(), active.count(), active.tries() + 1, active.dest()));
                } else {
                    settle(active);
                }
            } else {
                return;
            }
            active = null;
            request = null;
            activeEarmarked = false;
            setChanged();
        }
        Order next = queue.poll();
        if (next == null) {
            return;
        }
        Direction toDropOff = getBlockState().getValue(GolemTaskmasterBlock.FACING).getOpposite();
        BlockPos target = worldPosition.relative(toDropOff);
        Direction side = toDropOff.getOpposite();
        BlockPos disperser = core.disperser();
        boolean viaDisperser = false;
        if (next.dest().isPresent()) {
            target = next.dest().get();
            side = Direction.UP;
        } else if (disperser != null && level.isLoaded(next.tome())
                && level.getBlockEntity(next.tome()) instanceof RequisitionTomeBlockEntity tome && tome.outputMirror() != null) {
            target = disperser;
            side = Direction.UP;
            viaDisperser = true;
        }
        ItemStack stack = next.item().toStack(next.count());
        GolemHelper.requestProvisioning(level, target, side, stack);
        active = next;
        request = find(target, stack);
        if (request == null) {
            // Thaumaturge took no request (nobody can provide it): give up on this part of the order
            settle(next);
            active = null;
            activeEarmarked = false;
        } else if (viaDisperser) {
            core.earmark(next.tome(), next.item(), next.count());
            activeEarmarked = true;
        }
        setChanged();
    }

    private @Nullable ProvisionRequest find(BlockPos target, ItemStack stack) {
        List<ProvisionRequest> all = new ArrayList<>(GolemHelper.getProvisionRequests(level));
        for (int i = all.size() - 1; i >= 0; i--) {
            ProvisionRequest r = all.get(i);
            if (target.equals(r.getPos()) && !r.isSpent() && ItemStack.isSameItemSameComponents(r.getStack(), stack)) {
                return r;
            }
        }
        return null;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GolemTaskmasterBlockEntity be) {
        if (level.getGameTime() % PERIOD != Math.floorMod(pos.asLong(), PERIOD)) {
            return;
        }
        InventariumCoreBlockEntity core = be.core();
        if (core != null) {
            be.tick(core);
        }
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag$, net.minecraft.core.HolderLookup.Provider reg$) {
        ValueInput in = ValueInput.of(tag$, reg$);
        super.loadAdditional(in.tag(), in.registries());
        queue.clear();
        in.read("queue", ORDER.listOf()).ifPresent(queue::addAll);
        // a request in flight does not outlive a reload: ask again
        in.read("active", ORDER).ifPresent(queue::addFirst);
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag$, net.minecraft.core.HolderLookup.Provider reg$) {
        ValueOutput out = ValueOutput.of(tag$, reg$);
        super.saveAdditional(out.tag(), out.registries());
        out.store("queue", ORDER.listOf(), List.copyOf(queue));
        if (active != null) {
            out.store("active", ORDER, active);
        }
    }
}
