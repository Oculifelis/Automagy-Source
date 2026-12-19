package com.automagy.archive;

import com.automagy.AMRegistry;
import com.automagy.Automagy;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Self test of the archive's periodic work west of x = 0, where the packed position is negative: a formed Inventarium
 * with a scribe on a chest and a taskmaster at negative x, and the same at positive x, run over two whole periods of
 * game time. In each period the scribe must count its chest, the taskmaster must take its waiting order, and the core
 * must notice a shelf added or taken away. Comparing the game time with a plain remainder never matches at the negative
 * place (checked too), so all three would fail there.
 */
public final class NegativeCoordsTest {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final int SCRIBE = 40, TASKMASTER = 20, CORE = 40;
    /** Ticks to let a period's work show; a little over the longest period. */
    private static final int WINDOW = 43;
    /** Ticks to wait for the forced chunks to tick by themselves before ticking the blocks by hand. */
    private static final int WARM_UP = 120;

    private static NegativeCoordsTest negative, positive;
    private static boolean done = !Boolean.getBoolean("automagia.selftest");

    private final ServerLevel level;
    private final String name;
    private final boolean west;
    private BlockPos at;
    private InventariumCoreBlockEntity core;
    private UnseenScribeBlockEntity scribe;
    private GolemTaskmasterBlockEntity taskmaster;
    private int phase;
    private int wait;
    private long phaseAt;
    private int capacity;
    private boolean byHand;
    private boolean finished;

    private NegativeCoordsTest(ServerLevel level, String name, boolean west) {
        this.level = level;
        this.name = name;
        this.west = west;
    }

    public static boolean done() {
        return done;
    }

