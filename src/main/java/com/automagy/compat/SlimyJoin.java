package com.automagy.compat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import com.automagy.block.RedcrystalBlock;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.ModList;

/**
 * Joins redcrystal to Slimy Circuits paste lying on the same face of a block, edge to edge and around corners, the way
 * crystals join each other. Slimy Circuits is optional, so everything here is looked up by name once and does nothing
 * when the mod is missing or its insides have changed.
 *
 * <p>Paste faces are keyed by block position and the side they lie on (the side towards the block holding them).
 * While a crystal reads its surroundings, the paste next to it is hidden from vanilla signal reads (Slimy Circuits'
 * own "being solved" set), so the crystal reads paste only through {@link #straight} and {@link #corner}, one strength
 * weaker, and never gets its own signal straight back.
 */
public final class SlimyJoin {
    private static boolean ready;
    private static boolean on;
    private static Field block;
    private static Set<Long> solving;
    private static Method at;
    private static Method face;
    private static Method isPaste;
    private static Method hasArm;
    private static Field arms;
    private static Field power;
    private static boolean cutSides;

    private SlimyJoin() {}

    @SuppressWarnings("unchecked")
    private static boolean on() {
        if (!ready) {
            ready = true;
            try {
                if (ModList.get() != null && ModList.get().isLoaded("slimycircuits")) {
                    Class<?> circuits = Class.forName("com.slimycircuits.core.Circuits");
                    Class<?> be = Class.forName("com.slimycircuits.core.CircuitBE");
                    Class<?> f = Class.forName("com.slimycircuits.core.Face");
                    block = circuits.getField("BLOCK");
                    solving = (Set<Long>) circuits.getField("SOLVING").get(null);
                    at = circuits.getMethod("at", Level.class, BlockPos.class);
                    face = be.getMethod("face", int.class);
                    isPaste = f.getMethod("isPaste");
                    hasArm = f.getMethod("hasArm", Direction.class);
                    arms = f.getField("arms");
                    power = f.getField("power");
                    on = true;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                on = false;
            }
        }
        return on;
    }

    /**
     * Tells Slimy Circuits not to let paste take strong power from a crystal round the corner of a cut side. Older
     * Slimy Circuits builds have no such check and are left as they are.
     */
    public static void registerCutSides() {
        if (!on()) {
            return;
        }
        try {
            Class<?> check = Class.forName("com.slimycircuits.core.Circuits$StrongSource");
            Method add = Class.forName("com.slimycircuits.core.Circuits").getMethod("addStrongSource", check);
            Object gate = Proxy.newProxyInstance(check.getClassLoader(), new Class<?>[] {check}, (self, m, args) -> switch (m.getName()) {
                case "gives" -> RedcrystalBlock.givesStrong((Level) args[0], (BlockPos) args[1], (BlockPos) args[2], (BlockPos) args[3]);
                case "hashCode" -> System.identityHashCode(self);
                case "equals" -> self == args[0];
                case "toString" -> "automagia cut redcrystal sides";
                default -> null;
            });
            add.invoke(null, gate);
            cutSides = true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            cutSides = false;
        }
    }

    /** Whether Slimy Circuits took the cut-side check. */
    public static boolean cutSidesRegistered() {
        return cutSides;
    }

    public static boolean loaded() {
        return on();
    }

    private static boolean isCircuit(Level level, BlockPos p) {
        try {
            Object b = block.get(null);
            return b instanceof Block circuit && level.getBlockState(p).is(circuit);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static long key(BlockPos p, int side) {
        return p.asLong() * 8L + side;
    }

    /** The paste face on block p lying against side {@code side}, or null. */
    private static Object paste(Level level, BlockPos p, int side) throws ReflectiveOperationException {
        Object be = at.invoke(null, level, p);
        if (be == null) {
            return null;
        }
        Object f = face.invoke(be, side);
        return f != null && (Boolean) isPaste.invoke(f) ? f : null;
    }

    private static boolean reaches(Object paste, Direction toward) throws ReflectiveOperationException {
        return arms.getInt(paste) == 0 || (Boolean) hasArm.invoke(paste, toward);
    }

    /**
     * Hides from vanilla signal reads the paste touching the crystal at pos (stuck to base): every face of a circuit
     * block next to it, and paste lying on every other face of the base block. Returns what it hid, for {@link #show}.
     */
    public static List<Long> hide(Level level, BlockPos pos, BlockPos base) {
        if (!on()) {
            return List.of();
        }
        List<Long> hidden = new ArrayList<>();
        for (Direction d : Direction.values()) {
            BlockPos p = pos.relative(d);
            if (isCircuit(level, p)) {
                for (int s = 0; s < 6; s++) {
                    if (solving.add(key(p, s))) {
                        hidden.add(key(p, s));
                    }
                }
            }
            BlockPos q = base.relative(d);
            // every face of the base, the far one too: the crystal strongly powers the base, so paste powering it back
            // would hold the pair on; that paste is read one weaker through corner() and behind() instead
            if (!q.equals(pos) && isCircuit(level, q)) {
                long k = key(q, d.getOpposite().ordinal());
                if (solving.add(k)) {
                    hidden.add(k);
                }
            }
        }
        return hidden;
    }

    /**
     * Signal from paste lying on the far face of {@code base} (the block the crystal is stuck to, side d of the
     * crystal), one strength weaker.
     */
    public static int behind(Level level, BlockPos base, Direction d) {
        BlockPos far = base.relative(d);
        if (!on() || !isCircuit(level, far)) {
            return 0;
        }
        try {
            Object f = paste(level, far, d.getOpposite().ordinal());
            return f != null ? Math.max(0, power.getInt(f) - 1) : 0;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0;
        }
    }

    public static void show(List<Long> hidden) {
        if (!hidden.isEmpty()) {
            solving.removeAll(hidden);
        }
    }

    /**
     * Signal from paste in the circuit block at {@code at}, which touches the crystal on its side d: any paste face not
     * lying across d with an arm (or a dot) reaching the crystal, one strength weaker.
     */
    public static int straight(Level level, BlockPos at, Direction d) {
        if (!on() || !isCircuit(level, at)) {
            return 0;
        }
        int best = 0;
        try {
            for (Direction s : Direction.values()) {
                if (s.getAxis() == d.getAxis()) {
                    continue;
                }
                Object f = paste(level, at, s.ordinal());
                if (f != null && reaches(f, d.getOpposite())) {
                    best = Math.max(best, power.getInt(f) - 1);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0;
        }
        return best;
    }

    /**
     * Signal from paste around the corner: paste at {@code corner} lying on the side of the crystal's block that faces
     * d, with an arm (or a dot) reaching towards the crystal's face {@code facing}, one strength weaker.
     */
    public static int corner(Level level, BlockPos corner, Direction d, Direction facing) {
        if (!on() || !isCircuit(level, corner)) {
            return 0;
        }
        try {
            Object f = paste(level, corner, d.getOpposite().ordinal());
            return f != null && reaches(f, facing) ? Math.max(0, power.getInt(f) - 1) : 0;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0;
        }
    }
}
