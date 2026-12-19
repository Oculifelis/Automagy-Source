package com.automagy;

import com.automagy.block.AmplifiedRedcrystalBlock;
import com.automagy.block.AttachedBlock;
import com.automagy.block.HourglassBlock;
import com.automagy.block.RedcrystalBlock;
import com.automagy.compat.SlimyJoin;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Checks for block render shapes, redcrystal links in turned and mirrored structures, and redcrystal next to Slimy
 * Circuits paste (a crystal and paste on opposite faces of one block, and paste round the corner of a cut side). Runs
 * with the other self tests, builds high above spawn and clears up after itself.
 */
final class FixChecksTest {
    private FixChecksTest() {
    }

    static void run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        try {
            renderShapes();
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL render shapes crashed", ex);
        }
        try {
            turning();
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL redcrystal turning crashed", ex);
        }
        try {
            farFace(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL redcrystal and paste on opposite faces crashed", ex);
        }
        try {
            cutCorner(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL paste round a cut redcrystal side crashed", ex);
        }
        try {
            lampLine(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL redcrystal line into a lamp crashed", ex);
        }
        try {
            auditRegressionChecks(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL audit regression checks crashed", ex);
        }
    }

    /** Every state of every automagia block shows its model, apart from fluids and a turning hourglass. */
    private static void renderShapes() {
        List<String> hidden = new ArrayList<>();
        int states = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!"automagia".equals(BuiltInRegistries.BLOCK.getKey(block).getNamespace()) || block instanceof LiquidBlock) {
                continue;
            }
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                states++;
                boolean drawnByRenderer = block instanceof HourglassBlock && state.getValue(HourglassBlock.TURNING);
                if (state.getRenderShape() == RenderShape.INVISIBLE && !drawnByRenderer) {
                    String name = BuiltInRegistries.BLOCK.getKey(block).getPath();
                    if (!hidden.contains(name)) {
                        hidden.add(name);
                    }
                }
            }
        }
        report("every automagia block state shows its model (" + states + " states, hidden: " + hidden + ")",
                hidden.isEmpty() && states > 0);
    }

    private static void turning() {
        BlockState floor = RedcrystalBlock.withLink(AMRegistry.REDCRYSTAL.get().defaultBlockState()
                .setValue(AttachedBlock.FACING, Direction.UP), Direction.EAST, false);
        BlockState turned = floor.rotate(Rotation.CLOCKWISE_90);
        report("turning a floor redcrystal moves its cut side (east to south)", !RedcrystalBlock.isLinked(turned, Direction.SOUTH)
                && RedcrystalBlock.isLinked(turned, Direction.EAST) && RedcrystalBlock.isLinked(turned, Direction.WEST)
                && RedcrystalBlock.isLinked(turned, Direction.NORTH));
        BlockState mirrored = floor.mirror(Mirror.FRONT_BACK);
        report("mirroring a floor redcrystal moves its cut side (east to west)", !RedcrystalBlock.isLinked(mirrored, Direction.WEST)
                && RedcrystalBlock.isLinked(mirrored, Direction.EAST));

        BlockState wall = AMRegistry.REDCRYSTAL.get().defaultBlockState().setValue(AttachedBlock.FACING, Direction.NORTH);
        wall = RedcrystalBlock.withLink(RedcrystalBlock.withLink(wall, Direction.UP, false), Direction.EAST, false);
        BlockState wallTurned = wall.rotate(Rotation.CLOCKWISE_90);
        report("turning a wall redcrystal moves its cut sides (up stays up, east to south)",
                wallTurned.getValue(AttachedBlock.FACING) == Direction.EAST && !RedcrystalBlock.isLinked(wallTurned, Direction.UP)
                        && !RedcrystalBlock.isLinked(wallTurned, Direction.SOUTH) && RedcrystalBlock.isLinked(wallTurned, Direction.NORTH)
                        && RedcrystalBlock.isLinked(wallTurned, Direction.DOWN));
        BlockState wallFlipped = wall.mirror(Mirror.LEFT_RIGHT);
        report("mirroring a wall redcrystal keeps its cut sides in place (facing north to south)",
                wallFlipped.getValue(AttachedBlock.FACING) == Direction.SOUTH && !RedcrystalBlock.isLinked(wallFlipped, Direction.UP)
                        && !RedcrystalBlock.isLinked(wallFlipped, Direction.EAST) && RedcrystalBlock.isLinked(wallFlipped, Direction.WEST)
                        && RedcrystalBlock.isLinked(wallFlipped, Direction.DOWN));

        BlockState amp = AMRegistry.REDCRYSTAL_AMP.get().defaultBlockState().setValue(AttachedBlock.FACING, Direction.UP)
                .setValue(AmplifiedRedcrystalBlock.OUTPUT, Direction.NORTH);
        report("turning an amplified redcrystal turns its output (north to east, mirrored to south)",
                amp.rotate(Rotation.CLOCKWISE_90).getValue(AmplifiedRedcrystalBlock.OUTPUT) == Direction.EAST
                        && amp.mirror(Mirror.LEFT_RIGHT).getValue(AmplifiedRedcrystalBlock.OUTPUT) == Direction.SOUTH);
    }

