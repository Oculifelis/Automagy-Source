package com.automagy.block;

import com.automagy.AMRegistry;
import com.automagy.Automagy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

/** Every redcrystal state's neighbours against a lookup by value, and the errors for what a state cannot be. */
public final class RedcrystalStatesTest {
    private RedcrystalStatesTest() {
    }

    public static void run() {
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block instanceof RedcrystalBlock) {
                neighbours(block);
            }
        }
        errors(AMRegistry.REDCRYSTAL_DIM.get());
        errors(AMRegistry.REDCRYSTAL.get());
        light();
    }

    private static void neighbours(Block block) {
        Map<Map<Property<?>, Comparable<?>>, BlockState> byValues = new HashMap<>();
        List<BlockState> states = block.getStateDefinition().getPossibleStates();
        for (BlockState s : states) {
            byValues.put(Map.copyOf(s.getValues()), s);
        }
        long checked = 0;
        String wrong = byValues.size() == states.size() ? null : byValues.size() + " different states of " + states.size();
        for (BlockState s : states) {
            Map<Property<?>, Comparable<?>> values = new HashMap<>(s.getValues());
            for (Property<?> p : block.getStateDefinition().getProperties()) {
                Comparable<?> own = values.get(p);
                Comparable<?> next = null;
                boolean take = false;
                for (Comparable<?> v : p.getPossibleValues()) {
                    values.put(p, v);
                    BlockState expect = byValues.get(values);
                    if (next == null || take) {
                        next = v;
                        take = false;
                    }
                    if (v.equals(own)) {
                        take = true;
                    }
                    if (expect == null || set(s, p, v) != expect || trySet(s, p, v) != expect) {
                        wrong = s + " " + p.getName() + " to " + v + ": " + set(s, p, v) + ", expected " + expect;
                    }
                    checked++;
                }
                if (take) {
                    next = p.getPossibleValues().iterator().next();
                }
                values.put(p, next);
                if (s.cycle(p) != byValues.get(values)) {
                    wrong = s + " cycle " + p.getName() + ": " + s.cycle(p) + ", expected " + byValues.get(values);
                }
                values.put(p, own);
            }
        }
        Automagy.LOG.info("SELFTEST {} redcrystal neighbours {}: {} states, {} changes{}", wrong == null ? "PASS" : "FAIL",
                BuiltInRegistries.BLOCK.getKey(block), states.size(), checked, wrong == null ? "" : ", " + wrong);
    }

    /** The same errors the game gives for a property the block has not got and a value the property has not got. */
    private static void errors(Block block) {
        BlockState s = block.defaultBlockState();
        Property<?> none = BlockStateProperties.AGE_7;
        boolean ok = ("Cannot set property " + none + " as it does not exist in " + block).equals(error(() -> set(s, none, 3)));
        ok &= trySet(s, none, 3) == s;
        ok &= ("Cannot get property " + none + " as it does not exist in " + block).equals(error(() -> s.cycle(none)));
        for (Property<?> p : block.getStateDefinition().getProperties()) {
            Comparable<?> bad = p.getValueClass() == Integer.class ? (Comparable<?>) Integer.valueOf(99) : "no such value";
            String expect = "Cannot set property " + p + " to " + bad + " on " + block + ", it is not an allowed value";
            ok &= expect.equals(error(() -> set(s, p, bad)));
            ok &= expect.equals(error(() -> trySet(s, p, bad)));
        }
        // the game's own message, from a block with the game's own table
        BlockState stone = Blocks.STONE.defaultBlockState();
        ok &= ("Cannot set property " + none + " as it does not exist in " + Blocks.STONE).equals(error(() -> set(stone, none, 3)));
        Automagy.LOG.info("SELFTEST {} redcrystal state errors {}", ok ? "PASS" : "FAIL", BuiltInRegistries.BLOCK.getKey(block));
    }

    /** The big crystal's states hold the small table, unless FerriteCore is there to replace every table. */
    private static void light() {
        boolean ferrite = net.neoforged.fml.ModList.get().isLoaded("ferritecore");
        String held = "";
        try {
            var field = net.minecraft.world.level.block.state.StateHolder.class.getDeclaredField("neighbours");
            field.setAccessible(true);
            Object table = field.get(AMRegistry.REDCRYSTAL_DIM.get().defaultBlockState());
            held = table == null ? "nothing" : table.getClass().getSimpleName();
        } catch (ReflectiveOperationException ex) {
            held = ex.toString();
        }
        Automagy.LOG.info("SELFTEST {} redcrystal states hold {}{}", ferrite != held.equals("RedcrystalStates") ? "PASS" : "FAIL", held,
                ferrite ? " with FerriteCore" : "");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState set(BlockState s, Property p, Comparable v) {
        return (BlockState) s.setValue(p, v);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState trySet(BlockState s, Property p, Comparable v) {
        return (BlockState) s.trySetValue(p, v);
    }

    private static String error(Runnable r) {
        try {
            r.run();
            return "no error";
        } catch (IllegalArgumentException ex) {
            return ex.getMessage();
        }
    }
}
