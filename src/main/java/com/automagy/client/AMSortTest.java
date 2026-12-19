package com.automagy.client;

import com.automagy.AMRegistry;
import com.automagy.golem.GolemWorkbenchBlockEntity;
import com.automagy.menu.MachineSlot;
import com.automagy.menu.TomeSlots;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

/**
 * Development-only, part of {@link AMGuiTest}: opens every screen with mixed stacks in it and does what sorting mods
 * listen for (middle click, wheel, their own keys and buttons, dragging) over the player's slots, the stores, the machine
 * slots and the ghosts. No item is lost or doubled, no ghost changes, and sorting never touches a machine's own slots.
 * Runs without such mods too.
 */
final class AMSortTest {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String[] SORTERS = {"inventorysorter", "invtweaks", "inventoryessentials"};
    private static final String[] MODS = {"inventorysorter", "invtweaks", "inventoryessentials", "mousetweaks", "inventoryprofilesnext"};
    private static final String[] MOVES = {"singleTransfer", "bulkTransferByType", "bulkTransferSingle", "bulkTransferAll", "dragTransfer",
            "restockInventory", "restockContainer", "dumpToContainer"};
    private static final int RELEASE = 0, PRESS = 1, MIDDLE = 2;
    private static final Item[] MIX = {Items.DIRT, Items.COBBLESTONE, Items.STONE, Items.DIRT, Items.COAL, Items.COBBLESTONE, Items.BREAD};

    private static Map<String, Integer> before;
    private static List<String> ghosts, machine;
    private static String arrangement;
    private static int inputs;
    private static final List<String> SORTED = new ArrayList<>();
    private static final List<String> BAD = new ArrayList<>();

    private AMSortTest() {
    }

    static void plan(Minecraft mc) {
        AMGuiTest.step(1, "sorting", () -> {
            AMClientAutotest.run(mc, List.of("gamemode survival @a", "difficulty peaceful"));
            LOG.info("AMTEST INFO sorting mods here: {}", Arrays.stream(MODS).filter(ModList.get()::isLoaded).toList());
        });
        block(mc, "greater tome", AMGuiTest.GREATER, GreaterTomeScreen.class);
        block(mc, "archive", AMGuiTest.SCRIBE, ArchiveScreen.class);
        block(mc, "requisition tome", AMGuiTest.TOME, ArchiveScreen.class);
        AMGuiTest.step(1, "pattern", () -> AMGuiTest.server(mc, l -> {
            GolemWorkbenchBlockEntity b = (GolemWorkbenchBlockEntity) l.getBlockEntity(AMGuiTest.BENCH);
            b.patterns().setItem(0, new ItemStack(Items.STICK));
            for (int i = 0; i < 9; i++) {
                b.storage().setItem(i * 2, new ItemStack(MIX[i % MIX.length], 2 + i));
            }
            return true;
        }));
        block(mc, "workbench", AMGuiTest.BENCH, GolemWorkbenchScreen.class);
        block(mc, "overseer", AMGuiTest.OVERSEER, OverseerScreen.class);

        AMGuiTest.stand(mc, AMGuiTest.BENCH);
        AMGuiTest.hold(mc, AMGuiTest::craftingWand);
        mix(mc);
        AMGuiTest.step(1, "craft key", AMGuiTest::sendCraftKey);
        AMGuiTest.step(15, "grid", () -> AMGuiTest.serverPlayer(mc, p -> {
            for (int i = 1; i <= 4; i++) {
                p.containerMenu.getSlot(i * 2).set(new ItemStack(MIX[i], 1));
            }
            return true;
        }));
        inputs(mc, "focus crafting", FocusCraftingScreen.class);

        AMGuiTest.hold(mc, () -> new ItemStack(AMRegistry.RUNIC_WHITELIST.get()));
        mix(mc);
        AMGuiTest.step(2, "list", () -> mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND));
        AMGuiTest.step(12, "list entry", () -> {
            // a shift click writes the stack on the list
            Slot s = AMGuiTest.screen(mc).getMenu().slots.stream().filter(x -> x.getItem().is(Items.COAL)).findFirst().orElseThrow();
            shiftClick(mc, s);
        });
        inputs(mc, "runic list", RunicListScreen.class);

