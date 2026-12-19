package com.automagy.xp;

import com.automagy.AMRegistry;
import com.automagy.port.ValueInput;
import com.automagy.port.ValueOutput;
import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;

/**
 * The Mending Font: piped full of liquid experience, it mends damaged items in the containers beside it and teaches
 * the smart-headed Thaumaturge golems that stand at it. What it holds, how fast it works and what it spends come from
 * the block data map {@code automagia:mending_font}. It never touches enchantments.
 */
public class MendingFontBlockEntity extends BlockEntity {
    private final Tank tank = new Tank();
    private int repairTimer;
    private int golemTimer;
    /** Ticks a sync to watching players waits after the last one, so a busy pipe doesn't flood them. */
    private static final int SYNC_TICKS = 4;
    private int syncedAmount = -1;
    private int syncCooldown;
    /** Client only: how full the liquid is drawn (0 to 1), easing towards what the server last sent. */
    private float shownTarget, shown, shownPrev;
    private boolean shownSeen;

    public MendingFontBlockEntity(BlockPos pos, BlockState state) {
        super(AMRegistry.MENDING_FONT_BE.get(), pos, state);
    }

    /** What pipes see from every side: a tank of liquid experience they can fill and drain. */
    public IFluidHandler tank() {
        return tank;
    }

    public FluidStack fluid() {
        return tank.getFluid();
    }

    private static int capacity(Concentrate.@Nullable Font font, int mbPerPoint) {
        return font == null || mbPerPoint <= 0 ? 0
                : (int) Math.min(Integer.MAX_VALUE, (long) font.capacity() * mbPerPoint);
    }

    private Concentrate.@Nullable Font font() {
        return Concentrate.font(getBlockState());
    }

    int signal() {
        Concentrate.Font f = font();
        FluidStack now = fluid();
        int mb = Concentrate.mbPerPoint(now.getFluid());
        return f == null || mb <= 0 || now.isEmpty() ? 0
                : Math.clamp((int) (15L * now.getAmount() / capacity(f, mb)), 1, 15);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, MendingFontBlockEntity font) {
        if (font.syncCooldown > 0) {
            font.syncCooldown--;
        } else if (font.fluid().getAmount() != font.syncedAmount) {
            font.syncedAmount = font.fluid().getAmount();
            font.syncCooldown = SYNC_TICKS;
            level.sendBlockUpdated(pos, state, state, 2);
        }
        Concentrate.Font f = Concentrate.font(state);
        if (f == null) {
            return;
        }
        if (++font.repairTimer >= f.interval()) {
            font.repairTimer = 0;
            font.repairOnce();
        }
        if (++font.golemTimer >= f.golemInterval()) {
            font.golemTimer = 0;
            font.feedGolems();
        }
    }

    /** Whether the font will mend this stack. */
    public static boolean mends(ItemStack stack) {
        return !stack.isEmpty() && stack.isDamageableItem() && stack.isDamaged() && stack.isRepairable()
                && !stack.is(Concentrate.FONT_REFUSES);
    }

