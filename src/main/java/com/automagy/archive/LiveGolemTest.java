package com.automagy.archive;

import com.automagy.AMRegistry;
import com.automagy.Automagy;
import com.automagy.golem.GolemHomes;
import com.automagy.golem.GolemLinks;
import com.automagy.golem.GolemWorkbenchBlockEntity;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.leclowndu93150.thaumaturge.api.golems.GolemHelper;
import com.leclowndu93150.thaumaturge.api.golems.seals.SealPos;
import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import com.leclowndu93150.thaumaturge.content.golem.GolemProperties;
import com.leclowndu93150.thaumaturge.content.golem.seals.SealHandler;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import com.leclowndu93150.thaumaturge.registry.TTGolemParts;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Self test of a whole Inventarium at work with nothing called by hand: a Greater Requisition Tome keeps bread in stock,
 * a taskmaster asks for the wheat, a golem carries it from a barrel with a provider seal, and a golem linked to the
 * workbench crafts it into the chest beside the bench. Then two cakes, whose milk buckets come back, with the chunks
 * unloaded while the work is half done. All the items are counted, wherever they are.
 */
public final class LiveGolemTest {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final BlockPos CORE = new BlockPos(216, 250, 216);
    private static final BlockPos BENCH = CORE.offset(6, 0, 0);
    private static final BlockPos CHEST = BENCH.east();
    private static final BlockPos CHEST_SCRIBE = CHEST.east();
    private static final BlockPos BARREL = CORE.offset(6, 0, -6);
    private static final BlockPos BARREL_SCRIBE = BARREL.east();
    private static final BlockPos TOME = CORE.offset(0, 0, 4);
    private static final BlockPos TASKMASTER = CORE.offset(-4, 0, 0);
    private static final int REACH = 12;
    private static final int TARGET = 3;

    private static boolean done = !Boolean.getBoolean("automagia.selftest");

    private final ServerLevel level;
    private final List<Step> steps = new ArrayList<>();
    private int step = -1;
    private int age;
    private int cakesBefore;

    /** Something to set up, then something to wait for. */
    private record Step(String name, int limit, Runnable begin, BooleanSupplier until) {
    }

    private LiveGolemTest(ServerLevel level) {
        this.level = level;
    }

    public static boolean done() {
        return done;
    }

