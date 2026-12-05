package com.automagy;

import com.automagy.block.AmplifiedRedcrystalBlock;
import com.automagy.block.AttachedBlock;
import com.automagy.block.EagerChestBlockEntity;
import com.automagy.block.LimitRedcrystalBlock;
import com.automagy.block.RedcrystalBlock;
import com.automagy.golem.CongregatrixBlock;
import com.automagy.golem.CongregatrixBlockEntity;
import com.automagy.golem.GolemHomes;
import com.automagy.golem.GolemLinks;
import com.automagy.golem.GolemWorkbenchBlockEntity;
import com.automagy.golem.OverseerBlockEntity;
import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import com.leclowndu93150.thaumaturge.api.aspect.AspectDataMaps;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.automagy.nether.MindDefinition;
import com.automagy.nether.NetherRune;
import com.automagy.nether.NethermindBlockEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/**
 * Checks for the mercatus amalgam, redcrystal links and the memory redcrystal in a real level, run with the other
 * self tests ({@code -Dautomagia.selftest=true}). Builds high above spawn and clears up after itself.
 */
final class FinalFeaturesTest {
    /** Golem tests sit in chunk (0, 0); they call the block entities directly, so nothing needs to tick. */
    private static final BlockPos ORIGIN = new BlockPos(0, 250, 0);

    private FinalFeaturesTest() {
    }

