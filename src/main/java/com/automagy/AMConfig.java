package com.automagy;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Common config: on/off switches by group. Everything defaults to on. Blocks, items and saved data stay registered. */
public final class AMConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue JEI;
    public static final ModConfigSpec.BooleanValue SORTING_MODS;
    public static final ModConfigSpec.BooleanValue SLIMY_CIRCUITS;
    public static final ModConfigSpec.BooleanValue HUNGRY_HAND_MIRROR;
    public static final ModConfigSpec.BooleanValue SIREN_LURES;
    public static final ModConfigSpec.BooleanValue ENDER_DISJUNCTION;
    public static final ModConfigSpec.BooleanValue EXPERIENCE;
    public static final ModConfigSpec.BooleanValue NODE_JAR_FOCUS;
    public static final ModConfigSpec.BooleanValue PEARL_DISPENSERS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Compatibility modules. Each one does nothing when its mod is not installed.").push("compat");
        JEI = b.comment("Recipe pages and Greater Requisition Tome screen areas for JEI").define("jei", true);
        SORTING_MODS = b.comment("Tells Inventory Sorter and Inventory Tweaks which slots are not storage").define("sortingMods", true);
        SLIMY_CIRCUITS = b.comment("Slimy Circuits wiring rules for Redcrystal").define("slimyCircuits", true);
        b.pop();
        b.comment("Feature groups. A switched-off group stops reacting; its blocks and items stay registered so worlds keep loading.").push("features");
        HUNGRY_HAND_MIRROR = b.comment("Hungry Hand Mirror pickup").define("hungryHandMirror", true);
        SIREN_LURES = b.comment("Siren Lure pull on mobs").define("sirenLures", true);
        ENDER_DISJUNCTION = b.comment("Ender Disjunction ring teleport block").define("enderDisjunction", true);
        EXPERIENCE = b.comment("Experience items: Amnesiac Stone, Concentrate Phial golem feeding and thrown vials").define("experience", true);
        NODE_JAR_FOCUS = b.comment("Advanced Node Jar lid focus tools").define("advancedNodeJar", true);
        PEARL_DISPENSERS = b.comment("Dispensers fire Avarice and Miser's Pearls").define("pearlDispensers", true);
        b.pop();
        SPEC = b.build();
    }

    private AMConfig() {
    }

    /** True when the switch is on, or when the config has not loaded yet. */
    public static boolean on(ModConfigSpec.BooleanValue value) {
        try {
            return value.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }
}