        AMGuiTest.step(1, "sorted", () -> {
            boolean sorter = Arrays.stream(SORTERS).anyMatch(ModList.get()::isLoaded);
            AMGuiTest.check("sorting: " + (sorter ? "a sorting mod sorted something" : "nothing sorts without a sorting mod"),
                    SORTED.isEmpty() != sorter);
        });
        AMGuiTest.hold(mc, () -> ItemStack.EMPTY);
        AMGuiTest.step(1, "creative", () -> AMClientAutotest.run(mc, List.of("gamemode creative @a", "clear @a")));
    }

    private static void block(Minecraft mc, String name, BlockPos p, Class<?> screen) {
        AMGuiTest.stand(mc, p);
        AMGuiTest.hold(mc, () -> ItemStack.EMPTY);
        mix(mc);
        AMGuiTest.open(mc, p, "sorting: " + name + " opens", screen);
        AMGuiTest.step(1, "eyes", () -> AMGuiTest.serverPlayer(mc, pl -> {
            pl.containerMenu.slots.stream().filter(s -> s instanceof TomeSlots.Eye && !s.hasItem())
                    .forEach(s -> s.set(new ItemStack(AMRegistry.CRYSTALLINE_EYE.get())));
            return true;
        }));
        inputs(mc, name, screen);
    }

    /** Part stacks all over the player's inventory, the first hotbar slot left as it is. */
    private static void mix(Minecraft mc) {
        AMGuiTest.step(1, "mix", () -> AMGuiTest.serverPlayer(mc, p -> {
            for (int i = 1; i < 36; i += 2) {
                p.getInventory().setItem(i, new ItemStack(MIX[i % MIX.length], 1 + i % 9));
            }
            return true;
        }));
        AMGuiTest.step(6, "mix", () -> { });
    }

    // ---- inputs

    private static void inputs(Minecraft mc, String name, Class<?> screen) {
        AMGuiTest.step(8, "before", () -> {
            before = AMGuiTest.serverPlayer(mc, AMSortTest::items);
            ghosts = AMGuiTest.serverPlayer(mc, AMSortTest::ghosts);
            inputs = 0;
            BAD.clear();
        });
        List<Predicate<Slot>> over = List.of(s -> s.container instanceof Inventory && s.getContainerSlot() >= 9 && s.hasItem(),
                s -> s.container instanceof Inventory && s.getContainerSlot() < 9 && s.hasItem() && !(s instanceof MachineSlot),
                s -> !(s.container instanceof Inventory) && !(s instanceof MachineSlot) && s.hasItem(),
                s -> s instanceof MachineSlot m && !m.virtual(), s -> s instanceof MachineSlot m && m.virtual());
        String[] names = {"inventory", "hotbar", "store", "machine slot", "ghost"};
        for (int i = 0; i < over.size(); i++) {
            Predicate<Slot> here = over.get(i);
            String at = names[i];
            // sorting leaves the machine's own slots alone wherever the pointer is
            step(mc, screen, here, "middle click over " + at, true, s -> {
                mouse(mc, MIDDLE, PRESS);
                mouse(mc, MIDDLE, RELEASE);
            });
            step(mc, screen, here, "sorting keys over " + at, true, s -> keys(mc));
            step(mc, screen, here, "sort over " + at, true, s -> essentials(mc, "sort", s));
            if (i == 0) {
                step(mc, screen, here, "sort buttons", true, s -> widgets(mc));
            }
            // moving: a machine slot may give or take, nothing is lost
            step(mc, screen, here, "wheel up over " + at, false, s -> wheel(mc, 1));
            step(mc, screen, here, "wheel down over " + at, false, s -> wheel(mc, -1));
            step(mc, screen, here, "wheel back over " + at, false, s -> wheel(mc, 1));
            for (int button = 0; button < 2 && i < 3; button++) {
                drag(mc, screen, here, at, button);
            }
            for (String move : MOVES) {
                if (ModList.get().isLoaded("inventoryessentials")) {
                    step(mc, screen, here, move + " over " + at, false, s -> essentials(mc, move, s));
                }
            }
        }
        AMGuiTest.step(6, "after", () -> {
            look(mc, "the end", false);
            AMGuiTest.check("sorting: " + name + " keeps every item, ghost and machine slot through " + inputs + " inputs " + BAD,
                    inputs > 0 && BAD.isEmpty() && screen.isInstance(mc.screen));
        });
        AMGuiTest.close(mc);
    }

    private static void drag(Minecraft mc, Class<?> screen, Predicate<Slot> here, String at, int button) {
        step(mc, screen, here, (button == 0 ? "left" : "right") + " drag over " + at, false, s -> mouse(mc, button, PRESS));
        for (int i = 0; i < 3; i++) {
            int n = i;
            AMGuiTest.step(2, "drag", () -> {
                if (screen.isInstance(mc.screen)) {
                    Slot s = AMGuiTest.screen(mc).getMenu().slots.stream().filter(x -> x.container instanceof Inventory
                            && x.getContainerSlot() >= 9 && !(x instanceof MachineSlot)).toList().get(4 + n);
                    AMGuiTest.hoverAt(mc, s.x + 8, s.y + 8);
                    dragTo(mc, AMGuiTest.gx(mc, s.x + 8), AMGuiTest.gy(mc, s.y + 8), button, 18, 0);
                }
            });
        }
        AMGuiTest.step(2, "drop", () -> {
            if (screen.isInstance(mc.screen)) {
                mouse(mc, button, RELEASE);
            }
        });
        step(mc, screen, s -> s.container instanceof Inventory && !s.hasItem() && !(s instanceof MachineSlot), "put down", false, s -> {
            if (!AMGuiTest.screen(mc).getMenu().getCarried().isEmpty()) {
                mouse(mc, 0, PRESS);
                mouse(mc, 0, RELEASE);
            }
        });
    }

    /** Moves the pointer over the first slot that fits, gives the input and looks; skipped where no slot fits. */
    private static void step(Minecraft mc, Class<?> screen, Predicate<Slot> here, String what, boolean sorts, Consumer<Slot> input) {
        Slot[] at = new Slot[1];
        AMGuiTest.step(0, "point", () -> {
            at[0] = screen.isInstance(mc.screen) ? AMGuiTest.screen(mc).getMenu().slots.stream().filter(Slot::isActive).filter(here)
                    .findFirst().orElse(null) : null;
            if (at[0] != null) {
                AMGuiTest.hoverAt(mc, at[0].x + 8, at[0].y + 8);
            }
        });
        AMGuiTest.step(1, what, () -> {
            if (at[0] != null && screen.isInstance(mc.screen)) {
                machine = AMGuiTest.serverPlayer(mc, AMSortTest::machine);
                arrangement = AMGuiTest.serverPlayer(mc, AMSortTest::rest);
                inputs++;
                input.accept(at[0]);
            }
        });
        AMGuiTest.step(2, what, () -> {
            if (at[0] != null) {
                look(mc, what, sorts);
            }
        });
    }

    private static void look(Minecraft mc, String what, boolean sorts) {
        Map<String, Integer> now = AMGuiTest.serverPlayer(mc, AMSortTest::items);
        if (!now.equals(before)) {
            BAD.add(what + ": items " + before + " became " + now);
            before = now;
        }
        List<String> g = AMGuiTest.serverPlayer(mc, AMSortTest::ghosts);
        if (!g.equals(ghosts)) {
            // moving a stack is a shift click: towards a list it writes the stack down, on a ghost it wipes the ghost
            boolean written = !sorts && (mc.screen instanceof RunicListScreen || what.endsWith("ghost")) && Arrays.stream(MOVES).anyMatch(what::startsWith);
            if (!written) {
                BAD.add(what + ": ghosts " + ghosts + " became " + g);
            }
            ghosts = g;
        }
        if (sorts) {
            List<String> m = AMGuiTest.serverPlayer(mc, AMSortTest::machine);
            if (!m.equals(machine)) {
                BAD.add(what + ": machine slots " + machine + " became " + m);
            }
            String rest = AMGuiTest.serverPlayer(mc, AMSortTest::rest);
            if (!arrangement.equals(rest)) {
                SORTED.add(what + " in " + mc.screen);
                LOG.info("AMTEST INFO {}: {} became {}", SORTED.getLast(), arrangement, rest);
            }
        }
    }

    /** Everything there is: the menu's real slots, the pointer, the archive's chest and the ground. */
    private static Map<String, Integer> items(ServerPlayer p) {
        Map<String, Integer> out = new TreeMap<>();
        p.containerMenu.slots.stream().filter(s -> !(s instanceof MachineSlot m && m.virtual())).forEach(s -> add(out, s.getItem()));
        add(out, p.containerMenu.getCarried());
        if (p.level().getBlockEntity(AMGuiTest.CHEST) instanceof Container c) {
            for (int i = 0; i < c.getContainerSize(); i++) {
                add(out, c.getItem(i));
            }
        }
        p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(12)).forEach(e -> add(out, e.getItem()));
        return out;
    }

    private static void add(Map<String, Integer> out, ItemStack s) {
        if (!s.isEmpty()) {
            out.merge(BuiltInRegistries.ITEM.getKey(s.getItem()).getPath(), s.getCount(), Integer::sum);
        }
    }

    private static List<String> held(ServerPlayer p, Predicate<Slot> which) {
        return p.containerMenu.slots.stream().filter(which).map(s -> s.getItem().toString()).toList();
    }

    private static List<String> ghosts(ServerPlayer p) {
        return held(p, s -> s instanceof MachineSlot m && m.virtual());
    }

    private static List<String> machine(ServerPlayer p) {
        return held(p, s -> s instanceof MachineSlot m && !m.virtual());
    }

    private static String rest(ServerPlayer p) {
        return held(p, s -> !(s instanceof MachineSlot)).toString();
    }

    // ---- what sorting mods listen for

    /** Presses every key and button the sorting mods have bound. */
    private static void keys(Minecraft mc) {
        for (KeyMapping k : mc.options.keyMappings) {
            String name = k.getName().toLowerCase(java.util.Locale.ROOT);
            int code = k.getKey().getValue();
            // left and right clicks are the game's own without the modifiers those keys ask for
            if (name.contains("drop") || k.isUnbound() || code < 2 || Arrays.stream(MODS).noneMatch(name::contains)
                    || !(mc.screen instanceof AbstractContainerScreen<?>)) {
                continue;
            }
            if (code < 8) {
                mouse(mc, code, PRESS);
                mouse(mc, code, RELEASE);
            } else {
                key(mc, code, PRESS);
                key(mc, code, RELEASE);
            }
        }
    }

    /** Clicks every button a sorting mod put on the screen. */
    private static void widgets(Minecraft mc) {
        for (var child : List.copyOf(mc.screen.children())) {
            if (child instanceof AbstractWidget w && child.getClass().getName().startsWith("invtweaks")) {
                press(mc, w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0);
            }
        }
    }

    private static void essentials(Minecraft mc, String name, Slot slot) {
        if (!ModList.get().isLoaded("inventoryessentials")) {
            return;
        }
        try {
            Object controls = Class.forName("net.blay09.mods.inventoryessentials.client.InventoryEssentialsClient")
                    .getMethod("getInventoryControls", Screen.class).invoke(null, mc.screen);
            for (Method m : Class.forName("net.blay09.mods.inventoryessentials.client.InventoryControls").getMethods()) {
                if (m.getName().equals(name)) {
                    if (m.getParameterCount() == 1) {
                        m.invoke(controls, mc.screen);
                    } else {
                        m.invoke(controls, mc.screen, slot);
                    }
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void handler(String name, Object target, Class<?>[] types, Object... args) {
        try {
            Method m = target.getClass().getDeclaredMethod(name, types);
            m.setAccessible(true);
            m.invoke(target, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- what differs between the game versions

    private static void shiftClick(Minecraft mc, Slot s) {
        mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, s.index, 0,
                net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, mc.player);
    }

    private static void mouse(Minecraft mc, int button, int action) {
        var info = new net.minecraft.client.input.MouseButtonInfo(button, 0);
        handler("onButton", mc.mouseHandler, new Class<?>[] {long.class, info.getClass(), int.class}, mc.getWindow().handle(), info, action);
    }

    private static void wheel(Minecraft mc, double by) {
        handler("onScroll", mc.mouseHandler, new Class<?>[] {long.class, double.class, double.class}, mc.getWindow().handle(), 0d, by);
    }

    private static void key(Minecraft mc, int key, int action) {
        var event = new net.minecraft.client.input.KeyEvent(key, 0, 0);
        handler("keyPress", mc.keyboardHandler, new Class<?>[] {long.class, int.class, event.getClass()}, mc.getWindow().handle(), action, event);
    }

    private static void press(Minecraft mc, double x, double y) {
        var e = new net.minecraft.client.input.MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(0, 0));
        mc.screen.mouseClicked(e, false);
        mc.screen.mouseReleased(e);
    }

    private static void dragTo(Minecraft mc, double x, double y, int button, double dx, double dy) {
        var e = new net.minecraft.client.input.MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(button, 0));
        if (!net.neoforged.neoforge.client.ClientHooks.onScreenMouseDragPre(mc.screen, e, dx, dy) && !mc.screen.mouseDragged(e, dx, dy)) {
            net.neoforged.neoforge.client.ClientHooks.onScreenMouseDragPost(mc.screen, e, dx, dy);
        }
    }
}
