package com.automagy.archive;

import com.automagy.AMRegistry;
import com.automagy.Automagy;
import com.automagy.archive.InventariumCoreBlockEntity.Kind;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Self tests of what an Inventarium core remembers: two scribes by one chest count it once, a device broken while the
 * structure is down gives its place back, and a core loaded again still knows whose delivery is on its way. Builds high
 * above the ground and clears up after itself.
 */
public final class ArchiveLinksTest {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final BlockPos AT = new BlockPos(136, 250, 8);

    private ArchiveLinksTest() {
    }

    public static void run(ServerLevel level) {
        for (BlockPos p : new BlockPos[] {AT, AT.offset(-8, 0, -8), AT.offset(8, 0, -8), AT.offset(-8, 0, 8), AT.offset(8, 0, 8)}) {
            level.getChunk(p);
        }
        try {
            build(level);
            checks(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL archive links crashed", ex);
        } finally {
            BlockPos a = AT.offset(-7, -3, -4), b = AT.offset(7, 3, 4);
            for (BlockPos p : BlockPos.betweenClosed(a, b)) {
                if (level.getBlockEntity(p) instanceof Container c) {
                    c.clearContent();
                }
                if (level.getBlockEntity(p) instanceof RequisitionTomeBlockEntity tome) {
                    tome.slots().clearContent();
                }
            }
            for (BlockPos p : BlockPos.betweenClosed(a, b)) {
                set(level, p, Blocks.AIR.defaultBlockState());
            }
        }
    }

    private static void set(ServerLevel level, BlockPos p, BlockState s) {
        level.setBlock(p, s, FLAGS);
    }

    private static void build(ServerLevel level) {
        set(level, AT.below(2), TTBlocks.AMBER_BLOCK.get().defaultBlockState());
        set(level, AT.below(), TTBlocks.CRYSTAL_ORDO.get().defaultBlockState());
        set(level, AT.offset(3, -1, 3), TTBlocks.CRYSTAL_ORDO.get().defaultBlockState()); // room for a second scribe
        for (Direction d : new Direction[] {Direction.EAST, Direction.WEST, Direction.SOUTH}) {
            set(level, AT.below(2).relative(d), AMRegistry.MEMORY_BLOCK.get().defaultBlockState());
        }
        for (BlockPos p : BlockPos.betweenClosed(AT.offset(-1, 0, -1), AT.offset(1, 0, 1))) {
            if (!p.equals(AT)) {
                set(level, p, Blocks.BOOKSHELF.defaultBlockState());
            }
        }
        set(level, AT, AMRegistry.INVENTARIUM_CORE.get().defaultBlockState());
    }

    private static <T extends ArchiveNodeBlockEntity> T node(ServerLevel level, BlockPos p, BlockState s, Class<T> type) {
        set(level, p, s);
        T be = type.cast(level.getBlockEntity(p));
        be.corePos = AT;
        if (!core(level).link(be.kind(), p)) {
            throw new IllegalStateException("no room for " + be.kind());
        }
        return be;
    }

    private static InventariumCoreBlockEntity core(ServerLevel level) {
        return (InventariumCoreBlockEntity) level.getBlockEntity(AT);
    }

    private static void checks(ServerLevel level) {
        InventariumCoreBlockEntity core = core(level);
        report("the archive forms with room for two scribes and three devices",
                core.form() && core.scribeLimit() == 2 && core.memory() == 3);

        // one chest between two scribes
        BlockPos chest = AT.west(5);
        set(level, chest, Blocks.CHEST.defaultBlockState());
        ((Container) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 10));
        BlockState scribe = AMRegistry.UNSEEN_SCRIBE.get().defaultBlockState();
        UnseenScribeBlockEntity first = node(level, AT.west(4), scribe.setValue(ArchiveNodeBlock.Facing.FACING, Direction.EAST),
                UnseenScribeBlockEntity.class);
        UnseenScribeBlockEntity second = node(level, AT.west(6), scribe.setValue(ArchiveNodeBlock.Facing.FACING, Direction.WEST),
                UnseenScribeBlockEntity.class);
        first.scan(core);
        second.scan(core);
        first.scan(core);
        var diamond = GreaterRequisitionTomeBlockEntity.res(Items.DIAMOND);
        int counted = core.totals().getOrDefault(diamond, 0);
        report("two scribes by one chest count it once (" + counted + " of 10, " + core.usedSlots(null) + " slots)",
                counted == 10 && core.usedSlots(null) == 27);
        set(level, AT.west(4), Blocks.AIR.defaultBlockState());
        second.scan(core);
        counted = core.totals().getOrDefault(diamond, 0);
        report("the other scribe takes the chest over when the first is gone (" + counted + " of 10)", counted == 10);
        report("an unseen scribe's vis cost is in the data map",
                scribe.getBlockHolder().getData(ScribeReadCost.DATA) != null && ScribeReadCost.of(scribe).vis() == 0.05f);

        // a device broken while the structure is down
        BlockPos spare = AT.north(3);
        node(level, spare, AMRegistry.REQUISITION_TOME.get().defaultBlockState(), RequisitionTomeBlockEntity.class);
        set(level, AT.below(), Blocks.AIR.defaultBlockState());
        boolean down = !core.form();
        set(level, spare, Blocks.AIR.defaultBlockState());
        set(level, AT.below(), TTBlocks.CRYSTAL_ORDO.get().defaultBlockState());
        report("a tome broken while the core is down gives its place back",
                down && core.form() && !core.has(Kind.TOME, spare));

        // a delivery on its way to the dispersing mirror while the core is unloaded
        node(level, AT.south(3), AMRegistry.DISPERSING_MIRROR.get().defaultBlockState(), DispersingMirrorBlockEntity.class);
        RequisitionTomeBlockEntity tome = node(level, spare, AMRegistry.REQUISITION_TOME.get().defaultBlockState(),
                RequisitionTomeBlockEntity.class);
        ItemStack eye = new ItemStack(AMRegistry.CRYSTALLINE_EYE.get());
        eye.set(AMRegistry.LINK.get(), GlobalPos.of(level.dimension(), AT.above(3)));
        tome.slots().setItem(RequisitionTomeBlockEntity.OUTPUT_EYE, eye);
        GolemTaskmasterBlockEntity master = node(level, AT.east(5), AMRegistry.GOLEM_TASKMASTER.get().defaultBlockState(),
                GolemTaskmasterBlockEntity.class);
        master.enqueue(tome, diamond, 4, null);
        master.tick(core);
        report("an order for a mirrored tome is under way", master.queued() == 1);
        var saved = core.saveWithFullMetadata(level.registryAccess());
        level.removeBlockEntity(AT);
        level.setBlockEntity(BlockEntity.loadStatic(AT, level.getBlockState(AT), saved, level.registryAccess()));
        InventariumCoreBlockEntity again = core(level);
        InventariumCoreBlockEntity.Claim claim = again == core ? null : again.claim(diamond, 64);
        report("a core loaded again still knows whose delivery is coming (" + claim + ")",
                claim != null && claim.tome().equals(spare) && claim.count() == 4);
        report("that delivery is claimed only once", again.claim(diamond, 64) == null);
        set(level, AT.east(5), Blocks.AIR.defaultBlockState());
    }

    private static void report(String name, boolean ok) {
        Automagy.LOG.info("SELFTEST {} {}", ok ? "PASS" : "FAIL", name);
    }
}
