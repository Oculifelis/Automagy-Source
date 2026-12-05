package com.automagy.xp;

import com.automagy.AMRegistry;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** The Mending Font; a comparator reads how full it is. */
public class MendingFontBlock extends BaseEntityBlock {
    /** Thick walls, a floor and four corner feet, open inside like a cauldron (the cauldron model's own boxes). */
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0, 3, 0, 3, 16, 16), Block.box(13, 3, 0, 16, 16, 16),
            Block.box(3, 3, 0, 13, 16, 3), Block.box(3, 3, 13, 13, 16, 16), Block.box(3, 3, 3, 13, 4, 13),
            Block.box(0, 0, 0, 5, 3, 3), Block.box(0, 0, 3, 3, 3, 5), Block.box(0, 0, 13, 5, 3, 16), Block.box(0, 0, 11, 3, 3, 13),
            Block.box(11, 0, 0, 16, 3, 3), Block.box(13, 0, 3, 16, 3, 5), Block.box(11, 0, 13, 16, 3, 16), Block.box(13, 0, 11, 16, 3, 13));
    /** What a click aims at inside: the space above the floor, as the vanilla cauldron does. */
    private static final VoxelShape INSIDE = Block.box(3, 4, 3, 13, 16, 13);
    /** The floor's top and the highest the liquid stands (a pixel under the rim), in sixteenths. */
    public static final float FLOOR = 4.01F, FULL = 15;
    /** The sight gauge on each side: a window across GAUGE_U0..GAUGE_U1, GAUGE_Y0..GAUGE_Y1 high, whose back sits a
     *  pixel into the wall; the liquid is drawn just in front of that back. Matches tools/art_mending_font.py. */
    public static final float GAUGE_U0 = 6, GAUGE_U1 = 10, GAUGE_Y0 = 5, GAUGE_Y1 = 13, GAUGE_DEPTH = 0.99F;

    /** The liquid surface's height in sixteenths for a fill of 0..1. */
    public static float surfaceY(float fill) {
        return FLOOR + (FULL - FLOOR) * Math.max(0, Math.min(1, fill));
    }

    /** Where the liquid stands in the gauge window, in sixteenths: the surface's height held inside the window, so
     *  GAUGE_Y0 means none shows and GAUGE_Y1 a full window. */
    public static float gaugeTop(float fill) {
        return Math.max(GAUGE_Y0, Math.min(GAUGE_Y1, surfaceY(fill)));
    }

    public MendingFontBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getInteractionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return INSIDE;
    }

    /** BaseEntityBlock on 1.21.1 hides the block model unless this says otherwise. */
    @Override
    protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) {
        return net.minecraft.world.level.block.RenderShape.MODEL;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(MendingFontBlock::new);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MendingFontBlockEntity(pos, state);
    }

    @Override
    public <E extends BlockEntity> @Nullable BlockEntityTicker<E> getTicker(Level level, BlockState state, BlockEntityType<E> type) {
        BlockEntityTicker<MendingFontBlockEntity> tick = level.isClientSide()
                ? MendingFontBlockEntity::clientTick : MendingFontBlockEntity::serverTick;
        return createTickerHelper(type, AMRegistry.MENDING_FONT_BE.get(), tick);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof MendingFontBlockEntity font ? font.signal() : 0;
    }
}
