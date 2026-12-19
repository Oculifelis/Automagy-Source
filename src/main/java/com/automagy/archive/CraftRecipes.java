package com.automagy.archive;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/**
 * The plain crafting recipes (shaped and shapeless, nothing special) as {@link CraftPlanner} reads them, by product.
 * Built once per recipe set and kept until the recipes reload.
 */
public final class CraftRecipes {
    private static WeakReference<RecipeManager> built = new WeakReference<>(null);
    private static Map<Item, List<CraftPlanner.Recipe<Item>>> index = Map.of();

    private CraftRecipes() {
    }

    public static synchronized Function<Item, List<CraftPlanner.Recipe<Item>>> of(ServerLevel level) {
        RecipeManager rm = level.getRecipeManager();
        if (built.get() != rm) {
            index = build(rm, level);
            built = new WeakReference<>(rm);
        }
        Map<Item, List<CraftPlanner.Recipe<Item>>> m = index;
        return item -> m.getOrDefault(item, List.of());
    }

    private static Map<Item, List<CraftPlanner.Recipe<Item>>> build(RecipeManager rm, ServerLevel level) {
        Map<Item, List<CraftPlanner.Recipe<Item>>> out = new HashMap<>();
        for (RecipeHolder<CraftingRecipe> h : rm.getAllRecipesFor(RecipeType.CRAFTING)) {
            CraftingRecipe r = h.value();
            List<List<Item>> slots = new ArrayList<>(Collections.nCopies(9, List.<Item>of()));
            ItemStack product;
            if (r instanceof ShapedRecipe s) {
                int w = s.getWidth();
                if (w > 3 || s.getHeight() > 3) {
                    continue;
                }
                List<Ingredient> ings = s.getIngredients();
                for (int i = 0; i < ings.size(); i++) {
                    slots.set(i / w * 3 + i % w, items(ings.get(i)));
                }
                product = s.getResultItem(level.registryAccess());
            } else if (r instanceof ShapelessRecipe s) {
                List<Ingredient> ings = s.getIngredients();
                if (ings.size() > 9) {
                    continue;
                }
                for (int i = 0; i < ings.size(); i++) {
                    slots.set(i, items(ings.get(i)));
                }
                product = s.getResultItem(level.registryAccess());
            } else {
                continue;
            }
            if (product.isEmpty() || !product.getComponentsPatch().isEmpty()
                    || slots.stream().anyMatch(l -> l.contains(product.getItem()))) {
                continue;
            }
            out.computeIfAbsent(product.getItem(), k -> new ArrayList<>())
                    .add(new CraftPlanner.Recipe<>(slots, product.getItem(), product.getCount(), h.id().toString()));
        }
        return out;
    }

    private static List<Item> items(Ingredient ing) {
        List<Item> out = new ArrayList<>();
        for (ItemStack s : ing.getItems()) {
            if (!s.isEmpty() && !out.contains(s.getItem()) && ing.test(new ItemStack(s.getItem()))) {
                out.add(s.getItem());
            }
        }
        return out;
    }
}
