package com.automagy.golem;

import com.automagy.AMRegistry;
import com.automagy.SavedEnum;
import com.automagy.golem.SensorBrains.Brain;
import com.leclowndu93150.thaumaturge.api.casters.ICaster;
import com.leclowndu93150.thaumaturge.api.casters.IInteractWithCaster;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The Sensor Brain jar. Right-click with a primal crystal brain to put it in; sneak with an empty hand to take it out.
 * A Terra brain takes any other held item as its filter (the same item again clears it). An empty hand shows the
 * reading; a wand cycles above, below and proportional, and a sneaking wand raises the threshold one step.
 */
public class SensorBrainBlock extends BaseEntityBlock implements IInteractWithCaster {
    public static final EnumProperty<Brain> BRAIN = EnumProperty.create("brain", Brain.class);
    private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 14, 13);

    /** BaseEntityBlock on 1.21.1 hides the block model unless this says otherwise. */
    @Override
    protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) {
        return net.minecraft.world.level.block.RenderShape.MODEL;
    }

    public SensorBrainBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BRAIN, Brain.NONE));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(SensorBrainBlock::new);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BRAIN);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SensorBrainBlockEntity(pos, state);
    }

    @Override
    public <E extends BlockEntity> @Nullable BlockEntityTicker<E> getTicker(Level level, BlockState state, BlockEntityType<E> type) {
        return level.isClientSide() ? null : createTickerHelper(type, AMRegistry.SENSOR_BRAIN_BE.get(), SensorBrainBlockEntity::serverTick);
    }

    /** Puts {@code brain} in (NONE takes it out) and returns the brain that was there. */
    public static Brain setBrain(Level level, BlockPos pos, Brain brain) {
        BlockState state = level.getBlockState(pos);
        Brain old = state.getValue(BRAIN);
        level.setBlock(pos, state.setValue(BRAIN, brain), Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof SensorBrainBlockEntity sensor) {
            sensor.resetFor(brain);
            if (brain != Brain.TERRA && !sensor.filter().isEmpty()) {
                net.minecraft.world.Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, sensor.filter());
                sensor.setFilter(ItemStack.EMPTY);
            }
            sensor.refresh(level);
        }
        return old;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty() || stack.getItem() instanceof ICaster || !(level.getBlockEntity(pos) instanceof SensorBrainBlockEntity sensor)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        Brain held = Brain.of(stack);
        if (held != Brain.NONE) {
            if (!level.isClientSide()) {
                stack.shrink(1);
                Brain old = setBrain(level, pos, held);
                if (old.item() != null) {
                    player.getInventory().placeItemBackInInventory(new ItemStack(old.item()));
                }
            }
            return ItemInteractionResult.SUCCESS;
        }
        if (state.getValue(BRAIN) != Brain.TERRA) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide()) {
            ItemStack old = sensor.filter();
            boolean clear = !old.isEmpty() && old.is(stack.getItem());
            sensor.setFilter(clear ? ItemStack.EMPTY : stack.copyWithCount(1));
            sensor.refresh(level);
            player.sendSystemMessage(clear ? Component.translatable("automagia.sensor_brain.filter.clear")
                    : Component.translatable("automagia.sensor_brain.filter.set", stack.getHoverName()));
        }
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof SensorBrainBlockEntity sensor)) {
            return InteractionResult.SUCCESS;
        }
        Brain brain = state.getValue(BRAIN);
        if (player.isShiftKeyDown() && brain != Brain.NONE) {
            setBrain(level, pos, Brain.NONE);
            if (brain.item() != null) {
                player.getInventory().placeItemBackInInventory(new ItemStack(brain.item()));
            }
            return InteractionResult.SUCCESS;
        }
        player.sendSystemMessage(describe(sensor));
        return InteractionResult.SUCCESS;
    }

    /** The chat line a click shows: brain, reading, threshold, mode and output. */
    public static Component describe(SensorBrainBlockEntity sensor) {
        Brain brain = sensor.brain();
        if (brain == Brain.NONE) {
            return Component.translatable("automagia.sensor_brain.empty");
        }
        Component line = Component.translatable("automagia.sensor_brain.reading",
                Component.translatable("automagia.sensor_brain.reads." + brain.getSerializedName()),
                sensor.reading(), sensor.threshold(),
                Component.translatable("automagia.sensor_brain.mode." + SavedEnum.id(sensor.mode())), sensor.output());
        if (brain == Brain.ORDO) {
            line = line.copy().append(" ").append(Component.translatable("automagia.sensor_brain.working", sensor.working()));
        }
        if (brain == Brain.TERRA && !sensor.filter().isEmpty()) {
            line = line.copy().append(" ").append(Component.translatable("automagia.sensor_brain.filter", sensor.filter().getHoverName()));
        }
        return line;
    }

    @Override
    public boolean onCasterRightClick(Level level, ItemStack stack, Player player, BlockPos pos, Direction side, InteractionHand hand) {
        if (!(level.getBlockEntity(pos) instanceof SensorBrainBlockEntity sensor)) {
            return false;
        }
        if (!level.isClientSide()) {
            if (player.isShiftKeyDown()) {
                sensor.stepThreshold();
            } else {
                sensor.cycleMode();
            }
            sensor.refresh(level);
            player.sendSystemMessage(describe(sensor));
        }
        return true;
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof SensorBrainBlockEntity sensor ? sensor.output() : 0;
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof SensorBrainBlockEntity sensor ? sensor.comparator() : 0;
    }
}
