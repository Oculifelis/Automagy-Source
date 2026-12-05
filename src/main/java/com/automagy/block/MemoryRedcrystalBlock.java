package com.automagy.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Memory redcrystal: holds a strength (0-15) and gives it out one way only (OUTPUT), like an amplified crystal. While
 * the side opposite its output is powered, it copies the strongest signal reaching its two other sides along the face;
 * once that write signal drops, it keeps the last strength it copied. A wand on its middle turns the output.
 */
public class MemoryRedcrystalBlock extends AmplifiedRedcrystalBlock {
    public MemoryRedcrystalBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return simpleCodec(MemoryRedcrystalBlock::new);
    }

    @Override
    protected int received(BlockState state, int best) {
        return best;
    }

    @Override
    protected int target(Level level, BlockPos pos, BlockState state) {
        Direction out = state.getValue(OUTPUT);
        Direction back = out.getOpposite();
        return reading(level, pos, state, () -> {
            if (sideInput(level, pos, state, back) <= 0) {
                return state.getValue(POWER);
            }
            int best = 0;
            for (Direction d : Direction.values()) {
                if (d.getAxis() != out.getAxis() && d.getAxis() != state.getValue(FACING).getAxis()) {
                    best = Math.max(best, sideInput(level, pos, state, d));
                }
            }
            return Math.max(0, Math.min(15, best));
        });
    }
}
