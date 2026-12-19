package com.automagy.archive;

import com.automagy.AMRegistry;
import com.automagy.golem.GolemWorkbenchBlockEntity;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import com.automagy.port.ValueInput;
import com.automagy.port.ValueOutput;
import com.automagy.port.ItemResource;
import org.jetbrains.annotations.Nullable;

/**
 * The greater requisition tome. Besides the tome's slots it keeps crafting orders and stock lines for one linked Golem's
 * Workbench. Every {@value #PERIOD} ticks it plans: the bench gets the grids to craft, the taskmasters fetch what the
 * Inventarium holds onto the bench, and what is missing is listed. Each order costs some vis
 * ({@link TomeOrderCost}).
 */
public class GreaterRequisitionTomeBlockEntity extends RequisitionTomeBlockEntity {
    public static final int PERIOD = 30;
    public static final int BENCH_RANGE = 16;
    public static final int MAX_LINES = 12;
    public static final int MAX_AMOUNT = 64 * 27;

    public record CraftOrder(int id, ItemResource item, int wanted, int made) {
        static final Codec<CraftOrder> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("id").forGetter(CraftOrder::id),
                ItemResource.CODEC.fieldOf("item").forGetter(CraftOrder::item),
                Codec.INT.fieldOf("wanted").forGetter(CraftOrder::wanted),
                Codec.INT.fieldOf("made").forGetter(CraftOrder::made)).apply(i, CraftOrder::new));
    }

    public record Stock(ItemResource item, int target, int have, int id) {
        Stock(ItemResource item, int target, int have) {
            this(item, target, have, -1);
        }
        static final Codec<Stock> CODEC = RecordCodecBuilder.create(i -> i.group(
                ItemResource.CODEC.fieldOf("item").forGetter(Stock::item),
                Codec.INT.fieldOf("target").forGetter(Stock::target),
                Codec.INT.optionalFieldOf("have", 0).forGetter(Stock::have),
                Codec.INT.optionalFieldOf("id", -1).forGetter(Stock::id)).apply(i, Stock::new));
    }

    /** Short {@code count} of {@code item}, holding up {@code forItem}; {@code order} is the order it holds up, or -1. */
    public record Need(ItemResource item, int count, ItemResource forItem, int order) {
        static final Codec<Need> CODEC = RecordCodecBuilder.create(i -> i.group(
                ItemResource.CODEC.fieldOf("item").forGetter(Need::item),
                Codec.INT.fieldOf("count").forGetter(Need::count),
                ItemResource.CODEC.fieldOf("for").forGetter(Need::forItem),
                Codec.INT.optionalFieldOf("order", -1).forGetter(Need::order)).apply(i, Need::new));
    }

    private final List<CraftOrder> orders = new ArrayList<>();
    private final List<Stock> stock = new ArrayList<>();
    private List<Need> missing = List.of();
    private Map<Integer, Need> waiting = Map.of();
    private int nextId;
    private @Nullable BlockPos benchPos;

    public GreaterRequisitionTomeBlockEntity(BlockPos pos, BlockState state) {
        super(AMRegistry.GREATER_REQUISITION_TOME_BE.get(), pos, state);
    }

    public List<CraftOrder> orders() {
        return orders;
    }

    public List<Stock> stock() {
        return stock;
    }

    public List<Need> missing() {
        return missing;
    }

    public @Nullable Need waiting(int order) {
        return waiting.get(order);
    }

    public @Nullable BlockPos benchPos() {
        return benchPos;
    }

    public @Nullable GolemWorkbenchBlockEntity bench() {
        if (benchPos == null || level == null || !level.isLoaded(benchPos)) {
            return null;
        }
        return level.getBlockEntity(benchPos) instanceof GolemWorkbenchBlockEntity b ? b : null;
    }

    /** A golem linking bell attuned to a workbench, used on the tome. */
    public Component linkBench(GlobalPos at) {
        if (!at.dimension().equals(level.dimension()) || !at.pos().closerThan(worldPosition, BENCH_RANGE + 0.5)
                || !(level.getBlockEntity(at.pos()) instanceof GolemWorkbenchBlockEntity)) {
            return Component.translatable("automagia.greater_tome.bench_far", BENCH_RANGE);
        }
        GolemWorkbenchBlockEntity old = bench();
        if (old != null) {
            old.setTomeJobs(worldPosition, List.of());
        }
        benchPos = at.pos().immutable();
        sync();
        return Component.translatable("automagia.greater_tome.bench_linked", benchPos.getX(), benchPos.getY(), benchPos.getZ());
    }

    // ---- what the screen asks for

    Component addOrder(ItemResource item, int count) {
        if (!plain(item)) {
            return Component.translatable("automagia.greater_tome.custom_item");
        }
        if (core() == null) {
            return Component.translatable("automagia.tome.unlinked");
        }
        if (bench() == null) {
            return Component.translatable("automagia.greater_tome.no_bench");
        }
        if (orders.size() >= MAX_LINES) {
            return Component.translatable("automagia.greater_tome.full");
        }
        if (!TomeOrderCost.of(getBlockState()).pay(level, worldPosition)) {
            return Component.translatable("automagia.tome.vis_low");
        }
        orders.add(new CraftOrder(nextLineId(), item, Math.max(1, Math.min(MAX_AMOUNT, count)), 0));
        sync();
        return Component.translatable("automagia.greater_tome.ordered");
    }

    /** Locks a stock line at {@code target}, or lifts the one on this item. */
    Component toggleStock(ItemResource item, int target) {
        for (int i = 0; i < stock.size(); i++) {
            if (stock.get(i).item().equals(item)) {
                stock.remove(i);
                invalidateJobs();
                sync();
                return Component.translatable("automagia.greater_tome.unlocked");
            }
        }
        if (!plain(item)) {
            return Component.translatable("automagia.greater_tome.custom_item");
        }
        if (stock.size() >= MAX_LINES) {
            return Component.translatable("automagia.greater_tome.full");
        }
        stock.add(new Stock(item, Math.max(1, Math.min(MAX_AMOUNT, target)), 0, nextLineId()));
        sync();
        return Component.translatable("automagia.greater_tome.locked");
    }

    private int nextLineId() {
        int id;
        do {
            id = nextId++ & TomeLineAction.MAX_LINE_ID;
        } while (hasOrder(id) || stockIndex(id) >= 0);
        return id;
    }

    private int stockIndex(int id) {
        for (int i = 0; i < stock.size(); i++) {
            if (stock.get(i).id() == id) {
                return i;
            }
        }
        return -1;
    }

    public boolean hasOrder(int id) {
        return orders.stream().anyMatch(order -> order.id() == id);
    }

    void apply(TomeLineAction action) {
        int id = action.lineId();
        if (action.kind() == TomeLineAction.CANCEL_ORDER) {
            if (orders.removeIf(order -> order.id() == id)) {
                invalidateJobs();
                sync();
            }
            return;
        }
        int index = stockIndex(id);
        if (index < 0) {
            return;
        }
        Stock line = stock.get(index);
        if (action.kind() == TomeLineAction.CANCEL_STOCK) {
            stock.remove(index);
        } else {
            int step = action.stockDelta(line.item().getMaxStackSize());
            int target = Math.clamp(line.target() + step, 1, MAX_AMOUNT);
            stock.set(index, new Stock(line.item(), target, line.have(), id));
        }
        invalidateJobs();
        sync();
    }

    private void invalidateJobs() {
        GolemWorkbenchBlockEntity linkedBench = bench();
        if (linkedBench != null) {
            linkedBench.setTomeJobs(worldPosition, List.of());
        }
    }

    /** The bench made {@code count} of an order's item; a finished order leaves the list. */
    public void crafted(int order, int count) {
        if (order < 0) {
            return;
        }
        for (int i = 0; i < orders.size(); i++) {
            CraftOrder o = orders.get(i);
            if (o.id() == order) {
                if (o.made() + count >= o.wanted()) {
                    orders.remove(i);
                } else {
                    orders.set(i, new CraftOrder(o.id(), o.item(), o.wanted(), o.made() + count));
                }
                sync();
                return;
            }
        }
    }

    // ---- planning

    public static void serverTick(Level level, BlockPos pos, BlockState state, GreaterRequisitionTomeBlockEntity be) {
        if (level instanceof ServerLevel server && level.getGameTime() % PERIOD == Math.floorMod(pos.asLong(), PERIOD)) {
            be.plan(server);
        }
    }

    /** Plans once: sets the bench's jobs, sends fetches to the taskmasters and lists what is missing. */
    public void plan(ServerLevel level) {
        InventariumCoreBlockEntity core = core();
        GolemWorkbenchBlockEntity bench = bench();
        if (core == null || bench == null) {
            if (bench != null) {
                bench.setTomeJobs(worldPosition, List.of());
            }
            show(List.of(), Map.of(), stock);
            return;
        }
        Map<Item, Integer> archive = InventariumCoreBlockEntity.plain(core.totals());
        Map<Item, Integer> stocked = new HashMap<>(archive);
        core.sentCounts().forEach((k, n) -> stocked.merge(k, n, Integer::sum));
        Map<Item, Integer> held = bench.held();
        Map<Item, Integer> pool = new HashMap<>(held);
        onOrder().forEach((res, n) -> pool.merge(res.getItem(), n, Integer::sum));
        List<CraftPlanner.Want<Item>> wants = new ArrayList<>();
        Map<Integer, Need> wait = new LinkedHashMap<>();
        List<Need> miss = new ArrayList<>();
        for (CraftOrder o : orders) {
            int remaining = o.wanted() - o.made();
            if (plain(o.item())) {
                wants.add(new CraftPlanner.Want<>(o.id(), o.item().getItem(), remaining));
            } else {
                Need unsupported = new Need(o.item(), remaining, o.item(), o.id());
                wait.put(o.id(), unsupported);
                miss.add(unsupported);
            }
        }
        // until every scribe has read, what is in stock is not known
        List<Stock> shown = core.counted() ? stockLines(stock, stocked, held, wants) : stock;
        CraftPlanner.Plan<Item> plan = new CraftPlanner<>(CraftRecipes.of(level)).plan(wants, pool, archive);
        bench.setTomeJobs(worldPosition, jobs(plan), plan.keep());
        fetch(core, plan.fetch());
        for (CraftPlanner.Short<Item> s : plan.missing()) {
            miss.add(new Need(res(s.item()), s.count(), res(s.forItem()), -1));
        }
        plan.waiting().forEach((id, s) -> wait.put(id, new Need(res(s.item()), s.count(), res(s.forItem()), id)));
        show(miss, wait, shown);
    }

    /** Each stock line with what the Inventarium (with what was just sent to it) and the bench hold now; a line under its target adds a want. */
    static List<Stock> stockLines(List<Stock> lines, Map<Item, Integer> archive, Map<Item, Integer> held,
                                  List<CraftPlanner.Want<Item>> wants) {
        List<Stock> shown = new ArrayList<>();
        for (Stock s : lines) {
            if (!plain(s.item())) {
                shown.add(new Stock(s.item(), s.target(), 0, s.id()));
                continue;
            }
            Item item = s.item().getItem();
            int have = archive.getOrDefault(item, 0) + held.getOrDefault(item, 0);
            shown.add(new Stock(s.item(), s.target(), have, s.id()));
            if (have < s.target()) {
                wants.add(new CraftPlanner.Want<>(-1, item, s.target() - have));
            }
        }
        return shown;
    }

    static ItemResource res(Item item) {
        return ItemResource.of(new ItemStack(item));
    }

    static boolean plain(ItemResource res) {
        return res.toStack(1).getComponentsPatch().isEmpty();
    }

    static List<GolemWorkbenchBlockEntity.TomeJob> jobs(CraftPlanner.Plan<Item> plan) {
        List<GolemWorkbenchBlockEntity.TomeJob> jobs = new ArrayList<>();
        for (CraftPlanner.Step<Item> s : plan.steps()) {
            List<ItemStack> grid = new ArrayList<>(9);
            for (Item g : s.grid()) {
                grid.add(g == null ? ItemStack.EMPTY : new ItemStack(g));
            }
            jobs.add(new GolemWorkbenchBlockEntity.TomeJob(grid, s.crafts(), s.order(), s.count(), s.product(), s.out(), s.recipeId()));
        }
        return jobs;
    }

    /** Asks the taskmasters to bring these onto the bench, a stack at a time. */
    private void fetch(InventariumCoreBlockEntity core, Map<Item, Integer> fetch) {
        if (fetch.isEmpty()) {
            return;
        }
        List<GolemTaskmasterBlockEntity> masters = new ArrayList<>();
        for (BlockPos p : core.nodes(InventariumCoreBlockEntity.Kind.TASKMASTER)) {
            if (level.isLoaded(p) && level.getBlockEntity(p) instanceof GolemTaskmasterBlockEntity t && t.core() == core) {
                masters.add(t);
            }
        }
        if (masters.isEmpty()) {
            return;
        }
        int n = 0;
        for (var e : fetch.entrySet()) {
            ItemResource res = res(e.getKey());
            int left = e.getValue();
            while (left > 0) {
                int chunk = Math.min(left, res.getMaxStackSize());
                masters.get(n++ % masters.size()).enqueue(this, res, chunk, benchPos);
                left -= chunk;
            }
            onOrder().merge(res, e.getValue(), Integer::sum);
        }
        setChanged();
    }

    private void show(List<Need> miss, Map<Integer, Need> wait, List<Stock> shown) {
        boolean same = miss.equals(missing) && wait.equals(waiting) && shown.equals(stock);
        missing = List.copyOf(miss);
        waiting = Map.copyOf(wait);
        if (shown != stock) {
            stock.clear();
            stock.addAll(shown);
        }
        if (!same) {
            sync();
        }
    }

    private void sync() {
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        GolemWorkbenchBlockEntity bench = bench();
        if (bench != null) {
            bench.setTomeJobs(worldPosition, List.of());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag$, HolderLookup.Provider reg$) {
        ValueInput in = ValueInput.of(tag$, reg$);
        super.loadAdditional(in.tag(), in.registries());
        orders.clear();
        in.read("orders", CraftOrder.CODEC.listOf()).ifPresent(orders::addAll);
        stock.clear();
        in.read("stock", Stock.CODEC.listOf()).ifPresent(stock::addAll);
        missing = in.read("missing", Need.CODEC.listOf()).orElse(List.of());
        Map<Integer, Need> wait = new LinkedHashMap<>();
        in.read("waiting", Need.CODEC.listOf()).ifPresent(l -> l.forEach(n -> wait.put(n.order(), n)));
        waiting = wait;
        nextId = in.getIntOr("next_id", 0);
        for (int i = 0; i < stock.size(); i++) {
            Stock line = stock.get(i);
            if (line.id() < 0) {
                stock.set(i, new Stock(line.item(), line.target(), line.have(), nextLineId()));
            }
        }
        benchPos = in.read("bench", BlockPos.CODEC).orElse(null);
    }

    @Override
    protected void saveAdditional(CompoundTag tag$, HolderLookup.Provider reg$) {
        ValueOutput out = ValueOutput.of(tag$, reg$);
        super.saveAdditional(out.tag(), out.registries());
        out.store("orders", CraftOrder.CODEC.listOf(), List.copyOf(orders));
        out.store("stock", Stock.CODEC.listOf(), List.copyOf(stock));
        out.store("missing", Need.CODEC.listOf(), missing);
        out.store("waiting", Need.CODEC.listOf(), List.copyOf(waiting.values()));
        out.putInt("next_id", nextId);
        if (benchPos != null) {
            out.store("bench", BlockPos.CODEC, benchPos);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
