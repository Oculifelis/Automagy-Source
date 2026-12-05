package com.automagy.block;

import com.automagy.AMRegistry;
import com.automagy.Automagy;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Runs only with the existing development server self checks. */
public final class ChestTradeTest {
    private ChestTradeTest() {}

    public static void run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        BlockPos pos = new BlockPos(0, 246, 16);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.fromString("b83226eb-939a-4975-93a8-487b88d2e053"), "ChestTradeCheck"));
        var inventory = player.getInventory();
        var saved = new ArrayList<ItemStack>();
        for (int i = 0; i < inventory.getContainerSize(); i++) saved.add(inventory.getItem(i).copy());
        level.getChunk(pos);
        var original = level.getBlockState(pos);
        try {
            inventory.clearContent();
            level.setBlock(pos, AMRegistry.EAGER_CHEST.get().defaultBlockState(), Block.UPDATE_ALL);
            var chest = (EagerChestBlockEntity) level.getBlockEntity(pos);
            if (chest == null) throw new IllegalStateException("Eager chest did not place");
            chest.placedBy(player);
            chest.setItem(0, new ItemStack(Items.DIAMOND, 10));
            chest.beforeOpen(player);
            check("eager chest gives contents without lists", chest.getItem(0).isEmpty()
                    && inventory.countItem(Items.DIAMOND) == 10);

            inventory.clearContent();
            for (int i = 0; i < inventory.items.size(); i++) inventory.items.set(i, new ItemStack(Items.COBBLESTONE, 64));
            inventory.items.set(0, new ItemStack(Items.DIAMOND, 60));
            chest.setItem(0, new ItemStack(Items.DIAMOND, 10));
            chest.beforeOpen(player);
            check("eager chest keeps the portion that does not fit", chest.getItem(0).getCount() == 6
                    && inventory.countItem(Items.DIAMOND) == 64);

            inventory.clearContent();
            chest.setItem(0, new ItemStack(Items.DIAMOND, 10));
            var tag = chest.saveCustomOnly(level.registryAccess());
            tag.putBoolean("trade", false);
            chest.loadCustomOnly(tag, level.registryAccess());
            chest.beforeOpen(player);
            check("eager chest disabled trade keeps contents", chest.getItem(0).getCount() == 10
                    && inventory.countItem(Items.DIAMOND) == 0);
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL eager chest trade crashed", ex);
        } finally {
            inventory.clearContent();
            for (int i = 0; i < saved.size(); i++) inventory.setItem(i, saved.get(i));
            level.setBlock(pos, original, Block.UPDATE_ALL);
        }
    }

    private static void check(String name, boolean ok) {
        Automagy.LOG.info("SELFTEST {} {}", ok ? "PASS" : "FAIL", name);
    }
}
