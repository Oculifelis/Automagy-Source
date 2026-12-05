package com.automagy.xp;

import com.automagy.AMRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import com.automagy.port.ValueInput;
import com.automagy.port.ValueOutput;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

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

    public IFluidHandler fluids() {
        return fluids;
    }

    private void changed() {
        setChanged();
        if (level != null) {
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag$, net.minecraft.core.HolderLookup.Provider reg$) {
        ValueInput in = ValueInput.of(tag$, reg$);
        super.loadAdditional(in.tag(), in.registries());
        xp = in.getIntOr("xp", 0);
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag$, net.minecraft.core.HolderLookup.Provider reg$) {
        ValueOutput out = ValueOutput.of(tag$, reg$);
        super.saveAdditional(out.tag(), out.registries());
        out.putInt("xp", xp);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        components.set(AMRegistry.STORED_XP.get(), xp);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput components) {
        super.applyImplicitComponents(components);
        xp = components.getOrDefault(AMRegistry.STORED_XP.get(), 0);
    }

    /** The jar as a one-tank fluid handler of concentrate, counted in whole points. */
    private final class Fluids implements IFluidHandler {
        private static int mb() {
            return Concentrate.mbPerPoint(AMRegistry.CONCENTRATE.get());
        }

        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            return xp > 0 && mb() > 0 ? new FluidStack(AMRegistry.CONCENTRATE.get(), xp * mb()) : FluidStack.EMPTY;
        }

        @Override
        public int getTankCapacity(int tank) {
            return CAPACITY * mb();
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return mb() > 0 && stack.getFluid() == AMRegistry.CONCENTRATE.get() && stack.getComponentsPatch().isEmpty();
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            if (resource.isEmpty() || !isFluidValid(0, resource)) {
                return 0;
            }
            int points = Math.min(resource.getAmount() / mb(), CAPACITY - xp);
            if (points <= 0) {
                return 0;
            }
            if (action.execute()) {
                add(points);
            }
            return points * mb();
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            return resource.isEmpty() || !isFluidValid(0, resource) ? FluidStack.EMPTY : drain(resource.getAmount(), action);
        }

        @Override
        public FluidStack drain(int amount, FluidAction action) {
            if (mb() <= 0) {
                return FluidStack.EMPTY;
            }
            int points = Math.min(amount / mb(), xp);
            if (points <= 0) {
                return FluidStack.EMPTY;
            }
            if (action.execute()) {
                take(points);
            }
            return new FluidStack(AMRegistry.CONCENTRATE.get(), points * mb());
        }
    }
}
