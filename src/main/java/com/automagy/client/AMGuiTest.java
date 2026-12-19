package com.automagy.client;

import com.automagy.AMRegistry;
import com.automagy.archive.ArchiveMenu;
import com.automagy.archive.ArchiveNodeBlockEntity;
import com.automagy.archive.ArchiveNodeBlock;
import com.automagy.archive.GreaterRequisitionTomeBlockEntity;
import com.automagy.archive.GreaterTomeMenu;
import com.automagy.archive.InventariumCoreBlockEntity;
import com.automagy.block.AmplifiedRedcrystalBlock;
import com.automagy.block.RedcrystalBlock;
import com.automagy.focus.CraftingKeyPayload;
import com.automagy.focus.FocusCrafting;
import com.automagy.golem.CongregatrixBlock;
import com.automagy.golem.CongregatrixBlockEntity;
import com.automagy.golem.GolemWorkbenchBlockEntity;
import com.automagy.golem.OverseerBlockEntity;
import com.automagy.golem.OverseerMenu;
import com.automagy.xp.MendingFontBlockEntity;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Development-only, part of {@link AMClientAutotest}: places the archive, golem and Mending Font blocks, opens their
 * screens by using the blocks, hovers and clicks the buttons, and checks what the server then holds. Each check logs
 * "AMTEST PASS name" or "AMTEST FAIL name" and each step shoots a picture. The pointer is only a pair of numbers inside
 * the game (the mouse itself is never moved).
 */
final class AMGuiTest {
    private static final Logger LOG = LogUtils.getLogger();
    static final BlockPos CORE = new BlockPos(40, -58, 0), SCRIBE = new BlockPos(45, -60, 0), CHEST = new BlockPos(44, -60, 0);
    static final BlockPos BENCH = new BlockPos(37, -60, 5), GREATER = new BlockPos(40, -60, 5), TOME = new BlockPos(43, -60, 5),
            OVERSEER = new BlockPos(46, -60, 5), FONT = new BlockPos(49, -60, 5), CONGREGATRIX = new BlockPos(52, -60, 5),
            MINDS = new BlockPos(55, -60, 5), CRYSTALS = new BlockPos(38, -60, 22);
    private static final int LEFT = 0, RIGHT = 1;

    private record Step(int delay, String name, Runnable run) {
    }

    private static final List<Step> STEPS = new ArrayList<>();
    /** How long a step waits for a server that does not tick before it runs anyway. */
    private static final int STALLED = 600;
    private static int next, waited, since = -1, passed, failed, minds;

    private AMGuiTest() {
    }

    /** Runs the next step when its delay is over; true once all have run. */
    static boolean tick(Minecraft mc) {
        if (STEPS.isEmpty()) {
            plan(mc);
        }
        if (next >= STEPS.size()) {
            return true;
        }
        Step s = STEPS.get(next);
        // the server handles the player's packets on its ticks, and may be far behind the client's: both wait out the delay
        int ticks = mc.getSingleplayerServer().getTickCount();
        if (since < 0) {
            since = ticks;
        }
        if (waited++ < s.delay || ticks - since < s.delay && waited < STALLED) {
            return false;
        }
        waited = 0;
        since = ticks;
        next++;
        try {
            s.run.run();
        } catch (Throwable t) {
            LOG.error("AMTEST FAIL {} (crashed)", s.name, t);
            failed++;
        }
        if (next < STEPS.size()) {
            return false;
        }
        LOG.info("AMTEST gui checks: {} passed, {} failed", passed, failed);
        return true;
    }

    // ---- the plan

    private static void plan(Minecraft mc) {
        step(1, "setup", () -> {
            AMClientAutotest.run(mc, List.of("time set noon", "tp @a 40.5 -60 8.2 180 25", "clear @a", "fill 34 -61 -4 66 -61 12 minecraft:stone"));
            server(mc, l -> setup(mc, l));
        });
        step(20, "link", () -> check("core forms and links its scribe and tomes", server(mc, l -> {
            if (!(l.getBlockEntity(CORE) instanceof InventariumCoreBlockEntity core) || !core.form()) {
                return false;
            }
            core.wand();
            boolean ok = true;
            for (BlockPos p : List.of(SCRIBE, GREATER, TOME)) {
                if (l.getBlockEntity(p) instanceof ArchiveNodeBlockEntity n) {
                    n.link();
                    ok &= n.core() == core;
                } else {
                    ok = false;
                }
            }
            return ok;
        })));
        step(95, "counted", () -> check("scribe counts the chest", server(mc, l -> ((InventariumCoreBlockEntity) l.getBlockEntity(CORE))
                .totals().entrySet().stream().anyMatch(e -> e.getKey().getItem() == Items.OAK_PLANKS && e.getValue() == 32))));

        greaterTome(mc);
        archive(mc);
        benchAndOverseer(mc);
        focusCrafting(mc);
        AMSortTest.plan(mc);
        blocks(mc);
    }

