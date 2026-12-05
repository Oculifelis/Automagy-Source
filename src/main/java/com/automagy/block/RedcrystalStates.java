package com.automagy.block;

import com.google.common.collect.HashBasedTable;
import com.google.common.collect.Table;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.lang.ref.WeakReference;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

/**
 * The neighbour table of one redcrystal block state. The game gives every state a full table of the states one property
 * away, over 2 KB each for a crystal with its 4 links. A redcrystal's states stand in a list in the order the game makes
 * them, the last property counting fastest, so a neighbour's place in that list is the state's own place plus a step.
 * Each state keeps its place and one list shared by the whole block.
 */
public final class RedcrystalStates implements Table<Property<?>, Comparable<?>, Object> {
    /** The properties and states of one block, in order. */
    private static final class Shared {
        private final Property<?>[] properties;
        /** Place of each value of a property in the property's list, or -1. */
        private final Object2IntOpenHashMap<Object>[] digits;
        private final int[] steps;
        private final int[] counts;
        private final Object[] states;
        /** The map this was made from, so the next state of the same block finds it. */
        private final WeakReference<Map<?, ?>> source;

        @SuppressWarnings("unchecked")
        private Shared(Collection<Property<?>> properties, Map<?, ?> all) {
            this.properties = properties.toArray(new Property<?>[0]);
            this.states = all.values().toArray();
            this.source = new WeakReference<>(all);
            int n = this.properties.length;
            digits = new Object2IntOpenHashMap[n];
            steps = new int[n];
            counts = new int[n];
            int step = 1;
            for (int i = n - 1; i >= 0; i--) {
                Object2IntOpenHashMap<Object> digit = new Object2IntOpenHashMap<>();
                digit.defaultReturnValue(-1);
                for (Comparable<?> value : this.properties[i].getPossibleValues()) {
                    digit.put(value, digit.size());
                }
                digit.trim();
                digits[i] = digit;
                counts[i] = digit.size();
                steps[i] = step;
                step *= digit.size();
            }
        }

        private int place(Map<Property<?>, Comparable<?>> values) {
            int place = 0;
            for (int i = 0; i < properties.length; i++) {
                int digit = digits[i].getInt(values.get(properties[i]));
                if (digit < 0) {
                    return -1;
                }
                place += digit * steps[i];
            }
            return place;
        }
    }

    private static WeakReference<Shared> last = new WeakReference<>(null);

    private final Shared shared;
    private final int place;

    private RedcrystalStates(Shared shared, int place) {
        this.shared = shared;
        this.place = place;
    }

    /**
     * The table for {@code state}, which has {@code values}, or null when the block's states are not all there in the
     * usual order, in which case the game's own table must be used.
     */
    @Nullable
    public static RedcrystalStates of(Object state, Map<Property<?>, Comparable<?>> values, Map<?, ?> all) {
        Shared shared = shared(values, all);
        int place = shared.place(values);
        return place >= 0 && place < shared.states.length && shared.states[place] == state ? new RedcrystalStates(shared, place) : null;
    }

    private static synchronized Shared shared(Map<Property<?>, Comparable<?>> values, Map<?, ?> all) {
        Shared shared = last.get();
        if (shared == null || shared.source.get() != all) {
            shared = new Shared(values.keySet(), all);
            last = new WeakReference<>(shared);
        }
        return shared;
    }

    @Override
    @Nullable
    public Object get(@Nullable Object property, @Nullable Object value) {
        for (int i = 0; i < shared.properties.length; i++) {
            if (shared.properties[i] == property || shared.properties[i].equals(property)) {
                int to = shared.digits[i].getInt(value);
                int from = place / shared.steps[i] % shared.counts[i];
                // a state's own value is not a neighbour
                return to < 0 || to == from ? null : shared.states[place + (to - from) * shared.steps[i]];
            }
        }
        return null;
    }

    @Override
    public boolean contains(@Nullable Object property, @Nullable Object value) {
        return get(property, value) != null;
    }

    @Override
    public boolean isEmpty() {
        return size() == 0;
    }

    @Override
    public int size() {
        int n = 0;
        for (int count : shared.counts) {
            n += count - 1;
        }
        return n;
    }

    // ---- everything else reads a full copy made for the call

    private Table<Property<?>, Comparable<?>, Object> full() {
        Table<Property<?>, Comparable<?>, Object> table = HashBasedTable.create();
        for (Property<?> property : shared.properties) {
            for (Comparable<?> value : property.getPossibleValues()) {
                Object state = get(property, value);
                if (state != null) {
                    table.put(property, value, state);
                }
            }
        }
        return table;
    }

    @Override
    public boolean containsRow(@Nullable Object property) {
        return full().containsRow(property);
    }

    @Override
    public boolean containsColumn(@Nullable Object value) {
        return full().containsColumn(value);
    }

    @Override
    public boolean containsValue(@Nullable Object state) {
        return full().containsValue(state);
    }

    @Override
    public Map<Comparable<?>, Object> row(Property<?> property) {
        return full().row(property);
    }

    @Override
    public Map<Property<?>, Object> column(Comparable<?> value) {
        return full().column(value);
    }

    @Override
    public Set<Cell<Property<?>, Comparable<?>, Object>> cellSet() {
        return full().cellSet();
    }

    @Override
    public Set<Property<?>> rowKeySet() {
        return full().rowKeySet();
    }

    @Override
    public Set<Comparable<?>> columnKeySet() {
        return full().columnKeySet();
    }

    @Override
    public Collection<Object> values() {
        return full().values();
    }

    @Override
    public Map<Property<?>, Map<Comparable<?>, Object>> rowMap() {
        return full().rowMap();
    }

    @Override
    public Map<Comparable<?>, Map<Property<?>, Object>> columnMap() {
        return full().columnMap();
    }

    @Override
    public boolean equals(Object o) {
        return o == this || o instanceof Table<?, ?, ?> t && full().equals(t);
    }

    @Override
    public int hashCode() {
        return full().hashCode();
    }

    @Override
    public String toString() {
        return full().toString();
    }

    @Override
    public void clear() {
        throw new UnsupportedOperationException();
    }

    @Override
    public Object put(Property<?> property, Comparable<?> value, Object state) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void putAll(Table<? extends Property<?>, ? extends Comparable<?>, ?> table) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Object remove(Object property, Object value) {
        throw new UnsupportedOperationException();
    }
}
