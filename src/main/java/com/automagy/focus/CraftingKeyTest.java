package com.automagy.focus;

import com.automagy.Automagy;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Self tests: the crafting key looks past items without a spell, and a double click leaves the grid's result alone. */
public final class CraftingKeyTest {
    private CraftingKeyTest() {
    }

    public static void run(ServerLevel level) {
        var player = FakePlayerFactory.get(level,
                new GameProfile(UUID.fromString("7a0c3f5e-52b1-4a0b-9d5a-0a6d2f1c8b11"), "CraftingKeyCheck"));
        var inv = player.getInventory();
        try {
            inv.clearContent();
            ItemStack dirt = new ItemStack(Items.DIRT);
            report("a plain item has no spell and no crafting part", Spells.spellOf(dirt) == null && FocusCrafting.node(dirt) == null);
            inv.setItem(0, new ItemStack(TTItems.WAND.get()));
            inv.setItem(9, dirt);
            inv.setItem(10, new ItemStack(TTItems.FOCUS_1.get()));
            FocusCrafting.openFromKey(player);
            report("the crafting key looks past plain items and blank foci", inv.getItem(9).is(Items.DIRT));

            var menu = new FocusCraftingMenu(1, inv, 0, 0f, FocusCrafting.Upgrades.NONE);
            menu.getSlot(1).set(new ItemStack(Items.OAK_PLANKS));
            menu.getSlot(4).set(new ItemStack(Items.OAK_PLANKS));
            boolean shown = menu.getSlot(0).getItem().is(Items.STICK);
            menu.setCarried(new ItemStack(Items.STICK));
            int empty = menu.slots.size() - 1;
            menu.clicked(empty, 0, ContainerInput.PICKUP_ALL, player);
            report("a double click does not take the unpaid result (shown " + shown + ", carried " + menu.getCarried().getCount() + ")",
                    shown && menu.getCarried().getCount() == 1 && menu.getSlot(1).hasItem() && menu.getSlot(4).hasItem());
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL crafting key checks crashed", ex);
        } finally {
            inv.clearContent();
        }
    }

    private static void report(String name, boolean ok) {
        Automagy.LOG.info("SELFTEST {} {}", ok ? "PASS" : "FAIL", name);
    }
}
