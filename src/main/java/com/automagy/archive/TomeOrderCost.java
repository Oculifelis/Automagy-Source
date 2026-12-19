package com.automagy.archive;

import com.automagy.Automagy;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * The vis an order takes from the aura, from the block data map {@code automagia:tome_order_cost}, one value for each
 * tome: {@code {"values": {"automagia:requisition_tome": {"vis": 0.5}}}}. A cost of 0 is free and is never held up by a
 * weak aura. A tome the map leaves out uses {@link #DEFAULT}.
 */
public record TomeOrderCost(float vis) {
    public static final Codec<TomeOrderCost> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0, 1000).fieldOf("vis").forGetter(TomeOrderCost::vis)).apply(i, TomeOrderCost::new));
    public static final TomeOrderCost DEFAULT = new TomeOrderCost(0.5f);

    public static final DataMapType<Block, TomeOrderCost> DATA = DataMapType.builder(Automagy.id("tome_order_cost"),
            Registries.BLOCK, CODEC).synced(CODEC, false).build();

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(DATA);
    }

    public static TomeOrderCost of(BlockState tome) {
        TomeOrderCost c = tome.getBlockHolder().getData(DATA);
        return c == null ? DEFAULT : c;
    }

    /** Takes the cost from the aura here; false, taking nothing, when the aura holds less. */
    boolean pay(Level level, BlockPos pos) {
        return pay(level, pos, vis);
    }

    static boolean pay(Level level, BlockPos pos, float vis) {
        if (vis <= 0) {
            return true;
        }
        if (AuraHelper.drainVis(level, pos, vis, true) < vis) {
            return false;
        }
        AuraHelper.drainVis(level, pos, vis, false);
        return true;
    }
}
