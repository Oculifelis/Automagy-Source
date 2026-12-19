package com.automagy.archive;

import com.automagy.AMRegistry;
import com.automagy.Automagy;
import com.automagy.block.MeldingMirrorBlock;
import com.automagy.block.MeldingMirrorBlockEntity;
import com.automagy.golem.GolemWorkbenchBlockEntity;
import com.leclowndu93150.thaumaturge.content.device.mirror.BlockEntityMirror;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Self tests for the Golem's Workbench putting a tome's products into the blocks touching it: an Inventarium, tome,
 * workbench and scribe are set up for each, and everything is called directly, so nothing needs to tick.
 */
public final class WorkbenchOutputTest {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private final ServerLevel level;
    private final int ox, oz;
    private final BlockPos CORE, BENCH, BELOW, NORTH, TOME, NEAR, FAR;
    private InventariumCoreBlockEntity core;
    private GreaterRequisitionTomeBlockEntity tome;
    private GolemWorkbenchBlockEntity bench;
    private UnseenScribeBlockEntity scribe;

    private WorkbenchOutputTest(ServerLevel level) {
        this.level = level;
        BlockPos spawn = level.getRespawnData().pos();
        this.ox = spawn.getX() & ~15;
        this.oz = spawn.getZ() & ~15;
        this.CORE = new BlockPos(ox + 8, 250, oz + 8);
        this.BENCH = new BlockPos(ox + 4, 250, oz + 3);
        this.BELOW = BENCH.below();
        this.NORTH = BENCH.north();
        this.TOME = new BlockPos(ox + 6, 250, oz + 12);
        this.NEAR = new BlockPos(ox + 2, 250, oz + 10);
        this.FAR = new BlockPos(ox + 2, 250, oz + 13);
    }

    private interface Case {
        void run(WorkbenchOutputTest t);
    }

    private static boolean done = true;

    /** True once every case has logged, or straight away when the self tests are off. */
    public static boolean done() {
        return done;
    }