    public static void run(MinecraftServer server) {
        done = false;
        negative = new NegativeCoordsTest(server.overworld(), "negative x", true);
        positive = new NegativeCoordsTest(server.overworld(), "positive x", false);
        NegativeCoordsTest[] both = {negative, positive};
        for (NegativeCoordsTest t : both) {
            t.guard(t::start);
        }
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (done || e.getServer() != server) {
                return;
            }
            for (NegativeCoordsTest t : both) {
                if (!t.finished) {
                    t.guard(t::tick);
                }
            }
            done = negative.finished && positive.finished;
        });
    }

    private void guard(Runnable r) {
        try {
            r.run();
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL " + name + " archive crashed", ex);
            end();
        }
    }

    // ---- set up

    private BlockPos scribePos() {
        return at.west(5);
    }

    private BlockPos chestPos() {
        return at.west(6);
    }

    private BlockPos taskmasterPos() {
        return at.east(5);
    }

    /** A shelf within the core's reach but outside its ring. */
    private BlockPos shelfPos() {
        return at.offset(2, 1, 2);
    }

    /** Remainders as the old comparison took them. */
    private static long rest(BlockPos p, int period) {
        return p.asLong() % period;
    }

    private boolean usable() {
        return west ? rest(scribePos(), SCRIBE) < 0 && rest(taskmasterPos(), TASKMASTER) < 0 && rest(at, CORE) < 0
                : at.asLong() > 0;
    }

    private void set(BlockPos p, BlockState s) {
        level.setBlock(p, s, FLAGS);
    }

    private void set(BlockPos p, Block b) {
        set(p, b.defaultBlockState());
    }

    private void force(boolean on) {
        for (int x = at.getX() - 16 >> 4; x <= at.getX() + 16 >> 4; x++) {
            for (int z = at.getZ() - 16 >> 4; z <= at.getZ() + 16 >> 4; z++) {
                level.setChunkForced(x, z, on);
            }
        }
    }

    private void start() {
        for (int i = 0; i < 16; i++) {
            at = new BlockPos((west ? -70 : 70) + (west ? -i : i), 250, 8);
            if (usable()) {
                break;
            }
        }
        if (!usable()) {
            report("a place with remainders below zero", false);
            end();
            return;
        }
        force(true);
        for (int x = -16; x <= 16; x += 16) {
            level.getChunk(at.offset(x, 0, 0));
        }
        set(at.below(2), TTBlocks.AMBER_BLOCK.get());
        set(at.below(), TTBlocks.CRYSTAL_ORDO.get());
        set(at.below(2).east(), AMRegistry.MEMORY_BLOCK.get());
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 0, 1))) {
            if (!p.equals(at)) {
                set(p, Blocks.BOOKSHELF);
            }
        }
        set(at, AMRegistry.INVENTARIUM_CORE.get());
        set(chestPos(), Blocks.CHEST);
        // reads the kind of block behind it, to the west
        set(scribePos(), AMRegistry.UNSEEN_SCRIBE.get().defaultBlockState().setValue(ArchiveNodeBlock.Facing.FACING, Direction.EAST));
        AuraHelper.addVis(level, scribePos(), 50f);
        if (!(level.getBlockEntity(at) instanceof InventariumCoreBlockEntity c)
                || !(level.getBlockEntity(scribePos()) instanceof UnseenScribeBlockEntity s)) {
            report("archive is set up", false);
            end();
            return;
        }
        core = c;
        scribe = s;
        boolean linked = core.form() && core.link(InventariumCoreBlockEntity.Kind.SCRIBE, scribePos());
        scribe.corePos = at;
        boolean set = linked && scribe.core() == core && placeTaskmaster();
        report("archive forms at " + at.toShortString() + " and links its scribe and taskmaster", set);
        if (!set) {
            end();
        }
    }

    /** A new taskmaster, so a request still standing from the first period does not hold up the second. */
    private boolean placeTaskmaster() {
        core.unlink(InventariumCoreBlockEntity.Kind.TASKMASTER, taskmasterPos());
        set(taskmasterPos(), Blocks.AIR);
        set(taskmasterPos(), AMRegistry.GOLEM_TASKMASTER.get());
        if (!(level.getBlockEntity(taskmasterPos()) instanceof GolemTaskmasterBlockEntity t)
                || !core.link(InventariumCoreBlockEntity.Kind.TASKMASTER, taskmasterPos())) {
            return false;
        }
        taskmaster = t;
        taskmaster.corePos = at;
        return taskmaster.core() == core;
    }

    // ---- the two periods

    private void tick() {
        if (phase == 0) {
            boolean ticking = level.isPositionEntityTicking(at) && level.isPositionEntityTicking(scribePos())
                    && level.isPositionEntityTicking(taskmasterPos());
            if (!ticking && ++wait < WARM_UP) {
                return;
            }
            byHand = !ticking;
            formula();
            begin(5, true);
            return;
        }
        if (byHand) {
            InventariumCoreBlockEntity.serverTick(level, at, core.getBlockState(), core);
            UnseenScribeBlockEntity.serverTick(level, scribePos(), scribe.getBlockState(), scribe);
            GolemTaskmasterBlockEntity.serverTick(level, taskmasterPos(), taskmaster.getBlockState(), taskmaster);
        }
        if (level.getGameTime() - phaseAt < WINDOW) {
            return;
        }
        check();
        if (phase == 1) {
            begin(9, false);
        } else {
            end();
        }
    }

    /** Changes what each block should notice: the chest's contents, a waiting order, a shelf more or fewer. */
    private void begin(int diamonds, boolean shelf) {
        if (phase > 0 && !placeTaskmaster()) {
            report("taskmaster is replaced", false);
        }
        phase++;
        phaseAt = level.getGameTime();
        capacity = core.capacity();
        if (level.getBlockEntity(chestPos()) instanceof Container chest) {
            chest.setItem(0, new ItemStack(Items.DIAMOND, diamonds));
        }
        BlockPos deliveryTome = at.north(3);
        if (!(level.getBlockEntity(deliveryTome) instanceof RequisitionTomeBlockEntity)) {
            set(deliveryTome, AMRegistry.REQUISITION_TOME.get());
        }
        if (level.getBlockEntity(deliveryTome) instanceof RequisitionTomeBlockEntity tome) {
            taskmaster.enqueue(tome, GreaterRequisitionTomeBlockEntity.res(Items.DIAMOND), 1, null);
        } else {
            report("delivery tome is present", false);
        }
        set(shelfPos(), shelf ? Blocks.BOOKSHELF : Blocks.AIR);
    }

    private void check() {
        String period = ", period " + phase + (byHand ? " (ticked by hand)" : "");
        int want = phase == 1 ? 5 : 9;
        int got = scribe.read().getOrDefault(GreaterRequisitionTomeBlockEntity.res(Items.DIAMOND), 0);
        report("scribe counts its chest (read " + got + ")" + period, got == want && scribe.hasRead());
        int left = waiting();
        report("taskmaster takes its waiting order (" + left + " left)" + period, left == 0);
        int now = core.capacity();
        report("core notices the shelf " + (phase == 1 ? "added" : "taken away") + " (capacity " + capacity + " to " + now + ")"
                + period, phase == 1 ? now > capacity : now < capacity);
    }

    private int waiting() {
        return taskmaster.saveWithoutMetadata(level.registryAccess()).getList("queue", net.minecraft.nbt.Tag.TAG_COMPOUND).size();
    }

    /** How often each comparison is true over two periods: the old one never where the remainder is below zero. */
    private void formula() {
        formula("scribe", scribePos(), SCRIBE);
        formula("taskmaster", taskmasterPos(), TASKMASTER);
        formula("core", at, CORE);
    }

    private void formula(String what, BlockPos p, int period) {
        int plain = 0, floored = 0;
        long t0 = level.getGameTime();
        for (long t = t0; t < t0 + 2L * period; t++) {
            plain += t % period == p.asLong() % period ? 1 : 0;
            floored += t % period == Math.floorMod(p.asLong(), period) ? 1 : 0;
        }
        report(what + " turn comes twice in two periods (plain remainder " + plain + " times)",
                floored == 2 && plain == (west ? 0 : 2));
    }

    // ---- clean up

    private void end() {
        if (finished) {
            return;
        }
        finished = true;
        if (at == null || level.getBlockEntity(at) == null && core == null) {
            return;
        }
        BlockPos a = at.offset(-9, -3, -4), b = at.offset(9, 3, 4);
        for (BlockPos p : BlockPos.betweenClosed(a, b)) {
            if (level.getBlockEntity(p) instanceof Container c) {
                c.clearContent();
            }
        }
        for (BlockPos p : BlockPos.betweenClosed(a, b)) {
            if (!level.getBlockState(p).isAir()) {
                set(p, Blocks.AIR);
            }
        }
        level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(16)).forEach(ItemEntity::discard);
        boolean clear = BlockPos.betweenClosedStream(a, b).allMatch(p -> level.getBlockState(p).isAir());
        force(false);
        report("archive is cleaned up", clear);
    }

    private void report(String what, boolean ok) {
        Automagy.LOG.info("SELFTEST {} {}: {}", ok ? "PASS" : "FAIL", name, what);
    }
}