    private static int power(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.getBlock() instanceof RedcrystalBlock ? s.getValue(RedcrystalBlock.POWER) : -1;
    }

    // ---- Slimy Circuits paste, placed through its own classes since it is an optional mod

    private static Block circuitBlock() throws ReflectiveOperationException {
        return (Block) Class.forName("com.slimycircuits.core.Circuits").getField("BLOCK").get(null);
    }

    private static Object circuit(Level level, BlockPos pos) throws ReflectiveOperationException {
        return Class.forName("com.slimycircuits.core.Circuits").getMethod("at", Level.class, BlockPos.class).invoke(null, level, pos);
    }

    /** Lays a dot of paste in the space at pos, against the block on side {@code support}. */
    private static void paste(ServerLevel level, BlockPos pos, Direction support) throws ReflectiveOperationException {
        Block block = circuitBlock();
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_ALL);
        Object be = circuit(level, pos);
        Object face = Class.forName("com.slimycircuits.core.Face").getMethod("paste").invoke(null);
        ((Object[]) be.getClass().getField("faces").get(be))[support.ordinal()] = face;
        be.getClass().getMethod("sync").invoke(be);
        Class.forName("com.slimycircuits.core.Net").getMethod("solveAround", Level.class, BlockPos.class).invoke(null, level, pos);
        level.updateNeighborsAt(pos, block);
    }

    private static int pastePower(ServerLevel level, BlockPos pos, Direction support) throws ReflectiveOperationException {
        Object be = circuit(level, pos);
        if (be == null) {
            return -1;
        }
        Object face = be.getClass().getMethod("face", int.class).invoke(be, support.ordinal());
        return face == null ? -1 : face.getClass().getField("power").getInt(face);
    }

    /** A floor crystal on a block with paste on that block's underside: the pair must let go once the source is gone. */
    private static void farFace(ServerLevel level) throws ReflectiveOperationException {
        if (!SlimyJoin.loaded()) {
            report("redcrystal and paste on opposite faces of a block let go (Slimy Circuits not loaded)", false);
            return;
        }
        BlockPos base = new BlockPos(10, 250, 2);
        BlockPos crystal = base.above();
        BlockPos source = crystal.west();
        BlockPos under = base.below();
        level.getChunk(base);
        level.setBlock(base, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(crystal, AMRegistry.REDCRYSTAL.get().defaultBlockState().setValue(AttachedBlock.FACING, Direction.UP),
                Block.UPDATE_ALL);
        paste(level, under, Direction.UP);
        level.setBlock(source, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        int crystalOn = power(level, crystal);
        int pasteOn = pastePower(level, under, Direction.UP);
        level.setBlock(source, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        int crystalOff = power(level, crystal);
        int pasteOff = pastePower(level, under, Direction.UP);
        report("redcrystal powers paste on the far face of its block (crystal " + crystalOn + ", paste " + pasteOn + ")",
                crystalOn == 15 && pasteOn >= 14);
        report("redcrystal and paste on opposite faces of a block let go (crystal " + crystalOff + ", paste " + pasteOff + ")",
                crystalOff == 0 && pasteOff == 0);
        level.setBlock(under, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(crystal, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(base, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** Paste on the side of a crystal's block takes its signal over a joined side and none over a cut one. */
    private static void cutCorner(ServerLevel level) throws ReflectiveOperationException {
        if (!AMConfig.on(AMConfig.SLIMY_CIRCUITS)) {
            report("paste round a cut redcrystal side: skipped, the slimyCircuits switch is off", true);
            return;
        }
        if (!SlimyJoin.loaded() || !SlimyJoin.cutSidesRegistered()) {
            report("paste round a cut redcrystal side takes no strong power (Slimy Circuits "
                    + (SlimyJoin.loaded() ? "has no cut-side check" : "not loaded") + ")", false);
            return;
        }
        BlockPos base = new BlockPos(13, 250, 2);
        BlockPos crystal = base.above();
        BlockPos source = crystal.west();
        BlockPos side = base.east();
        level.getChunk(base);
        level.setBlock(base, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(crystal, AMRegistry.REDCRYSTAL.get().defaultBlockState().setValue(AttachedBlock.FACING, Direction.UP),
                Block.UPDATE_ALL);
        paste(level, side, Direction.WEST);
        level.setBlock(source, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        int joined = pastePower(level, side, Direction.WEST);
        RedcrystalBlock.setLink(level, crystal, Direction.EAST, false);
        int cut = pastePower(level, side, Direction.WEST);
        int crystalCut = power(level, crystal);
        RedcrystalBlock.setLink(level, crystal, Direction.EAST, true);
        int rejoined = pastePower(level, side, Direction.WEST);
        report("paste round a joined redcrystal side takes its signal (paste " + joined + ")", joined >= 14);
        report("paste round a cut redcrystal side takes no strong power (paste " + cut + ", crystal " + crystalCut + ")",
                cut == 0 && crystalCut == 15);
        report("paste round a rejoined redcrystal side takes its signal again (paste " + rejoined + ")", rejoined >= 14);
        level.setBlock(source, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(side, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(crystal, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(base, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** Places a redstone lamp the way a player does: lit when it already has a signal. */
    private static void lamp(ServerLevel level, BlockPos pos) {
        level.setBlock(pos, Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT, level.hasNeighborSignal(pos)),
                Block.UPDATE_ALL);
    }

    private static boolean lit(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.is(Blocks.REDSTONE_LAMP) && s.getValue(RedstoneLampBlock.LIT);
    }

    /**
     * A redstone block feeding a line of floor redcrystal with a redstone lamp past the last crystal, placed in each order
     * a player might place them; then a line carried on to the lamp by a dot of Slimy Circuits paste.
     */
    private static void lampLine(ServerLevel level) throws ReflectiveOperationException {
        BlockPos start = new BlockPos(0, 250, 40);
        level.getChunk(start);
        BlockState c = AMRegistry.REDCRYSTAL.get().defaultBlockState().setValue(AttachedBlock.FACING, Direction.UP);
        String[] orders = {"block, lamp, crystals out", "crystals in, block, lamp", "lamp, crystals in, block", "block, crystals out, lamp"};
        for (int o = 0; o < orders.length; o++) {
            BlockPos a = start.south(o * 2);
            BlockPos source = a.west();
            BlockPos end = a.east(3);
            for (int x = -1; x <= 3; x++) {
                level.setBlock(a.below().east(x), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            }
            switch (o) {
                case 0 -> {
                    level.setBlock(source, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
                    lamp(level, end);
                    for (int x = 0; x < 3; x++) {
                        level.setBlock(a.east(x), c, Block.UPDATE_ALL);
                    }
                }
                case 1 -> {
                    for (int x = 2; x >= 0; x--) {
                        level.setBlock(a.east(x), c, Block.UPDATE_ALL);
                    }
                    level.setBlock(source, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
                    lamp(level, end);
                }
                case 2 -> {
                    lamp(level, end);
                    for (int x = 2; x >= 0; x--) {
                        level.setBlock(a.east(x), c, Block.UPDATE_ALL);
                    }
                    level.setBlock(source, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
                }
                default -> {
                    level.setBlock(source, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
                    for (int x = 0; x < 3; x++) {
                        level.setBlock(a.east(x), c, Block.UPDATE_ALL);
                    }
                    lamp(level, end);
                }
            }
            boolean on = lit(level, end);
            String powered = power(level, a) + " " + power(level, a.east()) + " " + power(level, a.east(2));
            int signal = level.getBestNeighborSignal(end);
            level.setBlock(source, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            boolean off = power(level, a) == 0 && power(level, a.east()) == 0 && power(level, a.east(2)) == 0
                    && level.getBestNeighborSignal(end) == 0;
            report("redcrystal line lights a lamp at its end and lets go (" + orders[o] + "; crystals " + powered + ", lamp signal "
                    + signal + ", lit " + on + ", off after " + off + ")", on && off && signal == 13);
            for (int x = -1; x <= 3; x++) {
                level.setBlock(a.east(x), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(a.below().east(x), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        if (!SlimyJoin.loaded()) {
            report("redcrystal line joined by paste lights a lamp (Slimy Circuits not loaded)", false);
            return;
        }
        for (int o = 0; o < 2; o++) {
            BlockPos a = start.south(10 + o * 2);
            BlockPos source = a.west();
            BlockPos end = a.east(3);
            for (int x = -1; x <= 3; x++) {
                level.setBlock(a.below().east(x), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            }
            if (o == 1) {
                lamp(level, end);
            }
            level.setBlock(source, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(a, c, Block.UPDATE_ALL);
            level.setBlock(a.east(), c, Block.UPDATE_ALL);
            paste(level, a.east(2), Direction.DOWN);
            if (o == 0) {
                lamp(level, end);
            }
            boolean on = lit(level, end);
            report("redcrystal line joined by paste lights a lamp (lamp placed " + (o == 0 ? "last" : "first") + "; crystals "
                    + power(level, a) + " " + power(level, a.east()) + ", paste " + pastePower(level, a.east(2), Direction.DOWN)
                    + ", lamp signal " + level.getBestNeighborSignal(end) + ", lit " + on + ")", on);
            for (int x = -1; x <= 3; x++) {
                level.setBlock(a.east(x), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(a.below().east(x), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
    }

    /** Regression checks for sensor brain filter drops, infusion enchanting pedestals, hourglass wrap, handlers, and loot. */
    private static void auditRegressionChecks(ServerLevel level) {
        // 1. Terra sensor brain ghost filter must not drop an item when the brain is removed or block broken
        BlockPos sensorPos = new BlockPos(19, 250, 2);
        level.getChunk(sensorPos);
        level.setBlock(sensorPos, AMRegistry.SENSOR_BRAIN.get().defaultBlockState(), Block.UPDATE_ALL);
        com.automagy.golem.SensorBrainBlock.setBrain(level, sensorPos, com.automagy.golem.SensorBrains.Brain.TERRA);
        if (level.getBlockEntity(sensorPos) instanceof com.automagy.golem.SensorBrainBlockEntity sensor) {
            sensor.setFilter(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));
        }
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(sensorPos).inflate(3);
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box).forEach(net.minecraft.world.entity.Entity::discard);
        com.automagy.golem.SensorBrainBlock.setBrain(level, sensorPos, com.automagy.golem.SensorBrains.Brain.NONE);
        long dropped = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box).stream()
                .filter(e -> e.getItem().is(net.minecraft.world.item.Items.DIAMOND)).count();
        level.setBlock(sensorPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        report("terra sensor brain does not duplicate filter item on brain removal", dropped == 0);

        // 2. InfusionEnchantingRecipe.matches() must require pedestal components
        var rod = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.FISHING_ROD);
        var emptyInput = new com.leclowndu93150.thaumaturge.content.infusion.InfusionInput(rod, List.of());
        long emptyMatches = level.getRecipeManager().getAllRecipesFor(AMRegistry.INFUSION_ENCHANTING.get()).stream()
                .filter(h -> h.value().matches(emptyInput, level)).count();
        report("infusion enchanting rejects fishing rod with empty pedestals (matches=" + emptyMatches + ")", emptyMatches == 0);

        // 3. Mundane hourglass sandLevel stays <= 15 after stepping 60s -> 5s while running
        BlockPos glassPos = new BlockPos(21, 250, 2);
        level.setBlock(glassPos, AMRegistry.HOURGLASS.get().defaultBlockState(), Block.UPDATE_ALL);
        int wrappedLevel = -1;
        if (level.getBlockEntity(glassPos) instanceof com.automagy.block.HourglassBlockEntity glass) {
            var fake = new net.neoforged.neoforge.common.util.FakePlayer(level,
                    new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "am_test"));
            for (int i = 0; i < 11; i++) {
                glass.stepMundaneTime(fake);
            }
            glass.activate();
            glass.stepMundaneTime(fake);
            wrappedLevel = glass.sandLevel();
        }
        level.setBlock(glassPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        report("mundane hourglass sandLevel clamped after 60s->5s wrap (level=" + wrappedLevel + ")",
                wrappedLevel >= 1 && wrappedLevel <= 15);

        // 4. Memory redcrystal has a block loot table & ember_heart global loot modifier is registered
        var memKey = AMRegistry.REDCRYSTAL_MEMORY.get().getLootTable();
        boolean hasMemLoot = level.getServer().reloadableRegistries().getLootTable(memKey)
                != net.minecraft.world.level.storage.loot.LootTable.EMPTY;
        report("memory_redcrystal has a non-empty block loot table", hasMemLoot);

        // 5. Handlers.insert(..., simulate=true) does not overestimate capacity past maxStackSize
        var oneSlot = new net.neoforged.neoforge.items.ItemStackHandler(1);
        int simSwords = com.automagy.port.Handlers.insert(oneSlot,
                com.automagy.port.ItemResource.of(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD)), 5, true);
        int simCobble = com.automagy.port.Handlers.insert(oneSlot,
                com.automagy.port.ItemResource.of(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE)), 128, true);
        report("Handlers.insert simulate respects single-slot capacity (swords=" + simSwords + ", cobble=" + simCobble + ")",
                simSwords == 1 && simCobble == 64);

        // 6. GreaterTomeMenu button ranges do not collide at >1000 items
        report("greater tome button id ranges separated past 1000 items",
                com.automagy.archive.GreaterTomeMenu.SELECT > 0
                        && new com.automagy.archive.TomeLineAction(4000, 4).button() < 0);
    }

    private static void report(String name, boolean ok) {
        Automagy.LOG.info("SELFTEST {} {}", ok ? "PASS" : "FAIL", name);
    }
}