    public static void run(MinecraftServer server) {
        done = false;
        if (server instanceof net.minecraft.server.dedicated.DedicatedServer dedicated) {
            // an empty server stops ticking after a minute
            dedicated.setPauseWhenEmptySeconds(0);
        }
        LiveGolemTest test = new LiveGolemTest(server.overworld());
        test.plan();
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (!done && e.getServer() == server) {
                try {
                    test.tick();
                } catch (Exception ex) {
                    Automagy.LOG.error("SELFTEST FAIL live golems crashed", ex);
                    test.end();
                }
            }
        });
    }

    // ---- what happens

    private void plan() {
        step("the chunks tick", 400, () -> force(true), () -> age > 20 && ticking());
        step("an Inventarium, workbench, seal and golems are set up", 100, this::build,
                () -> tome() != null && tome().bench() != null && tome().core() != null && golems().size() == 2);
        step("a stock line of " + TARGET + " bread is filled by golems", 3600, () -> {
            barrel().setItem(0, new ItemStack(Items.WHEAT, 27));
            tome().toggleStock(GreaterRequisitionTomeBlockEntity.res(Items.BREAD), TARGET);
        }, () -> count(chest(), Items.BREAD) >= TARGET);
        step("the bread stops at the target and all the other wheat is still there", 700, null,
                () -> age >= 600 && count(chest(), Items.BREAD) == TARGET && all(Items.BREAD) == TARGET
                        && all(Items.WHEAT) == 27 - 3 * TARGET && tome().missing().isEmpty());
        step("bread taken out is made again", 3600, () -> take(chest(), Items.BREAD, 2),
                () -> count(chest(), Items.BREAD) == TARGET && all(Items.BREAD) == TARGET && all(Items.WHEAT) == 27 - 3 * (TARGET + 2));
        step("a shortage is listed as missing", 1200, () -> {
            chest().clearContent();
            barrel().clearContent();
        }, () -> tome().missing().stream().anyMatch(n -> n.forItem().getItem() == Items.BREAD) && all(Items.BREAD) == 0);
        step("the shortage ends when the wheat arrives", 3600, () -> barrel().setItem(0, new ItemStack(Items.WHEAT, 9)),
                () -> count(chest(), Items.BREAD) == TARGET && all(Items.BREAD) == TARGET && all(Items.WHEAT) == 0
                        && tome().missing().isEmpty());
        step("golems fetch for a cake", 3600, () -> {
            tome().apply(new TomeLineAction(tome().stock().getFirst().id(), TomeLineAction.CANCEL_STOCK));
            chest().clearContent();
            bench().addUpgrade(Direction.NORTH, upgrade("ordo"));
            ingredients();
            tome().orders().add(new GreaterRequisitionTomeBlockEntity.CraftOrder(70, GreaterRequisitionTomeBlockEntity.res(Items.CAKE), 2, 0));
            tome().setChanged();
        }, () -> carried(Items.MILK_BUCKET) > 0 && whole());
        step("the chunks unload with a golem carrying", 1200, () -> force(false), this::unloaded);
        step("nothing is lost or doubled when they load again", 600, () -> force(true), this::backWhole);
        step("the first cake is made, its buckets stay on the bench", 6000, null, () -> all(Items.CAKE) >= 1 && whole());
        step("the chunks unload between two cakes", 1200, () -> {
            cakesBefore = all(Items.CAKE);
            force(false);
        }, this::unloaded);
        step("the cake and its buckets are still there", 600, () -> force(true), () -> backWhole() && all(Items.CAKE) >= cakesBefore);
        step("both cakes reach the chest and all six buckets come back to the bench", 6000, null,
                () -> count(chest(), Items.CAKE) == 2 && all(Items.CAKE) == 2 && whole() && count(bench().storage(), Items.BUCKET) == 6
                        && all(Items.BUCKET) == 6);
        step("no more is made than was ordered", 300, null,
                () -> age >= 250 && all(Items.CAKE) == 2 && whole() && tome().orders().isEmpty());
    }

    private void ingredients() {
        int slot = 0;
        for (int i = 0; i < 6; i++) {
            barrel().setItem(slot++, new ItemStack(Items.MILK_BUCKET));
        }
        barrel().setItem(slot++, new ItemStack(Items.SUGAR, 4));
        barrel().setItem(slot++, new ItemStack(Items.EGG, 2));
        barrel().setItem(slot, new ItemStack(Items.WHEAT, 6));
    }

    /** Every ingredient of the two cakes is either still there or in a cake. */
    private boolean whole() {
        int cakes = all(Items.CAKE);
        return all(Items.MILK_BUCKET) == 3 * (2 - cakes) && all(Items.BUCKET) == 3 * cakes && all(Items.SUGAR) == 2 * (2 - cakes)
                && all(Items.EGG) == 2 - cakes && all(Items.WHEAT) == 3 * (2 - cakes);
    }

    private boolean ticking() {
        return level.isPositionEntityTicking(CORE.offset(-REACH, 0, -REACH)) && level.isPositionEntityTicking(CORE.offset(REACH, 0, REACH));
    }

    private boolean unloaded() {
        // long enough that the chunks and golems were written out
        return age > 100 && gone(CORE) && gone(BENCH) && gone(BARREL) && golems().isEmpty();
    }

    private boolean gone(BlockPos p) {
        return level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null;
    }

    private boolean backWhole() {
        return ticking() && golems().size() == 2 && bench() != null && whole();
    }

    // ---- running

    private void step(String name, int limit, Runnable begin, BooleanSupplier until) {
        steps.add(new Step(name, limit, begin, until));
    }

    private void tick() {
        if (step < 0 || age > 0 && steps.get(step).until().getAsBoolean()) {
            if (step >= 0) {
                report(steps.get(step).name() + " (" + age + " ticks)", true);
            }
            if (++step >= steps.size()) {
                end();
                return;
            }
            age = 1;
            if (steps.get(step).begin() != null) {
                steps.get(step).begin().run();
            }
        } else if (++age > steps.get(step).limit()) {
            report(steps.get(step).name() + ": " + state(), false);
            end();
        }
    }

    private void force(boolean on) {
        for (int x = CORE.getX() - REACH - 16 >> 4; x <= CORE.getX() + REACH + 16 >> 4; x++) {
            for (int z = CORE.getZ() - REACH - 16 >> 4; z <= CORE.getZ() + REACH + 16 >> 4; z++) {
                level.setChunkForced(x, z, on);
            }
        }
    }

    private void set(BlockPos p, BlockState s) {
        level.setBlock(p, s, FLAGS);
    }

    private void set(BlockPos p, Block b) {
        set(p, b.defaultBlockState());
    }

    private static ItemStack upgrade(String aspect) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(Automagy.id("workbench_upgrade_" + aspect)));
    }

    private void build() {
        // what a run that was cut off left in the saved world
        clear();
        for (BlockPos p : BlockPos.betweenClosed(CORE.offset(-REACH, -1, -REACH), CORE.offset(REACH, -1, REACH))) {
            set(p, Blocks.STONE);
        }
        set(CORE.below(2), TTBlocks.AMBER_BLOCK.get());
        set(CORE.below(), TTBlocks.CRYSTAL_ORDO.get());
        set(CORE.below(2).east(), AMRegistry.MEMORY_BLOCK.get());
        set(CORE.below(2).west(), AMRegistry.MEMORY_BLOCK.get());
        // a second cluster for the second scribe
        set(CORE.below().west(), TTBlocks.CRYSTAL_ORDO.get());
        for (BlockPos p : BlockPos.betweenClosed(CORE.offset(-1, 0, -1), CORE.offset(1, 0, 1))) {
            if (!p.equals(CORE)) {
                set(p, Blocks.BOOKSHELF);
            }
        }
        set(CORE, AMRegistry.INVENTARIUM_CORE.get());
        set(BENCH, AMRegistry.GOLEM_WORKBENCH.get());
        set(CHEST, Blocks.CHEST);
        set(BARREL, Blocks.BARREL);
        set(TOME, AMRegistry.GREATER_REQUISITION_TOME.get());
        set(TASKMASTER, AMRegistry.GOLEM_TASKMASTER.get());
        InventariumCoreBlockEntity core = (InventariumCoreBlockEntity) level.getBlockEntity(CORE);
        core.form();
        for (BlockPos p : new BlockPos[] {CHEST_SCRIBE, BARREL_SCRIBE}) {
            // reads the kind of block behind it, to the west
            set(p, AMRegistry.UNSEEN_SCRIBE.get().defaultBlockState().setValue(ArchiveNodeBlock.Facing.FACING, Direction.EAST));
            AuraHelper.addVis(level, p, 100f);
            core.link(InventariumCoreBlockEntity.Kind.SCRIBE, p);
            ((UnseenScribeBlockEntity) level.getBlockEntity(p)).corePos = CORE;
        }
        core.link(InventariumCoreBlockEntity.Kind.TASKMASTER, TASKMASTER);
        ((GolemTaskmasterBlockEntity) level.getBlockEntity(TASKMASTER)).corePos = CORE;
        core.link(InventariumCoreBlockEntity.Kind.TOME, TOME);
        tome().corePos = CORE;
        tome().linkBench(GlobalPos.of(level.dimension(), BENCH));
        bench().addUpgrade(Direction.SOUTH, upgrade("aer"));
        Identifier provider = Identifier.fromNamespaceAndPath("thaumaturge", "provider");
        report("a provider seal is placed", SealHandler.place(level, new SealPos(BARREL, Direction.SOUTH), provider,
                GolemHelper.sealType(provider).orElseThrow(), FakePlayerFactory.getMinecraft(level)));
        golem(BARREL.offset(-1, 0, 3));
        EntityThaumaturgeGolem worker = golem(BENCH.offset(0, 0, 2));
        GolemLinks.link(worker, level, bench(), BENCH);
    }

    private EntityThaumaturgeGolem golem(BlockPos at) {
        EntityThaumaturgeGolem g = TTEntities.THAUMATURGE_GOLEM.get().create(level, EntitySpawnReason.MOB_SUMMONED);
        g.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        g.setProperties(GolemProperties.of(g.properties()).withHead(TTGolemParts.HEAD_SMART.get()));
        g.setOwner(FakePlayerFactory.getMinecraft(level));
        g.setValidSpawn();
        g.setPersistenceRequired();
        level.addFreshEntity(g);
        GolemHomes.setHome(g, at);
        return g;
    }

    private void end() {
        done = true;
        force(true);
        clear();
        force(false);
    }

    private void clear() {
        for (EntityThaumaturgeGolem g : golems()) {
            g.discard();
        }
        SealHandler.withdraw(level, new SealPos(BARREL, Direction.SOUTH), true);
        BlockPos a = CORE.offset(-REACH, -3, -REACH), b = CORE.offset(REACH, 3, REACH);
        for (BlockPos p : BlockPos.betweenClosed(a, b)) {
            if (level.getBlockEntity(p) instanceof Container c) {
                c.clearContent();
            }
            if (level.getBlockEntity(p) instanceof GolemWorkbenchBlockEntity w) {
                w.storage().clearContent();
                w.patterns().clearContent();
            }
        }
        for (BlockPos p : BlockPos.betweenClosed(a, b)) {
            if (!level.getBlockState(p).isAir()) {
                set(p, Blocks.AIR);
            }
        }
        level.getEntitiesOfClass(ItemEntity.class, area()).forEach(ItemEntity::discard);
    }

    // ---- looking

    private AABB area() {
        return new AABB(CORE).inflate(REACH + 8);
    }

    private GreaterRequisitionTomeBlockEntity tome() {
        return level.getBlockEntity(TOME) instanceof GreaterRequisitionTomeBlockEntity t ? t : null;
    }

    private GolemWorkbenchBlockEntity bench() {
        return level.getBlockEntity(BENCH) instanceof GolemWorkbenchBlockEntity b ? b : null;
    }

    private Container chest() {
        return (Container) level.getBlockEntity(CHEST);
    }

    private Container barrel() {
        return (Container) level.getBlockEntity(BARREL);
    }

    private List<EntityThaumaturgeGolem> golems() {
        return level.getEntitiesOfClass(EntityThaumaturgeGolem.class, area());
    }

    private static int count(Container c, Item item) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) {
            n += c.getItem(i).is(item) ? c.getItem(i).getCount() : 0;
        }
        return n;
    }

    private int carried(Item item) {
        int n = 0;
        for (EntityThaumaturgeGolem g : golems()) {
            for (ItemStack s : g.hands().contents()) {
                n += s.is(item) ? s.getCount() : 0;
            }
        }
        return n;
    }

    private int dropped(Item item) {
        return level.getEntitiesOfClass(ItemEntity.class, area(), e -> e.getItem().is(item)).stream()
                .mapToInt(e -> e.getItem().getCount()).sum();
    }

    /** Everywhere: containers, bench, golems' hands and the ground. */
    private int all(Item item) {
        return count(chest(), item) + count(barrel(), item) + count(bench().storage(), item) + carried(item) + dropped(item);
    }

    private static void take(Container c, Item item, int n) {
        for (int i = 0; i < c.getContainerSize() && n > 0; i++) {
            if (c.getItem(i).is(item)) {
                n -= c.removeItem(i, n).getCount();
            }
        }
    }

    private String state() {
        if (gone(BENCH) || tome() == null || bench() == null) {
            return "not loaded";
        }
        StringBuilder s = new StringBuilder();
        for (Item i : new Item[] {Items.WHEAT, Items.BREAD, Items.CAKE, Items.MILK_BUCKET, Items.BUCKET, Items.EGG, Items.SUGAR}) {
            s.append(i).append(" chest ").append(count(chest(), i)).append(" barrel ").append(count(barrel(), i)).append(" bench ")
                    .append(count(bench().storage(), i)).append(" hands ").append(carried(i)).append(" dropped ").append(dropped(i)).append("; ");
        }
        s.append("missing ").append(tome().missing()).append(" stock ").append(tome().stock()).append(" orders ").append(tome().orders())
                .append(" jobs ").append(bench().tomeJobs(TOME)).append(" requests ").append(GolemHelper.getProvisionRequests(level).size())
                .append(" taskmaster ").append(level.getBlockEntity(TASKMASTER).saveWithoutMetadata(level.registryAccess()));
        s.append(" tome bench ").append(tome().bench() != null).append(" core ").append(tome().core() != null);
        for (EntityThaumaturgeGolem g : golems()) {
            s.append(" golem ").append(g.blockPosition().toShortString()).append(" home ").append(GolemHomes.home(g));
        }
        return s.toString();
    }

    private static void report(String what, boolean ok) {
        Automagy.LOG.info("SELFTEST {} live golems: {}", ok ? "PASS" : "FAIL", what);
    }
}
