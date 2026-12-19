package com.automagy.archive;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Plans a greater requisition tome's crafting. For each order (and each stock line under its target) it works out the
 * grids a Golem's Workbench has to craft, children first, what to fetch from the Inventarium, and what is missing.
 * Ingredients come from the bench first (what it holds and what is on its way), then the Inventarium, then crafting,
 * at most {@value #DEPTH} recipes deep and never round a loop. The top item of an order is always crafted. What cannot
 * be had is put down against the deepest thing nobody can supply.
 *
 * @param <K> the item key
 */
public final class CraftPlanner<K> {
    public static final int DEPTH = 4;
    private static final int BUDGET = 20000;

    /** A crafting recipe: nine slots, each a list of items any of which fits (empty for a blank slot). */
    public record Recipe<K>(List<List<K>> slots, K out, int count, String recipeId) {
        public Recipe(List<List<K>> slots, K out, int count) {
            this(slots, out, count, null);
        }
    }

    /** One line to fill: an order (id at least 0) or a stock line (id -1). */
    public record Want<K>(int id, K item, int count) {
    }

    /**
     * Craft {@code grid} (nine keys, null for blank) this many times. {@code order} is the order it finishes, else -1.
     * {@code product} is set when the craft makes what an order or a stock line asked for, not a part of it.
     */
    public record Step<K>(List<K> grid, int crafts, int order, K out, int count, boolean product, String recipeId) {
    }

    /** What is short: how many, and the top item it holds up. */
    public record Short<K>(K item, int count, K forItem) {
    }

    /** {@code keep} is how many of each product the plan's other steps use up, so they must stay on the bench. */
    public record Plan<K>(List<Step<K>> steps, Map<K, Integer> fetch, Map<Integer, Short<K>> waiting, List<Short<K>> missing,
                          Map<K, Integer> keep) {
    }

    private final Function<K, List<Recipe<K>>> recipes;

    public CraftPlanner(Function<K, List<Recipe<K>>> recipes) {
        this.recipes = recipes;
    }

    private static final class Ctx<K> {
        Map<K, Integer> bench;
        Map<K, Integer> archive;
        Map<K, Integer> fetch;
        List<Step<K>> steps;
        Map<K, Integer> missing = new LinkedHashMap<>();
        /** By depth: whether an item is at hand or could be made from what is, whatever the number. */
        List<Map<K, Boolean>> possible;
        int[] budget;

        Ctx<K> copy() {
            Ctx<K> c = new Ctx<>();
            c.bench = new HashMap<>(bench);
            c.archive = new HashMap<>(archive);
            c.fetch = new LinkedHashMap<>(fetch);
            c.steps = new ArrayList<>(steps);
            c.possible = possible;
            c.budget = budget;
            return c;
        }
    }

    public Plan<K> plan(List<Want<K>> wants, Map<K, Integer> bench, Map<K, Integer> archive) {
        Ctx<K> c = new Ctx<>();
        c.bench = new HashMap<>(bench);
        c.archive = new HashMap<>(archive);
        c.fetch = new LinkedHashMap<>();
        c.steps = new ArrayList<>();
        c.possible = new ArrayList<>();
        for (int i = 0; i <= DEPTH + 1; i++) {
            c.possible.add(new HashMap<>());
        }
        c.budget = new int[]{BUDGET};
        Map<Integer, Short<K>> waiting = new LinkedHashMap<>();
        Map<K, Integer> missTotal = new LinkedHashMap<>();
        Map<K, K> missFor = new HashMap<>();
        for (Want<K> w : wants) {
            if (w.count() <= 0) {
                continue;
            }
            int left = supply(c, w.item(), w.count(), 0, new HashSet<>(), true, w.id());
            if (left <= 0) {
                continue;
            }
            Ctx<K> blame = c.copy();
            blame.missing = new LinkedHashMap<>();
            explain(blame, w.item(), left, 0, new HashSet<>(), true);
            for (var e : blame.missing.entrySet()) {
                missTotal.merge(e.getKey(), e.getValue(), Integer::sum);
                missFor.putIfAbsent(e.getKey(), w.item());
                if (w.id() >= 0) {
                    waiting.putIfAbsent(w.id(), new Short<>(e.getKey(), e.getValue(), w.item()));
                }
            }
        }
        List<Short<K>> missing = new ArrayList<>();
        missTotal.forEach((k, n) -> missing.add(new Short<>(k, n, missFor.get(k))));
        return new Plan<>(c.steps, c.fetch, waiting, missing, keep(c, bench));
    }

    /** What the steps use of their own products beyond what the bench has, is sent and makes as parts. */
    private static <K> Map<K, Integer> keep(Ctx<K> c, Map<K, Integer> bench) {
        Map<K, Integer> keep = new HashMap<>();
        for (Step<K> s : c.steps) {
            if (s.product()) {
                keep.putIfAbsent(s.out(), -bench.getOrDefault(s.out(), 0) - c.fetch.getOrDefault(s.out(), 0));
            }
        }
        for (Step<K> s : c.steps) {
            for (K g : s.grid()) {
                if (g != null) {
                    keep.computeIfPresent(g, (k, n) -> n + s.crafts());
                }
            }
            if (!s.product()) {
                keep.computeIfPresent(s.out(), (k, n) -> n - s.crafts() * s.count());
            }
        }
        keep.values().removeIf(n -> n <= 0);
        return keep;
    }

    private static <K> int take(Map<K, Integer> pool, K item, int n) {
        int have = pool.getOrDefault(item, 0);
        int t = Math.min(have, n);
        if (t > 0) {
            if (have - t > 0) {
                pool.put(item, have - t);
            } else {
                pool.remove(item);
            }
        }
        return t;
    }

    /** Supplies as much as it can, recording fetches and steps in {@code c}; returns how many it could not. */
    private int supply(Ctx<K> c, K item, int n, int depth, Set<K> path, boolean top, int order) {
        int r = n;
        if (!top) {
            r -= take(c.bench, item, r);
            int got = take(c.archive, item, r);
            if (got > 0) {
                c.fetch.merge(item, got, Integer::sum);
                r -= got;
            }
        }
        if (r <= 0 || depth >= DEPTH || path.contains(item) || --c.budget[0] < 0) {
            return Math.max(0, r);
        }
        path.add(item);
        for (Recipe<K> opt : options(c, item, depth)) {
            while (r > 0 && c.budget[0] > 0) {
                int wanted = 1 + (r - 1) / opt.count();
                int low = 0, high = wanted;
                Ctx<K> best = null;
                while (low < high && c.budget[0] > 0) {
                    int batch = best == null && high == wanted ? wanted : low + (high - low + 1) / 2;
                    Ctx<K> trial = craft(c, opt, batch, depth, path, top ? order : -1, top);
                    if (trial != null) {
                        low = batch;
                        best = trial;
                    } else {
                        high = batch - 1;
                    }
                }
                if (best == null) {
                    break;
                }
                c.bench = best.bench;
                c.archive = best.archive;
                c.fetch = best.fetch;
                c.steps = best.steps;
                int made = low * opt.count();
                if (made > r) {
                    c.bench.merge(item, made - r, Integer::sum);
                }
                r = Math.max(0, r - made);
            }
            if (r == 0 || c.budget[0] <= 0) {
                break;
            }
        }
        path.remove(item);
        return r;
    }

    private Ctx<K> craft(Ctx<K> c, Recipe<K> recipe, int batch, int depth, Set<K> path, int order,
                         boolean product) {
        if (--c.budget[0] < 0) {
            return null;
        }
        List<K> grid = new ArrayList<>(Collections.nCopies(recipe.slots().size(), null));
        List<Integer> flexible = new ArrayList<>();
        Map<K, Integer> fixed = new LinkedHashMap<>();
        for (int i = 0; i < grid.size(); i++) {
            List<K> choices = recipe.slots().get(i);
            if (choices.size() == 1) {
                grid.set(i, choices.getFirst());
                fixed.merge(choices.getFirst(), batch, Integer::sum);
            } else if (!choices.isEmpty()) {
                flexible.add(i);
            }
        }
        Ctx<K> trial = c.copy();
        for (var ingredient : fixed.entrySet()) {
            if (supply(trial, ingredient.getKey(), ingredient.getValue(), depth + 1, path, false, -1) > 0) {
                return null;
            }
        }
        flexible.sort(Comparator.comparingInt(i -> recipe.slots().get(i).size()));
        trial = assign(trial, recipe, batch, depth + 1, path, grid, flexible, 0);
        if (trial != null) {
            trial.steps.add(new Step<>(grid, batch, order, recipe.out(), recipe.count(), product, recipe.recipeId()));
        }
        return trial;
    }

    /** Reserve ingredients as slots are assigned. A failed branch leaves the preceding choice intact. */
    private Ctx<K> assign(Ctx<K> c, Recipe<K> recipe, int batch, int depth, Set<K> path, List<K> grid,
                          List<Integer> flexible, int next) {
        if (next == flexible.size()) {
            return c;
        }
        int slot = flexible.get(next);
        List<K> choices = new ArrayList<>(recipe.slots().get(slot));
        choices.sort(Comparator.comparingInt((K key) -> c.bench.getOrDefault(key, 0) >= batch ? 0
                : had(c, key) >= batch ? 1 : 2));
        for (K key : choices) {
            if (--c.budget[0] < 0) {
                break;
            }
            Ctx<K> trial = c.copy();
            if (supply(trial, key, batch, depth, path, false, -1) == 0) {
                grid.set(slot, key);
                Ctx<K> result = assign(trial, recipe, batch, depth, path, grid, flexible, next + 1);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    /** Pick representative ingredients for the shortage display. */
    private List<K> grid(Ctx<K> c, Recipe<K> recipe) {
        List<K> grid = new ArrayList<>(recipe.slots().size());
        for (List<K> choices : recipe.slots()) {
            grid.add(choices.stream().max(Comparator.comparingInt(k -> had(c, k))).orElse(null));
        }
        return grid;
    }

    private static <K> int had(Ctx<K> c, K item) {
        return c.bench.getOrDefault(item, 0) + c.archive.getOrDefault(item, 0);
    }

    /** Whether {@code item} is at hand or a recipe's every slot has something that is possible. */
    private boolean possible(Ctx<K> c, K item, int depth) {
        Boolean known = c.possible.get(depth).get(item);
        if (known != null) {
            return known;
        }
        boolean can = had(c, item) > 0;
        if (!can && depth < DEPTH) {
            for (Recipe<K> opt : recipes.apply(item)) {
                can = possible(c, opt, depth);
                if (can) {
                    break;
                }
            }
        }
        c.possible.get(depth).put(item, can);
        return can;
    }

    private boolean possible(Ctx<K> c, Recipe<K> opt, int depth) {
        return opt.slots().stream().allMatch(alts -> alts.isEmpty() || alts.stream().anyMatch(a -> possible(c, a, depth + 1)));
    }

    /** Try currently plausible recipes first, then every remaining recipe within the planning budget. */
    private List<Recipe<K>> options(Ctx<K> c, K item, int depth) {
        List<Recipe<K>> all = new ArrayList<>(recipes.apply(item));
        all.sort(Comparator.comparingInt(recipe -> possible(c, recipe, depth) ? 0 : 1));
        return all;
    }

    /**
     * Puts down what holds up {@code n} more of {@code item}: its ingredients, while any of them can be had at all,
     * else the item itself.
     */
    private void explain(Ctx<K> c, K item, int n, int depth, Set<K> path, boolean top) {
        int r = n;
        if (!top) {
            r -= take(c.bench, item, r);
            r -= take(c.archive, item, r);
        }
        if (r <= 0) {
            return;
        }
        Recipe<K> best = null;
        int bestScore = 0;
        if (depth < DEPTH && !path.contains(item)) {
            for (Recipe<K> opt : options(c, item, depth)) {
                int score = 0;
                for (K g : grid(c, opt)) {
                    if (g != null && !path.contains(g) && (c.bench.getOrDefault(g, 0) + c.archive.getOrDefault(g, 0) > 0
                            || !recipes.apply(g).isEmpty())) {
                        score++;
                    }
                }
                if (score > bestScore || top && best == null) {
                    best = opt;
                    bestScore = score;
                }
            }
        }
        if (best == null || !top && !anyHad(c, best, depth, path)) {
            c.missing.merge(item, r, Integer::sum);
            return;
        }
        path.add(item);
        int crafts = (r + best.count() - 1) / best.count();
        Map<K, Integer> need = new LinkedHashMap<>();
        for (K g : grid(c, best)) {
            if (g != null) {
                need.merge(g, crafts, Integer::sum);
            }
        }
        need.forEach((g, cnt) -> explain(c, g, cnt, depth + 1, path, false));
        path.remove(item);
    }

    /** Whether any ingredient of {@code opt} is in a pool now. */
    private boolean anyHad(Ctx<K> c, Recipe<K> opt, int depth, Set<K> path) {
        for (K g : grid(c, opt)) {
            if (g != null && !path.contains(g) && c.bench.getOrDefault(g, 0) + c.archive.getOrDefault(g, 0) > 0) {
                return true;
            }
        }
        return false;
    }
}
