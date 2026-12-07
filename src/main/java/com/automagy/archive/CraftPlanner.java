package com.automagy.archive;

import java.util.ArrayList;
import java.util.Collections;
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
    /** How many of an item's recipes are tried, those whose ingredients can be had first. */
    private static final int OPTIONS = 4;
    /** How many of a slot's fitting items are tried when none of them is at hand in full. */
    private static final int ALTERNATIVES = 3;
    private static final int BUDGET = 20000;

    /** A crafting recipe: nine slots, each a list of items any of which fits (empty for a blank slot). */
    public record Recipe<K>(List<List<K>> slots, K out, int count) {
    }

    /** One line to fill: an order (id at least 0) or a stock line (id -1). */
    public record Want<K>(int id, K item, int count) {
    }

    /**
     * Craft {@code grid} (nine keys, null for blank) this many times. {@code order} is the order it finishes, else -1.
     * {@code product} is set when the craft makes what an order or a stock line asked for, not a part of it.
     */
    public record Step<K>(List<K> grid, int crafts, int order, K out, int count, boolean product) {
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
            if (r <= 0) {
                break;
            }
            int crafts = (r + opt.count() - 1) / opt.count();
            int k = maxCrafts(c, opt, crafts, depth, path);
            if (k <= 0 || !craft(c, opt, k, depth, path, top ? order : -1, top)) {
                continue;
            }
            int made = k * opt.count();
            if (made > r) {
                c.bench.merge(item, made - r, Integer::sum);
            }
            r = Math.max(0, r - made);
        }
        path.remove(item);
        return r;
    }

    /** The most crafts of {@code opt} (up to {@code crafts}) whose ingredients can all be had. */
    private int maxCrafts(Ctx<K> c, Recipe<K> opt, int crafts, int depth, Set<K> path) {
        if (craft(c.copy(), opt, crafts, depth, path, -1, false)) {
            return crafts;
        }
        int lo = 0, hi = crafts - 1;
        while (lo < hi && c.budget[0] > 0) {
            int mid = (lo + hi + 1) / 2;
            if (craft(c.copy(), opt, mid, depth, path, -1, false)) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return lo;
    }

    private boolean craft(Ctx<K> c, Recipe<K> opt, int k, int depth, Set<K> path, int order, boolean product) {
        List<K> grid = grid(c, opt, k, depth + 1, path);
        Map<K, Integer> need = new LinkedHashMap<>();
        for (K g : grid) {
            if (g != null) {
                need.merge(g, k, Integer::sum);
            }
        }
        for (var e : need.entrySet()) {
            if (supply(c, e.getKey(), e.getValue(), depth + 1, path, false, -1) > 0) {
                return false;
            }
        }
        c.steps.add(new Step<>(grid, k, order, opt.out(), opt.count(), product));
        return true;
    }

    /** For each slot, the fitting item there is most of; where that is not enough, one that can be made up to it. */
    private List<K> grid(Ctx<K> c, Recipe<K> opt, int crafts, int depth, Set<K> path) {
        List<K> grid = new ArrayList<>(9);
        Map<List<K>, K> picked = new HashMap<>();
        for (List<K> alts : opt.slots()) {
            K best = picked.get(alts);
            if (best == null && !alts.isEmpty()) {
                best = pick(c, alts, crafts * Collections.frequency(opt.slots(), alts), depth, path);
                picked.put(alts, best);
            }
            grid.add(best);
        }
        return grid;
    }

    private K pick(Ctx<K> c, List<K> alts, int n, int depth, Set<K> path) {
        if (alts.size() == 1) {
            return alts.get(0);
        }
        K best = alts.get(0);
        int most = had(c, best);
        for (K a : alts) {
            if (had(c, a) > most) {
                best = a;
                most = had(c, a);
            }
        }
        if (most >= n) {
            return best;
        }
        K first = null;
        int tries = 0;
        for (int pass = 0; pass < 3 && tries < ALTERNATIVES; pass++) {
            for (K a : alts) {
                int kind = a.equals(best) ? 0 : had(c, a) > 0 ? 1 : 2;
                if (kind != pass || path.contains(a) || !possible(c, a, depth)) {
                    continue;
                }
                if (first == null) {
                    first = a;
                }
                if (supply(c.copy(), a, n, depth, path, false, -1) <= 0) {
                    return a;
                }
                if (++tries >= ALTERNATIVES) {
                    break;
                }
            }
        }
        return most > 0 || first == null ? best : first;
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

    /** The recipes to try for {@code item}: at most {@value #OPTIONS}, the possible ones before the others. */
    private List<Recipe<K>> options(Ctx<K> c, K item, int depth) {
        List<Recipe<K>> all = recipes.apply(item);
        if (all.size() <= OPTIONS) {
            return all;
        }
        List<Recipe<K>> out = new ArrayList<>();
        List<Recipe<K>> rest = new ArrayList<>();
        for (Recipe<K> opt : all) {
            if (possible(c, opt, depth)) {
                out.add(opt);
                if (out.size() == OPTIONS) {
                    return out;
                }
            } else if (rest.size() < OPTIONS) {
                rest.add(opt);
            }
        }
        out.addAll(rest.subList(0, Math.min(rest.size(), OPTIONS - out.size())));
        return out;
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
                for (K g : grid(c, opt, 1, depth + 1, path)) {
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
        for (K g : grid(c, best, crafts, depth + 1, path)) {
            if (g != null) {
                need.merge(g, crafts, Integer::sum);
            }
        }
        need.forEach((g, cnt) -> explain(c, g, cnt, depth + 1, path, false));
        path.remove(item);
    }

    /** Whether any ingredient of {@code opt} is in a pool now. */
    private boolean anyHad(Ctx<K> c, Recipe<K> opt, int depth, Set<K> path) {
        for (K g : grid(c, opt, 1, depth + 1, path)) {
            if (g != null && !path.contains(g) && c.bench.getOrDefault(g, 0) + c.archive.getOrDefault(g, 0) > 0) {
                return true;
            }
        }
        return false;
    }
}
