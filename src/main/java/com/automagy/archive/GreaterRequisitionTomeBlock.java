package com.automagy.archive;

import com.automagy.AMRegistry;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The greater requisition tome: right-click for the order desk; a golem linking bell attuned to a Golem's Workbench
 * links that bench.
 */
public class GreaterRequisitionTomeBlock extends ArchiveNodeBlock<GreaterRequisitionTomeBlockEntity> {
    public GreaterRequisitionTomeBlock(Properties properties) {
        super(properties, AMRegistry.GREATER_REQUISITION_TOME_BE, GreaterRequisitionTomeBlockEntity::serverTick);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(GreaterRequisitionTomeBlock::new);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        GlobalPos at = stack.is(AMRegistry.GOLEM_LINKER.get()) ? stack.get(AMRegistry.LINK.get()) : null;
        if (at == null) {
            return stack.isEmpty() ? ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION : ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof GreaterRequisitionTomeBlockEntity tome) {
            player.displayClientMessage(tome.linkBench(at), true);
        }
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof GreaterRequisitionTomeBlockEntity tome) {
            GreaterTomeMenu.open(sp, tome);
        }
        return InteractionResult.SUCCESS;
    }
}
