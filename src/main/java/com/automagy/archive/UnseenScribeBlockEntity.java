package com.automagy.archive;

import com.automagy.AMRegistry;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import com.automagy.port.ValueInput;
import com.automagy.port.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.minecraft.world.item.ItemStack;
import com.automagy.port.ItemResource;
import org.jetbrains.annotations.Nullable;

/**
 * The unseen scribe. The container behind it sets the one kind of container it reads (a scrivener's oculus on top adds
 * more kinds and widens the area); it reads every container of those kinds in the 7x7x7 around it and tells its
 * Inventarium core what they hold. Each reading costs vis from the aura ({@link ScribeReadCost}). A container another scribe of
 * the same core has read is left to that scribe. A container with more
 * slots than the core has free is left out whole, with black smoke over the scribe.
 */
public class UnseenScribeBlockEntity extends ArchiveNodeBlockEntity {
    private static final int PERIOD = 40;
    private static final int RADIUS = 3;

    private Map<ItemResource, Integer> read = Map.of();
    /** Where the containers it read last are, both halves of a double chest; null until its first reading. */
    private @Nullable Set<BlockPos> readAt;
    private int used;

    public UnseenScribeBlockEntity(BlockPos pos, BlockState state) {
        super(AMRegistry.UNSEEN_SCRIBE_BE.get(), pos, state);
    }

    @Override
    public InventariumCoreBlockEntity.Kind kind() {
        return InventariumCoreBlockEntity.Kind.SCRIBE;
    }

    /** What it read last, by item; nothing while unlinked. */
    public Map<ItemResource, Integer> read() {
        return core() == null ? Map.of() : read;
    }

    int usedSlots() {
        return used;
    }

    boolean hasRead() {
        return readAt != null;
    }

    /** Whether its last reading took in the container at this position. */
    boolean reads(BlockPos pos) {
        return readAt != null && readAt.contains(pos);
    }

    Set<BlockPos> readPositions() {
        return readAt == null ? Set.of() : readAt;
    }

    private Set<Block> kinds() {
        Set<Block> out = new HashSet<>();
        Direction back = getBlockState().getValue(UnseenScribeBlock.FACING).getOpposite();
        BlockState behind = level.getBlockState(worldPosition.relative(back));
        if (!behind.isAir()) {
            out.add(behind.getBlock());
        }
        if (level.getBlockEntity(worldPosition.above()) instanceof ScrivenerOculusBlockEntity oculus) {
            for (BlockPos p : oculus.targets()) {
                if (!p.equals(worldPosition) && level.isLoaded(p)) {
                    BlockState s = level.getBlockState(p);
                    if (!s.isAir()) {
                        out.add(s.getBlock());
                    }
                }
            }
        }
        return out;
    }

    private int radius() {
        int r = RADIUS;
        if (level.getBlockEntity(worldPosition.above()) instanceof ScrivenerOculusBlockEntity oculus) {
            for (BlockPos p : oculus.targets()) {
                if (p.equals(worldPosition)) {
                    r++;
                }
            }
        }
        return r;
    }

    void scan(InventariumCoreBlockEntity core) {
        Set<Block> kinds = kinds();
        int free = core.capacity() - core.usedSlots(this);
        Map<ItemResource, Integer> out = new HashMap<>();
        Set<BlockPos> seen = new HashSet<>();
        Set<BlockPos> at = new HashSet<>();
        Set<BlockPos> others = core.readByOthers(this);
        int taken = 0;
        boolean leftOut = false;
        int r = radius();
        for (BlockPos p : BlockPos.betweenClosed(worldPosition.offset(-r, -r, -r), worldPosition.offset(r, r, r))) {
            BlockState s = level.getBlockState(p);
            if (!kinds.contains(s.getBlock()) || !seen.add(p.immutable())) {
                continue;
            }
            // a double chest is one container: read it from one half only
            BlockPos other = null;
            if (s.getBlock() instanceof ChestBlock && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                other = p.relative(ChestBlock.getConnectedDirection(s)).immutable();
                seen.add(other);
            }
            if (others.contains(p) || other != null && others.contains(other)) {
                continue;
            }
            IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, p, null);
            if (h == null) {
                continue;
            }
            if (taken + h.getSlots() > free) {
                leftOut = true;
                continue;
            }
            taken += h.getSlots();
            at.add(p.immutable());
            if (other != null) {
                at.add(other);
            }
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack st = h.getStackInSlot(i);
                if (!st.isEmpty()) {
                    out.merge(ItemResource.of(st), st.getCount(), Integer::sum);
                }
            }
        }
        Map<ItemResource, Integer> before = readAt == null ? null : read;
        read = out;
        readAt = at;
        used = taken;
        core.onRead(at, before, out);
        if (leftOut && level instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.LARGE_SMOKE, worldPosition.getX() + 0.5, worldPosition.getY() + 1.1,
                    worldPosition.getZ() + 0.5, 4, 0.2, 0.1, 0.2, 0.0);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, UnseenScribeBlockEntity be) {
        if (level.getGameTime() % PERIOD != Math.floorMod(pos.asLong(), PERIOD)) {
            return;
        }
        InventariumCoreBlockEntity core = be.core();
        if (core == null) {
            be.read = Map.of();
            be.readAt = null;
            be.used = 0;
            return;
        }
        if (!ScribeReadCost.of(state).pay(level, pos)) {
            return;
        }
        be.scan(core);
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag$, net.minecraft.core.HolderLookup.Provider reg$) {
        ValueInput in = ValueInput.of(tag$, reg$);
        super.loadAdditional(in.tag(), in.registries());
        used = in.getIntOr("used", 0);
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag$, net.minecraft.core.HolderLookup.Provider reg$) {
        ValueOutput out = ValueOutput.of(tag$, reg$);
        super.saveAdditional(out.tag(), out.registries());
        out.putInt("used", used);
    }
}
