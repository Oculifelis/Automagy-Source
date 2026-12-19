package com.automagy.compat;

import com.automagy.archive.ArchiveMenu;
import com.automagy.archive.GreaterTomeMenu;
import com.automagy.focus.FocusCraftingMenu;
import com.automagy.golem.GolemWorkbenchMenu;
import com.automagy.golem.OverseerMenu;
import com.automagy.menu.MachineSlot;
import com.automagy.menu.RunicListMenu;
import com.automagy.menu.TomeSlots;
import java.util.List;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.neoforged.fml.InterModComms;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.InterModEnqueueEvent;

/**
 * Tells sorting mods which slots are not storage. Inventory Sorter and Inventory Tweaks take messages, Inventory
 * Essentials reads inventoryessentials/ignores/automagia.json, Inventory Profiles Next reads the annotation on the
 * menus, ClientSort asks the slot, and Mouse Tweaks goes through a mixin.
 */
public final class SortCompat {
    /** Every slot class that sorting must leave alone. The json for Inventory Essentials lists the same ones. */
    public static final List<Class<? extends MachineSlot>> SLOTS = List.of(TomeSlots.Input.class, TomeSlots.Eye.class,
            OverseerMenu.Focus.class, GolemWorkbenchMenu.Ghost.class, RunicListMenu.Ghost.class, RunicListMenu.Locked.class,
            FocusCraftingMenu.Result.class);
    /** Menus with nothing to sort besides the player's own side. */
    private static final List<Class<? extends AbstractContainerMenu>> PLAYER_ONLY = List.of(ArchiveMenu.class,
            GreaterTomeMenu.class, OverseerMenu.class, RunicListMenu.class, FocusCraftingMenu.class);

    private SortCompat() {
    }

    public static void enqueue(InterModEnqueueEvent event) {
        if (!com.automagy.AMConfig.on(com.automagy.AMConfig.SORTING_MODS)) {
            return;
        }
        if (ModList.get().isLoaded("inventorysorter")) {
            SLOTS.forEach(c -> InterModComms.sendTo("inventorysorter", "slotblacklist", c::getName));
        }
        if (ModList.get().isLoaded("invtweaks")) {
            PLAYER_ONLY.forEach(c -> InterModComms.sendTo("invtweaks", "blacklist-screen", c::getName));
        }
    }
}
