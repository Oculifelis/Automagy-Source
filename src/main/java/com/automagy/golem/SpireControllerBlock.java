package com.automagy.golem;

import com.automagy.AMRegistry;
import com.leclowndu93150.thaumaturge.api.casters.IInteractWithCaster;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** The thaumostatic controller block: a wand forms the spire, then sets which aspect the clicked side takes. */
public class SpireControllerBlock extends BaseEntityBlock implements IInteractWithCaster {

    /** BaseEntityBlock on 1.21.1 hides the block model unless this says otherwise. */
    @Override
    protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) {
        return net.minecraft.world.level.block.RenderShape.MODEL;
    }
    public SpireControllerBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(SpireControllerBlock::new);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SpireControllerBlockEntity(pos, state);
    }

    @Override
    public <E extends BlockEntity> @Nullable BlockEntityTicker<E> getTicker(Level level, BlockState state, BlockEntityType<E> type) {
        return level.isClientSide() ? null : createTickerHelper(type, AMRegistry.SPIRE_CONTROLLER_BE.get(), SpireControllerBlockEntity::serverTick);
    }

    @Override
    public boolean onCasterRightClick(Level level, ItemStack stack, Player player, BlockPos pos, Direction side, InteractionHand hand) {
        if (!(level.getBlockEntity(pos) instanceof SpireControllerBlockEntity spire)) {
            return false;
        }
        if (!level.isClientSide()) {
            if (!spire.formed()) {
                player.displayClientMessage(Component.translatable(spire.form() ? "automagia.spire.formed" : "automagia.spire.structure"), true);
            } else {
                ResourceLocation aspect = spire.cycle(side).location();
                player.displayClientMessage(Component.translatable("automagia.spire.side",
                        Component.translatable("aspect." + aspect.getNamespace() + "." + aspect.getPath())), true);
            }
        }
        return true;
    }
}
