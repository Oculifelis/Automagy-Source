package com.automagy.archive;

import com.automagy.AMRegistry;
import com.automagy.Automagy;
import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Self tests for the greater requisition tome: the craft planner on made-up recipes, stock lines, and saving. */
public final class GreaterTomeTest {
    private GreaterTomeTest() {
    }

    private static CraftPlanner.Recipe<String> r(String out, int count, String... grid) {
        List<List<String>> slots = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            String g = i < grid.length ? grid[i] : null;
            slots.add(g == null ? List.of() : List.of(g.split("/")));
        }
        return new CraftPlanner.Recipe<>(slots, out, count);
    }

    private static final Map<String, List<CraftPlanner.Recipe<String>>> BOOK = Map.of(
            "pick", List.of(r("pick", 1, "iron", "iron", "iron", null, "stick", null, null, "stick")),
            "stick", List.of(r("stick", 4, "plank", null, null, "plank")),
            "plank", List.of(r("plank", 4, "log")),
            "hopper", List.of(r("hopper", 1, "iron", null, "iron", "iron", "chest", "iron", null, "iron")),
            "chest", List.of(r("chest", 1, "plank", "plank", "plank", "plank", null, "plank", "plank", "plank", "plank")),
            "ladder", List.of(r("ladder", 3, "other stick/stick", null, "other stick/stick", "other stick/stick", "other stick/stick",
                    "other stick/stick", "other stick/stick", null, "other stick/stick")),
            "other stick", List.of(r("other stick", 4, "other plank", null, null, "other plank")),
            "sign", List.of(r("sign", 1, "stone/other stick/stick")),
            "peg", List.of(r("peg", 1, "twig"), r("peg", 1, "strand"), r("peg", 2, "woven"), r("peg", 4, "other plank"),
                    r("peg", 4, "plank")),
            "rack", List.of(r("rack", 1, "other stick/peg", "other stick/peg")));

    private static final CraftPlanner<String> PLANNER = new CraftPlanner<>(k -> BOOK.getOrDefault(k, List.of()));

    public static void run(ServerLevel level) {
        orders();
        bench();
        alternatives();
        missing();
        stock();
        saving(level);
        orderCost(level);
        counts();
        WorkbenchOutputTest.run(level);
    }

    private static int index(List<CraftPlanner.Step<String>> steps, String out) {
        for (int i = 0; i < steps.size(); i++) {
            if (steps.get(i).out().equals(out)) {
                return i;
            }
        }
        return -1;
    }

    private static void orders() {
        CraftPlanner.Plan<String> p = PLANNER.plan(List.of(new CraftPlanner.Want<>(0, "pick", 2)), Map.of(),
                Map.of("iron", 10, "log", 1));
        var steps = p.steps();
        int plank = index(steps, "plank"), stick = index(steps, "stick"), pick = index(steps, "pick");
        CraftPlanner.Step<String> last = steps.isEmpty() ? null : steps.get(steps.size() - 1);
        report("tome plans an order children first (" + steps.size() + " steps, plank " + plank + ", stick " + stick
                        + ", pick " + pick + ")",
                steps.size() == 3 && plank == 0 && stick == 1 && pick == 2 && last != null && last.crafts() == 2
                        && last.order() == 0 && steps.get(0).order() == -1);
        report("tome fetches what the order needs from the Inventarium (" + p.fetch() + ")",
                p.fetch().equals(Map.of("iron", 6, "log", 1)) && p.missing().isEmpty() && p.waiting().isEmpty());
    }

    private static void bench() {
        CraftPlanner.Plan<String> p = PLANNER.plan(List.of(new CraftPlanner.Want<>(1, "pick", 2)), Map.of("stick", 4),
                Map.of("iron", 10));
        report("tome uses what the workbench holds before crafting more (" + p.steps().size() + " steps, fetch "
                + p.fetch() + ")", p.steps().size() == 1 && p.fetch().equals(Map.of("iron", 6)));
    }

    /** A slot several items fit takes one that can be had, whichever comes first. */
    private static void alternatives() {
        report("tome makes the fitting part it has the goods for", makes("ladder", Map.of("plank", 4), false));
        report("a stray fitting part does not keep the tome from making the rest", makes("ladder", Map.of("plank", 4, "other stick", 1), true));
        report("tome makes the fitting part through two steps", makes("sign", Map.of("log", 1), false));
        for (String item : List.of("peg", "rack")) {
            CraftPlanner.Plan<String> p = PLANNER.plan(List.of(new CraftPlanner.Want<>(5, item, 1)), Map.of("plank", 1), Map.of());
            report("tome finds the one recipe of many it has the goods for (" + item + ", missing " + p.missing() + ")",
                    index(p.steps(), item) >= 0 && index(p.steps(), "peg") >= 0 && p.missing().isEmpty());
        }
    }

    /** A stray part may fill a slot (mixed allocation); without one it must never be fetched. */
    private static boolean makes(String item, Map<String, Integer> archive, boolean strayAllowed) {
        CraftPlanner.Plan<String> p = PLANNER.plan(List.of(new CraftPlanner.Want<>(4, item, 1)), Map.of(), archive);
        return index(p.steps(), item) > 0 && index(p.steps(), "stick") >= 0 && p.missing().isEmpty() && (strayAllowed || !p.fetch().containsKey("other stick"));
    }

    private static void missing() {
        CraftPlanner.Plan<String> p = PLANNER.plan(List.of(new CraftPlanner.Want<>(3, "hopper", 1)), Map.of(),
                Map.of("iron", 10, "plank", 3));
        CraftPlanner.Short<String> wait = p.waiting().get(3);
        boolean one = p.missing().size() == 1 && p.missing().get(0).item().equals("plank")
                && p.missing().get(0).count() == 5 && "hopper".equals(p.missing().get(0).forItem());
        report("tome lists the deepest short item as missing (" + p.missing() + ")", one);
        report("an order held up shows what it waits for (" + wait + "), and nothing is fetched or crafted",
                wait != null && wait.item().equals("plank") && wait.count() == 5 && p.steps().isEmpty() && p.fetch().isEmpty());
    }

    private static void stock() {
        List<GreaterRequisitionTomeBlockEntity.Stock> lines = List.of(
                new GreaterRequisitionTomeBlockEntity.Stock(GreaterRequisitionTomeBlockEntity.res(Items.BREAD), 64, 0),
                new GreaterRequisitionTomeBlockEntity.Stock(GreaterRequisitionTomeBlockEntity.res(Items.ARROW), 10, 0));
        List<CraftPlanner.Want<Item>> wants = new ArrayList<>();
        Map<Item, Integer> archive = new HashMap<>(Map.of(Items.BREAD, 20));
        Map<Item, Integer> held = new HashMap<>(Map.of(Items.BREAD, 4, Items.ARROW, 10));
        var shown = GreaterRequisitionTomeBlockEntity.stockLines(lines, archive, held, wants);
        report("stock lines count the Inventarium and the workbench (" + shown.get(0).have() + ", " + shown.get(1).have() + ")",
                shown.get(0).have() == 24 && shown.get(1).have() == 10);
        report("a stock line under its target asks for the rest, one at its target asks for none (" + wants + ")",
                wants.size() == 1 && wants.get(0).item() == Items.BREAD && wants.get(0).count() == 40 && wants.get(0).id() == -1);
    }

    private static void saving(ServerLevel level) {
        BlockPos at = new BlockPos(12, 250, 4);
        level.setBlock(at, AMRegistry.GREATER_REQUISITION_TOME.get().defaultBlockState(), Block.UPDATE_ALL);
        try {
            if (!(level.getBlockEntity(at) instanceof GreaterRequisitionTomeBlockEntity be)) {
                report("greater requisition tome has a block entity", false);
                return;
            }
            be.toggleStock(GreaterRequisitionTomeBlockEntity.res(Items.BREAD), 32);
            be.toggleStock(GreaterRequisitionTomeBlockEntity.res(Items.ARROW), 16);
            for (int i = 0; i < 5; i++) {
                be.apply(new TomeLineAction(be.stock().getFirst().id(), 1));
            }
            be.toggleStock(GreaterRequisitionTomeBlockEntity.res(Items.ARROW), 1);
            int oldId = be.stock().getFirst().id();
            var cancel = new TomeLineAction(oldId, TomeLineAction.CANCEL_STOCK);
            be.apply(cancel);
            be.toggleStock(GreaterRequisitionTomeBlockEntity.res(Items.BREAD), 37);
            be.apply(cancel);
            report("a stale stock button leaves the replacement line alone",
                    be.stock().size() == 1 && be.stock().getFirst().id() != oldId);
            var plain = GreaterRequisitionTomeBlockEntity.res(Items.BREAD);
            var renamed = new net.minecraft.world.item.ItemStack(Items.BREAD);
            renamed.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                    net.minecraft.network.chat.Component.literal("Named bread"));
            var custom = net.neoforged.neoforge.transfer.item.ItemResource.of(renamed);
            be.toggleStock(custom, 2);
            report("a named item cannot create a stock line", be.stock().size() == 1);
            be.onOrder().put(plain, 8);
            var settlements = TomeSettlements.of(level);
            settlements.defer(new TomeSettlements.Receipt(at, Optional.of(be.deliveryId()), plain, 3));
            settlements.defer(new TomeSettlements.Receipt(at, Optional.of(java.util.UUID.randomUUID()), plain, 1));
            report("deferred delivery applied once and ignored for a replaced tome",
                    be.onOrder().getOrDefault(plain, 0) == 5 && be.onOrder().getOrDefault(plain, 0) == 5);
            int savedStockId = be.stock().getFirst().id();
            CompoundTag tag = be.saveWithoutMetadata(level.registryAccess());
            tag.putString("id", "automagia:greater_requisition_tome");
            BlockEntity copy = BlockEntity.loadStatic(at, be.getBlockState(), tag, level.registryAccess());
            List<GreaterRequisitionTomeBlockEntity.Stock> got = copy instanceof GreaterRequisitionTomeBlockEntity g ? g.stock() : List.of();
            report("greater requisition tome keeps its stock lines when saved (" + got + ")",
                    got.size() == 1 && got.get(0).item().getItem() == Items.BREAD && got.get(0).target() == 37 && got.get(0).id() == savedStockId);
        } finally {
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private static Optional<TomeOrderCost> cost(String json) {
        return TomeOrderCost.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).result();
    }

    private static void orderCost(ServerLevel level) {
        BlockState plainTome = AMRegistry.REQUISITION_TOME.get().defaultBlockState();
        BlockState greaterTome = AMRegistry.GREATER_REQUISITION_TOME.get().defaultBlockState();
        float plain = TomeOrderCost.of(plainTome).vis(), greater = TomeOrderCost.of(greaterTome).vis();
        boolean listed = plainTome.typeHolder().getData(TomeOrderCost.DATA) != null
                && greaterTome.typeHolder().getData(TomeOrderCost.DATA) != null;
        report("each tome's order cost loads from data (" + plain + ", " + greater + ")",
                listed && plain == 0.5f && greater == 0.5f);
        TomeOrderCost two = cost("{\"vis\": 2}").orElse(TomeOrderCost.DEFAULT);
        TomeOrderCost free = cost("{\"vis\": 0}").orElse(TomeOrderCost.DEFAULT);
        report("an order cost below 0 is refused", cost("{\"vis\": -1}").isEmpty());

        BlockPos at = new BlockPos(12, 250, 4);
        float start = AuraHelper.getVis(level, at);
        AuraHelper.addVis(level, at, 20f);
        float before = AuraHelper.getVis(level, at);
        boolean paid = two.pay(level, at);
        float after = AuraHelper.getVis(level, at);
        boolean gratis = free.pay(level, at);
        float same = AuraHelper.getVis(level, at);
        report("a changed order cost takes that much vis (" + before + " -> " + after + ")",
                paid && Math.abs(before - after - 2f) < 0.01f);
        report("an order cost of 0 takes no vis (" + after + " -> " + same + ")", gratis && after == same);
        AuraHelper.drainVis(level, at, same, false);
        float empty = AuraHelper.getVis(level, at);
        boolean held = !two.pay(level, at) && !TomeOrderCost.DEFAULT.pay(level, at);
        boolean open = free.pay(level, at);
        report("a weak aura holds up a paid order, never a free one (" + empty + " vis left)",
                empty < 0.5f && held && open && AuraHelper.getVis(level, at) == empty);
        AuraHelper.addVis(level, at, start - empty);
    }

    private static void counts() {
        int[] n = {999, 1000, 3230, 9999, 57140, 999_999, 3_230_610, 12_500_000, 2_100_000_000};
        String[] want = {"999", "1k", "3.2k", "9.9k", "57k", "999k", "3.2M", "12M", "2.1B"};
        StringBuilder got = new StringBuilder();
        boolean ok = true;
        for (int i = 0; i < n.length; i++) {
            String c = ArchiveMenu.compact(n[i]);
            got.append(i == 0 ? "" : " ").append(c);
            ok &= c.equals(want[i]) && c.length() <= 4;
        }
        report("slot counts over 999 are shortened to fit one slot (" + got + ")", ok);
    }

    private static void report(String name, boolean ok) {
        Automagy.LOG.info("SELFTEST {} {}", ok ? "PASS" : "FAIL", name);
    }
}
