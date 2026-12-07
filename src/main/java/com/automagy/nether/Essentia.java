package com.automagy.nether;

import com.leclowndu93150.thaumaturge.api.aspect.AspectCapabilities;
import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.IAspectContainer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Paying essentia from the jars (any aspect container) around a device. */
final class Essentia {
    private Essentia() {
    }

    static List<IAspectContainer> around(Level level, BlockPos center, int radius) {
        java.util.LinkedHashMap<BlockPos, IAspectContainer> byPos = new java.util.LinkedHashMap<>();
        java.util.Set<BlockPos> watched = new java.util.HashSet<>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius))) {
            if (!level.isLoaded(p)) {
                continue;
            }
            net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(p);
            if (be != null) {
                BlockPos at = p.immutable();
                if (be instanceof com.automagy.locus.EssentiaLocusBlockEntity locus && locus.formed()) {
                    watched.addAll(locus.watchedSources());
                }
                IAspectContainer c = level.getCapability(AspectCapabilities.CONTAINER, at, null);
                if (c != null) {
                    byPos.put(at, c);
                }
            }
        }
        watched.forEach(byPos::remove);
        return new ArrayList<>(byPos.values());
    }

    /** Drains the whole cost from the containers, or nothing at all if they hold too little. */
    static boolean pay(List<IAspectContainer> jars, AspectList cost) {
        for (AspectInstance a : cost.entries()) {
            if (jars.stream().mapToInt(j -> j.amountOf(a.aspect())).sum() < a.amount()) {
                return false;
            }
        }
        boolean ok = true;
        for (AspectInstance a : cost.entries()) {
            int left = a.amount();
            for (IAspectContainer j : jars) {
                int take = Math.min(left, j.amountOf(a.aspect()));
                if (take > 0 && j.drain(a.aspect(), take)) {
                    left -= take;
                }
                if (left == 0) {
                    break;
                }
            }
            if (left > 0) {
                ok = false;
            }
        }
        return ok;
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
