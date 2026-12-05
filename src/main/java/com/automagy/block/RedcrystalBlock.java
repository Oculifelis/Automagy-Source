package com.automagy.block;

import com.automagy.compat.SlimyJoin;
import com.leclowndu93150.thaumaturge.api.casters.IInteractWithCaster;
import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Redcrystal: redstone grown into a crystal stuck to a block face. It carries a signal like redstone dust, losing one
 * strength per crystal, to every redcrystal touching it and around corners: two crystals stuck to the same block on
 * neighbouring faces pass the signal when the space between them is empty. It strongly powers the block it is stuck to
 * and weakly powers everything else around it.
 *
 * <p>POWER is the strength the crystal receives. Variants change what it gives out ({@link #emitted}), which
 * neighbours it takes from or gives to, and add far partners ({@link #farPartners}).
 *
 * <p>The four sides lying along the face it grows on each have a link ({@link #LINKS}). A wand on a side's arm cuts or
 * rejoins it: a cut side neither gives nor takes a signal, straight or around a corner, and the crystal across it is cut
 * to match. A wand on the middle of the crystal does what the variant does with a wand ({@link #centerClick}).
 */
public class RedcrystalBlock extends AttachedBlock implements IInteractWithCaster {
    public static final IntegerProperty POWER = BlockStateProperties.POWER;
    /** Links of the four sides along the face, named as they lie on a crystal standing on a floor. */
    public static final BooleanProperty[] LINKS = {BooleanProperty.create("link_north"), BooleanProperty.create("link_east"),
            BooleanProperty.create("link_south"), BooleanProperty.create("link_west")};
    private static final Direction[] MODEL_SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    /** World side of each model side, by facing ordinal. */
    private static final Direction[][] SIDES = new Direction[6][4];
    /** How far from the middle (in blocks) a click must land to count as a side arm. */
    private static final double ARM_REACH = 0.26;
    private static final Map<Direction, VoxelShape> PLUS = new EnumMap<>(Direction.class);

    static {
        for (Direction f : Direction.values()) {
            for (int i = 0; i < 4; i++) {
                int[] v = turn(f, MODEL_SIDES[i].getStepX(), 0, MODEL_SIDES[i].getStepZ());
                for (Direction d : Direction.values()) {
                    if (d.getStepX() == v[0] && d.getStepY() == v[1] && d.getStepZ() == v[2]) {
                        SIDES[f.ordinal()][i] = d;
                    }
                }
            }
            PLUS.put(f, Shapes.or(box(f, 4, 0, 4, 12, 6, 12), box(f, 5, 0, 0, 11, 3, 4), box(f, 5, 0, 12, 11, 3, 16),
                    box(f, 0, 0, 5, 4, 3, 11), box(f, 12, 0, 5, 16, 3, 11)));
        }
    }

    /** False while any redcrystal reads the plain redstone around it, so crystals never read their own signal back. */
    private static boolean emitting = true;

    public RedcrystalBlock(Properties properties) {
        super(8, 6, properties);
        BlockState state = stateDefinition.any().setValue(FACING, Direction.UP).setValue(POWER, 0);
        for (BooleanProperty link : LINKS) {
            state = state.setValue(link, true);
        }
        registerDefaultState(state);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return simpleCodec(RedcrystalBlock::new);
    }

    // ---- facing frame: the block models stand on a floor and are turned like an amethyst cluster

    /** Turns a vector from the floor-standing frame to the frame of a crystal facing {@code f}. */
    private static int[] turn(Direction f, int x, int y, int z) {
        switch (f) {
            case UP:
                return new int[] {x, y, z};
            case DOWN:
                return new int[] {x, -y, -z};
            default:
                int nx = x;
                int ny = z;
                int nz = -y;
                int steps = f == Direction.NORTH ? 0 : f == Direction.EAST ? 1 : f == Direction.SOUTH ? 2 : 3;
                for (int i = 0; i < steps; i++) {
                    int t = nx;
                    nx = -nz;
                    nz = t;
                }
                return new int[] {nx, ny, nz};
        }
    }

    private static VoxelShape box(Direction f, int x0, int y0, int z0, int x1, int y1, int z1) {
        int[] a = turn(f, 2 * x0 - 16, 2 * y0 - 16, 2 * z0 - 16);
        int[] b = turn(f, 2 * x1 - 16, 2 * y1 - 16, 2 * z1 - 16);
        return Block.box((Math.min(a[0], b[0]) + 16) / 2.0, (Math.min(a[1], b[1]) + 16) / 2.0, (Math.min(a[2], b[2]) + 16) / 2.0,
                (Math.max(a[0], b[0]) + 16) / 2.0, (Math.max(a[1], b[1]) + 16) / 2.0, (Math.max(a[2], b[2]) + 16) / 2.0);
    }

    /** The world side of model side {@code i} (north, east, south, west on a floor crystal). */
    public static Direction worldSide(Direction facing, int i) {
        return SIDES[facing.ordinal()][i];
    }

    private static int sideIndex(Direction facing, Direction side) {
        for (int i = 0; i < 4; i++) {
            if (SIDES[facing.ordinal()][i] == side) {
                return i;
            }
        }
        return -1;
    }

    /** Whether side {@code side} is joined; the two sides along the facing axis always are. */
    public static boolean isLinked(BlockState state, Direction side) {
        if (!(state.getBlock() instanceof RedcrystalBlock)) {
            return false;
        }
        int i = sideIndex(state.getValue(FACING), side);
        return i < 0 || state.getValue(LINKS[i]);
    }

    public static BlockState withLink(BlockState state, Direction side, boolean link) {
        int i = sideIndex(state.getValue(FACING), side);
        return i < 0 ? state : state.setValue(LINKS[i], link);
    }

    // ---- structures turn and mirror the links with the crystal

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return turnLinks(state, super.rotate(state, rotation), rotation::rotate);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return turnLinks(state, state.setValue(FACING, mirror.mirror(state.getValue(FACING))), mirror::mirror);
    }

    /** Moves each side's link onto the side it lands on once the crystal is turned by {@code turn}. */
    private static BlockState turnLinks(BlockState from, BlockState to, UnaryOperator<Direction> turn) {
        Direction was = from.getValue(FACING);
        Direction now = to.getValue(FACING);
        BlockState out = to;
        for (int i = 0; i < 4; i++) {
            int j = sideIndex(now, turn.apply(worldSide(was, i)));
            if (j >= 0) {
                out = out.setValue(LINKS[j], from.getValue(LINKS[i]));
            }
        }
        return out;
    }

    // ---- variant hooks

    /** What this crystal gives out to plain blocks, from the strength it receives. */
    protected int emitted(BlockState state) {
        return state.getValue(POWER);
    }

    /** The strength it settles on, from the best signal reaching it. */
    protected int received(BlockState state, int best) {
        return best;
    }

    /** What this crystal (at pos) passes to the redcrystal at target. */
    protected int offer(Level level, BlockPos pos, BlockState state, BlockPos target) {
        return Math.max(0, emitted(state) - 1);
    }

    /** Whether this crystal takes signal from the neighbour on side `from`. */
    protected boolean acceptsFrom(BlockState state, Direction from) {
        return true;
    }

    /** Crystals that are linked to this one from afar (resonating pairs, mercurial links), in this level. */
    protected List<BlockPos> farPartners(Level level, BlockPos pos, BlockState state) {
        return List.of();
    }

    /** Crystals elsewhere that read this one and must hear when it changes; same level by default. */
    protected void notifyFar(Level level, BlockPos pos, BlockState state) {
        for (BlockPos far : farPartners(level, pos, state)) {
            level.neighborChanged(far, this, pos);
        }
    }

    /** A wand on the middle of the crystal; true when the variant used it. */
    protected boolean centerClick(Level level, BlockPos pos, BlockState state, Player player) {
        return false;
    }

    /**
     * Whether the crystal at {@code source} may strongly power paste at {@code paste} lying on {@code support}: not when
     * the paste lies round the corner of a cut side.
     */
    public static boolean givesStrong(Level level, BlockPos source, BlockPos support, BlockPos paste) {
        BlockState state = level.getBlockState(source);
        if (!(state.getBlock() instanceof RedcrystalBlock) || !attachedTo(source, state).equals(support)) {
            return true;
        }
        Direction toward = directionTo(support, paste);
        return toward == null || toward.getAxis() == state.getValue(FACING).getAxis() || isLinked(state, toward);
    }

    // ---- wiring

    /** Crystals that share a signal with this one: those touching it and those around its corners, over joined sides. */
    protected static List<BlockPos> linked(Level level, BlockPos pos, BlockState state) {
        List<BlockPos> out = new ArrayList<>();
        for (Direction d : Direction.values()) {
            BlockState other = level.getBlockState(pos.relative(d));
            if (other.getBlock() instanceof RedcrystalBlock && isLinked(state, d) && isLinked(other, d.getOpposite())) {
                out.add(pos.relative(d));
            }
        }
        Direction f = state.getValue(FACING);
        for (Direction d : Direction.values()) {
            if (d.getAxis() != f.getAxis() && cornerCrystal(level, pos, state, d)) {
                out.add(attachedTo(pos, state).relative(d));
            }
        }
        return out;
    }

    /** Whether a crystal around the corner on side d shares a signal with this one. */
    private static boolean cornerCrystal(Level level, BlockPos pos, BlockState state, Direction d) {
        BlockState other = level.getBlockState(attachedTo(pos, state).relative(d));
        return other.getBlock() instanceof RedcrystalBlock && other.getValue(FACING) == d && level.isEmptyBlock(pos.relative(d))
                && isLinked(state, d) && isLinked(other, state.getValue(FACING));
    }

    /**
     * Reads the world around this crystal with every redcrystal silent and Slimy Circuits paste next to it hidden, so
     * nothing it gives out comes straight back.
     */
    protected static int reading(Level level, BlockPos pos, BlockState state, IntSupplier body) {
        boolean was = emitting;
        emitting = false;
        List<Long> hidden = SlimyJoin.hide(level, pos, attachedTo(pos, state));
        try {
            return body.getAsInt();
        } finally {
            SlimyJoin.show(hidden);
            emitting = was;
        }
    }

    /** What reaches this crystal from the block touching side d (call inside {@link #reading}). */
    protected int straightInput(Level level, BlockPos pos, BlockState state, Direction d) {
        BlockPos at = pos.relative(d);
        BlockState there = level.getBlockState(at);
        if (there.getBlock() instanceof RedcrystalBlock crystal) {
            return isLinked(there, d.getOpposite()) ? crystal.offer(level, at, there, pos) : 0;
        }
        if (there.is(Blocks.REDSTONE_WIRE)) {
            // dust powered by this crystal would hand the same strength straight back: count it one weaker
            return there.getValue(RedStoneWireBlock.POWER) - 1;
        }
        int paste = SlimyJoin.straight(level, at, d);
        if (d == state.getValue(FACING).getOpposite()) {
            // paste on the far face of the block this crystal is stuck to reaches it through that block, one weaker
            paste = Math.max(paste, SlimyJoin.behind(level, at, d));
        }
        return Math.max(paste, level.getSignal(at, d));
    }

    /** What reaches this crystal around the corner on side d (call inside {@link #reading}). */
    protected int cornerInput(Level level, BlockPos pos, BlockState state, Direction d) {
        BlockPos corner = attachedTo(pos, state).relative(d);
        if (cornerCrystal(level, pos, state, d)) {
            BlockState other = level.getBlockState(corner);
            return ((RedcrystalBlock) other.getBlock()).offer(level, corner, other, pos);
        }
        return level.isEmptyBlock(pos.relative(d)) ? SlimyJoin.corner(level, corner, d, state.getValue(FACING)) : 0;
    }

    /** Everything reaching this crystal over side d, straight and around its corner (call inside {@link #reading}). */
    protected int sideInput(Level level, BlockPos pos, BlockState state, Direction d) {
        if (!isLinked(state, d)) {
            return 0;
        }
        int best = straightInput(level, pos, state, d);
        if (d.getAxis() != state.getValue(FACING).getAxis()) {
            best = Math.max(best, cornerInput(level, pos, state, d));
        }
        return best;
    }

    /** The strength this crystal should hold now. */
    protected int target(Level level, BlockPos pos, BlockState state) {
        Direction f = state.getValue(FACING);
        int best = reading(level, pos, state, () -> {
            int b = 0;
            for (Direction d : Direction.values()) {
                if (!isLinked(state, d)) {
                    continue;
                }
                if (acceptsFrom(state, d)) {
                    b = Math.max(b, straightInput(level, pos, state, d));
                }
                // around a corner the signal comes in along the face, whatever side a variant takes from
                if (d.getAxis() != f.getAxis()) {
                    b = Math.max(b, cornerInput(level, pos, state, d));
                }
            }
            return b;
        });
        for (BlockPos at : farPartners(level, pos, state)) {
            BlockState other = level.getBlockState(at);
            if (other.getBlock() instanceof RedcrystalBlock crystal) {
                Direction from = directionTo(pos, at);
                if (from == null || acceptsFrom(state, from)) {
                    best = Math.max(best, crystal.offer(level, at, other, pos));
                }
            }
        }
        best = Math.max(best, extraInput(level, pos, state));
        return received(state, Math.max(0, Math.min(15, best)));
    }

    /** Signal from outside the crystal network that a variant reads (mercurial links in other levels). */
    protected int extraInput(Level level, BlockPos pos, BlockState state) {
        return 0;
    }

    private static @Nullable Direction directionTo(BlockPos from, BlockPos to) {
        BlockPos d = to.subtract(from);
        for (Direction dir : Direction.values()) {
            if (dir.getNormal().equals(d)) {
                return dir;
            }
        }
        return null;
    }

    protected void update(Level level, BlockPos pos, BlockState state) {
        int power = target(level, pos, state);
        if (power == state.getValue(POWER)) {
            return;
        }
        BlockState now = state.setValue(POWER, power);
        level.setBlock(pos, now, Block.UPDATE_CLIENTS);
        spread(level, pos, now);
    }

    private void spread(Level level, BlockPos pos, BlockState state) {
        level.updateNeighborsAt(pos, this);
        level.updateNeighborsAt(attachedTo(pos, state), this);
        level.updateNeighborsAt(pos.relative(strongSide(state)), this);
        for (BlockPos at : linked(level, pos, state)) {
            if (!at.closerThan(pos, 1.01)) {
                level.neighborChanged(at, this, pos);
            }
        }
        notifyFar(level, pos, state);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean moved) {
        if (!level.isClientSide()) {
            if (!state.canSurvive(level, pos)) {
                level.destroyBlock(pos, true);
            } else {
                update(level, pos, state);
            }
        }
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(state.getBlock()) && !level.isClientSide()) {
            update(level, pos, state);
            spread(level, pos, level.getBlockState(pos));
        }
    }

    @Override
    protected void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, world, pos, newState, moved);
        if (!moved && !state.is(newState.getBlock()) && world instanceof ServerLevel level) {
            level.updateNeighborsAt(pos, this);
            level.updateNeighborsAt(attachedTo(pos, state), this);
            Direction f = state.getValue(FACING);
            for (Direction d : Direction.values()) {
                if (d.getAxis() != f.getAxis()) {
                    level.neighborChanged(attachedTo(pos, state).relative(d), this, pos);
                }
            }
            notifyFar(level, pos, state);
        }
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    /** `direction` points from the asking block towards this crystal. */
    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        Direction side = direction.getOpposite();
        return emitting && givesTo(state, side) && isLinked(state, side) ? emitted(state) : 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        Direction side = direction.getOpposite();
        return emitting && side == strongSide(state) && isLinked(state, side) ? emitted(state) : 0;
    }

    /** The side this crystal strongly powers: the block it is stuck to. */
    protected Direction strongSide(BlockState state) {
        return state.getValue(FACING).getOpposite();
    }

    /** Whether this crystal powers the plain block on side `side`. */
    protected boolean givesTo(BlockState state, Direction side) {
        return true;
    }

    // ---- wand: arms cut and rejoin links, the middle is the variant's

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return PLUS.get(state.getValue(FACING));
    }

    @Override
    public boolean onCasterRightClick(Level level, ItemStack stack, Player player, BlockPos pos, Direction side, InteractionHand hand) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof RedcrystalBlock)) {
            return false;
        }
        Direction arm = armAt(level, pos, state, player);
        if (arm == null) {
            return centerClick(level, pos, state, player);
        }
        if (!level.isClientSide()) {
            setLink(level, pos, arm, !isLinked(state, arm));
            player.displayClientMessage(Component.translatable(isLinked(level.getBlockState(pos), arm)
                    ? "automagia.msg.redcrystal_joined" : "automagia.msg.redcrystal_cut",
                    Component.translatable("automagia.direction." + arm.getSerializedName())), true);
        }
        return true;
    }

    /** The side arm the player is looking at, or null for the middle. */
    private static @Nullable Direction armAt(Level level, BlockPos pos, BlockState state, Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1.0F).scale(8.0));
        BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(pos)) {
            return null;
        }
        Vec3 v = hit.getLocation().subtract(Vec3.atCenterOf(pos));
        Direction best = null;
        double reach = ARM_REACH;
        for (int i = 0; i < 4; i++) {
            Direction d = worldSide(state.getValue(FACING), i);
            double along = v.x * d.getStepX() + v.y * d.getStepY() + v.z * d.getStepZ();
            if (along > reach) {
                reach = along;
                best = d;
            }
        }
        return best;
    }

    /**
     * Cuts or rejoins side d of the crystal at pos, and the matching side of the crystal across it (touching, or around
     * the corner), then lets every crystal involved settle.
     */
    public static void setLink(Level level, BlockPos pos, Direction d, boolean link) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof RedcrystalBlock) || d.getAxis() == state.getValue(FACING).getAxis()) {
            return;
        }
        List<BlockPos> touched = new ArrayList<>();
        level.setBlock(pos, withLink(state, d, link), Block.UPDATE_ALL);
        touched.add(pos);
        BlockPos next = pos.relative(d);
        BlockState there = level.getBlockState(next);
        if (there.getBlock() instanceof RedcrystalBlock && there.getValue(FACING).getAxis() != d.getAxis()) {
            level.setBlock(next, withLink(there, d.getOpposite(), link), Block.UPDATE_ALL);
            touched.add(next);
        }
        BlockPos corner = attachedTo(pos, state).relative(d);
        BlockState round = level.getBlockState(corner);
        if (round.getBlock() instanceof RedcrystalBlock && round.getValue(FACING) == d) {
            level.setBlock(corner, withLink(round, state.getValue(FACING), link), Block.UPDATE_ALL);
            touched.add(corner);
        }
        for (BlockPos at : touched) {
            BlockState now = level.getBlockState(at);
            if (now.getBlock() instanceof RedcrystalBlock crystal) {
                crystal.update(level, at, now);
                level.updateNeighborsAt(at, crystal);
                level.updateNeighborsAt(attachedTo(at, now), crystal);
            }
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        int power = emitted(state);
        if (power > 0 && random.nextInt(20) < power) {
            Direction f = state.getValue(FACING);
            double x = pos.getX() + 0.5 - f.getStepX() * 0.3 + (random.nextDouble() - 0.5) * 0.4;
            double y = pos.getY() + 0.5 - f.getStepY() * 0.3 + (random.nextDouble() - 0.5) * 0.4;
            double z = pos.getZ() + 0.5 - f.getStepZ() * 0.3 + (random.nextDouble() - 0.5) * 0.4;
            level.addParticle(DustParticleOptions.REDSTONE, x, y, z, 0, 0, 0);
        }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(POWER);
        builder.add(LINKS);
    }
}
