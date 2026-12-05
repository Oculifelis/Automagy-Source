package com.automagy.compat;

import com.automagy.AMRegistry;
import com.automagy.Automagy;
import com.automagy.archive.ArchiveMenu;
import com.automagy.archive.GreaterTomeMenu;
import com.automagy.focus.FocusCraftingMenu;
import com.automagy.golem.GolemWorkbenchBlockEntity;
import com.automagy.golem.GolemWorkbenchMenu;
import com.automagy.golem.OverseerMenu;
import com.automagy.golem.OverseerRange;
import com.automagy.menu.MachineSlot;
import com.automagy.menu.RunicListMenu;
import io.netty.buffer.Unpooled;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Self tests: every menu ends in the player's 27 + 9 plain slots, and what comes before is marked or one plain store. */
public final class SlotGroupTest {
    private SlotGroupTest() {
    }

    public static void run(ServerLevel level) {
        FakePlayer player = FakePlayerFactory.getMinecraft(level);
        Inventory inv = player.getInventory();
        ItemStack before = player.getMainHandItem();
        check("overseer", new OverseerMenu(1, inv, at(buf(level))), inv, OverseerRange.SLOTS, 0);
        check("golem workbench", new GolemWorkbenchMenu(1, inv, at(buf(level))), inv, GolemWorkbenchBlockEntity.PATTERNS * 9,
                GolemWorkbenchBlockEntity.STORAGE);
        check("requisition tome", new ArchiveMenu(1, inv, archive(level, true)), inv, 3, 0);
        check("unseen scribe", new ArchiveMenu(1, inv, archive(level, false)), inv, 0, 0);
        check("greater requisition tome", new GreaterTomeMenu(1, inv, at(buf(level))), inv, 3, 0);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AMRegistry.RUNIC_WHITELIST.get()));
        check("runic list", new RunicListMenu(1, inv, InteractionHand.MAIN_HAND), inv, 9, 0);
        player.setItemInHand(InteractionHand.MAIN_HAND, before);
        check("focus crafting", new FocusCraftingMenu(1, inv, focus(level)), inv, 1, -1);
        files();
    }

    private static RegistryFriendlyByteBuf buf(ServerLevel level) {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
    }

    private static RegistryFriendlyByteBuf focus(ServerLevel level) {
        RegistryFriendlyByteBuf buf = buf(level);
        buf.writeVarInt(0);
        return buf;
    }

    private static RegistryFriendlyByteBuf at(RegistryFriendlyByteBuf buf) {
        buf.writeBlockPos(BlockPos.ZERO);
        buf.writeVarInt(0);
        return buf;
    }

    private static RegistryFriendlyByteBuf archive(ServerLevel level, boolean tome) {
        RegistryFriendlyByteBuf buf = buf(level);
        buf.writeBoolean(tome);
        at(buf).writeVarInt(0);
        return buf;
    }

    /** store is how many plain slots share one container after the marked ones; -1 leaves that part unchecked. */
    private static void check(String name, AbstractContainerMenu menu, Inventory inv, int machine, int store) {
        int size = menu.slots.size();
        boolean player = size >= 36;
        int locked = 0;
        for (int i = 0; player && i < 36; i++) {
            Slot s = menu.getSlot(size - 36 + i);
            if (s instanceof RunicListMenu.Locked) {
                locked++;
            } else {
                player = s.getClass() == Slot.class;
            }
            player &= s.container == inv && s.getContainerSlot() == (i < 27 ? i + 9 : i - 27);
        }
        boolean marked = true;
        for (int i = 0; i < machine; i++) {
            Slot s = menu.getSlot(i);
            marked &= s instanceof MachineSlot && s.isFake() && SortCompat.SLOTS.contains(s.getClass());
        }
        boolean grouped = store < 0 || size == machine + store + 36;
        for (int i = 0; grouped && i < store; i++) {
            Slot s = menu.getSlot(machine + i);
            grouped = s.getClass() == Slot.class && s.container == menu.getSlot(machine).container && s.getContainerSlot() == i
                    && s.container != inv;
        }
        // Inventory Sorter looks up slot 40 as soon as a menu has 40 slots
        report(name + " slots sort cleanly (" + size + " slots, player " + player + ", locked " + locked + ", marked " + marked
                + ", store " + grouped + ")", player && marked && grouped && size != 40 && locked <= 1);
    }

    private static void files() {
        boolean ok = false;
        try (InputStream in = SlotGroupTest.class.getResourceAsStream("/inventoryessentials/ignores/automagia.json")) {
            String text = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
            ok = SortCompat.SLOTS.stream().allMatch(c -> text.contains('"' + c.getName() + '"'));
        } catch (java.io.IOException ex) {
            Automagy.LOG.error("ignore list unreadable", ex);
        }
        report("the Inventory Essentials ignore list names every machine slot", ok);
    }

    private static void report(String what, boolean pass) {
        Automagy.LOG.info("SELFTEST {} {}", pass ? "PASS" : "FAIL", what);
    }
}
