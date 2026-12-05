package com.automagy.xp;

import com.automagy.AMRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/**
 * A warded jar of enchanter's concentrate: up to 1000 points of experience, kept when the jar is broken. Pipes see it
 * as a tank of the fluid {@code automagia:concentrate}, whole points at a time.
 */
public class ConcentrateJarBlockEntity extends BlockEntity {
    public static final int CAPACITY = 1000;

    private int xp;
    private final Fluids fluids = new Fluids();

    public ConcentrateJarBlockEntity(BlockPos pos, BlockState state) {
        super(AMRegistry.CONCENTRATE_JAR_BE.get(), pos, state);
    }

    public int xp() {
        return xp;
    }

    /** Adds up to {@code points}; how many went in. */
    public int add(int points) {
        int fit = Math.min(points, CAPACITY - xp);
        if (fit > 0) {
            xp += fit;
            changed();
        }
        return fit;
    }

    /** Takes exactly {@code points} if the jar holds them. */
    public boolean take(int points) {
        if (xp < points) {
            return false;
        }
        xp -= points;
        changed();
        return true;
    }

    public ResourceHandler<FluidResource> fluids() {
        return fluids;
    }

    private void changed() {
        setChanged();
        if (level != null) {
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        xp = in.getIntOr("xp", 0);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("xp", xp);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        components.set(AMRegistry.STORED_XP.get(), xp);
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        xp = components.getOrDefault(AMRegistry.STORED_XP.get(), 0);
    }

    /** The jar as a one-slot fluid tank of concentrate, counted in whole points. */
    private final class Fluids extends SnapshotJournal<Integer> implements ResourceHandler<FluidResource> {
        private static int mb() {
            return Concentrate.mbPerPoint(AMRegistry.CONCENTRATE.get());
        }

        @Override
        public int size() {
            return 1;
        }

        @Override
        public FluidResource getResource(int index) {
            return xp > 0 && mb() > 0 ? FluidResource.of(AMRegistry.CONCENTRATE.get()) : FluidResource.EMPTY;
        }

        @Override
        public long getAmountAsLong(int index) {
            return (long) xp * mb();
        }

        @Override
        public long getCapacityAsLong(int index, FluidResource resource) {
            return resource.isEmpty() || isValid(index, resource) ? (long) CAPACITY * mb() : 0;
        }

        @Override
        public boolean isValid(int index, FluidResource resource) {
            return mb() > 0 && resource.getFluid() == AMRegistry.CONCENTRATE.get() && resource.isComponentsPatchEmpty();
        }

        @Override
        public int insert(int index, FluidResource resource, int amount, TransactionContext tx) {
            if (index != 0 || !isValid(index, resource)) {
                return 0;
            }
            int points = Math.min(amount / mb(), CAPACITY - xp);
            if (points <= 0) {
                return 0;
            }
            updateSnapshots(tx);
            xp += points;
            return points * mb();
        }

        @Override
        public int extract(int index, FluidResource resource, int amount, TransactionContext tx) {
            if (index != 0 || !isValid(index, resource)) {
                return 0;
            }
            int points = Math.min(amount / mb(), xp);
            if (points <= 0) {
                return 0;
            }
            updateSnapshots(tx);
            xp -= points;
            return points * mb();
        }

        @Override
        protected Integer createSnapshot() {
            return xp;
        }

        @Override
        protected void revertToSnapshot(Integer snapshot) {
            xp = snapshot;
        }

        @Override
        protected void onRootCommit(Integer original) {
            if (original != xp) {
                changed();
            }
        }
    }
}
