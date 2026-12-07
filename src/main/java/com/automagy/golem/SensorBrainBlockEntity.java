package com.automagy.golem;

import com.automagy.AMRegistry;
import com.automagy.SavedEnum;
import com.automagy.archive.InventariumCoreBlockEntity;
import com.automagy.archive.TallySource;
import com.automagy.golem.SensorBrains.Brain;
import com.automagy.golem.SensorBrains.Sense;
import com.leclowndu93150.thaumaturge.api.aspect.AspectCapabilities;
import com.leclowndu93150.thaumaturge.api.aspect.IAspectContainer;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaTransport;
import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import com.automagy.port.ValueInput;
import com.automagy.port.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import com.automagy.port.ItemResource;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * A sensor brain jar. Every few ticks (data) its brain takes one reading of its own kind of thing nearby, compares it
 * with the threshold set by wand and gives redstone: 15 or 0 above or below the threshold, or 0-15 scaled to the
 * brain's full scale. Comparators always read the scaled value.
 */
public class SensorBrainBlockEntity extends BlockEntity implements com.automagy.port.PreRemove {
    /** What the redstone output does with a reading. */
    public enum Mode { ABOVE, BELOW, PROPORTIONAL }

    private Mode mode = Mode.ABOVE;
    private int threshold = 1;
    private ItemStack filter = ItemStack.EMPTY;
    private int reading;
    private int output;
    private int comparator;
    private int working;

    public SensorBrainBlockEntity(BlockPos pos, BlockState state) {
        super(AMRegistry.SENSOR_BRAIN_BE.get(), pos, state);
    }

    public Brain brain() {
        return getBlockState().getValue(SensorBrainBlock.BRAIN);
    }

    public Mode mode() {
        return mode;
    }

    public int threshold() {
        return threshold;
    }

    public int reading() {
        return reading;
    }

    public int output() {
        return output;
    }

    public int comparator() {
        return comparator;
    }

    /** Golems near an Ordo brain that have a task, from the last reading. */
    public int working() {
        return working;
    }

    public ItemStack filter() {
        return filter;
    }

    public void setFilter(ItemStack stack) {
        filter = stack;
        setChanged();
    }

    public void setMode(Mode m) {
        mode = m;
        setChanged();
    }

    void cycleMode() {
        setMode(SavedEnum.next(mode));
    }

    public void setThreshold(int t) {
        threshold = Math.max(0, t);
        setChanged();
    }

    /** A sneaking wand click: one step up, back to 0 past the full scale. */
    void stepThreshold() {
        Sense s = SensorBrains.sense(brain());
        int next = threshold + s.step();
        setThreshold(next > s.max() ? 0 : next);
    }

    /** A new brain went in: start its threshold at one step. */
    void resetFor(Brain brain) {
        threshold = brain == Brain.NONE ? 1 : SensorBrains.sense(brain).step();
        reading = 0;
        setChanged();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SensorBrainBlockEntity be) {
        Brain brain = state.getValue(SensorBrainBlock.BRAIN);
        int interval = brain == Brain.NONE ? 20 : SensorBrains.sense(brain).interval();
        if (Math.floorMod(level.getGameTime() + pos.asLong(), (long) interval) == 0) {
            be.refresh(level);
        }
    }

    /** Takes a reading now and updates the outputs. Returns the reading. */
    public int refresh(Level level) {
        Brain brain = brain();
        Sense s = SensorBrains.sense(brain);
        working = 0;
        int r = switch (brain) {
            case NONE -> 0;
            case TERRA -> items(level, s.radius());
            case AQUA -> essentia(level, s.radius());
            case AER -> level.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(s.radius()), Mob::isAlive).size();
            case ORDO -> golems(level, s.radius());
            case IGNIS -> aura(level, s.radius(), false);
            case PERDITIO -> aura(level, s.radius(), true);
        };
        int out = brain == Brain.NONE ? 0 : switch (mode) {
            case ABOVE -> r >= threshold ? 15 : 0;
            case BELOW -> r < threshold ? 15 : 0;
            case PROPORTIONAL -> scaled(r, s.max());
        };
        int cmp = brain == Brain.NONE ? 0 : scaled(r, s.max());
        boolean changed = out != output || cmp != comparator;
        reading = r;
        output = out;
        comparator = cmp;
        if (changed) {
            setChanged();
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
        return r;
    }

    /** 0 for nothing, then 1-15 up to the full scale. */
    public static int scaled(int reading, int max) {
        if (reading <= 0) {
            return 0;
        }
        return (int) Math.min(15L, 1L + (long) reading * 14L / Math.max(1, max));
    }

    private boolean counts(ItemStack stack) {
        return !stack.isEmpty() && (filter.isEmpty() || stack.is(filter.getItem()));
    }

