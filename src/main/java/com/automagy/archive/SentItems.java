package com.automagy.archive;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

/**
 * What Golem's Workbenches have sent out and no scribe has read yet, kept by an Inventarium core. Stock lines count it.
 * <p>What went into a chest a scribe reads is counted until a scribe next reads that chest. What went into a melding
 * mirror cannot be followed: it is counted until readings show that many more of the item, or until {@value #GRACE}
 * ticks pass after the last one sent. If not one was seen arriving by then, the item is {@link #lost}: stock lines keep
 * it on the bench until a reading shows more of it.
 */
final class SentItems {
    static final int GRACE = 600;

    record Saved(Item item, int count, long since, boolean lost) {
        static final Codec<Saved> CODEC = RecordCodecBuilder.create(i -> i.group(
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("item").forGetter(Saved::item),
                Codec.INT.fieldOf("count").forGetter(Saved::count),
                Codec.LONG.fieldOf("since").forGetter(Saved::since),
                Codec.BOOL.optionalFieldOf("lost", false).forGetter(Saved::lost)).apply(i, Saved::new));
    }

    private static final class Flight {
        int count;
        long since;
        boolean seen;
        boolean lost;
    }

    private final Map<BlockPos, Map<Item, Integer>> chests = new HashMap<>();
    private final Map<Item, Flight> flights = new HashMap<>();

    void chest(BlockPos pos, Item item, int count) {
        chests.computeIfAbsent(pos.immutable(), k -> new HashMap<>()).merge(item, count, Integer::sum);
    }

    /** Counts nothing while the item is lost. */
    void mirror(Item item, int count, long now) {
        Flight f = flights.computeIfAbsent(item, k -> new Flight());
        if (!f.lost) {
            f.count += count;
            f.since = now;
        }
    }

    boolean lost(Item item) {
        Flight f = flights.get(item);
        return f != null && f.lost;
    }

    /** What is still counted. {@code reads}: whether a scribe reads the chest there; {@code scribes}: whether any is loaded. */
    Map<Item, Integer> counted(Predicate<BlockPos> reads, boolean scribes, long now) {
        chests.keySet().removeIf(p -> !reads.test(p));
        if (!scribes) {
            expire(now);
        }
        Map<Item, Integer> out = new HashMap<>();
        chests.values().forEach(m -> m.forEach((k, n) -> out.merge(k, n, Integer::sum)));
        flights.forEach((k, f) -> {
            if (f.count > 0) {
                out.merge(k, f.count, Integer::sum);
            }
        });
        return out;
    }

    /**
     * A scribe has read the containers at {@code read}. {@code before} is what it held at its reading before, null if
     * this is its first; {@code after} is what it holds now.
     */
    void scanned(Set<BlockPos> read, Map<Item, Integer> before, Map<Item, Integer> after, long now) {
        Map<Item, Integer> cleared = new HashMap<>();
        for (Iterator<Map.Entry<BlockPos, Map<Item, Integer>>> it = chests.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (read.contains(e.getKey())) {
                e.getValue().forEach((k, n) -> cleared.merge(k, n, Integer::sum));
                it.remove();
            }
        }
        if (before != null) {
            flights.forEach((k, f) -> {
                int rise = after.getOrDefault(k, 0) - before.getOrDefault(k, 0) - cleared.getOrDefault(k, 0);
                if (rise > 0) {
                    f.count = Math.max(0, f.count - rise);
                    f.seen = true;
                    f.lost = false;
                }
            });
        }
        expire(now);
    }

    private void expire(long now) {
        flights.values().removeIf(f -> {
            if (f.count > 0 && now - f.since > GRACE) {
                f.count = 0;
                f.lost = !f.seen;
            }
            return f.count <= 0 && !f.lost;
        });
    }

    boolean hasFlights() {
        return !flights.isEmpty();
    }

    /** Chest credits are not saved: stock lines wait after loading until every scribe has read again. */
    List<Saved> save() {
        List<Saved> out = new ArrayList<>();
        flights.forEach((k, f) -> out.add(new Saved(k, f.count, f.since, f.lost)));
        return out;
    }

    void load(List<Saved> list) {
        chests.clear();
        flights.clear();
        for (Saved s : list) {
            Flight f = new Flight();
            f.count = s.count();
            f.since = s.since();
            f.lost = s.lost();
            // the first reading after loading cannot show what arrived, so these are not called lost
            f.seen = !s.lost();
            flights.put(s.item(), f);
        }
    }
}