    /**
     * The cases throw items and count them, so they wait for the bench's chunk to have its entities loaded: right after
     * the server starts a busy machine may still be loading them, and items added there are not found.
     */
    static void run(ServerLevel level) {
        planner();
        sentItems();
        BlockPos at = new WorkbenchOutputTest(level).BENCH;
        if (level.isPositionEntityTicking(at)) {
            cases(level);
            return;
        }
        Automagy.LOG.info("SELFTEST INFO workbench output waits for the bench's chunk entities to load");
        done = false;
        force(level, at, true);
        int[] age = {0};
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (done || e.getServer() != level.getServer()) {
                return;
            }
            if (level.isPositionEntityTicking(at)) {
                done = true;
                try {
                    cases(level);
                } finally {
                    force(level, at, false);
                }
            } else if (++age[0] > 600) {
                done = true;
                report("workbench output: the bench's chunk entities load (" + age[0] + " ticks)", false);
                force(level, at, false);
            }
        });
    }

    private static void force(ServerLevel level, BlockPos at, boolean on) {
        for (int x = (at.getX() >> 4) - 1; x <= (at.getX() >> 4) + 1; x++) {
            for (int z = (at.getZ() >> 4) - 1; z <= (at.getZ() >> 4) + 1; z++) {
                level.setChunkForced(x, z, on);
            }
        }
    }

    private static void cases(ServerLevel level) {
        test(level, "order to a chest", WorkbenchOutputTest::chest);
        test(level, "parts", WorkbenchOutputTest::parts);
        test(level, "part and product", WorkbenchOutputTest::partAndProduct);
        test(level, "hand pattern", WorkbenchOutputTest::handPattern);
        test(level, "full chest", WorkbenchOutputTest::fullChest);
        test(level, "no neighbor", WorkbenchOutputTest::noNeighbor);
        test(level, "other blocks", WorkbenchOutputTest::otherBlocks);
        test(level, "partial fit", WorkbenchOutputTest::partialFit);
        test(level, "two sides", WorkbenchOutputTest::twoSides);
        test(level, "mirror", WorkbenchOutputTest::mirror);
        test(level, "stock line", WorkbenchOutputTest::stockLine);
        test(level, "stock line and unread barrel", WorkbenchOutputTest::unreadStock);
        test(level, "stock line and mirror", WorkbenchOutputTest::mirrorStock);
        test(level, "returns with a tidy bench", t -> t.returnsCake(true));
        test(level, "returns without", t -> t.returnsCake(false));
        test(level, "returns with a full bench", t -> t.returnsFull(true));
        test(level, "returns thrown from a full bench", t -> t.returnsFull(false));
        test(level, "no place for the product", WorkbenchOutputTest::returnsRefused);
    }

    private static void test(ServerLevel level, String name, Case c) {
        WorkbenchOutputTest t = new WorkbenchOutputTest(level);
        try {
            if (t.build()) {
                c.run(t);
            } else {
                report("workbench output: set up for " + name, false);
            }
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL workbench output crashed: " + name, ex);
        } finally {
            t.clear();
        }
    }

    // ---- set up

    private void set(BlockPos p, BlockState s) {
        level.setBlock(p, s, FLAGS);
    }

    private void set(BlockPos p, Block b) {
        set(p, b.defaultBlockState());
    }

    private boolean build() {
        level.getChunk(CORE);
        set(CORE.below(2), TTBlocks.AMBER_BLOCK.get());
        set(CORE.below(), TTBlocks.CRYSTAL_ORDO.get());
        set(CORE.below(2).east(), AMRegistry.MEMORY_BLOCK.get());
        for (BlockPos p : BlockPos.betweenClosed(CORE.offset(-1, 0, -1), CORE.offset(1, 0, 1))) {
            if (!p.equals(CORE)) {
                set(p, Blocks.BOOKSHELF);
            }
        }
        set(CORE, AMRegistry.INVENTARIUM_CORE.get());
        set(BENCH, AMRegistry.GOLEM_WORKBENCH.get());
        set(TOME, AMRegistry.GREATER_REQUISITION_TOME.get());
        // reads the kind of block that stands below the bench
        set(BELOW.east(), AMRegistry.UNSEEN_SCRIBE.get().defaultBlockState().setValue(ArchiveNodeBlock.Facing.FACING, Direction.EAST));
        if (!(level.getBlockEntity(CORE) instanceof InventariumCoreBlockEntity c)
                || !(level.getBlockEntity(BENCH) instanceof GolemWorkbenchBlockEntity b)
                || !(level.getBlockEntity(TOME) instanceof GreaterRequisitionTomeBlockEntity g)
                || !(level.getBlockEntity(BELOW.east()) instanceof UnseenScribeBlockEntity s)) {
            return false;
        }
        core = c;
        bench = b;
        tome = g;
        scribe = s;
        if (!core.form() || !core.link(InventariumCoreBlockEntity.Kind.SCRIBE, s.getBlockPos())
                || !core.link(InventariumCoreBlockEntity.Kind.TOME, TOME)) {
            return false;
        }
        scribe.corePos = CORE;
        tome.corePos = CORE;
        tome.linkBench(GlobalPos.of(level.dimension(), BENCH));
        return tome.core() == core && tome.bench() == bench && scribe.core() == core;
    }

    private void clear() {
        if (bench != null) {
            bench.storage().clearContent();
            bench.patterns().clearContent();
        }
        for (BlockPos p : BlockPos.betweenClosed(ox, 247, oz, ox + 11, 252, oz + 15)) {
            if (level.getBlockEntity(p) instanceof Container c) {
                c.clearContent();
            }
        }
        for (BlockPos p : BlockPos.betweenClosed(ox, 247, oz, ox + 11, 252, oz + 15)) {
            if (!level.getBlockState(p).isAir()) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
            }
        }
        level.getEntitiesOfClass(ItemEntity.class, new AABB(CORE).inflate(16)).forEach(ItemEntity::discard);
    }

    private Container container(BlockPos p, Block b) {
        set(p, b);
        return (Container) level.getBlockEntity(p);
    }

    private static int count(Container c, Item item) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) {
            if (c.getItem(i).is(item)) {
                n += c.getItem(i).getCount();
            }
        }
        return n;
    }

    private int onBench(Item item) {
        return count(bench.storage(), item);
    }

    private void give(Item item, int count) {
        bench.storage().setItem(0, new ItemStack(item, count));
    }

    private void order(int id, Item item, int count) {
        tome.orders().add(new GreaterRequisitionTomeBlockEntity.CraftOrder(id, GreaterRequisitionTomeBlockEntity.res(item), count, 0));
    }

    /** Plans and crafts until nothing more is to be done; how many crafts. */
    private int work() {
        tome.plan(level);
        int n = 0;
        while (n < 30 && bench.tomeCraft(level, false) && bench.tomeCraft(level, true)) {
            n++;
        }
        return n;
    }

    private static void fill(Container c, int free, Item item, int held) {
        for (int i = 0; i < c.getContainerSize(); i++) {
            c.setItem(i, i == free ? new ItemStack(item, held) : new ItemStack(Items.DIRT, 64));
        }
    }

    // ---- cases

    private void chest() {
        Container c = container(BELOW, Blocks.CHEST);
        give(Items.WHEAT, 6);
        order(0, Items.BREAD, 2);
        tome.plan(level);
        boolean trial = bench.tomeCraft(level, false);
        report("a trial craft moves nothing", trial && count(c, Items.BREAD) == 0 && onBench(Items.WHEAT) == 6);
        bench.tomeCraft(level, true);
        boolean half = tome.orders().size() == 1 && tome.orders().get(0).made() == 1;
        bench.tomeCraft(level, true);
        report("an order's product goes into a touching chest (chest " + count(c, Items.BREAD) + ", bench " + onBench(Items.BREAD) + ")",
                count(c, Items.BREAD) == 2 && onBench(Items.BREAD) == 0 && onBench(Items.WHEAT) == 0);
        report("an order counts its crafts when the product leaves the bench", half && tome.orders().isEmpty());
    }

    private void parts() {
        Container c = container(BELOW, TTBlocks.HUNGRY_CHEST.get());
        give(Items.OAK_PLANKS, 4);
        order(0, Items.LADDER, 3);
        int n = work();
        report("parts stay on the bench (" + n + " crafts, chest " + count(c, Items.LADDER) + " ladders and " + count(c, Items.STICK)
                        + " sticks, bench " + onBench(Items.STICK) + " sticks)",
                n == 3 && count(c, Items.LADDER) == 3 && count(c, Items.STICK) == 0 && onBench(Items.STICK) == 1
                        && onBench(Items.LADDER) == 0 && tome.orders().isEmpty());
    }

    private void partAndProduct() {
        Container c = container(BELOW, Blocks.CHEST);
        give(Items.OAK_PLANKS, 6);
        order(0, Items.STICK, 1);
        order(1, Items.LADDER, 3);
        int n = work();
        report("what another order still needs of a product stays on the bench (" + n + " crafts, chest " + count(c, Items.STICK)
                        + " sticks and " + count(c, Items.LADDER) + " ladders, bench " + onBench(Items.STICK) + " sticks)",
                n == 3 && count(c, Items.STICK) == 1 && count(c, Items.LADDER) == 3 && tome.orders().isEmpty());
    }

    private void handPattern() {
        Container c = container(BELOW, Blocks.CHEST);
        give(Items.WHEAT, 3);
        for (int i = 0; i < 3; i++) {
            bench.patterns().setItem(i, new ItemStack(Items.WHEAT));
        }
        boolean made = bench.patternCraft(level, true, true);
        report("a pattern set by hand keeps its product on the bench", made && count(c, Items.BREAD) == 0 && onBench(Items.BREAD) == 1);
    }

    private void fullChest() {
        Container c = container(BELOW, Blocks.CHEST);
        fill(c, -1, Items.AIR, 0);
        give(Items.WHEAT, 3);
        order(0, Items.BREAD, 1);
        work();
        report("a full chest leaves the product on the bench",
                count(c, Items.BREAD) == 0 && onBench(Items.BREAD) == 1 && tome.orders().isEmpty());
    }

    private void noNeighbor() {
        give(Items.WHEAT, 3);
        order(0, Items.BREAD, 1);
        work();
        report("with no neighbor the product stays on the bench", onBench(Items.BREAD) == 1 && tome.orders().isEmpty());
    }

    private void otherBlocks() {
        Container hopper = container(BELOW, Blocks.HOPPER);
        Container furnace = container(NORTH, Blocks.FURNACE);
        Container dropper = container(BENCH.south(), Blocks.DROPPER);
        set(BENCH.west(), AMRegistry.GOLEM_WORKBENCH.get());
        give(Items.OAK_LOG, 1);
        order(0, Items.OAK_PLANKS, 4);
        work();
        int other = level.getBlockEntity(BENCH.west()) instanceof GolemWorkbenchBlockEntity w ? count(w.storage(), Items.OAK_PLANKS) : -1;
        report("hoppers, furnaces, droppers and other workbenches are given nothing", onBench(Items.OAK_PLANKS) == 4 && other == 0
                && hopper.isEmpty() && furnace.isEmpty() && dropper.isEmpty());
    }

    private void partialFit() {
        Container c = container(BELOW, Blocks.CHEST);
        fill(c, 13, Items.LADDER, 62);
        give(Items.STICK, 7);
        order(0, Items.LADDER, 3);
        work();
        report("what does not fit in the chest stays on the bench (chest " + count(c, Items.LADDER) + ", bench " + onBench(Items.LADDER) + ")",
                count(c, Items.LADDER) == 64 && onBench(Items.LADDER) == 1 && onBench(Items.STICK) == 0 && tome.orders().isEmpty());
    }

    private void twoSides() {
        Container c = container(BELOW, Blocks.CHEST);
        Container n = container(NORTH, AMRegistry.TENACIOUS_CHEST.get());
        fill(c, 0, Items.LADDER, 63);
        give(Items.STICK, 7);
        order(0, Items.LADDER, 3);
        work();
        report("what does not fit on one side goes to the next (" + count(c, Items.LADDER) + ", " + count(n, Items.LADDER) + ")",
                count(c, Items.LADDER) == 64 && count(n, Items.LADDER) == 2 && onBench(Items.LADDER) == 0);
    }

    /** A melding mirror north of the bench, its eye on a mirror paired with another. */
    private void placeMirror(boolean paired) {
        set(NORTH, AMRegistry.MELDING_MIRROR.get().defaultBlockState().setValue(MeldingMirrorBlock.EYE, true));
        ItemStack eye = new ItemStack(AMRegistry.CRYSTALLINE_EYE.get());
        eye.set(AMRegistry.LINK.get(), GlobalPos.of(level.dimension(), NEAR));
        ((MeldingMirrorBlockEntity) level.getBlockEntity(NORTH)).setEye(eye);
        set(NEAR, TTBlocks.MIRROR.get());
        set(FAR, TTBlocks.MIRROR.get());
        if (paired && level.getBlockEntity(NEAR) instanceof BlockEntityMirror a && level.getBlockEntity(FAR) instanceof BlockEntityMirror b) {
            a.paired = true;
            a.link = GlobalPos.of(level.dimension(), FAR);
            b.paired = true;
            b.link = GlobalPos.of(level.dimension(), NEAR);
        }
    }

    private void mirror() {
        placeMirror(false);
        give(Items.WHEAT, 6);
        order(0, Items.BREAD, 1);
        work();
        report("a melding mirror that leads nowhere leaves the product on the bench", onBench(Items.BREAD) == 1);
        placeMirror(true);
        order(1, Items.BREAD, 1);
        work();
        boolean far = level.getBlockEntity(FAR).saveWithoutMetadata(level.registryAccess()).toString().contains("minecraft:bread");
        report("an order's product goes through a melding mirror (bench " + onBench(Items.BREAD) + ", far " + far + ", " + core.sentCounts() + ")",
                onBench(Items.BREAD) == 1 && onBench(Items.WHEAT) == 0 && far
                        && core.sentCounts().equals(Map.of(Items.BREAD, 1)) && tome.orders().isEmpty());
    }

    private void stockLine() {
        Container c = container(BELOW, Blocks.CHEST);
        give(Items.WHEAT, 64);
        tome.toggleStock(GreaterRequisitionTomeBlockEntity.res(Items.BREAD), 2);
        int early = work();
        report("a stock line waits for the scribe's first reading", early == 0);
        scribe.scan(core);
        int first = work();
        int again = work();
        report("a stock line does not overcraft between readings (" + first + ", then " + again + ", chest " + count(c, Items.BREAD) + ")",
                first == 2 && again == 0 && count(c, Items.BREAD) == 2);
        boolean credit = core.sentCounts().equals(Map.of(Items.BREAD, 2));
        scribe.scan(core);
        int read = work();
        report("a reading of the chest ends the count of what was sent", credit && core.sentCounts().isEmpty() && read == 0);
        for (int i = 0; i < c.getContainerSize(); i++) {
            if (c.getItem(i).is(Items.BREAD)) {
                c.removeItem(i, 1);
                break;
            }
        }
        scribe.scan(core);
        int refill = work();
        scribe.scan(core);
        int after = work();
        report("a stock line crafts again when stock is taken (" + refill + ", then " + after + ", chest " + count(c, Items.BREAD) + ")",
                refill == 1 && after == 0 && count(c, Items.BREAD) == 2 && core.sentCounts().isEmpty());
    }

    private void unreadStock() {
        Container c = container(NORTH, Blocks.BARREL);
        container(BELOW, Blocks.CHEST);
        fill((Container) level.getBlockEntity(BELOW), -1, Items.AIR, 0);
        give(Items.WHEAT, 64);
        tome.toggleStock(GreaterRequisitionTomeBlockEntity.res(Items.BREAD), 2);
        scribe.scan(core);
        int first = work();
        scribe.scan(core);
        int again = work();
        report("a stock line keeps its product out of a barrel no scribe reads (" + first + ", then " + again + ")",
                first == 2 && again == 0 && c.isEmpty() && onBench(Items.BREAD) == 2);
        tome.toggleStock(GreaterRequisitionTomeBlockEntity.res(Items.BREAD), 0);
        order(0, Items.BREAD, 1);
        work();
        report("an order fills a barrel no scribe reads", count(c, Items.BREAD) == 1 && core.sentCounts().isEmpty());
    }

    private void mirrorStock() {
        // only the mirror is left to take bread
        Container c = container(BELOW, Blocks.CHEST);
        fill(c, -1, Items.AIR, 0);
        placeMirror(true);
        give(Items.WHEAT, 64);
        tome.toggleStock(GreaterRequisitionTomeBlockEntity.res(Items.BREAD), 2);
        scribe.scan(core);
        int first = work();
        scribe.scan(core);
        int again = work();
        report("a stock line counts what it sent through a mirror until it is read (" + first + ", then " + again + ", bench "
                        + onBench(Items.BREAD) + ")",
                first == 2 && again == 0 && onBench(Items.BREAD) == 0 && core.sentCounts().equals(Map.of(Items.BREAD, 2)));
        // the bread arrives in the chest the scribe reads
        c.setItem(0, new ItemStack(Items.BREAD, 2));
        scribe.scan(core);
        int arrived = work();
        report("bread that arrives ends the count of what went through the mirror", core.sentCounts().isEmpty() && arrived == 0);
        c.setItem(0, new ItemStack(Items.DIRT, 64));
        scribe.scan(core);
        report("a stock line crafts again through the mirror when stock is taken", work() == 2 && onBench(Items.BREAD) == 0);
    }

    private int thrown(Item item) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(BENCH).inflate(6), e -> e.getItem().is(item)).stream()
                .mapToInt(e -> e.getItem().getCount()).sum();
    }

    private void tidy() {
        bench.addUpgrade(Direction.WEST, new ItemStack(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(Automagy.id("workbench_upgrade_ordo"))));
    }

    private void returnsCake(boolean tidy) {
        Container c = container(BELOW, Blocks.CHEST);
        if (tidy) {
            tidy();
        }
        for (int i = 0; i < 3; i++) {
            bench.storage().setItem(i, new ItemStack(Items.MILK_BUCKET));
        }
        bench.storage().setItem(3, new ItemStack(Items.SUGAR, 2));
        bench.storage().setItem(4, new ItemStack(Items.EGG));
        bench.storage().setItem(5, new ItemStack(Items.WHEAT, 3));
        order(0, Items.CAKE, 1);
        int n = work();
        int bench = onBench(Items.BUCKET), thrown = thrown(Items.BUCKET), chest = count(c, Items.BUCKET);
        report("a cake's buckets " + (tidy ? "stay on a tidy bench" : "are thrown on the bench") + " (" + n + " crafts, bench " + bench
                        + ", thrown " + thrown + ", chest " + chest + ")",
                n == 1 && count(c, Items.CAKE) == 1 && chest == 0 && bench == (tidy ? 3 : 0) && thrown == (tidy ? 0 : 3)
                        && onBench(Items.MILK_BUCKET) == 0 && tome.orders().isEmpty());
    }

    private void returnsFull(boolean tidy) {
        Container c = container(BELOW, Blocks.CHEST);
        if (tidy) {
            tidy();
        }
        fill(bench.storage(), 13, Items.HONEY_BOTTLE, 5);
        order(0, Items.HONEY_BLOCK, 1);
        int n = work();
        int bench = onBench(Items.GLASS_BOTTLE), thrown = thrown(Items.GLASS_BOTTLE);
        report("bottles a full bench has no place for are thrown, none lost (" + (tidy ? "tidy, " : "") + n + " crafts, bench " + bench
                        + ", thrown " + thrown + ")",
                n == 1 && count(c, Items.HONEY_BLOCK) == 1 && bench + thrown == 4 && thrown == 4 && onBench(Items.HONEY_BOTTLE) == 1
                        && onBench(Items.DIRT) == 26 * 64);
    }

    private void returnsRefused() {
        Container c = container(BELOW, Blocks.CHEST);
        fill(c, -1, Items.AIR, 0);
        tidy();
        fill(bench.storage(), 13, Items.HONEY_BOTTLE, 5);
        order(0, Items.HONEY_BLOCK, 1);
        int n = work();
        report("a craft with no place for its product uses nothing (" + n + " crafts, " + onBench(Items.HONEY_BOTTLE) + " honey bottles)",
                n == 0 && onBench(Items.HONEY_BOTTLE) == 5 && onBench(Items.GLASS_BOTTLE) == 0 && thrown(Items.GLASS_BOTTLE) == 0
                        && thrown(Items.HONEY_BLOCK) == 0 && tome.orders().size() == 1);
    }

    // ---- without a world

    private static void planner() {
        List<List<String>> stick = new ArrayList<>();
        List<List<String>> ladder = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            stick.add(i == 0 || i == 3 ? List.of("plank") : List.of());
            ladder.add(i == 1 || i == 7 ? List.of() : List.of("stick"));
        }
        Map<String, List<CraftPlanner.Recipe<String>>> book = Map.of(
                "stick", List.of(new CraftPlanner.Recipe<>(stick, "stick", 4)),
                "ladder", List.of(new CraftPlanner.Recipe<>(ladder, "ladder", 3)));
        CraftPlanner<String> planner = new CraftPlanner<>(k -> book.getOrDefault(k, List.of()));
        var p = planner.plan(List.of(new CraftPlanner.Want<>(0, "ladder", 3)), Map.of("plank", 4), Map.of());
        report("a plan tells products from parts", p.steps().size() == 2 && !p.steps().get(0).product()
                && p.steps().get(0).order() == -1 && p.steps().get(1).product() && p.steps().get(1).order() == 0);
        p = planner.plan(List.of(new CraftPlanner.Want<>(0, "stick", 1), new CraftPlanner.Want<>(1, "ladder", 3)),
                Map.of("plank", 6), Map.of());
        report("a plan keeps what its other lines use of a product (" + p.keep() + ")", p.keep().getOrDefault("stick", 0) > 0);
    }

    private static void sentItems() {
        BlockPos at = new BlockPos(0, 0, 0);
        SentItems s = new SentItems();
        s.chest(at, Items.BREAD, 3);
        boolean held = s.counted(p -> true, true, 0).equals(Map.of(Items.BREAD, 3));
        s.scanned(Set.of(at.above()), Map.of(), Map.of(), 10);
        boolean still = s.counted(p -> true, true, 10).equals(Map.of(Items.BREAD, 3));
        s.scanned(Set.of(at), Map.of(), Map.of(Items.BREAD, 3), 20);
        report("chest credit lasts until that chest is read", held && still && s.counted(p -> true, true, 20).isEmpty());
        s.chest(at, Items.BREAD, 3);
        report("chest credit ends when no scribe reads the chest", s.counted(p -> false, true, 30).isEmpty());

        s = new SentItems();
        s.mirror(Items.BREAD, 4, 0);
        s.scanned(Set.of(), Map.of(Items.BREAD, 1), Map.of(Items.BREAD, 3), 40);
        boolean part = s.counted(p -> true, true, 40).equals(Map.of(Items.BREAD, 2));
        s.scanned(Set.of(), Map.of(Items.BREAD, 3), Map.of(Items.BREAD, 5), 80);
        report("mirror credit ends as readings rise", part && s.counted(p -> true, true, 80).isEmpty() && !s.hasFlights());

        s = new SentItems();
        s.mirror(Items.BREAD, 4, 0);
        SentItems copy = new SentItems();
        copy.load(s.save());
        report("mirror credit is saved", copy.counted(p -> true, true, 1).equals(Map.of(Items.BREAD, 4)));
        Map<Item, Integer> same = Map.of(Items.BREAD, 1);
        s.scanned(Set.of(), same, same, 40);
        boolean waits = s.counted(p -> true, true, 40).equals(Map.of(Items.BREAD, 4));
        s.scanned(Set.of(), same, same, SentItems.GRACE + 1);
        boolean over = s.counted(p -> true, true, SentItems.GRACE + 1).isEmpty() && s.lost(Items.BREAD);
        s.scanned(Set.of(), same, Map.of(Items.BREAD, 2), SentItems.GRACE + 40);
        report("what never arrives from a mirror is held back until a reading shows more", waits && over && !s.lost(Items.BREAD));
    }

    private static void report(String name, boolean ok) {
        Automagy.LOG.info("SELFTEST {} {}", ok ? "PASS" : "FAIL", name);
    }
}