    private static void greaterTome(Minecraft mc) {
        hold(mc, () -> {
            ItemStack bell = new ItemStack(AMRegistry.GOLEM_LINKER.get());
            bell.set(AMRegistry.LINK.get(), GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD, BENCH));
            return bell;
        });
        step(5, "bell", () -> use(mc, GREATER));
        step(8, "bell linked", () -> check("linking bell ties the workbench to the tome", tome(mc, t -> t.bench() != null)));
        hold(mc, () -> ItemStack.EMPTY);
        open(mc, GREATER, "greater tome opens", GreaterTomeScreen.class);
        for (int i = 0; i < 3; i++) {
            int tab = i;
            step(2, "empty tab", () -> tab(mc, tab));
            step(4, "empty shot", () -> {
                check("greater tome shows tab " + tab, tabShown(mc) == tab);
                shot(mc, "tome_empty_" + TABS[tab]);
            });
        }
        step(1, "orders tab", () -> tab(mc, 0));
        step(2, "select", () -> select(mc, Items.STICK));
        step(3, "selected", () -> check("clicking a grid item selects it", menu(mc).selectedItem().is(Items.STICK)
                && serverMenu(mc, m -> m.selectedItem().is(Items.STICK))));
        hover(mc, "minus", GreaterTomeScreen.MINUS_X + 6, GreaterTomeScreen.BTN_Y + 8);
        hover(mc, "plus", GreaterTomeScreen.PLUS_X + 6, GreaterTomeScreen.BTN_Y + 8);
        hover(mc, "confirm", GreaterTomeScreen.CHECK_X + 8, GreaterTomeScreen.BTN_Y + 8);
        hover(mc, "lock", GreaterTomeScreen.LOCK_X + 8, GreaterTomeScreen.BTN_Y + 8);
        step(2, "plus", () -> buttons(mc, GreaterTomeScreen.PLUS_X + 6, 63));
        amount(mc, "plus button raises the amount to 64", 64);
        step(2, "minus", () -> buttons(mc, GreaterTomeScreen.MINUS_X + 6, 1));
        amount(mc, "minus button lowers the amount to 63", 63);
        step(2, "plus", () -> buttons(mc, GreaterTomeScreen.PLUS_X + 6, 1));
        amount(mc, "plus button raises the amount again", 64);
        step(2, "press", () -> press(mc, GreaterTomeScreen.CHECK_X + 8, GreaterTomeScreen.BTN_Y + 8, LEFT));
        step(3, "pressed", () -> shot(mc, "tome_confirm_pressed"));
        step(1, "release", () -> release(mc));
        step(6, "ordered", () -> {
            check("confirm button adds the order", tome(mc, t -> t.orders().size() == 1 && t.orders().get(0).wanted() == 64
                    && t.orders().get(0).item().getItem() == Items.STICK));
            check("the order reaches the client", clientTome(mc).orders().size() == 1);
        });
        step(2, "more orders", () -> buttons(mc, GreaterTomeScreen.CHECK_X + 8, 2));
        step(4, "select block", () -> select(mc, Items.DIAMOND_BLOCK));
        step(2, "minus", () -> buttons(mc, GreaterTomeScreen.MINUS_X + 6, 62));
        amount(mc, "minus button lowers the amount to 2", 2);
        step(2, "block order", () -> buttons(mc, GreaterTomeScreen.CHECK_X + 8, 1));
        step(6, "made", () -> {
            check("four orders listed", tome(mc, t -> t.orders().size() == 4));
            server(mc, l -> {
                GreaterRequisitionTomeBlockEntity t = (GreaterRequisitionTomeBlockEntity) l.getBlockEntity(GREATER);
                List<GreaterRequisitionTomeBlockEntity.CraftOrder> o = List.copyOf(t.orders());
                t.crafted(o.get(1).id(), 32);
                t.crafted(o.get(2).id(), 63);
                return true;
            });
        });
        step(70, "orders shot", () -> {
            check("order lines at 0, 32 and 63 of 64 on the client", clientTome(mc).orders().size() == 4
                    && clientTome(mc).orders().get(0).made() == 0 && clientTome(mc).orders().get(1).made() == 32
                    && clientTome(mc).orders().get(2).made() == 63);
            check("the uncraftable order waits", tome(mc, t -> t.waiting(t.orders().get(3).id()) != null));
            shot(mc, "tome_orders");
        });
        step(1, "cancel order", () -> click(mc, GreaterTomeScreen.RX + 30, rowY(3) + 14, RIGHT));
        step(6, "cancelled", () -> check("right click cancels an order", tome(mc, t -> t.orders().size() == 3)));
        step(1, "block order again", () -> buttons(mc, GreaterTomeScreen.CHECK_X + 8, 1));

