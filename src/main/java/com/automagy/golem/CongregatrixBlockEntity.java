package com.automagy.golem;

import com.automagy.AMRegistry;
import com.automagy.Automagy;
import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.Mth;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import com.automagy.port.ValueInput;
import com.automagy.port.ValueOutput;
import net.minecraft.world.phys.AABB;

/**
 * The congregatrix's lower half. While either half has a redstone signal it calls its golems: each linked golem's home
 * is moved here, so it walks over and stays, and gets its own home back when the signal stops. Touched with a wand it
 * switches to calling the creatures within sixteen blocks instead (anything that paths, except golems and the
 * {@code automagia:congregatrix_ignores} entity tag), which are steered here while the signal lasts.
 */
public class CongregatrixBlockEntity extends BlockEntity implements com.automagy.port.PreRemove, GolemLinks.Device {
    public static final int RANGE = 16;
    public static final TagKey<EntityType<?>> IGNORES = TagKey.create(Registries.ENTITY_TYPE, Automagy.id("congregatrix_ignores"));
    private static final Codec<Map<UUID, Optional<BlockPos>>> HELD =
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, BlockPos.CODEC.optionalFieldOf("home").codec());

    private final Set<UUID> golems = new HashSet<>();
    /** Golems called here, and the homes they had before. */
    private final Map<UUID, Optional<BlockPos>> held = new HashMap<>();
    private boolean mobs;
    /** Ticks the crystal takes to change colour after the mode changes. */
    public static final int MODE_FADE_TICKS = 20;
    /** Client only: the colour mix when the mode last changed and when that was, so the change fades in. */
    private float mixFrom;
    private long mixStart = Long.MIN_VALUE;
    private boolean mixSeen;

    public CongregatrixBlockEntity(BlockPos pos, BlockState state) {
        super(AMRegistry.CONGREGATRIX_BE.get(), pos, state);
    }

    @Override
    public Set<UUID> golems() {
        return golems;
    }

    @Override
    public void linksChanged() {
        setChanged();
    }

    public boolean callsMobs() {
        return mobs;
    }

    public boolean holds(UUID golem) {
        return held.containsKey(golem);
    }

    public Component toggleMode() {
        mobs = !mobs;
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
        return Component.translatable(mobs ? "automagia.congregatrix.mobs" : "automagia.congregatrix.golems");
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CongregatrixBlockEntity be) {
        if (level instanceof ServerLevel server && (level.getGameTime() + pos.asLong()) % 10 == 0) {
            be.call(server);
        }
    }

    public boolean powered(Level level) {
        BlockState state = getBlockState();
        BlockPos upper = worldPosition.relative(state.getValue(CongregatrixBlock.FACING));
        return level.hasNeighborSignal(worldPosition) || (level.isLoaded(upper) && level.hasNeighborSignal(upper));
    }

    public void call(ServerLevel level) {
        boolean powered = powered(level);
        boolean steer = level.getGameTime() % 40 < 10;
        if (powered && !mobs) {
            for (UUID id : golems) {
                if (level.getEntity(id) instanceof EntityThaumaturgeGolem g && g.isAlive()
                        && GolemLinks.linked(g, level, this, worldPosition)) {
                    if (!held.containsKey(id)) {
                        held.put(id, Optional.ofNullable(GolemHomes.home(g)));
                        GolemHomes.setHome(g, worldPosition);
                        setChanged();
                        steer = true;
                    }
                    if (steer && GolemHomes.free(g) && g.distanceToSqr(worldPosition.getCenter()) > 9) {
                        g.getNavigation().moveTo(worldPosition.getX() + 0.5, worldPosition.getY(), worldPosition.getZ() + 0.5, 1.0);
                    }
                }
            }
        }
        // let go of golems no longer called: signal gone, switched to creatures, or unlinked
        for (Iterator<Map.Entry<UUID, Optional<BlockPos>>> it = held.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Optional<BlockPos>> e = it.next();
            Entity entity = level.getEntity(e.getKey());
            boolean keep = powered && !mobs && golems.contains(e.getKey());
            if (entity == null) {
                if (!golems.contains(e.getKey())) {
                    it.remove();
                    setChanged();
                }
                continue;
            }
            if (keep && GolemLinks.linked(entity, level, this, worldPosition)) {
                continue;
            }
            if (entity instanceof EntityThaumaturgeGolem g) {
                GolemHomes.setHome(g, e.getValue().orElse(null));
            }
            it.remove();
            setChanged();
        }
        if (powered && mobs && steer) {
            List<PathfinderMob> found = level.getEntitiesOfClass(PathfinderMob.class, new AABB(worldPosition).inflate(RANGE),
                    m -> m.isAlive() && !(m instanceof EntityThaumaturgeGolem) && !m.getType().builtInRegistryHolder().is(IGNORES)
                            && m.distanceToSqr(worldPosition.getCenter()) <= RANGE * RANGE);
            for (PathfinderMob mob : found) {
                if (mob.distanceToSqr(worldPosition.getCenter()) > 4) {
                    mob.getNavigation().moveTo(worldPosition.getX() + 0.5, worldPosition.getY(), worldPosition.getZ() + 0.5, 1.0);
                }
            }
        }
    }

    /** Gives every called golem its own home back. */
    public void releaseAll(ServerLevel level) {
        for (Map.Entry<UUID, Optional<BlockPos>> e : held.entrySet()) {
            if (level.getEntity(e.getKey()) instanceof EntityThaumaturgeGolem g) {
                GolemHomes.setHome(g, e.getValue().orElse(null));
            }
        }
        held.clear();
    }

    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server) {
            releaseAll(server);
        }
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag$, HolderLookup.Provider reg$) {
        ValueInput in = ValueInput.of(tag$, reg$);
        super.loadAdditional(in.tag(), in.registries());
        golems.clear();
        in.read("golems", UUIDUtil.CODEC.listOf()).ifPresent(golems::addAll);
        held.clear();
        in.read("held", HELD).ifPresent(held::putAll);
        boolean was = mobs;
        float shown = modeMix(0.0F);
        mobs = in.getBooleanOr("mobs", false);
        if (mixSeen && level != null && level.isClientSide() && was != mobs) {
            mixFrom = shown;
            mixStart = level.getGameTime();
        }
        mixSeen = true;
    }

    /**
     * Client only: 0 for the golem colour, 1 for the creature colour, easing smoothly between them for
     * {@link #MODE_FADE_TICKS} after the mode changes.
     */
    public float modeMix(float partialTicks) {
        float target = mobs ? 1.0F : 0.0F;
        if (level == null || mixStart == Long.MIN_VALUE) {
            return target;
        }
        float t = (level.getGameTime() - mixStart + partialTicks) / MODE_FADE_TICKS;
        if (t >= 1.0F) {
            return target;
        }
        t = Mth.clamp(t, 0.0F, 1.0F);
        t = t * t * (3.0F - 2.0F * t);
        return mixFrom + (target - mixFrom) * t;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("mobs", mobs);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag$, HolderLookup.Provider reg$) {
        ValueOutput out = ValueOutput.of(tag$, reg$);
        super.saveAdditional(out.tag(), out.registries());
        out.store("golems", UUIDUtil.CODEC.listOf(), List.copyOf(golems));
        out.store("held", HELD, Map.copyOf(held));
        out.putBoolean("mobs", mobs);
    }
}
