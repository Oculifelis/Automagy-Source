package com.automagy.golem;

import com.automagy.AMRegistry;
import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import com.automagy.port.ValueInput;
import com.automagy.port.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The arcane overseer. Golems linked to it (golem linking bell) are its pool. Once a second it looks over the golem
 * workbenches within its range (see OverseerRange): a bench with nobody at it and something to craft gets an idle golem from the pool,
 * whose home is moved to the bench so it walks there and works. When the bench runs out of work, the bench goes, the
 * golem is linked elsewhere or the overseer is broken, the golem gets its own home back.
 *
 * <p>On the client the eye follows the golem it is sending, else the nearest golem within sixteen blocks (looked for
 * every ten ticks), else it glances about. The range is synced so the eye looks as far as the overseer works.
 *
 * <p>Three focus slots (item data map automagia:overseer_focus) add to its range, up to the cap in
 * automagia:overseer_range; an empty hand opens them.
 */
public class OverseerBlockEntity extends BlockEntity implements net.minecraft.world.MenuProvider, com.automagy.port.PreRemove, GolemLinks.Device {
    /** How long an errand lasts without being renewed, in ticks. */
    private static final int LEASE = 60;

    /** A golem sent to a bench, and the home it had before. */
    record Lend(BlockPos bench, Optional<BlockPos> home) {
        static final Codec<Lend> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("bench").forGetter(Lend::bench),
                BlockPos.CODEC.optionalFieldOf("home").forGetter(Lend::home)).apply(i, Lend::new));
    }

    private static final Codec<Map<UUID, Lend>> LENDS = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Lend.CODEC);

    private final Set<UUID> golems = new HashSet<>();
    private final Map<UUID, Lend> lends = new HashMap<>();
    /** Entity id of a golem it is sending somewhere, or -1; synced for the eye. */
    private int instructed = -1;
    /** How far it works, from its base and its foci; -1 until first counted. Synced. */
    private int range = -1;
    /** The focus slots: one focus each. */
    private final net.minecraft.world.SimpleContainer foci = new net.minecraft.world.SimpleContainer(OverseerRange.SLOTS) {
        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return OverseerRange.isFocus(stack);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            OverseerBlockEntity.this.setChanged();
            if (level != null && !level.isClientSide()) {
                recount(level);
            }
        }
    };
    /** Range and cap for the open slot screen. */
    private final net.minecraft.world.inventory.ContainerData data = new net.minecraft.world.inventory.ContainerData() {
        @Override
        public int get(int i) {
            return i == 0 ? range() : OverseerRange.settings(getBlockState()).max();
        }

        @Override
        public void set(int i, int v) {
        }

        @Override
        public int getCount() {
            return 2;
        }
    };

    // client: the eye
    public float yaw, pitch, prevYaw, prevPitch;
    private int nearest = -1;
    private int idleIn;
    private Vec3 idleDir = Vec3.ZERO;

    public OverseerBlockEntity(BlockPos pos, BlockState state) {
        super(AMRegistry.OVERSEER_BE.get(), pos, state);
        Vec3 rest = rest(state);
        yaw = prevYaw = (float) Mth.atan2(-rest.x, -rest.z);
        pitch = prevPitch = (float) Math.asin(Mth.clamp(rest.y, -1, 1));
    }

    @Override
    public Set<UUID> golems() {
        return golems;
    }

    @Override
    public void linksChanged() {
        setChanged();
    }

    public int instructed() {
        return instructed;
    }

    /** The bench a golem was sent to, if it is out on an errand. */
    public Optional<BlockPos> errand(UUID golem) {
        return Optional.ofNullable(lends.get(golem)).map(Lend::bench);
    }

    // ---- range

    /** How far it sends golems and the eye looks, in blocks. */
    public int range() {
        return range >= 0 ? range : OverseerRange.settings(getBlockState()).base();
    }

    public net.minecraft.world.SimpleContainer foci() {
        return foci;
    }

    /** Works out the range again from the foci; tells watchers when it changes. */
    public void recount(Level level) {
        int now = OverseerRange.range(OverseerRange.settings(getBlockState()), foci.getItems());
        if (now != range) {
            range = now;
            setChanged();
            if (!level.isClientSide()) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.automagia.overseer");
    }

    @Override
    public net.minecraft.world.inventory.AbstractContainerMenu createMenu(int id, net.minecraft.world.entity.player.Inventory inv, Player player) {
        return new OverseerMenu(id, inv, foci, data, worldPosition);
    }

    // ---- server

    public static void serverTick(Level level, BlockPos pos, BlockState state, OverseerBlockEntity be) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        long t = level.getGameTime() + pos.asLong();
        if (be.range < 0) {
            be.recount(server);
        }
        if (t % 20 == 0) {
            be.oversee(server);
        }
    }

    public void oversee(ServerLevel level) {
        long now = level.getGameTime();
        boolean changed = false;
        for (Iterator<Map.Entry<UUID, Lend>> it = lends.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Lend> e = it.next();
            Entity entity = level.getEntity(e.getKey());
            if (entity == null) {
                if (!golems.contains(e.getKey())) {
                    it.remove();
                    changed = true;
                }
                continue;
            }
            GolemWorkbenchBlockEntity bench = level.isLoaded(e.getValue().bench())
                    && level.getBlockEntity(e.getValue().bench()) instanceof GolemWorkbenchBlockEntity b ? b : null;
            if (entity instanceof EntityThaumaturgeGolem g && g.isAlive() && GolemLinks.linked(g, level, this, worldPosition)
                    && bench != null && bench.hasWorkFor(level, g)) {
                bench.lend(g.getUUID(), now + LEASE);
                continue;
            }
            if (bench != null) {
                bench.unlend(e.getKey());
            }
            if (entity instanceof EntityThaumaturgeGolem g) {
                GolemHomes.setHome(g, e.getValue().home().orElse(null));
            }
            it.remove();
            changed = true;
        }
        if (lends.size() < golems.size()) {
            for (GolemWorkbenchBlockEntity bench : benches(level)) {
                if (!bench.wantsHelp(level)) {
                    continue;
                }
                for (UUID id : golems) {
                    if (!lends.containsKey(id) && level.getEntity(id) instanceof EntityThaumaturgeGolem g && g.isAlive()
                            && GolemLinks.linked(g, level, this, worldPosition)
                            && GolemHomes.idle(g) && bench.hasWorkFor(level, g)) {
                        lends.put(id, new Lend(bench.getBlockPos(), Optional.ofNullable(GolemHomes.home(g))));
                        GolemHomes.setHome(g, bench.getBlockPos());
                        bench.lend(id, now + LEASE);
                        changed = true;
                        break;
                    }
                }
            }
        }
        int shown = -1;
        for (UUID id : lends.keySet()) {
            Entity entity = level.getEntity(id);
            if (entity != null) {
                shown = entity.getId();
                break;
            }
        }
        if (changed) {
            setChanged();
        }
        if (shown != instructed) {
            instructed = shown;
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private List<GolemWorkbenchBlockEntity> benches(ServerLevel level) {
        List<GolemWorkbenchBlockEntity> out = new ArrayList<>();
        Vec3 c = worldPosition.getCenter();
        int reach = range();
        for (int cx = (worldPosition.getX() - reach) >> 4; cx <= (worldPosition.getX() + reach) >> 4; cx++) {
            for (int cz = (worldPosition.getZ() - reach) >> 4; cz <= (worldPosition.getZ() + reach) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    continue;
                }
                for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values()) {
                    if (be instanceof GolemWorkbenchBlockEntity b && !b.isRemoved()
                            && b.getBlockPos().getCenter().closerThan(c, reach + 0.5)) {
                        out.add(b);
                    }
                }
            }
        }
        out.sort(Comparator.comparingDouble(b -> b.getBlockPos().distSqr(worldPosition)));
        return out;
    }

    /** Gives every golem out on an errand its own home back. */
    public void recallAll(ServerLevel level) {
        for (Map.Entry<UUID, Lend> e : lends.entrySet()) {
            if (level.getEntity(e.getKey()) instanceof EntityThaumaturgeGolem g) {
                GolemHomes.setHome(g, e.getValue().home().orElse(null));
            }
            if (level.isLoaded(e.getValue().bench()) && level.getBlockEntity(e.getValue().bench()) instanceof GolemWorkbenchBlockEntity b) {
                b.unlend(e.getKey());
            }
        }
        lends.clear();
    }

    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server) {
            recallAll(server);
            Containers.dropContents(server, pos, foci);
        }
    }

    // ---- client: the eye

    /** Where the eye rests: out of the wall or ceiling, or on a floor towards whoever placed it. */
    static Vec3 rest(BlockState state) {
        Direction facing = state.getValue(OverseerBlock.FACING);
        Direction d = facing == Direction.UP ? state.getValue(OverseerBlock.LOOK) : facing;
        return new Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
    }

    /** The middle of the eye, in the world. */
    public Vec3 eyeCentre() {
        Vec3 p = ModelFacing.map(getBlockState().getValue(OverseerBlock.FACING), 8, 13, 8);
        return Vec3.atLowerCornerOf(worldPosition).add(p.scale(1 / 16.0));
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, OverseerBlockEntity be) {
        be.prevYaw = be.yaw;
        be.prevPitch = be.pitch;
        Vec3 eye = be.eyeCentre();
        Entity target = be.instructed >= 0 ? level.getEntity(be.instructed) : null;
        if (target == null || !target.isAlive()) {
            if ((level.getGameTime() + pos.asLong()) % 10 == 0) {
                be.nearest = -1;
                int reach = be.range();
                double best = Double.MAX_VALUE;
                for (EntityThaumaturgeGolem g : level.getEntitiesOfClass(EntityThaumaturgeGolem.class, new AABB(pos).inflate(reach))) {
                    double d = g.distanceToSqr(eye);
                    if (g.isAlive() && d < best && d <= (double) reach * reach) {
                        best = d;
                        be.nearest = g.getId();
                    }
                }
            }
            target = be.nearest >= 0 ? level.getEntity(be.nearest) : null;
        }
        Direction facing = state.getValue(OverseerBlock.FACING);
        Vec3 normal = new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        Vec3 dir;
        if (target != null && target.isAlive()) {
            dir = target.getEyePosition().subtract(eye);
        } else {
            if (--be.idleIn <= 0) {
                RandomSource r = level.getRandom();
                be.idleIn = 60 + r.nextInt(41);
                be.idleDir = rest(state).add((r.nextFloat() - 0.5) * 1.4, (r.nextFloat() - 0.5) * 0.6, (r.nextFloat() - 0.5) * 1.4);
            }
            dir = be.idleDir;
        }
        if (dir.lengthSqr() < 1.0E-6) {
            dir = rest(state);
        }
        dir = clamp(dir.normalize(), normal, facing == Direction.UP ? 100 : 75);
        float wantYaw = (float) Mth.atan2(-dir.x, -dir.z);
        float wantPitch = (float) Math.asin(Mth.clamp(dir.y, -1, 1));
        be.yaw += Mth.wrapDegrees((wantYaw - be.yaw) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * 0.15F;
        be.pitch += (wantPitch - be.pitch) * 0.15F;
    }

    /** Keeps {@code dir} within {@code max} degrees of {@code normal}. */
    static Vec3 clamp(Vec3 dir, Vec3 normal, double max) {
        double cos = dir.dot(normal);
        if (cos >= Math.cos(Math.toRadians(max))) {
            return dir;
        }
        Vec3 side = dir.subtract(normal.scale(cos));
        if (side.lengthSqr() < 1.0E-6) {
            side = Math.abs(normal.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        }
        double a = Math.toRadians(max);
        return normal.scale(Math.cos(a)).add(side.normalize().scale(Math.sin(a)));
    }

    // ---- saving and sync

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag$, HolderLookup.Provider reg$) {
        ValueInput in = ValueInput.of(tag$, reg$);
        super.loadAdditional(in.tag(), in.registries());
        golems.clear();
        in.read("golems", UUIDUtil.CODEC.listOf()).ifPresent(golems::addAll);
        lends.clear();
        in.read("lends", LENDS).ifPresent(lends::putAll);
        instructed = in.getIntOr("instructed", -1);
        range = in.getIntOr("range", -1);
        foci.clearContent();
        List<ItemStack> held = in.read("foci", ItemStack.OPTIONAL_CODEC.listOf()).orElse(List.of());
        for (int i = 0; i < Math.min(held.size(), OverseerRange.SLOTS); i++) {
            foci.getItems().set(i, held.get(i));
        }
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag$, HolderLookup.Provider reg$) {
        ValueOutput out = ValueOutput.of(tag$, reg$);
        super.saveAdditional(out.tag(), out.registries());
        out.store("golems", UUIDUtil.CODEC.listOf(), List.copyOf(golems));
        out.store("lends", LENDS, Map.copyOf(lends));
        out.putInt("instructed", instructed);
        out.putInt("range", range);
        out.store("foci", ItemStack.OPTIONAL_CODEC.listOf(), List.copyOf(foci.getItems()));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("instructed", instructed);
        tag.putInt("range", range);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