        // stock lines: partial, full, empty
        step(4, "stock tab", () -> tab(mc, 1));
        step(2, "planks", () -> select(mc, Items.OAK_PLANKS));
        step(2, "plus", () -> buttons(mc, GreaterTomeScreen.PLUS_X + 6, 62));
        step(3, "lock", () -> buttons(mc, GreaterTomeScreen.LOCK_X + 8, 1));
        step(6, "locked", () -> check("lock button keeps 64 planks in stock", tome(mc, t -> t.stock().size() == 1
                && t.stock().get(0).target() == 64)));
        step(1, "sticks", () -> select(mc, Items.STICK));
        step(2, "minus", () -> buttons(mc, GreaterTomeScreen.MINUS_X + 6, 54));
        step(3, "lock", () -> buttons(mc, GreaterTomeScreen.LOCK_X + 8, 1));
        step(6, "locked", () -> check("lock button adds a second line", tome(mc, t -> t.stock().size() == 2)));
        hover(mc, "lock_shut", GreaterTomeScreen.LOCK_X + 8, GreaterTomeScreen.BTN_Y + 8);
        step(1, "unlock", () -> buttons(mc, GreaterTomeScreen.LOCK_X + 8, 1));
        step(6, "unlocked", () -> check("lock button again takes the line off", tome(mc, t -> t.stock().size() == 1)));
        step(1, "relock", () -> buttons(mc, GreaterTomeScreen.LOCK_X + 8, 1));
        step(4, "block", () -> select(mc, Items.DIAMOND_BLOCK));
        step(2, "minus", () -> buttons(mc, GreaterTomeScreen.MINUS_X + 6, 6));
        step(3, "lock", () -> buttons(mc, GreaterTomeScreen.LOCK_X + 8, 1));
        step(4, "take block", () -> server(mc, l -> {
            ((Container) l.getBlockEntity(CHEST)).setItem(2, ItemStack.EMPTY);
            return true;
        }));
        step(130, "stock shot", () -> {
            List<GreaterRequisitionTomeBlockEntity.Stock> s = clientTome(mc).stock();
            check("stock lines at 32 of 64, 10 of 10 and 0 of 4 on the client (" + s.stream().map(x -> x.have() + "/" + x.target()).toList() + ")",
                    s.size() == 3 && s.get(0).have() == 32 && s.get(0).target() == 64 && s.get(1).have() == 10 && s.get(1).target() == 10
                            && s.get(2).have() == 0 && s.get(2).target() == 4);
            shot(mc, "tome_stock");
        });
        hover(mc, "stock_minus", GreaterTomeScreen.SMALL_MINUS_X + 4, rowY(0) + GreaterTomeScreen.SMALL_DY + 4);
        hover(mc, "stock_plus", GreaterTomeScreen.SMALL_PLUS_X + 4, rowY(0) + GreaterTomeScreen.SMALL_DY + 4);
        step(1, "step up", () -> click(mc, GreaterTomeScreen.SMALL_PLUS_X + 4, rowY(0) + GreaterTomeScreen.SMALL_DY + 4, LEFT));
        step(6, "stepped", () -> check("plus on a stock line raises its target", tome(mc, t -> t.stock().get(0).target() == 65)));
        step(1, "step down", () -> click(mc, GreaterTomeScreen.SMALL_MINUS_X + 4, rowY(0) + GreaterTomeScreen.SMALL_DY + 4, LEFT));
        step(6, "stepped", () -> check("minus on a stock line lowers its target", tome(mc, t -> t.stock().get(0).target() == 64)));
        step(1, "missing tab", () -> tab(mc, 2));
        step(40, "missing", () -> {
            check("missing lists what the orders lack", tome(mc, t -> !t.missing().isEmpty()) && !clientTome(mc).missing().isEmpty());
            shot(mc, "tome_missing");
        });
        hover(mc, "missing_line", GreaterTomeScreen.RX + 30, GreaterTomeScreen.MISS_Y + 8);
        step(1, "stock tab", () -> tab(mc, 1));
        step(2, "cancel stock", () -> click(mc, GreaterTomeScreen.RX + 30, rowY(2) + 14, RIGHT));
        step(6, "cancelled", () -> check("right click takes a stock line off", tome(mc, t -> t.stock().size() == 2)));
        close(mc);
        // reopened: the lines are still there
        open(mc, GREATER, "greater tome opens again", GreaterTomeScreen.class);
        step(2, "kept", () -> check("orders and stock stay after closing", clientTome(mc).orders().size() == 4 && clientTome(mc).stock().size() == 2));
        close(mc);
    }

    private static void archive(Minecraft mc) {
        stand(mc, SCRIBE);
        step(5, "wait", () -> { });
        open(mc, SCRIBE, "unseen scribe opens the archive", ArchiveScreen.class);
        step(2, "scribe shot", () -> {
            check("the archive lists the chest", !((ArchiveMenu) screen(mc).getMenu()).all().isEmpty());
            shot(mc, "archive");
        });
        close(mc);
        stand(mc, TOME);
        open(mc, TOME, "requisition tome opens", ArchiveScreen.class);
        step(2, "order one", () -> click(mc, 8 + 8, 18 + 8, LEFT));
        step(4, "ordered", () -> {
            check("left click on an archive item orders one", ((ArchiveMenu) screen(mc).getMenu()).sheet(0) == 1
                    && serverPlayer(mc, p -> p.containerMenu instanceof ArchiveMenu m && m.sheet(0) == 1));
            hoverAt(mc, 8 + 8, 18 + 8);
        });
        step(5, "tome shot", () -> shot(mc, "requisition_tome"));
        step(1, "order none", () -> click(mc, 8 + 8, 18 + 8, RIGHT));
        step(4, "taken back", () -> check("right click takes it back", ((ArchiveMenu) screen(mc).getMenu()).sheet(0) == 0
                && serverPlayer(mc, p -> p.containerMenu instanceof ArchiveMenu m && m.sheet(0) == 0)));
        close(mc);
    }

    private static void benchAndOverseer(Minecraft mc) {
        stand(mc, BENCH);
        step(1, "fill bench", () -> server(mc, l -> {
            GolemWorkbenchBlockEntity b = (GolemWorkbenchBlockEntity) l.getBlockEntity(BENCH);
            b.storage().setItem(13, new ItemStack(Items.IRON_INGOT, 12));
            return true;
        }));
        open(mc, BENCH, "golem workbench opens", GolemWorkbenchScreen.class);
        step(2, "bench shot", () -> {
            check("workbench shows its storage", screen(mc).getMenu().slots.stream().anyMatch(s -> s.getItem().is(Items.IRON_INGOT)));
            shot(mc, "golem_workbench");
        });
        close(mc);

        stand(mc, OVERSEER);
        hold(mc, () -> ItemStack.EMPTY);
        step(1, "foci", () -> serverPlayer(mc, p -> {
            p.getInventory().setItem(3, new ItemStack(AMRegistry.BRASS_RANGE_FOCUS.get()));
            p.getInventory().setItem(4, new ItemStack(AMRegistry.THAUMIUM_RANGE_FOCUS.get()));
            p.getInventory().setItem(5, new ItemStack(AMRegistry.VOID_RANGE_FOCUS.get()));
            return true;
        }));
        open(mc, OVERSEER, "overseer opens", OverseerScreen.class);
        step(2, "overseer shot", () -> {
            check("overseer starts at range 16", ((OverseerMenu) screen(mc).getMenu()).range() == 16);
            shot(mc, "overseer_empty");
        });
        for (int i = 0; i < 3; i++) {
            int n = i;
            step(6, "pick up focus", () -> slot(mc, 30 + 3 + n));
            step(6, "place focus", () -> slot(mc, n));
        }
        step(12, "focused", () -> {
            int range = ((OverseerMenu) screen(mc).getMenu()).range();
            check("three foci placed by hand raise the range to 52 (" + range + ")", range == 52
                    && server(mc, l -> ((OverseerBlockEntity) l.getBlockEntity(OVERSEER)).range() == 52));
            hoverAt(mc, OverseerMenu.slotX(1) + 8, 30);
        });
        step(5, "overseer full shot", () -> shot(mc, "overseer_foci"));
        close(mc);
    }

    static ItemStack craftingWand() {
        ItemStack focus = new ItemStack(TTItems.FOCUS_3.get());
        Spells.setSpell(focus, Spell.empty().withRoot(SpellNode.of(Spell.ORIGIN).withChildren(List.of(SpellNode.of(FocusCrafting.PART)))));
        ItemStack wand = new ItemStack(TTItems.WAND.get());
        WandVisHelper.fill(wand);
        ((com.leclowndu93150.thaumaturge.api.casters.ICaster) wand.getItem()).setFocus(wand, focus);
        return wand;
    }

    private static void focusCrafting(Minecraft mc) {
        hold(mc, AMGuiTest::craftingWand);
        step(5, "craft key", () -> sendCraftKey());
        step(15, "focus crafting", () -> {
            check("crafting key opens focus crafting", mc.screen instanceof FocusCraftingScreen);
            shot(mc, "focus_crafting");
        });
        step(1, "planks", () -> serverPlayer(mc, p -> {
            for (int i = 1; i <= 9; i++) {
                if (i == 1 || i == 2 || i == 4 || i == 5) {
                    p.containerMenu.getSlot(i).set(new ItemStack(Items.OAK_PLANKS));
                }
            }
            return true;
        }));
        step(8, "result", () -> {
            check("focus crafting offers a crafting table", screen(mc).getMenu().getSlot(0).getItem().is(Items.CRAFTING_TABLE));
            shot(mc, "focus_crafting_result");
        });
        step(1, "clear grid", () -> serverPlayer(mc, p -> {
            for (int i = 1; i <= 9; i++) {
                p.containerMenu.getSlot(i).set(ItemStack.EMPTY);
            }
            return true;
        }));
        close(mc);
        hold(mc, () -> ItemStack.EMPTY);
    }

    private static void blocks(Minecraft mc) {
        step(1, "hide hud", () -> mc.options.hideGui = true);
        stand(mc, GREATER);
        step(25, "desk shot", () -> {
            checkBlock(mc, "greater tome desk", GREATER, AMRegistry.GREATER_REQUISITION_TOME.get());
            shot(mc, "desk_day");
        });
        step(1, "night", () -> AMClientAutotest.run(mc, List.of("time set midnight")));
        step(40, "desk glow", () -> shot(mc, "desk_night"));
        step(1, "noon", () -> AMClientAutotest.run(mc, List.of("time set noon")));
        stand(mc, FONT);
        step(40, "font empty", () -> {
            checkBlock(mc, "mending font", FONT, AMRegistry.MENDING_FONT.get());
            check("empty font shows no fluid", ((MendingFontBlockEntity) mc.level.getBlockEntity(FONT)).shownFill(0f) <= 0.001f);
            shot(mc, "font_empty");
        });
        step(1, "font fill", () -> check("font takes concentrate", server(mc, l -> {
            fillFont(l);
            return ((MendingFontBlockEntity) l.getBlockEntity(FONT)).fluid().getAmount() > 0;
        })));
        step(80, "font full", () -> {
            MendingFontBlockEntity f = (MendingFontBlockEntity) mc.level.getBlockEntity(FONT);
            check("full font shows its fluid to the brim on the client (" + f.shownFill(0f) + " of " + f.fillTarget() + ")",
                    f.fillTarget() == 1f && f.shownFill(0f) > 0.99f);
            shot(mc, "font_full");
        });
        // two blocks tall and its head rises above them, so from further back and nearly level
        step(1, "stand", () -> AMClientAutotest.run(mc, List.of("tp @a " + (CONGREGATRIX.getX() + 0.5) + " -60 "
                + (CONGREGATRIX.getZ() + 3.9) + " 180 5")));
        step(8, "stand", () -> { });
        step(30, "congregatrix golems", () -> tint(mc, false));
        step(1, "toggle", () -> server(mc, l -> {
            ((CongregatrixBlockEntity) l.getBlockEntity(CONGREGATRIX)).toggleMode();
            return true;
        }));
        step(10, "half way", () -> shot(mc, "congregatrix_fading"));
        step(40, "congregatrix creatures", () -> tint(mc, true));
        stand(mc, OVERSEER);
        step(30, "overseer block", () -> {
            checkBlock(mc, "overseer", OVERSEER, AMRegistry.OVERSEER.get());
            shot(mc, "overseer_block");
        });
        for (int i = 0; i < 5; i++) {
            int n = i;
            step(1, "minds", () -> AMClientAutotest.run(mc, List.of("tp @a " + (MINDS.getX() + n * 2 + 1) + " -60 8.4 180 22")));
            step(25, "minds shot", () -> shot(mc, "minds_" + n));
        }
        step(1, "minds placed", () -> {
            boolean ok = true;
            int i = 0;
            for (Block b : mindBlocks()) {
                ok &= mc.level.getBlockState(MINDS.east(i++)).is(b);
            }
            check("all " + minds + " Minds stand in the row", ok && minds > 1);
        });
        redcrystals(mc);
        step(1, "hud", () -> mc.options.hideGui = false);
    }

    private static final Direction[] CUT = {Direction.EAST, Direction.SOUTH, Direction.UP};

    private static List<RedcrystalBlock> crystalKinds() {
        return List.of(AMRegistry.REDCRYSTAL.get(), AMRegistry.REDCRYSTAL_DIM.get(), AMRegistry.REDCRYSTAL_AMP.get());
    }

    /** Where a crystal of a row stands: unpowered, unpowered and cut, powered, powered and cut. */
    private static BlockPos crystalAt(int kind, int column, boolean wall) {
        BlockPos p = CRYSTALS.east(kind * 8 + column * 2);
        return wall ? p.offset(0, 2, -1) : p;
    }

    /** Each kind of redcrystal on a floor and on a wall, unpowered and powered, whole and with two sides cut. */
    private static void redcrystals(Minecraft mc) {
        step(1, "redcrystal floor", () -> AMClientAutotest.run(mc, List.of("fill 34 -61 18 66 -61 30 minecraft:stone",
                "fill 34 -60 20 66 -56 20 minecraft:stone")));
        step(5, "redcrystals", () -> server(mc, AMGuiTest::placeCrystals));
        for (int i = 0; i < crystalKinds().size(); i++) {
            int kind = i;
            step(1, "redcrystal stand", () -> AMClientAutotest.run(mc, List.of("tp @a " + (crystalAt(kind, 0, false).getX() + 3.5)
                    + " -60 " + (CRYSTALS.getZ() + 3.8) + " 180 14")));
            step(30, "redcrystal shot", () -> {
                shot(mc, BuiltInRegistries.BLOCK.getKey(crystalKinds().get(kind)).getPath());
                for (boolean wall : new boolean[] {false, true}) {
                    checkCrystals(mc, kind, wall);
                }
            });
        }
    }

    private static boolean placeCrystals(ServerLevel l) {
        for (int kind = 0; kind < crystalKinds().size(); kind++) {
            for (int column = 0; column < 4; column++) {
                for (boolean wall : new boolean[] {false, true}) {
                    BlockPos p = crystalAt(kind, column, wall);
                    // fed from behind on the floor and from below on the wall: sides that are never cut
                    Direction feed = wall ? Direction.DOWN : Direction.NORTH;
                    if (column >= 2) {
                        set(l, p.relative(feed), Blocks.REDSTONE_BLOCK);
                    }
                    BlockState s = crystalKinds().get(kind).defaultBlockState()
                            .setValue(RedcrystalBlock.FACING, wall ? Direction.SOUTH : Direction.UP);
                    if (s.hasProperty(AmplifiedRedcrystalBlock.OUTPUT)) {
                        s = s.setValue(AmplifiedRedcrystalBlock.OUTPUT, feed.getOpposite());
                    }
                    l.setBlock(p, s, SET);
                    if (column % 2 == 1) {
                        for (Direction d : CUT) {
                            RedcrystalBlock.setLink(l, p, d, false);
                        }
                    }
                }
            }
        }
        return true;
    }

    private static void checkCrystals(Minecraft mc, int kind, boolean wall) {
        String name = BuiltInRegistries.BLOCK.getKey(crystalKinds().get(kind)).getPath() + (wall ? " on a wall" : " on a floor");
        List<List<String>> quads = new ArrayList<>();
        for (int column = 0; column < 4; column++) {
            BlockPos p = crystalAt(kind, column, wall);
            BlockState s = mc.level.getBlockState(p);
            boolean lit = column >= 2;
            boolean cut = column % 2 == 1;
            if (!s.is(crystalKinds().get(kind))) {
                check(name + " stands in column " + column, false);
                return;
            }
            boolean links = true;
            for (Direction d : Direction.values()) {
                boolean side = d.getAxis() != s.getValue(RedcrystalBlock.FACING).getAxis();
                links &= RedcrystalBlock.isLinked(s, d) == !(cut && side && List.of(CUT).contains(d));
            }
            check(name + (lit ? " is powered (" : " is unpowered (") + s.getValue(RedcrystalBlock.POWER) + ")",
                    s.getValue(RedcrystalBlock.POWER) > 0 == lit);
            check(name + (cut ? " holds its cut sides" : " holds its whole sides"), links);
            quads.add(quads(mc, p, s));
        }
        for (int lit = 0; lit <= 2; lit += 2) {
            int whole = quads.get(lit).size();
            int cut = quads.get(lit + 1).size();
            // an arm is one box of six faces
            check(name + (lit > 0 ? " powered" : " unpowered") + " loses two arms when two sides are cut (" + whole + " to " + cut
                    + " quads)", cut > 0 && whole - cut == 12);
        }
        Set<String> dark = new TreeSet<>(quads.get(0));
        Set<String> glow = new TreeSet<>(quads.get(2));
        check(name + " looks different when powered (" + dark + " and " + glow + ")", quads.get(0).size() == quads.get(2).size()
                && dark.stream().noneMatch(glow::contains));
    }

    // ---- set up

    private static final int SET = Block.UPDATE_ALL;

    private static List<Block> mindBlocks() {
        List<Block> out = new ArrayList<>();
        out.add(AMRegistry.NETHERMIND.get());
        AMRegistry.MINDS.values().forEach(b -> {
            if (!out.contains(b.get())) {
                out.add(b.get());
            }
        });
        return out;
    }

    private static boolean setup(Minecraft mc, ServerLevel l) {
        set(l, CORE.below(2), TTBlocks.AMBER_BLOCK.get());
        set(l, CORE.below(), TTBlocks.CRYSTAL_ORDO.get());
        for (Direction d : Direction.Plane.HORIZONTAL) {
            set(l, CORE.below(2).relative(d), AMRegistry.MEMORY_BLOCK.get());
        }
        for (BlockPos p : BlockPos.betweenClosed(CORE.offset(-1, 0, -1), CORE.offset(1, 0, 1))) {
            if (!p.equals(CORE)) {
                set(l, p.immutable(), Blocks.BOOKSHELF);
            }
        }
        set(l, CORE, AMRegistry.INVENTARIUM_CORE.get());
        set(l, CHEST, Blocks.CHEST);
        l.setBlock(SCRIBE, AMRegistry.UNSEEN_SCRIBE.get().defaultBlockState().setValue(ArchiveNodeBlock.Facing.FACING, Direction.EAST), SET);
        set(l, BENCH, AMRegistry.GOLEM_WORKBENCH.get());
        set(l, GREATER, AMRegistry.GREATER_REQUISITION_TOME.get());
        set(l, TOME, AMRegistry.REQUISITION_TOME.get());
        set(l, FONT, AMRegistry.MENDING_FONT.get());
        l.setBlock(OVERSEER, AMRegistry.OVERSEER.get().defaultBlockState().setValue(com.automagy.golem.OverseerBlock.LOOK, Direction.SOUTH), SET);
        BlockState obelisk = AMRegistry.CONGREGATRIX.get().defaultBlockState();
        l.setBlock(CONGREGATRIX, obelisk, SET);
        l.setBlock(CONGREGATRIX.above(), obelisk.setValue(CongregatrixBlock.HALF, DoubleBlockHalf.UPPER), SET);
        int i = 0;
        for (Block b : mindBlocks()) {
            set(l, MINDS.east(i++), b);
        }
        minds = i;
        Container chest = (Container) l.getBlockEntity(CHEST);
        chest.setItem(0, new ItemStack(Items.OAK_PLANKS, 32));
        chest.setItem(1, new ItemStack(Items.STICK, 10));
        chest.setItem(2, new ItemStack(Items.DIAMOND_BLOCK, 1));
        for (BlockPos p : List.of(CORE, SCRIBE, GREATER)) {
            AuraHelper.addVis(l, p, 100f);
        }
        return true;
    }

    /** Placed facing south, where the player stands, if the block turns at all. */
    private static void set(ServerLevel l, BlockPos p, Block b) {
        BlockState s = b.defaultBlockState();
        if (s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            s = s.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
        }
        l.setBlock(p, s, SET);
    }

    // ---- steps

    static void step(int delay, String name, Runnable run) {
        STEPS.add(new Step(delay, name, run));
    }

    static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            LOG.info("AMTEST PASS {}", name);
        } else {
            failed++;
            LOG.error("AMTEST FAIL {}", name);
        }
    }

    private static void shot(Minecraft mc, String view) {
        AMClientAutotest.shot(mc, view);
    }

    static void stand(Minecraft mc, BlockPos p) {
        step(1, "stand", () -> AMClientAutotest.run(mc, List.of("tp @a " + (p.getX() + 0.5) + " -60 " + (p.getZ() + 2.6) + " 180 28")));
        step(8, "stand", () -> { });
    }

    static void hold(Minecraft mc, java.util.function.Supplier<ItemStack> stack) {
        step(1, "hold", () -> serverPlayer(mc, p -> {
            p.getInventory().clearContent();
            p.getInventory().setItem(0, stack.get());
            return true;
        }));
        step(6, "hold", () -> { });
    }

    /** Uses the block with the held item, as a right click would, and checks the screen that comes up. */
    static void open(Minecraft mc, BlockPos p, String name, Class<?> screen) {
        step(2, name, () -> use(mc, p));
        step(12, name, () -> {
            check(name, screen.isInstance(mc.screen));
            hoverAt(mc, -20, -20);
        });
    }

    static void close(Minecraft mc) {
        step(2, "close", () -> {
            if (mc.screen != null) {
                mc.player.closeContainer();
            }
        });
        step(5, "closed", () -> check("screen closes", mc.screen == null));
    }

    private static void hover(Minecraft mc, String name, int x, int y) {
        step(1, "hover", () -> hoverAt(mc, x, y));
        step(5, "hover shot", () -> {
            shot(mc, "tome_hover_" + name);
            hoverAt(mc, -20, -20);
        });
    }

    private static void amount(Minecraft mc, String name, int want) {
        step(4, name, () -> check(name, menu(mc).amount() == want && serverMenu(mc, m -> m.amount() == want)));
    }

    private static void tint(Minecraft mc, boolean creatures) {
        checkBlock(mc, "congregatrix", CONGREGATRIX, AMRegistry.CONGREGATRIX.get());
        CongregatrixBlockEntity be = (CongregatrixBlockEntity) mc.level.getBlockEntity(CONGREGATRIX);
        int tint = CongregatrixRenderer.modeTint(be.modeMix(0f)) & 0xFFFFFF;
        check("congregatrix tint for " + (creatures ? "creatures" : "golems") + " (" + Integer.toHexString(tint) + ")",
                be.callsMobs() == creatures && tint == (creatures ? CongregatrixRenderer.CREATURE_TINT : CongregatrixRenderer.GOLEM_TINT));
        shot(mc, creatures ? "congregatrix_creatures" : "congregatrix_golems");
    }

    private static void checkBlock(Minecraft mc, String name, BlockPos p, Block b) {
        check(name + " stands on the client (" + BuiltInRegistries.BLOCK.getKey(b) + ")", mc.level.getBlockState(p).is(b));
    }

    // ---- the server's side

    static <T> T server(Minecraft mc, Function<ServerLevel, T> f) {
        var server = mc.getSingleplayerServer();
        return server.submit(() -> f.apply(server.overworld())).join();
    }

    static <T> T serverPlayer(Minecraft mc, Function<ServerPlayer, T> f) {
        var server = mc.getSingleplayerServer();
        return server.submit(() -> f.apply(server.getPlayerList().getPlayers().get(0))).join();
    }

    private static boolean serverMenu(Minecraft mc, Function<GreaterTomeMenu, Boolean> f) {
        return serverPlayer(mc, p -> p.containerMenu instanceof GreaterTomeMenu m && f.apply(m));
    }

    private static boolean tome(Minecraft mc, Function<GreaterRequisitionTomeBlockEntity, Boolean> f) {
        return server(mc, l -> l.getBlockEntity(GREATER) instanceof GreaterRequisitionTomeBlockEntity t && f.apply(t));
    }

    private static GreaterRequisitionTomeBlockEntity clientTome(Minecraft mc) {
        BlockEntity be = mc.level.getBlockEntity(GREATER);
        return (GreaterRequisitionTomeBlockEntity) be;
    }

    // ---- the player's side

    private static void use(Minecraft mc, BlockPos p) {
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(p).add(0, 0, 0.5), Direction.SOUTH, p, false));
    }

    static AbstractContainerScreen<?> screen(Minecraft mc) {
        return (AbstractContainerScreen<?>) mc.screen;
    }

    private static GreaterTomeMenu menu(Minecraft mc) {
        return (GreaterTomeMenu) screen(mc).getMenu();
    }

    private static final String[] TABS = {"orders", "stock", "missing"};

    private static void tab(Minecraft mc, int tab) {
        click(mc, GreaterTomeScreen.TAB_X + tab * GreaterTomeScreen.TAB_STEP + GreaterTomeScreen.TAB_W / 2, 11, LEFT);
    }

    private static int tabShown(Minecraft mc) {
        try {
            Field f = GreaterTomeScreen.class.getDeclaredField("tab");
            f.setAccessible(true);
            return f.getInt(mc.screen);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static int rowY(int line) {
        return GreaterTomeScreen.ROW_Y + line * GreaterTomeScreen.ROW_H;
    }

    private static void select(Minecraft mc, Item item) {
        List<ArchiveMenu.Entry> all = menu(mc).all();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).item().is(item)) {
                click(mc, GreaterTomeScreen.GRID_X + (i % GreaterTomeMenu.COLUMNS) * 18 + 8,
                        GreaterTomeScreen.GRID_Y + (i / GreaterTomeMenu.COLUMNS) * 18 + 8, LEFT);
                return;
            }
        }
        throw new IllegalStateException("not in the grid: " + item);
    }

    /** Clicks one of the buttons under the grid so many times. */
    private static void buttons(Minecraft mc, int x, int times) {
        for (int i = 0; i < times; i++) {
            click(mc, x, GreaterTomeScreen.BTN_Y + 8, LEFT);
        }
    }

    private static void slot(Minecraft mc, int index) {
        Slot s = screen(mc).getMenu().getSlot(index);
        hoverAt(mc, s.x + 8, s.y + 8);
        click(mc, s.x + 8, s.y + 8, LEFT);
    }

    private static void click(Minecraft mc, int x, int y, int button) {
        press(mc, x, y, button);
        up(mc, x, y, button);
    }

    private static void release(Minecraft mc) {
        up(mc, GreaterTomeScreen.CHECK_X + 8, GreaterTomeScreen.BTN_Y + 8, LEFT);
    }

    static double gx(Minecraft mc, int x) {
        return screen(mc).getGuiLeft() + x + 0.5;
    }

    static double gy(Minecraft mc, int y) {
        return screen(mc).getGuiTop() + y + 0.5;
    }

    /** Tells the game where its pointer is, in the open screen's own pixels; the real mouse stays where it is. */
    static void hoverAt(Minecraft mc, int x, int y) {
        if (!(mc.screen instanceof AbstractContainerScreen<?>)) {
            return;
        }
        var w = mc.getWindow();
        pointer(mc, "xpos", gx(mc, x) * w.getScreenWidth() / w.getGuiScaledWidth());
        pointer(mc, "ypos", gy(mc, y) * w.getScreenHeight() / w.getGuiScaledHeight());
    }

    private static void pointer(Minecraft mc, String field, double value) {
        try {
            Field f = MouseHandler.class.getDeclaredField(field);
            f.setAccessible(true);
            f.setDouble(mc.mouseHandler, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- what differs between the game versions

    private static net.minecraft.client.input.MouseButtonEvent button(Minecraft mc, int x, int y, int button) {
        return new net.minecraft.client.input.MouseButtonEvent(gx(mc, x), gy(mc, y), new net.minecraft.client.input.MouseButtonInfo(button, 0));
    }

    private static void press(Minecraft mc, int x, int y, int button) {
        mc.screen.mouseClicked(button(mc, x, y, button), false);
    }

    private static void up(Minecraft mc, int x, int y, int button) {
        mc.screen.mouseReleased(button(mc, x, y, button));
    }

    static void sendCraftKey() {
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(CraftingKeyPayload.INSTANCE);
    }

    private static void fillFont(ServerLevel l) {
        MendingFontBlockEntity f = (MendingFontBlockEntity) l.getBlockEntity(FONT);
        try (var tx = net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
            f.tank().insert(net.neoforged.neoforge.transfer.fluid.FluidResource.of(AMRegistry.CONCENTRATE.get()), 1_000_000, tx);
            tx.commit();
        }
    }

    /** The texture of every quad drawn for the state. */
    private static List<String> quads(Minecraft mc, BlockPos p, BlockState s) {
        List<net.minecraft.client.renderer.block.dispatch.BlockStateModelPart> parts = new ArrayList<>();
        mc.getModelManager().getBlockStateModelSet().get(s).collectParts(mc.level, p, s, net.minecraft.util.RandomSource.create(0L), parts);
        List<Direction> sides = new ArrayList<>(List.of(Direction.values()));
        sides.add(null);
        List<String> out = new ArrayList<>();
        for (var part : parts) {
            for (Direction d : sides) {
                part.getQuads(d).forEach(q -> out.add(q.materialInfo().sprite().contents().name().toString()));
            }
        }
        return out;
    }
}
