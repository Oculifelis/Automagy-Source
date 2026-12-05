package com.automagy.xp;

import com.automagy.AMRegistry;
import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.level.Level;

/**
 * A Phial of Enchanter's Concentrate: drunk (used), it gives 100 points of experience and leaves an empty phial. Given
 * to a Thaumaturge golem with a smart head, it teaches the golem instead (item data map {@code automagia:golem_feed}).
 */
public class ConcentratePhialItem extends Item {
    public ConcentratePhialItem(Properties properties) {
        super(properties);
    }

    @Override
    public net.minecraft.world.InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        InteractionResult result = useItem(level, player, hand);
        return new net.minecraft.world.InteractionResultHolder<>(result, player.getItemInHand(hand));
    }

    private InteractionResult useItem(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide()) {
            player.giveExperiencePoints(ConcentrateJarBlock.PHIAL);
            level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.6f, 1.1f);
            player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(TTItems.PHIAL.get())));
        }
        return InteractionResult.SUCCESS;
    }

    /** Feeds the item in {@code hand} to {@code target} if it is golem feed and the target a golem that can still learn. */
    public static boolean feedGolem(Player player, InteractionHand hand, Entity target) {
        ItemStack stack = player.getItemInHand(hand);
        int rankXp = Concentrate.golemFeed(stack);
        EntityThaumaturgeGolem golem = Concentrate.learner(target);
        if (rankXp <= 0 || golem == null) {
            return false;
        }
        if (!player.level().isClientSide()) {
            golem.addRankXp(rankXp);
            player.level().playSound(null, golem.blockPosition(), SoundEvents.GENERIC_DRINK, SoundSource.NEUTRAL, 0.6f, 0.8f);
            if (stack.is(AMRegistry.CONCENTRATE_PHIAL.get())) {
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(TTItems.PHIAL.get())));
            } else {
                stack.consume(1, player);
            }
        }
        return true;
    }
}
