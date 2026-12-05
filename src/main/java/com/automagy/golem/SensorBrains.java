package com.automagy.golem;

import com.automagy.AMRegistry;
import com.automagy.Automagy;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.jetbrains.annotations.Nullable;

/**
 * The six primal crystal brains as sensor brains: what each one reads, and the item data map
 * {@code automagia:sensor_brain} that sets each brain's reach, full scale, update interval and threshold step.
 */
public final class SensorBrains {
    /** The brain in a sensor jar, as a block state value. NONE is an empty jar. */
    public enum Brain implements StringRepresentable {
        NONE, AER, IGNIS, AQUA, TERRA, ORDO, PERDITIO;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** The crystal brain item for this value, or null for NONE. */
        public @Nullable Item item() {
            return this == NONE ? null : AMRegistry.CRYSTAL_BRAINS.get(ordinal() - 1).get();
        }

        public static Brain of(ItemStack stack) {
            for (int i = 0; i < AMRegistry.CRYSTAL_BRAINS.size(); i++) {
                if (stack.is(AMRegistry.CRYSTAL_BRAINS.get(i).get())) {
                    return values()[i + 1];
                }
            }
            return NONE;
        }
    }

    /**
     * How a brain senses. {@code radius} is in blocks (in chunks for aura brains), {@code max} is the reading that gives
     * full proportional output, {@code interval} the ticks between readings, {@code step} what a sneaking wand click adds
     * to the threshold.
     */
    public record Sense(int radius, int max, int interval, int step) {
        public static final Codec<Sense> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 16).fieldOf("radius").forGetter(Sense::radius),
                Codec.intRange(1, Integer.MAX_VALUE).fieldOf("max").forGetter(Sense::max),
                Codec.intRange(1, 72000).fieldOf("interval").forGetter(Sense::interval),
                Codec.intRange(1, Integer.MAX_VALUE).fieldOf("step").forGetter(Sense::step)).apply(i, Sense::new));

        /** Used when a brain has no data map entry. */
        public static final Sense FALLBACK = new Sense(4, 15, 20, 1);
    }

    public static final DataMapType<Item, Sense> SENSE = DataMapType.builder(Automagy.id("sensor_brain"),
            Registries.ITEM, Sense.CODEC).synced(Sense.CODEC, false).build();

    private SensorBrains() {
    }

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(SENSE);
    }

    public static Sense sense(Brain brain) {
        Item item = brain.item();
        Sense s = item == null ? null : BuiltInRegistries.ITEM.wrapAsHolder(item).getData(SENSE);
        return s == null ? Sense.FALLBACK : s;
    }
}
