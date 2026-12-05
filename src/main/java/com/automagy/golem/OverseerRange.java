package com.automagy.golem;

import com.automagy.Automagy;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * How far an Arcane Overseer watches, all from data. The block data map {@code automagia:overseer_range} on the
 * overseer gives its base range and the most foci can bring it to:
 * {@code {"values": {"automagia:overseer": {"base": 16, "max": 64}}}}. It has three focus slots; an item in the item
 * data map {@code automagia:overseer_focus} fits them and adds its {@code bonus} ({@code {"bonus": 8}}).
 */
public final class OverseerRange {
    public static final int SLOTS = 3;

    public record Settings(int base, int max) {
        public static final Codec<Settings> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(1, 256).fieldOf("base").forGetter(Settings::base),
                Codec.intRange(1, 256).fieldOf("max").forGetter(Settings::max)).apply(i, Settings::new));
        public static final Settings DEFAULT = new Settings(16, 64);
    }

    public record Focus(int bonus) {
        public static final Codec<Focus> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 256).fieldOf("bonus").forGetter(Focus::bonus)).apply(i, Focus::new));
    }

    public static final DataMapType<Block, Settings> SETTINGS = DataMapType.builder(Automagy.id("overseer_range"),
            Registries.BLOCK, Settings.CODEC).synced(Settings.CODEC, false).build();
    public static final DataMapType<Item, Focus> FOCUS = DataMapType.builder(Automagy.id("overseer_focus"),
            Registries.ITEM, Focus.CODEC).synced(Focus.CODEC, false).build();

    private OverseerRange() {
    }

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(SETTINGS);
        event.register(FOCUS);
    }

    public static Settings settings(BlockState overseer) {
        Settings s = overseer.getBlockHolder().getData(SETTINGS);
        return s == null ? Settings.DEFAULT : s;
    }

    /** Whether the stack fits a focus slot. */
    public static boolean isFocus(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem().builtInRegistryHolder().getData(FOCUS) != null;
    }

    /** What a focus adds; 0 for anything that is not one. */
    public static int focus(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }
        Focus f = stack.getItem().builtInRegistryHolder().getData(FOCUS);
        return f == null ? 0 : f.bonus();
    }

    /** The range from a base and the foci set in: the base plus every focus's bonus, never past the cap. */
    public static int range(Settings s, Iterable<ItemStack> foci) {
        int sum = 0;
        for (ItemStack f : foci) {
            sum += focus(f);
        }
        return range(s, sum);
    }

    /** The range from a base and a sum of bonuses. */
    public static int range(Settings s, int bonus) {
        return Math.max(s.base(), Math.min(s.max(), s.base() + bonus));
    }
}
