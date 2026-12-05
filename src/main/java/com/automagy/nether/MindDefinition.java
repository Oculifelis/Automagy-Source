package com.automagy.nether;

import com.automagy.AMRegistry;
import com.automagy.Automagy;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;
import org.jetbrains.annotations.Nullable;

/**
 * What one Mind is, from the datapack registry {@code automagia:mind}: the entry's id is the Mind block's id
 * ({@code data/<ns>/automagia/mind/<block>.json}). It names the primal vis each conjuring draws, what may stand between
 * the Mind and its Dimensional Lure, its own runes (or, without any, the {@code automagia:nether_rune} entries whose
 * {@code mind} is this Mind), its ambient sound, and what happens when its rift goes wrong. Entries may carry
 * {@code neoforge:conditions}, so a Mind for another mod's world loads only with that mod.
 *
 * <pre>{"vis": "thaumaturge:aqua", "lure_through": "water", "ambient": "minecraft:block.conduit.ambient",
 *  "going_wrong": [{"type": "flux", "amount": 2}, {"type": "effect", "effect": "minecraft:mining_fatigue",
 *  "duration": 600, "radius": 24}]}</pre>
 */
public record MindDefinition(ResourceLocation vis, int visCost, Through lureThrough, Map<Block, NetherRune> runes,
                             Optional<SoundEvent> ambient, List<Mishap> goingWrong) {
    /** What may fill the column between the Mind and its lure. */
    public enum Through implements StringRepresentable {
        AIR, WATER;

        public static final Codec<Through> CODEC = StringRepresentable.fromEnum(Through::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        boolean passes(BlockState s) {
            return s.isAir() || this == WATER && s.getFluidState().isSource() && s.getBlock() == net.minecraft.world.level.block.Blocks.WATER;
        }
    }

    public static final Codec<MindDefinition> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.optionalFieldOf("vis", TTAspects.IGNIS.location()).forGetter(MindDefinition::vis),
            Codec.INT.optionalFieldOf("vis_cost", 10).forGetter(MindDefinition::visCost),
            Through.CODEC.optionalFieldOf("lure_through", Through.AIR).forGetter(MindDefinition::lureThrough),
            Codec.unboundedMap(BuiltInRegistries.BLOCK.byNameCodec(), NetherRune.CODEC).optionalFieldOf("runes", Map.of())
                    .forGetter(MindDefinition::runes),
            BuiltInRegistries.SOUND_EVENT.byNameCodec().optionalFieldOf("ambient").forGetter(MindDefinition::ambient),
            Mishap.CODEC.listOf().optionalFieldOf("going_wrong", List.of()).forGetter(MindDefinition::goingWrong))
            .apply(i, MindDefinition::new));

    public static final ResourceKey<Registry<MindDefinition>> KEY = ResourceKey.createRegistryKey(Automagy.id("mind"));

    /** The Nethermind as it always was, used if its definition is missing from the data. */
    public static final MindDefinition NETHERMIND = new MindDefinition(TTAspects.IGNIS.location(), 10, Through.AIR, Map.of(),
            Optional.of(SoundEvents.PORTAL_AMBIENT), List.of(Mishap.flux(2f), Mishap.sound(SoundEvents.PORTAL_TRIGGER, 0.4f), Mishap.extraSpawn(1)));

    public static void register(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(KEY, CODEC);
    }

    /** The definition for this Mind block, or null when its data did not load (its mod is absent). */
    public static @Nullable MindDefinition of(Level level, Block mind) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(mind);
        MindDefinition def = level.registryAccess().registry(KEY).map(r -> r.get(id)).orElse(null);
        if (def == null && mind == AMRegistry.NETHERMIND.get()) {
            return NETHERMIND;
        }
        return def;
    }

    public ResourceKey<IAspect> visAspect() {
        return ResourceKey.create(TTAspects.IGNIS.registryKey(), vis);
    }

    /** This Mind's rune for a block: its own list first, otherwise the shared data map entry made for it. */
    public @Nullable NetherRune rune(BlockState state, ResourceLocation mind) {
        if (!runes.isEmpty()) {
            return runes.get(state.getBlock());
        }
        NetherRune r = NetherRune.of(state);
        return r != null && r.mind().equals(mind) ? r : null;
    }
}
