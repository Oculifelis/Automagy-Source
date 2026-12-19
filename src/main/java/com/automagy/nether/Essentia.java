package com.automagy.nether;

import com.leclowndu93150.thaumaturge.api.aspect.AspectCapabilities;
import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.IAspectContainer;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import com.automagy.locus.EssentiaLocusBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Paying essentia from the jars (any aspect container) around a device. */
final class Essentia {
    private Essentia() {
    }

    static List<IAspectContainer> around(Level level, BlockPos center, int radius) {
        Map<BlockPos, IAspectContainer> byPos = new LinkedHashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius),
                center.offset(radius, radius, radius))) {
            if (!level.isLoaded(p) || level.getBlockEntity(p) == null) {
                continue;
            }
            if (level.getBlockEntity(p) instanceof EssentiaLocusBlockEntity locus) {
                if (locus.formed()) {
                    locus.watchedSources().forEach(source -> addSource(level, byPos, source));
                }
            } else {
                addSource(level, byPos, p.immutable());
            }
        }
        return new ArrayList<>(byPos.values());
    }

    private static void addSource(Level level, Map<BlockPos, IAspectContainer> sources, BlockPos pos) {
        if (level.isLoaded(pos)) {
            sources.computeIfAbsent(pos, p -> level.getCapability(AspectCapabilities.CONTAINER, p, null));
        }
    }

    /** Drains the full cost, restoring any changed stores if a capability declines the withdrawal. */
    static boolean pay(List<IAspectContainer> jars, AspectList cost) {
        for (AspectInstance a : cost.entries()) {
            if (jars.stream().mapToLong(j -> j.amountOf(a.aspect())).sum() < a.amount()) {
                return false;
            }
        }
        Map<IAspectContainer, AspectList> snapshots = new IdentityHashMap<>();
        List<IAspectContainer> touched = new ArrayList<>();
        for (AspectInstance a : cost.entries()) {
            int left = a.amount();
            for (IAspectContainer jar : jars) {
                int take = Math.min(left, jar.amountOf(a.aspect()));
                if (take > 0) {
                    if (!snapshots.containsKey(jar)) {
                        snapshots.put(jar, jar.getAspects());
                        touched.add(jar);
                    }
                    if (jar.drain(a.aspect(), take)) {
                        left -= take;
                    }
                }
                if (left == 0) {
                    break;
                }
            }
            if (left > 0) {
                for (IAspectContainer jar : touched.reversed()) {
                    jar.setAspects(snapshots.get(jar));
                }
                return false;
            }
        }
        return true;
    }

    static boolean holds(List<IAspectContainer> jars, ResourceKey<IAspect> aspect) {
        for (IAspectContainer j : jars) {
            for (Holder<IAspect> h : j.getAspects().aspects()) {
                if (h.is(aspect) && j.amountOf(h) > 0) {
                    return true;
                }
            }
        }
        return false;
    }
}
