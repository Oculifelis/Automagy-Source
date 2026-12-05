package com.automagy.xp;

import com.automagy.Automagy;
import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import com.leclowndu93150.thaumaturge.registry.TTGolemTraits;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Concentrate as a working fluid: which fluids count as liquid experience and how much of one makes a point, what a
 * Mending Font spends, and what a phial gives a golem. All of it is data.
 */
public final class Concentrate {
    /** Fluid data map {@code automagia:experience_fluid}: mB of the fluid to one point of experience. */
    public record Fluidity(int mbPerPoint) {
        public static final Codec<Fluidity> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(1, 100000).fieldOf("mb_per_point").forGetter(Fluidity::mbPerPoint)).apply(i, Fluidity::new));
    }

    /** Block data map {@code automagia:mending_font}: how a font works. Points are points of experience. */
    public record Font(int capacity, int interval, int durabilityPerRepair, float pointsPerDurability, int golemInterval,
                       int golemRankXp, int golemPoints, double golemReach) {
        public static final Codec<Font> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(1, 1000000).fieldOf("capacity").forGetter(Font::capacity),
                Codec.intRange(1, 72000).fieldOf("interval").forGetter(Font::interval),
                Codec.intRange(1, 100000).fieldOf("durability_per_repair").forGetter(Font::durabilityPerRepair),
                Codec.floatRange(0f, 1000f).fieldOf("points_per_durability").forGetter(Font::pointsPerDurability),
                Codec.intRange(1, 72000).fieldOf("golem_interval").forGetter(Font::golemInterval),
                Codec.intRange(0, 1000000).fieldOf("golem_rank_xp").forGetter(Font::golemRankXp),
                Codec.intRange(0, 1000000).fieldOf("golem_points").forGetter(Font::golemPoints),
                Codec.doubleRange(0.0, 16.0).fieldOf("golem_reach").forGetter(Font::golemReach)).apply(i, Font::new));
    }

    /** Item data map {@code automagia:golem_feed}: rank experience a Thaumaturge golem gets when fed the item. */
    public record GolemFeed(int rankXp) {
        public static final Codec<GolemFeed> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(1, 1000000).fieldOf("rank_xp").forGetter(GolemFeed::rankXp)).apply(i, GolemFeed::new));
    }

    public static final DataMapType<Fluid, Fluidity> FLUIDITY = DataMapType.builder(Automagy.id("experience_fluid"),
            Registries.FLUID, Fluidity.CODEC).synced(Fluidity.CODEC, false).build();
    public static final DataMapType<Block, Font> FONT = DataMapType.builder(Automagy.id("mending_font"),
            Registries.BLOCK, Font.CODEC).synced(Font.CODEC, false).build();
    public static final DataMapType<Item, GolemFeed> GOLEM_FEED = DataMapType.builder(Automagy.id("golem_feed"),
            Registries.ITEM, GolemFeed.CODEC).synced(GolemFeed.CODEC, false).build();

    /** Items a Mending Font leaves alone even when they are damaged. */
    public static final TagKey<Item> FONT_REFUSES = TagKey.create(Registries.ITEM, Automagy.id("mending_font_refuses"));

    private Concentrate() {
    }

    static void register(RegisterDataMapTypesEvent event) {
        event.register(FLUIDITY);
        event.register(FONT);
        event.register(GOLEM_FEED);
    }

    /** mB of {@code fluid} to a point of experience, or 0 if it is not liquid experience. */
    public static int mbPerPoint(Fluid fluid) {
        Fluidity f = fluid.builtInRegistryHolder().getData(FLUIDITY);
        return f == null ? 0 : f.mbPerPoint();
    }

    public static @Nullable Font font(BlockState state) {
        return state.getBlockHolder().getData(FONT);
    }

    public static int golemFeed(ItemStack stack) {
        GolemFeed f = stack.isEmpty() ? null : stack.getItemHolder().getData(GOLEM_FEED);
        return f == null ? 0 : f.rankXp();
    }

    /** A Thaumaturge golem that can still learn: it has a smart head and is below the top rank. */
    public static @Nullable EntityThaumaturgeGolem learner(Entity entity) {
        if (entity instanceof EntityThaumaturgeGolem g && g.isAlive() && g.properties().hasTrait(TTGolemTraits.SMART.get())
                && g.properties().rank() < EntityThaumaturgeGolem.MAX_RANK) {
            return g;
        }
        return null;
    }
}
