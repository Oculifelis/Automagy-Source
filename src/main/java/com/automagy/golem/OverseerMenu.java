package com.automagy.golem;

import com.automagy.AMRegistry;
import com.automagy.menu.MachineSlot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.anti_ad.mc.ipn.api.IPNPlayerSideOnly;

/** The overseer's three focus slots over the player's inventory; data 0 is the range, 1 the cap. */
@IPNPlayerSideOnly
public class OverseerMenu extends AbstractContainerMenu {
    public static final int SLOT_Y = 22;
    public static final int INV_Y = 88;

    private final ContainerData data;
    private final ContainerLevelAccess access;

    public OverseerMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, new SimpleContainer(OverseerRange.SLOTS), new SimpleContainerData(2), buf.readBlockPos());
    }

    public OverseerMenu(int id, Inventory inv, Container foci, ContainerData data, BlockPos pos) {
        super(AMRegistry.OVERSEER_MENU.get(), id);
        this.data = data;
        this.access = inv.player.level().isClientSide() ? ContainerLevelAccess.NULL : ContainerLevelAccess.create(inv.player.level(), pos);
        for (int i = 0; i < OverseerRange.SLOTS; i++) {
            addSlot(new Focus(foci, i, slotX(i), SLOT_Y));
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inv, col + row * 9 + 9, 8 + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inv, col, 8 + col * 18, INV_Y + 58));
        }
        addDataSlots(data);
    }

    /** Left edge of focus slot i. */
    public static int slotX(int i) {
        return 62 + i * 18;
    }

    public int range() {
        return data.get(0);
    }

    public int cap() {
        return Math.max(1, data.get(1));
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int n = OverseerRange.SLOTS;
        boolean moved = index < n ? moveItemStackTo(stack, n, slots.size(), true)
                : OverseerRange.isFocus(stack) && moveItemStackTo(stack, 0, n, false);
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, AMRegistry.OVERSEER.get());
    }

    public static final class Focus extends MachineSlot {
        Focus(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return OverseerRange.isFocus(stack);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }
}