    static void run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        try {
            amalgam(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL amalgam crashed", ex);
        }
        try {
            links(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL redcrystal links crashed", ex);
        }
        try {
            memory(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL memory redcrystal crashed", ex);
        }
        try {
            overseer(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL overseer crashed", ex);
        }
        try {
            congregatrix(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL congregatrix crashed", ex);
        }
        for (String[] m : new String[][]{{"nethermind", "zombie"}, {"tidemind", "guardian"}, {"deepmind", "silverfish"},
                {"endmind", "enderman"}}) {
            try {
                mind(level, m[0], m[1]);
            } catch (Exception ex) {
                Automagy.LOG.error("SELFTEST FAIL " + m[0] + " crashed", ex);
            } finally {
                clearMind(level);
            }
        }
        try {
            compatMinds(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL compat minds crashed", ex);
        }
        try {
            concentrate(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL concentrate crashed", ex);
        }
        try {
            sensor(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL sensor brain crashed", ex);
        }
        try {
            overseerRange(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL overseer range crashed", ex);
        }
        try {
            com.automagy.archive.GreaterTomeTest.run(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL greater requisition tome crashed", ex);
        }
        try {
            com.automagy.compat.SlotGroupTest.run(level);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL slot groups crashed", ex);
        }
    }

    private static void amalgam(ServerLevel level) {
        ItemStack amalgam = new ItemStack(AMRegistry.MERCATUS_AMALGAM.get());
        // the item's own aspect data, which the aspect index (and so the pech appraisal) is built from; the index
        // itself is only filled a few ticks after the server starts, so it reads empty here
        AspectList aspects = amalgam.getItem().builtInRegistryHolder().getData(AspectDataMaps.BASE_ASPECTS);
        int desire = aspects == null ? 0 : aspects.amountOf(TTAspects.DESIDERIUM, level.registryAccess());
        report("mercatus amalgam is worth a full pech appraisal (desiderium " + desire + ")", Math.min(32, desire / 2) >= 32);
        report("eager chest prizes the mercatus amalgam", amalgam.is(EagerChestBlockEntity.PRIZED));

        BlockPos p = new BlockPos(4, 250, 8);
        level.getChunk(p);
        level.setBlock(p, AMRegistry.EAGER_CHEST.get().defaultBlockState(), Block.UPDATE_ALL);
        if (!(level.getBlockEntity(p) instanceof EagerChestBlockEntity chest)) {
            report("eager chest trade keeps and takes the amalgam", false);
            return;
        }
        chest.setItem(0, new ItemStack(AMRegistry.MERCATUS_AMALGAM.get(), 2));
        chest.setItem(1, new ItemStack(Items.DIRT, 5));
        FakePlayer player = FakePlayerFactory.getMinecraft(level);
        player.getInventory().clearContent();
        player.getInventory().setItem(20, new ItemStack(AMRegistry.MERCATUS_AMALGAM.get(), 3));
        chest.trade(player);
        int inChest = 0;
        int dirtInChest = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            ItemStack s = chest.getItem(i);
            if (s.is(AMRegistry.MERCATUS_AMALGAM.get())) {
                inChest += s.getCount();
            } else if (s.is(Items.DIRT)) {
                dirtInChest += s.getCount();
            }
        }
        report("eager chest trade keeps and takes the amalgam (chest " + inChest + ", dirt left " + dirtInChest + ")",
                inChest == 5 && dirtInChest == 0 && player.getInventory().getItem(20).isEmpty());
        player.getInventory().clearContent();
        chest.clearContent();
        level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    private static BlockState crystal(Block block) {
        return block.defaultBlockState().setValue(AttachedBlock.FACING, Direction.UP);
    }

    private static int power(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.getBlock() instanceof RedcrystalBlock ? s.getValue(RedcrystalBlock.POWER) : -1;
    }

    private static void links(ServerLevel level) {
        BlockPos a = new BlockPos(0, 250, 8);
        BlockPos b = a.east();
        BlockPos corner = a.below().south();
        level.getChunk(a);
        for (int x = -1; x <= 1; x++) {
            level.setBlock(a.below().east(x), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        }
        level.setBlock(a.west(), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(a, crystal(AMRegistry.REDCRYSTAL.get()), Block.UPDATE_ALL);
        level.setBlock(b, crystal(AMRegistry.REDCRYSTAL.get()), Block.UPDATE_ALL);
        level.setBlock(corner, AMRegistry.REDCRYSTAL.get().defaultBlockState().setValue(AttachedBlock.FACING, Direction.SOUTH),
                Block.UPDATE_ALL);
        boolean joined = power(level, a) == 15 && power(level, b) == 14 && power(level, corner) == 14;

        RedcrystalBlock.setLink(level, a, Direction.EAST, false);
        RedcrystalBlock.setLink(level, a, Direction.SOUTH, false);
        BlockState sa = level.getBlockState(a);
        boolean cut = power(level, b) == 0 && power(level, corner) == 0
                && !RedcrystalBlock.isLinked(level.getBlockState(b), Direction.WEST)
                && sa.getSignal(level, a, Direction.WEST) == 0 && sa.getSignal(level, a, Direction.SOUTH) == 15;
        RedcrystalBlock.setLink(level, a, Direction.EAST, true);
        boolean rejoined = power(level, b) == 14;
        report("redcrystal joined sides pass a signal, straight and round a corner", joined);
        report("redcrystal cut side passes no signal, straight or round a corner (b " + power(level, b) + ")", cut);
        report("redcrystal rejoined side passes the signal again", rejoined);

        level.setBlock(corner, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(b, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(a, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(a.west(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        for (int x = -1; x <= 1; x++) {
            level.setBlock(a.below().east(x), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private static void memory(ServerLevel level) {
        BlockPos m = new BlockPos(0, 250, 12);
        BlockPos data = m.north();
        BlockPos source = data.west();
        BlockPos write = m.west();
        level.getChunk(m);
        for (BlockPos p : new BlockPos[] {m, data, source, write}) {
            level.setBlock(p.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        }
        level.setBlock(source, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        // a dim crystal capped at 10 hands 9 on to the crystal beside it
        level.setBlock(data, crystal(AMRegistry.REDCRYSTAL_DIM.get()).setValue(LimitRedcrystalBlock.LIMIT, 10), Block.UPDATE_ALL);
        level.setBlock(m, crystal(AMRegistry.REDCRYSTAL_MEMORY.get()).setValue(AmplifiedRedcrystalBlock.OUTPUT, Direction.EAST),
                Block.UPDATE_ALL);
        boolean idle = power(level, m) == 0;
        level.setBlock(write, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        boolean written = power(level, m) == 9;
        level.setBlock(write, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(source, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        BlockState s = level.getBlockState(m);
        boolean held = power(level, m) == 9 && s.getSignal(level, m, Direction.WEST) == 9 && s.getSignal(level, m, Direction.EAST) == 0;
        report("memory redcrystal writes 9 and holds it after the write signal drops (idle " + idle + ", written " + written
                + ", now " + power(level, m) + ")", idle && written && held);

        for (BlockPos p : new BlockPos[] {m, data, source, write}) {
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(p.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private static EntityThaumaturgeGolem golem(ServerLevel level, BlockPos at, BlockPos home) {
        EntityThaumaturgeGolem g = TTEntities.THAUMATURGE_GOLEM.get().create(level, EntitySpawnReason.MOB_SUMMONED);
        g.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        level.addFreshEntity(g);
        GolemHomes.setHome(g, home);
        return g;
    }

    private static void overseer(ServerLevel level) {
        BlockPos o = ORIGIN.offset(0, 0, 20), bench = o.offset(3, 0, 0), home = o.offset(-6, 0, 0);
        level.setBlock(o, AMRegistry.OVERSEER.get().defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(bench, AMRegistry.GOLEM_WORKBENCH.get().defaultBlockState(), Block.UPDATE_ALL);
        EntityThaumaturgeGolem g = golem(level, o.offset(1, 0, 0), home);
        try {
            if (!(level.getBlockEntity(o) instanceof OverseerBlockEntity eye)
                    || !(level.getBlockEntity(bench) instanceof GolemWorkbenchBlockEntity wb)) {
                report("overseer and workbench have block entities", false);
                return;
            }
            GolemLinks.link(g, level, eye, o);
            wb.patterns().setItem(0, new ItemStack(Items.OAK_LOG));
            wb.storage().setItem(1, new ItemStack(Items.OAK_LOG, 4));
            eye.oversee(level);
            boolean sent = bench.equals(GolemHomes.home(g)) && eye.errand(g.getUUID()).isPresent();
            report("overseer sends an idle golem to a workbench with work (home " + GolemHomes.home(g) + ")", sent);
            for (int i = 0; i < wb.storage().getContainerSize(); i++) {
                wb.storage().setItem(i, ItemStack.EMPTY);
            }
            eye.oversee(level);
            report("overseer sends the golem home when the work runs out (home " + GolemHomes.home(g) + ")",
                    home.equals(GolemHomes.home(g)) && eye.errand(g.getUUID()).isEmpty());
            wb.storage().setItem(1, new ItemStack(Items.OAK_LOG, 4));
            eye.oversee(level);
            boolean again = bench.equals(GolemHomes.home(g));
            level.setBlock(o, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            report("breaking the overseer gives its golems their homes back (sent " + again + ", home " + GolemHomes.home(g) + ")",
                    again && home.equals(GolemHomes.home(g)));
        } finally {
            g.discard();
            level.setBlock(o, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            if (level.getBlockEntity(bench) instanceof GolemWorkbenchBlockEntity wb) {
                wb.patterns().clearContent();
                wb.storage().clearContent();
            }
            level.setBlock(bench, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private static void congregatrix(ServerLevel level) {
        BlockPos c = ORIGIN.offset(0, 0, 28), home = c.offset(-6, 0, 0), power = c.west();
        BlockState lower = AMRegistry.CONGREGATRIX.get().defaultBlockState();
        level.setBlock(c, lower, Block.UPDATE_ALL);
        lower.getBlock().setPlacedBy(level, c, lower, null, ItemStack.EMPTY);
        BlockState upper = level.getBlockState(c.above());
        report("congregatrix places its upper half", upper.is(AMRegistry.CONGREGATRIX.get())
                && upper.getValue(CongregatrixBlock.HALF) == DoubleBlockHalf.UPPER);
        report("golem bell on the upper half links to the lower half", c.equals(CongregatrixBlock.devicePos(level, c.above())));
        EntityThaumaturgeGolem g = golem(level, c.offset(2, 0, 0), home);
        try {
            if (!(level.getBlockEntity(c) instanceof CongregatrixBlockEntity rally)) {
                report("congregatrix has a block entity", false);
                return;
            }
            GolemLinks.link(g, level, rally, c);
            rally.call(level);
            boolean idle = home.equals(GolemHomes.home(g));
            level.setBlock(power, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
            rally.call(level);
            report("congregatrix calls its golems on a signal (idle home kept " + idle + ", home " + GolemHomes.home(g) + ")",
                    idle && c.equals(GolemHomes.home(g)) && rally.holds(g.getUUID()));
            level.setBlock(power, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            rally.call(level);
            report("congregatrix lets its golems go home when the signal stops (home " + GolemHomes.home(g) + ")",
                    home.equals(GolemHomes.home(g)) && !rally.holds(g.getUUID()));
            rally.toggleMode();
            report("wand switches the congregatrix to creatures", rally.callsMobs());
        } finally {
            g.discard();
            level.setBlock(power, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        level.destroyBlock(c.above(), false);
        report("breaking the upper half takes the lower half too", level.getBlockState(c).isAir() && level.getBlockState(c.above()).isAir());
        level.setBlock(c, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(c.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** Mind tests stand in chunk (0, 0) below the golem tests: the Mind 7 blocks above its lure, with a floor. */
    private static final BlockPos MIND = new BlockPos(8, 230, 8);
    private static final BlockPos LURE = MIND.below(7);

    private static void clearMind(ServerLevel level) {
        AABB box = new AABB(Vec3.atLowerCornerOf(MIND.offset(-7, -10, -7)), Vec3.atLowerCornerOf(MIND.offset(8, 4, 8)));
        level.getEntitiesOfClass(Entity.class, box, e -> !(e instanceof Player)).forEach(Entity::discard);
        for (BlockPos p : BlockPos.betweenClosed(MIND.offset(-7, -10, -7), MIND.offset(7, 3, 7))) {
            if (!level.getBlockState(p).isAir()) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            }
        }
    }

    private static Block runeOf(String mind, String rune) {
        if (mind.equals("nethermind")) {
            return AMRegistry.RUNED_OBSIDIAN.get(rune).get();
        }
        return AMRegistry.MIND_RUNES.get(mind).get(rune).get();
    }

    private static boolean summoned(ServerLevel level, AABB near, String mod, String entity) {
        return !level.getEntities((Entity) null, near,
                e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals(mod + ":" + entity)).isEmpty();
    }

    private static boolean hasEffect(LivingEntity e, String path) {
        return e.getActiveEffects().stream().anyMatch(i -> BuiltInRegistries.MOB_EFFECT.getKey(i.getEffect().value()).getPath().equals(path));
    }

    /**
     * Builds the Mind with eighteen creature runes over a ringed Dimensional Lure (the Tidemind's shaft full of water),
     * checks it forms, conjures once for free and looks for the creature, then makes its rift go wrong once beside a
     * still pig and checks the Mind's own mishap: Mining Fatigue (Tidemind), Darkness (Deepmind), a chorus hop
     * (Endmind), an extra creature (Nethermind).
     */
    private static void mind(ServerLevel level, String name, String creature) {
        clearMind(level);
        Block core = name.equals("nethermind") ? AMRegistry.NETHERMIND.get() : AMRegistry.MINDS.get(name).get();
        Block rune = runeOf(name, creature);
        Block plain = runeOf(name, "");
        for (BlockPos p : BlockPos.betweenClosed(LURE.offset(-6, -1, -6), LURE.offset(6, -1, 6))) {
            level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
        }
        level.setBlock(LURE, AMRegistry.DIMENSIONAL_LURE.get().defaultBlockState(), 2);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                if (x != 0 || z != 0) {
                    level.setBlock(LURE.offset(x, 0, z), plain.defaultBlockState(), 2);
                }
            }
        }
        if (name.equals("tidemind")) {
            for (int d = 2; d < 7; d++) {
                level.setBlock(MIND.below(d), Blocks.WATER.defaultBlockState(), 2);
            }
        }
        for (BlockPos off : NethermindBlockEntity.RUNES) {
            level.setBlock(MIND.offset(off), rune.defaultBlockState(), 2);
        }
        level.setBlockAndUpdate(MIND, core.defaultBlockState());
        if (!(level.getBlockEntity(MIND) instanceof NethermindBlockEntity be)) {
            report(name + " has a block entity", false);
            return;
        }
        NethermindBlockEntity.Survey s = be.survey();
        report(name + " structure forms over its lure (problem " + s.problem() + ")", s.problem() == null && s.creatures() && LURE.equals(s.lure()));
        boolean came = be.conjureOnce(level, true);
        NetherRune data = NetherRune.of(rune.defaultBlockState()) != null ? NetherRune.of(rune.defaultBlockState())
                : be.definition().runes().get(rune);
        java.util.Set<EntityType<?>> want = new java.util.HashSet<>();
        data.conjures().forEach(c -> c.entity().ifPresent(want::add));
        AABB near = new AABB(LURE).inflate(4);
        int found = level.getEntities((Entity) null, near, e -> want.contains(e.getType())).size();
        report(name + " lures " + BuiltInRegistries.ENTITY_TYPE.getKey(want.iterator().next()).getPath() + " (" + found + ")", came && found >= 1);

        Pig pig = EntityType.PIG.spawn(level, LURE.above(2), EntitySpawnReason.MOB_SUMMONED);
        pig.setNoAi(true);
        Vec3 before = pig.position();
        int before2 = level.getEntities((Entity) null, near, e -> want.contains(e.getType())).size();
        int extra = be.goWrong(level, LURE);
        if (name.equals("duskmind") || name.equals("undermind")) {
            // every third time
            be.goWrong(level, LURE);
            be.goWrong(level, LURE);
        }
        boolean ok = switch (name) {
            case "tidemind" -> hasEffect(pig, "mining_fatigue");
            case "deepmind" -> hasEffect(pig, "darkness");
            case "duskmind" -> summoned(level, near, "twilightforest", "redcap");
            case "undermind" -> summoned(level, near, "undergarden", "rotling") && hasEffect(pig, "nausea");
            case "stellarmind" -> pig.isOnFire();
            case "wintermind" -> pig.getTicksFrozen() > 0 && hasEffect(pig, "slowness");
            case "skymind" -> hasEffect(pig, "levitation") && hasEffect(pig, "slow_falling");
            case "endmind" -> pig.position().distanceTo(before) > 0.5;
            default -> extra == 1;
        };
        report(name + " goes wrong in its own way (pig at " + pig.blockPosition() + ", extra " + extra + ", creatures " + before2 + ")", ok);
    }

    /**
     * Minds for other mods' worlds load no data, recipe or research when their mod is absent; with it everything is there
     * and the Mind is built and run.
     */
    private static void compatMinds(ServerLevel level) {
        for (String name : AMRegistry.MINDS.keySet()) {
            String mod = AMRegistry.MIND_MODS.get(name);
            if (mod == null || mod.isEmpty()) {
                continue;
            }
            boolean present = net.neoforged.fml.ModList.get().isLoaded(mod);
            MindDefinition def = MindDefinition.of(level, AMRegistry.MINDS.get(name).get());
            report(name + " data " + (present ? "loads with " : "is skipped without ") + mod, present == (def != null));
            String rune = BuiltInRegistries.BLOCK.getKey(runeOf(name, "")).getPath();
            java.util.List<String> missing = new java.util.ArrayList<>();
            int recipes = 0;
            for (String id : new String[] {"infusion/" + name, "arcane/" + rune, "arcane/" + rune + "_rock", "arcane/" + rune + "_beast"}) {
                if (level.recipeAccess().byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, Automagy.id(id))).isPresent()) {
                    recipes++;
                } else {
                    missing.add(id);
                }
            }
            boolean research = level.registryAccess().lookupOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY)
                    .get(net.minecraft.resources.ResourceKey.create(
                            com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY, Automagy.id(name))).isPresent();
            report(name + " recipes and research " + (present ? "load with " + mod + " (missing " + missing + ")" : "are skipped without " + mod),
                    recipes == (present ? 4 : 0) && research == present);
            if (def == null) {
                continue;
            }
            try {
                boolean all = def.runes().size() == 3 && def.runes().values().stream().allMatch(r -> !r.conjures().isEmpty()
                        && r.conjures().stream().allMatch(c -> c.block().isPresent() != c.entity().isPresent()
                                && c.block().map(b -> !b.defaultBlockState().isAir()).orElse(true)));
                report(name + " has its three runes and all they conjure", all);
                mind(level, name, "beast");
                clearMind(level);
                conjureBlocks(level, name, "rock");
                clearMind(level);
                conjureBlocks(level, name, "");
            } catch (Exception ex) {
                Automagy.LOG.error("SELFTEST FAIL " + name + " crashed", ex);
            } finally {
                clearMind(level);
            }
        }
    }

    /** Runs a Mind of eighteen block runes: every block it brings is one of the rune's. */
    private static void conjureBlocks(ServerLevel level, String name, String rune) {
        Block r = runeOf(name, rune);
        for (BlockPos off : NethermindBlockEntity.RUNES) {
            level.setBlock(MIND.offset(off), r.defaultBlockState(), 2);
        }
        level.setBlockAndUpdate(MIND, AMRegistry.MINDS.get(name).get().defaultBlockState());
        NethermindBlockEntity be = (NethermindBlockEntity) level.getBlockEntity(MIND);
        java.util.Set<Block> want = new java.util.HashSet<>();
        be.definition().runes().get(r).conjures().forEach(c -> c.block().ifPresent(want::add));
        int came = 0;
        for (int i = 0; i < 24; i++) {
            came += be.conjureOnce(level, true) ? 1 : 0;
        }
        int found = 0, other = 0;
        for (BlockPos p : BlockPos.betweenClosed(MIND.offset(-5, -12, -5), MIND.offset(5, -3, 5))) {
            Block b = level.getBlockState(p).getBlock();
            if (want.contains(b)) {
                found++;
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            } else if (!level.getBlockState(p).isAir() && b != r && b != be.getBlockState().getBlock()
                    && !NethermindBlockEntity.RUNES.contains(p.subtract(MIND))) {
                other++;
            }
        }
        report(name + " conjures blocks from its " + (rune.isEmpty() ? "plain" : rune) + " runes (" + came + " came, " + found + " found, "
                + other + " other)", came > 12 && found > 0 && found <= came && other == 0);
    }

    /** Concentrate piped from a jar to a Mending Font, the font mending and teaching, and the phial teaching. */
    private static void concentrate(ServerLevel level) {
        BlockPos jar = new BlockPos(8, 250, 2), font = jar.east(), chest = font.east(), top = font.above();
        for (BlockPos p : new BlockPos[] {jar, font, chest, top, top.above()}) {
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        level.setBlock(jar, AMRegistry.CONCENTRATE_JAR.get().defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(font, AMRegistry.MENDING_FONT.get().defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
        EntityThaumaturgeGolem golem = null;
        Pig pig = null;
        try {
            if (!(level.getBlockEntity(jar) instanceof com.automagy.xp.ConcentrateJarBlockEntity j)
                    || !(level.getBlockEntity(font) instanceof com.automagy.xp.MendingFontBlockEntity f)
                    || !(level.getBlockEntity(chest) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity box)) {
                report("concentrate blocks placed", false);
                return;
            }
            j.add(500);
            var from = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Fluid.BLOCK, jar, Direction.EAST);
            var to = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Fluid.BLOCK, font, Direction.WEST);
            int moved = 0;
            if (from != null && to != null) {
                try (var tx = net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
                    moved = net.neoforged.neoforge.transfer.ResourceHandlerUtil.move(from, to, r -> true, 4000, tx);
                    tx.commit();
                }
            }
            report("concentrate moves from jar to font through the fluid capability (moved " + moved + " mB, jar "
                    + j.xp() + ", font " + f.fluid().getAmount() + ")", moved == 4000 && j.xp() == 300
                    && f.fluid().getAmount() == 4000 && f.fluid().getFluid() == AMRegistry.CONCENTRATE.get());
            int back = 0, syncFull = -1, syncDrained = -1;
            float shown = -1;
            int ticks = 0;
            while (ticks++ < 8 && f.syncedAmount() != f.fluid().getAmount()) {
                com.automagy.xp.MendingFontBlockEntity.serverTick(level, font, f.getBlockState(), f);
            }
            syncFull = f.syncedAmount();
            if (to != null) {
                try (var tx = net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
                    back = to.extract(net.neoforged.neoforge.transfer.fluid.FluidResource.of(AMRegistry.CONCENTRATE.get()), 1000, tx);
                    tx.commit();
                }
            }
            ticks = 0;
            while (ticks++ < 8 && f.syncedAmount() != f.fluid().getAmount()) {
                com.automagy.xp.MendingFontBlockEntity.serverTick(level, font, f.getBlockState(), f);
            }
            syncDrained = f.syncedAmount();
            var copy = new com.automagy.xp.MendingFontBlockEntity(font, f.getBlockState());
            copy.loadCustomOnly(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,
                    level.registryAccess(), f.getUpdateTag(level.registryAccess())));
            shown = copy.fillTarget();
            boolean fromTop = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Fluid.BLOCK, font, Direction.UP) != null
                    && level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Fluid.BLOCK, font, null) != null;
            report("pipes drain the font from any side and watchers see it change (drained " + back + " mB, synced "
                    + syncFull + " -> " + syncDrained + ", shown " + shown + ")", back == 1000 && syncFull == 4000
                    && syncDrained == 3000 && f.fluid().getAmount() == 3000 && shown > 0.0F && shown < 1.0F && fromTop);
            float gauge = com.automagy.xp.MendingFontBlock.gaugeTop(shown), surface = com.automagy.xp.MendingFontBlock.surfaceY(shown);
            report("font gauge shows the liquid at the surface's height (shown " + shown + ", gauge " + gauge + ")",
                    com.automagy.xp.MendingFontBlock.gaugeTop(0) == com.automagy.xp.MendingFontBlock.GAUGE_Y0 && com.automagy.xp.MendingFontBlock.gaugeTop(1) == com.automagy.xp.MendingFontBlock.GAUGE_Y1
                    && gauge == Math.max(com.automagy.xp.MendingFontBlock.GAUGE_Y0, Math.min(com.automagy.xp.MendingFontBlock.GAUGE_Y1, surface))
                    && gauge > com.automagy.xp.MendingFontBlock.GAUGE_Y0 && gauge < com.automagy.xp.MendingFontBlock.GAUGE_Y1);
            if (to != null) {
                try (var tx = net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
                    to.insert(net.neoforged.neoforge.transfer.fluid.FluidResource.of(AMRegistry.CONCENTRATE.get()), 1000, tx);
                    tx.commit();
                }
            }

            ItemStack whole = new ItemStack(Items.IRON_PICKAXE);
            whole.setDamageValue(100);
            whole.set(net.minecraft.core.component.DataComponents.UNBREAKABLE, net.minecraft.util.Unit.INSTANCE);
            ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
            worn.setDamageValue(100);
            box.setItem(0, whole);
            box.setItem(1, worn);
            int before = f.fluid().getAmount();
            boolean mended = f.repairOnce();
            int after = f.fluid().getAmount();
            report("font mends a damaged iron pickaxe in a chest and spends concentrate (damage "
                    + box.getItem(1).getDamageValue() + ", " + before + " -> " + after + " mB)",
                    mended && box.getItem(1).getDamageValue() < 100 && after < before);
            report("font skips an unbreakable pickaxe", box.getItem(0).getDamageValue() == 100
                    && !com.automagy.xp.MendingFontBlockEntity.mends(box.getItem(0)));

            golem = golem(level, top, top);
            golem.setProperties(com.leclowndu93150.thaumaturge.content.golem.GolemProperties.of(golem.properties())
                    .withHead(com.leclowndu93150.thaumaturge.registry.TTGolemParts.HEAD_SMART.get()));
            int xp0 = golem.getRankXp(), rank0 = golem.properties().rank();
            int fed = f.feedGolems();
            report("font raises a Thaumaturge golem's rank xp (" + xp0 + " -> " + golem.getRankXp() + ")",
                    fed == 1 && (golem.getRankXp() > xp0 || golem.properties().rank() > rank0) && f.fluid().getAmount() < after);

            FakePlayer player = FakePlayerFactory.getMinecraft(level);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(AMRegistry.CONCENTRATE_PHIAL.get()));
            int xp1 = golem.getRankXp(), rank1 = golem.properties().rank();
            boolean drank = com.automagy.xp.ConcentratePhialItem.feedGolem(player, net.minecraft.world.InteractionHand.MAIN_HAND, golem);
            report("phial raises a Thaumaturge golem's rank xp and is used up (" + xp1 + " -> " + golem.getRankXp() + ")",
                    drank && (golem.getRankXp() > xp1 || golem.properties().rank() > rank1)
                            && player.getMainHandItem().is(com.leclowndu93150.thaumaturge.registry.TTItems.PHIAL.get()));
            golem.discard();
            golem = null;

            player.getInventory().clearContent();
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(AMRegistry.CONCENTRATE_PHIAL.get()));
            int xpBefore = player.totalExperience;
            player.gameMode.useItem(player, level, player.getMainHandItem(), net.minecraft.world.InteractionHand.MAIN_HAND);
            report("a drunk phial gives its experience and leaves the empty phial (" + player.getMainHandItem() + ")",
                    player.totalExperience - xpBefore == com.automagy.xp.ConcentrateJarBlock.PHIAL
                            && player.getMainHandItem().is(com.leclowndu93150.thaumaturge.registry.TTItems.PHIAL.get()));

            pig = EntityType.PIG.create(level, EntitySpawnReason.MOB_SUMMONED);
            pig.setPos(top.getX() + 0.5, top.getY(), top.getZ() + 0.5);
            level.addFreshEntity(pig);
            int held = f.fluid().getAmount();
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(AMRegistry.CONCENTRATE_PHIAL.get()));
            int pigFed = f.feedGolems();
            boolean pigDrank = com.automagy.xp.ConcentratePhialItem.feedGolem(player, net.minecraft.world.InteractionHand.MAIN_HAND, pig);
            report("nothing happens to a pig at the font or given a phial", pigFed == 0 && !pigDrank
                    && f.fluid().getAmount() == held && player.getMainHandItem().is(AMRegistry.CONCENTRATE_PHIAL.get()));
            player.getInventory().clearContent();
            box.clearContent();
        } finally {
            if (golem != null) {
                golem.discard();
            }
            if (pig != null) {
                pig.discard();
            }
            for (BlockPos p : new BlockPos[] {jar, font, chest}) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
    }

    private static void sensor(ServerLevel level) {
        BlockPos s = new BlockPos(12, 240, 12), side = s.east(), mob = s.offset(0, 0, -3);
        AABB area = new AABB(s).inflate(10);
        for (Entity e : level.getEntitiesOfClass(Entity.class, area, e -> !(e instanceof Player))) {
            e.discard();
        }
        level.setBlock(side, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(s, AMRegistry.SENSOR_BRAIN.get().defaultBlockState(), Block.UPDATE_ALL);
        Entity spawned = null;
        try {
            if (!(level.getBlockEntity(s) instanceof com.automagy.golem.SensorBrainBlockEntity be)) {
                report("sensor brain has a block entity", false);
                return;
            }
            var terraSense = com.automagy.golem.SensorBrains.sense(com.automagy.golem.SensorBrains.Brain.TERRA);
            report("sensor brain data map loads (terra max " + terraSense.max() + ", step " + terraSense.step() + ")",
                    terraSense.max() == 1728 && terraSense.step() == 64);

            // Terra: a chest beside the jar, threshold 64, above mode.
            level.setBlock(side, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
            var box = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(side);
            com.automagy.golem.SensorBrainBlock.setBrain(level, s, com.automagy.golem.SensorBrains.Brain.TERRA);
            box.setItem(0, new ItemStack(Items.COBBLESTONE, 32));
            int low = be.refresh(level);
            int lowOut = level.getSignal(s, Direction.UP);
            box.setItem(1, new ItemStack(Items.COBBLESTONE, 40));
            int high = be.refresh(level);
            int highOut = level.getSignal(s, Direction.UP);
            report("terra sensor flips redstone when a chest passes 64 items (" + low + " -> " + high + ", power "
                    + lowOut + " -> " + highOut + ")", low == 32 && lowOut == 0 && high == 72 && highOut == 15);
            box.setItem(2, new ItemStack(Items.DIRT, 10));
            be.setFilter(new ItemStack(Items.DIRT));
            int dirt = be.refresh(level);
            be.setFilter(ItemStack.EMPTY);
            report("terra sensor counts only its filter item (" + dirt + ")", dirt == 10);
            box.clearContent();
            level.setBlock(side, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);

            // Aqua: an essentia jar beside the sensor; proportional gives a mid value at half of 250.
            level.setBlock(side, com.leclowndu93150.thaumaturge.registry.TTBlocks.JAR_NORMAL.get().defaultBlockState(), Block.UPDATE_ALL);
            com.automagy.golem.SensorBrainBlock.setBrain(level, s, com.automagy.golem.SensorBrains.Brain.AQUA);
            int filled = 0;
            if (level.getBlockEntity(side) instanceof com.leclowndu93150.thaumaturge.content.essentia.jar.AbstractBlockEntityJar jar) {
                var aqua = level.registryAccess().lookupOrThrow(com.leclowndu93150.thaumaturge.api.aspect.IAspect.REGISTRY_KEY).getOrThrow(TTAspects.AQUA);
                filled = 125 - jar.fill(aqua, 125);
            }
            int ess = be.refresh(level);
            report("aqua sensor reads essentia in a jar (filled " + filled + ", read " + ess + ")", filled == 125 && ess == 125);
            be.setMode(com.automagy.golem.SensorBrainBlockEntity.Mode.PROPORTIONAL);
            be.refresh(level);
            report("proportional mode gives a mid value (" + be.output() + " at " + ess + " of 250)", be.output() == 8
                    && level.getSignal(s, Direction.UP) == 8);
            be.setMode(com.automagy.golem.SensorBrainBlockEntity.Mode.ABOVE);
            level.setBlock(side, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);

            // Aer: a pig comes near.
            com.automagy.golem.SensorBrainBlock.setBrain(level, s, com.automagy.golem.SensorBrains.Brain.AER);
            int none = be.refresh(level);
            int noneOut = be.output();
            Pig pig = EntityType.PIG.create(level, EntitySpawnReason.MOB_SUMMONED);
            pig.setPos(mob.getX() + 0.5, mob.getY(), mob.getZ() + 0.5);
            pig.setNoAi(true);
            level.addFreshEntity(pig);
            spawned = pig;
            int one = be.refresh(level);
            report("aer sensor output rises when a mob comes near (" + none + " -> " + one + ", power " + noneOut
                    + " -> " + be.output() + ")", none == 0 && one == 1 && noneOut == 0 && be.output() == 15);
            pig.discard();
            spawned = null;

            // Ordo: a rank 3 golem.
            com.automagy.golem.SensorBrainBlock.setBrain(level, s, com.automagy.golem.SensorBrains.Brain.ORDO);
            EntityThaumaturgeGolem g = golem(level, mob, mob);
            spawned = g;
            g.setProperties(com.leclowndu93150.thaumaturge.content.golem.GolemProperties.of(g.properties()).withRank(3));
            int rank = be.refresh(level);
            report("ordo sensor reads golem rank (" + rank + ", golem " + g.properties().rank() + ")",
                    rank == 3 && g.properties().rank() == 3);
            g.discard();
            spawned = null;

            // Ignis and Perditio: the aura in the chunk of the sensor.
            com.automagy.golem.SensorBrainBlock.setBrain(level, s, com.automagy.golem.SensorBrains.Brain.IGNIS);
            com.leclowndu93150.thaumaturge.api.aura.AuraHelper.addVis(level, s, 20f);
            int vis = be.refresh(level);
            int visWant = (int) Math.floor(com.leclowndu93150.thaumaturge.api.aura.AuraHelper.getVis(level, s));
            com.leclowndu93150.thaumaturge.api.aura.AuraHelper.drainVis(level, s, 20f, false);
            report("ignis sensor reads vis in the aura (" + vis + ", aura " + visWant + ")", vis == visWant && vis > 0);
            com.automagy.golem.SensorBrainBlock.setBrain(level, s, com.automagy.golem.SensorBrains.Brain.PERDITIO);
            com.leclowndu93150.thaumaturge.api.aura.AuraHelper.addFlux(level, s, 12f);
            int flux = be.refresh(level);
            int fluxWant = (int) Math.floor(com.leclowndu93150.thaumaturge.api.aura.AuraHelper.getFlux(level, s));
            com.leclowndu93150.thaumaturge.api.aura.AuraHelper.drainFlux(level, s, 12f, false);
            report("perditio sensor reads flux in the aura (" + flux + ", aura " + fluxWant + ")", flux == fluxWant && flux > 0);
        } finally {
            if (spawned != null) {
                spawned.discard();
            }
            if (level.getBlockState(s).is(AMRegistry.SENSOR_BRAIN.get())) {
                com.automagy.golem.SensorBrainBlock.setBrain(level, s, com.automagy.golem.SensorBrains.Brain.NONE);
            }
            level.setBlock(side, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(s, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    /** Foci in an overseer's three slots add their data map bonus to its base range, up to the cap; other items do not
     *  fit. Uses the values the data gives, so it checks both data maps too. */
    private static void overseerRange(ServerLevel level) {
        BlockPos o = new BlockPos(8, 250, 12);
        level.setBlock(o, AMRegistry.OVERSEER.get().defaultBlockState(), Block.UPDATE_ALL);
        try {
            if (!(level.getBlockEntity(o) instanceof OverseerBlockEntity be)) {
                report("overseer has a block entity", false);
                return;
            }
            com.automagy.golem.OverseerRange.Settings s = com.automagy.golem.OverseerRange.settings(be.getBlockState());
            be.recount(level);
            int base = be.range();
            ItemStack brass = new ItemStack(AMRegistry.BRASS_RANGE_FOCUS.get());
            ItemStack thaum = new ItemStack(AMRegistry.THAUMIUM_RANGE_FOCUS.get());
            ItemStack voidF = new ItemStack(AMRegistry.VOID_RANGE_FOCUS.get());
            int b = com.automagy.golem.OverseerRange.focus(brass), t = com.automagy.golem.OverseerRange.focus(thaum),
                    v = com.automagy.golem.OverseerRange.focus(voidF);
            report("overseer range settings and focus bonuses load from data (base " + s.base() + ", cap " + s.max()
                    + ", foci " + b + "/" + t + "/" + v + ")", s.base() == 16 && s.max() == 64 && b == 8 && t == 12 && v == 16);
            var foci = be.foci();
            boolean refuses = !foci.canPlaceItem(0, new ItemStack(AMRegistry.TALLY_LENS_CLEAR.get()))
                    && foci.canPlaceItem(0, brass) && foci.getMaxStackSize() == 1;
            report("overseer focus slots take only foci, one each", refuses);
            foci.setItem(0, brass.copy());
            int one = be.range();
            foci.setItem(1, thaum.copy());
            int two = be.range();
            report("overseer range grows with each focus set in (" + base + " -> " + one + " -> " + two + ")",
                    base == 16 && one == 24 && two == 36);
            foci.setItem(2, voidF.copy());
            int full = be.range();
            foci.setItem(0, voidF.copy());
            foci.setItem(1, voidF.copy());
            int capped = be.range();
            report("overseer range with three foci stops at its cap (" + full + ", three void " + capped + ")",
                    full == 52 && capped == s.max());
            ItemStack out = foci.removeItemNoUpdate(0);
            foci.setChanged();
            int after = be.range();
            foci.clearContent();
            foci.setChanged();
            report("taking a focus out drops the range again (" + after + ", empty " + be.range() + ")",
                    out.is(AMRegistry.VOID_RANGE_FOCUS.get()) && after == 48 && be.range() == base);
        } finally {
            level.setBlock(o, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private static void report(String name, boolean ok) {
        Automagy.LOG.info("SELFTEST {} {}", ok ? "PASS" : "FAIL", name);
    }
}
