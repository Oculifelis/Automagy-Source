package com.automagy.archive;

import com.automagy.Automagy;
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
 * The vis an unseen scribe takes from the aura for each reading, from the block data map
 * {@code automagia:scribe_read_cost}: {@code {"values": {"automagia:unseen_scribe": {"vis": 0.05}}}}. A cost of 0 is
 * free and is never held up by a weak aura. Without an entry the scribe uses {@link #DEFAULT}.
 */
public record ScribeReadCost(float vis) {
    public static final Codec<ScribeReadCost> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0, 1000).fieldOf("vis").forGetter(ScribeReadCost::vis)).apply(i, ScribeReadCost::new));
    public static final ScribeReadCost DEFAULT = new ScribeReadCost(0.05f);

    public static final DataMapType<Block, ScribeReadCost> DATA = DataMapType.builder(Automagy.id("scribe_read_cost"),
            Registries.BLOCK, CODEC).build();

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(DATA);
    }

    public static ScribeReadCost of(BlockState scribe) {
        ScribeReadCost c = scribe.getBlockHolder().getData(DATA);
        return c == null ? DEFAULT : c;
    }

    /** Takes the cost from the aura here; false, taking nothing, when the aura holds less. */
    boolean pay(Level level, BlockPos pos) {
        return TomeOrderCost.pay(level, pos, vis);
    }
}
