package com.automagy.nether;

import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

/**
 * One thing that happens when a Mind's rift goes wrong (see {@link MindDefinition#goingWrong()}). Effects reach every
 * living thing within {@code radius} of the lure; a summon happens only on every {@code every}-th mishap.
 * <ul>
 * <li>{@code flux}: {@code amount} flux into the aura</li>
 * <li>{@code sound}: plays {@code sound} at {@code amount} volume</li>
 * <li>{@code extra_spawn}: {@code amount} more creatures come through</li>
 * <li>{@code effect}: {@code effect} for {@code duration} ticks at {@code amplifier}</li>
 * <li>{@code teleport}: a chorus-fruit hop of up to {@code amount} blocks</li>
 * <li>{@code summon}: one {@code entity} at the lure</li>
 * <li>{@code ignite}: set alight for {@code amount} seconds</li>
 * <li>{@code freeze}: chilled as if by powder snow for {@code duration} ticks</li>
 * </ul>
 */
public record Mishap(Type type, float amount, Optional<Holder<MobEffect>> effect, int duration, int amplifier, int radius,
                     Optional<EntityType<?>> entity, int every, Optional<SoundEvent> sound) {
    public enum Type implements StringRepresentable {
        FLUX, SOUND, EXTRA_SPAWN, EFFECT, TELEPORT, SUMMON, IGNITE, FREEZE;

        public static final Codec<Type> CODEC = StringRepresentable.fromEnum(Type::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final Codec<Mishap> CODEC = RecordCodecBuilder.create(i -> i.group(
            Type.CODEC.fieldOf("type").forGetter(Mishap::type),
            Codec.FLOAT.optionalFieldOf("amount", 1f).forGetter(Mishap::amount),
            BuiltInRegistries.MOB_EFFECT.holderByNameCodec().optionalFieldOf("effect").forGetter(Mishap::effect),
            Codec.INT.optionalFieldOf("duration", 200).forGetter(Mishap::duration),
            Codec.INT.optionalFieldOf("amplifier", 0).forGetter(Mishap::amplifier),
            Codec.INT.optionalFieldOf("radius", 8).forGetter(Mishap::radius),
            BuiltInRegistries.ENTITY_TYPE.byNameCodec().optionalFieldOf("entity").forGetter(Mishap::entity),
            Codec.INT.optionalFieldOf("every", 1).forGetter(Mishap::every),
            BuiltInRegistries.SOUND_EVENT.byNameCodec().optionalFieldOf("sound").forGetter(Mishap::sound))
            .apply(i, Mishap::new));

    static Mishap flux(float amount) {
        return new Mishap(Type.FLUX, amount, Optional.empty(), 0, 0, 0, Optional.empty(), 1, Optional.empty());
    }

    static Mishap sound(SoundEvent sound, float volume) {
        return new Mishap(Type.SOUND, volume, Optional.empty(), 0, 0, 0, Optional.empty(), 1, Optional.of(sound));
    }

    static Mishap extraSpawn(int count) {
        return new Mishap(Type.EXTRA_SPAWN, count, Optional.empty(), 0, 0, 0, Optional.empty(), 1, Optional.empty());
    }

    /** Runs every mishap of a definition at {@code at}; {@code count} is how many times this Mind has gone wrong, this
     *  time included. Returns how many extra creatures should come through. */
    static int run(ServerLevel server, BlockPos at, List<Mishap> all, int count) {
        int extra = 0;
        for (Mishap m : all) {
            extra += m.apply(server, at, count);
        }
        return extra;
    }

    private int apply(ServerLevel server, BlockPos at, int count) {
        switch (type) {
            case FLUX -> AuraHelper.addFlux(server, at, amount);
            case SOUND -> sound.ifPresent(s -> server.playSound(null, at, s, SoundSource.BLOCKS, amount, 1f));
            case EXTRA_SPAWN -> {
                return Math.max(0, (int) amount);
            }
            case SUMMON -> {
                if (count % Math.max(1, every) == 0) {
                    entity.ifPresent(t -> {
                        if (t.spawn(server, at, EntitySpawnReason.MOB_SUMMONED) != null) {
                            server.levelEvent(2004, at, 0);
                        }
                    });
                }
            }
            default -> {
                for (LivingEntity e : server.getEntitiesOfClass(LivingEntity.class, new AABB(at).inflate(radius), LivingEntity::isAlive)) {
                    touch(server, e);
                }
            }
        }
        return 0;
    }

    private void touch(ServerLevel server, LivingEntity e) {
        switch (type) {
            case EFFECT -> effect.ifPresent(h -> e.addEffect(new MobEffectInstance(h, duration, amplifier)));
            case IGNITE -> e.igniteForSeconds(amount);
            case FREEZE -> e.setTicksFrozen(Math.max(e.getTicksFrozen(), e.getTicksRequiredToFreeze() + duration));
            case TELEPORT -> {
                double x = e.getX(), y = e.getY(), z = e.getZ();
                for (int i = 0; i < 16; i++) {
                    double tx = x + (server.getRandom().nextDouble() - 0.5) * 2 * amount;
                    double ty = y + server.getRandom().nextInt((int) amount * 2 + 1) - amount;
                    double tz = z + (server.getRandom().nextDouble() - 0.5) * 2 * amount;
                    if (e.isPassenger()) {
                        e.stopRiding();
                    }
                    if (e.randomTeleport(tx, ty, tz, true)) {
                        break;
                    }
                }
            }
            default -> {
            }
        }
    }
}