    /** Mends the first damaged item it finds beside it, as far as the data and what it holds allow; true if it mended. */
    public boolean repairOnce() {
        Concentrate.Font f = font();
        FluidStack now = fluid();
        int mb = Concentrate.mbPerPoint(now.getFluid());
        if (f == null || level == null || mb <= 0) {
            return false;
        }
        double mbPerDurability = (double) f.pointsPerDurability() * mb;
        for (Direction d : Direction.values()) {
            if (!(level.getBlockEntity(worldPosition.relative(d)) instanceof Container container)) {
                continue;
            }
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                if (!mends(stack)) {
                    continue;
                }
                int fix = Math.min(f.durabilityPerRepair(), stack.getDamageValue());
                if (mbPerDurability > 0) {
                    fix = Math.min(fix, (int) Math.floor(now.getAmount() / mbPerDurability));
                }
                if (fix <= 0) {
                    return false;
                }
                tank.spend((int) Math.ceil(fix * mbPerDurability));
                stack.setDamageValue(stack.getDamageValue() - fix);
                container.setChanged();
                return true;
            }
        }
        return false;
    }

    /** Teaches every smart-headed Thaumaturge golem at the font while it can pay; how many it taught. */
    public int feedGolems() {
        Concentrate.Font f = font();
        int mb = Concentrate.mbPerPoint(fluid().getFluid());
        if (f == null || level == null || mb <= 0 || f.golemRankXp() <= 0) {
            return 0;
        }
        long cost = (long) f.golemPoints() * mb;
        int fed = 0;
        for (EntityThaumaturgeGolem g : level.getEntitiesOfClass(EntityThaumaturgeGolem.class,
                new AABB(worldPosition).inflate(f.golemReach()))) {
            if (Concentrate.learner(g) == null) {
                continue;
            }
            if (fluid().getAmount() < cost) {
                break;
            }
            tank.spend((int) cost);
            g.addRankXp(f.golemRankXp());
            fed++;
        }
        return fed;
    }

    private final class Tank extends FluidTank {
        Tank() {
            super(1, stack -> Concentrate.mbPerPoint(stack.getFluid()) > 0);
        }

        @Override
        public int getCapacity() {
            Concentrate.Font f = font();
            int mb = Concentrate.mbPerPoint(fluid.isEmpty() ? AMRegistry.CONCENTRATE.get() : fluid.getFluid());
            return capacity(f, mb);
        }

        @Override
        public int getTankCapacity(int tank) {
            return getCapacity();
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            if (resource.isEmpty()) {
                return 0;
            }
            Concentrate.Font f = font();
            int mb = Concentrate.mbPerPoint(resource.getFluid());
            this.capacity = capacity(f, mb);
            return super.fill(resource, action);
        }

        void spend(int amount) {
            if (amount > 0) {
                super.drain(Math.min(amount, fluid.getAmount()), FluidAction.EXECUTE);
            }
        }

        @Override
        protected void onContentsChanged() {
            setChanged();
            if (level != null) {
                level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
            }
        }
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag$, net.minecraft.core.HolderLookup.Provider reg$) {
        ValueInput in = ValueInput.of(tag$, reg$);
        super.loadAdditional(in.tag(), in.registries());
        tank.readFromNBT(reg$, tag$);
        repairTimer = in.getIntOr("repair_timer", 0);
        golemTimer = in.getIntOr("golem_timer", 0);
        readShown(in.getIntOr("shown_amount", 0), in.getIntOr("shown_capacity", -1));
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag$, net.minecraft.core.HolderLookup.Provider reg$) {
        ValueOutput out = ValueOutput.of(tag$, reg$);
        super.saveAdditional(out.tag(), out.registries());
        tank.writeToNBT(reg$, tag$);
        out.putInt("repair_timer", repairTimer);
        out.putInt("golem_timer", golemTimer);
    }

    /** The amount last sent to watching players. */
    public int syncedAmount() {
        return syncedAmount;
    }

    /** What the font holds when full, in mB of the liquid it holds (liquid experience when empty). */
    private int displayCapacity() {
        Concentrate.Font f = font();
        FluidStack now = fluid();
        int mb = Concentrate.mbPerPoint(now.isEmpty() ? AMRegistry.CONCENTRATE.get() : now.getFluid());
        return capacity(f, mb);
    }

    /** Client only: the fill the server last sent, 0 to 1. */
    public float fillTarget() {
        return shownTarget;
    }

    /** Client only: how full to draw it this frame, 0 to 1. */
    public float shownFill(float partialTicks) {
        return Mth.lerp(partialTicks, shownPrev, shown);
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, MendingFontBlockEntity font) {
        font.shownPrev = font.shown;
        // about ten ticks to rise or sink to the new level
        font.shown += (font.shownTarget - font.shown) * 0.25F;
        if (Math.abs(font.shownTarget - font.shown) < 0.002F) {
            font.shown = font.shownTarget;
        }
    }

    private void readShown(int amount, int capacity) {
        if (capacity < 0) {
            return;
        }
        shownTarget = capacity == 0 ? 0.0F : Mth.clamp((float) amount / capacity, 0.0F, 1.0F);
        if (!shownSeen) {
            shown = shownPrev = shownTarget;
            shownSeen = true;
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("shown_amount", fluid().getAmount());
        tag.putInt("shown_capacity", displayCapacity());
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
