package com.automagy.block;

import com.automagy.AMRegistry;
import com.automagy.Automagy;
import com.automagy.filter.RunicList;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStackTemplate;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

public final class EagerChestQuotaTest {
    private EagerChestQuotaTest() {}

    public static void run(ServerLevel level) {
        var player = FakePlayerFactory.get(level,
                new GameProfile(UUID.fromString("d61ed372-dd11-480a-a4b3-7b12ebe15e9e"), "EagerQuotaCheck"));
        var inventory = player.getInventory();
        try {
            for (boolean taking : new boolean[]{false, true}) {
                for (boolean white : new boolean[]{false, true}) {
                    for (boolean partial : new boolean[]{false, true}) {
                        inventory.clearContent();
                        var chest = new EagerChestBlockEntity(new BlockPos(9, 249, 8),
                                AMRegistry.EAGER_CHEST.get().defaultBlockState());
                        chest.setLevel(level);
                        chest.placedBy(player);
                        var paper = new ItemStack(Items.PAPER);
                        var named = new ItemStack(Items.PAPER, 3);
                        named.set(DataComponents.CUSTOM_NAME, Component.literal("Notes"));
                        var list = new ItemStack(white ? AMRegistry.RUNIC_WHITELIST.get() : AMRegistry.RUNIC_BLACKLIST.get());
                        list.set(AMRegistry.RUNIC_LIST.get(),
                                new RunicList(List.of(new RunicList.Entry(0, ItemStackTemplate.fromNonEmptyStack(paper), 2)), partial));
                        if (taking) {
                            chest.step(1);
                            inventory.setItem(9, paper.copy());
                            inventory.setItem(10, named);
                        } else {
                            chest.setItem(0, paper.copy());
                            chest.setItem(1, named);
                        }
                        player.setItemInHand(InteractionHand.MAIN_HAND, list);
                        chest.putList(player, InteractionHand.MAIN_HAND);
                        chest.trade(player);
                        int playerCount = inventory.countItem(Items.PAPER);
                        int chestCount = chest.countItem(Items.PAPER);
                        int moved = taking ? chestCount : playerCount;
                        int expected = partial ? 2 : white ? 1 : 3;
                        Automagy.LOG.info("SELFTEST {} eager chest quota taking={} white={} partial={}",
                                moved == expected && playerCount + chestCount == 4 ? "PASS" : "FAIL",
                                taking, white, partial);
                    }
                }
            }
        } finally {
            inventory.clearContent();
        }
    }
}