    private boolean counts(ItemResource res) {
        return !res.isEmpty() && (filter.isEmpty() || res.getItem() == filter.getItem());
    }

    private long tallied(TallySource source) {
        long[] sum = {0};
        source.tally((res, n) -> sum[0] += counts(res) ? n : 0);
        return sum[0];
    }

    private int items(Level level, int radius) {
        long total = 0;
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        boolean core = false;
        List<TallySource> tomes = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(worldPosition.offset(-radius, -radius, -radius), worldPosition.offset(radius, radius, radius))) {
            if (p.equals(worldPosition) || !level.isLoaded(p)) {
                continue;
            }
            BlockPos at = p.immutable();
            BlockEntity be = level.getBlockEntity(at);
            InventariumCoreBlockEntity c = be instanceof InventariumCoreBlockEntity found ? found : InventariumCoreBlockEntity.atShelf(level, at);
            if (c != null) {
                if (seen.add(c)) {
                    core = true;
                    total += tallied(c);
                }
            } else if (be instanceof TallySource tome) {
                tomes.add(tome);
            } else if (be instanceof Container box) {
                if (seen.add(box)) {
                    for (int i = 0; i < box.getContainerSize(); i++) {
                        ItemStack st = box.getItem(i);
                        total += counts(st) ? st.getCount() : 0;
                    }
                }
            } else if (be != null) {
                IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, at, null);
                if (h != null && seen.add(h)) {
                    for (int i = 0; i < h.getSlots(); i++) {
                        ItemStack st = h.getStackInSlot(i);
                        total += counts(st) ? st.getCount() : 0;
                    }
                }
            }
        }
        if (!core && !tomes.isEmpty()) {
            // A requisition tome counts its own Inventarium; one is enough.
            total += tallied(tomes.get(0));
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    private int essentia(Level level, int radius) {
        long total = 0;
        for (BlockPos p : BlockPos.betweenClosed(worldPosition.offset(-radius, -radius, -radius), worldPosition.offset(radius, radius, radius))) {
            if (p.equals(worldPosition) || !level.isLoaded(p)) {
                continue;
            }
            BlockPos at = p.immutable();
            if (level.getBlockEntity(at) == null) {
                continue;
            }
            IAspectContainer container = level.getCapability(AspectCapabilities.CONTAINER, at, null);
            if (container != null) {
                total += container.getAspects().totalAmount();
                continue;
            }
            IEssentiaTransport tube = level.getCapability(EssentiaCapabilities.TRANSPORT, at, null);
            if (tube != null) {
                total += Math.max(0, tube.getEssentiaAmount(null));
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    private int golems(Level level, int radius) {
        int best = 0;
        int busy = 0;
        for (EntityThaumaturgeGolem g : level.getEntitiesOfClass(EntityThaumaturgeGolem.class,
                new AABB(worldPosition).inflate(radius), EntityThaumaturgeGolem::isAlive)) {
            best = Math.max(best, g.properties().rank());
            if (g.getTask() != null) {
                busy++;
            }
        }
        working = busy;
        return best;
    }

    private int aura(Level level, int radius, boolean flux) {
        float total = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                BlockPos p = worldPosition.offset(dx * 16, 0, dz * 16);
                if (level.isLoaded(p)) {
                    total += flux ? AuraHelper.getFlux(level, p) : AuraHelper.getVis(level, p);
                }
            }
        }
        return (int) Math.floor(Math.max(0, total));
    }

    public void dropContents(Level level, BlockPos pos, BlockState state) {
        Brain brain = state.getValue(SensorBrainBlock.BRAIN);
        if (brain.item() != null) {
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, new ItemStack(brain.item()));
        }
        filter = ItemStack.EMPTY;
    }

    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null) {
            dropContents(level, pos, state);
        }
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag$, net.minecraft.core.HolderLookup.Provider reg$) {
        ValueInput in = ValueInput.of(tag$, reg$);
        super.loadAdditional(in.tag(), in.registries());
        mode = SavedEnum.read(in, "mode", Mode.ABOVE);
        threshold = in.getIntOr("threshold", 1);
        filter = in.read("filter", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        reading = in.getIntOr("reading", 0);
        output = in.getIntOr("output", 0);
        comparator = in.getIntOr("comparator", 0);
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag$, net.minecraft.core.HolderLookup.Provider reg$) {
        ValueOutput out = ValueOutput.of(tag$, reg$);
        super.saveAdditional(out.tag(), out.registries());
        SavedEnum.write(out, "mode", mode);
        out.putInt("threshold", threshold);
        out.store("filter", ItemStack.OPTIONAL_CODEC, filter);
        out.putInt("reading", reading);
        out.putInt("output", output);
        out.putInt("comparator", comparator);
    }
}
