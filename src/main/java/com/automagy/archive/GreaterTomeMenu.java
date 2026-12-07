package com.automagy.archive;

import com.automagy.AMRegistry;
import com.automagy.menu.TomeSlots;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.anti_ad.mc.ipn.api.IPNPlayerSideOnly;
import org.jspecify.annotations.Nullable;

/**
 * The greater requisition tome's desk. The left side picks an item from the Inventarium (or the one on the cursor) and
 * an amount, then orders it crafted or locks it as a stock line. The right side lists orders, stock and what is
 * missing; the screen reads those from the block entity, which syncs them. Selection and amount change the same way
 * on both sides.
 */
@IPNPlayerSideOnly
public class GreaterTomeMenu extends AbstractContainerMenu {
    public static final int COLUMNS = 9;
    public static final int ROWS = 5;
    public static final int LEFT_Y = 20;
    public static final int ORDER = 1, STOCK = 2, SELECT_CARRIED = 3;
    public static final int MINUS = 4, PLUS = 5, MINUS_STACK = 6, PLUS_STACK = 7, MINUS_TEN = 8, PLUS_TEN = 9;
    public static final int STOCK_STEP = 1000, CANCEL_ORDER = 20000, CANCEL_STOCK = 30000, SELECT = 100000;

    private final List<ArchiveMenu.Entry> all;
    private final BlockPos pos;
    private final @Nullable GreaterRequisitionTomeBlockEntity tome;
    private int selected = -1;
    private int amount = 1;

    public GreaterTomeMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, buf.readBlockPos(), ArchiveMenu.read(buf), null, new SimpleContainer(3));
    }

    private GreaterTomeMenu(int id, Inventory inv, BlockPos pos, List<ArchiveMenu.Entry> all,
                            @Nullable GreaterRequisitionTomeBlockEntity tome, Container tomeSlots) {
        super(AMRegistry.GREATER_TOME_MENU.get(), id);
        this.pos = pos;
        this.all = new ArrayList<>(all);
        this.tome = tome;
        addSlot(new TomeSlots.Input(tomeSlots, RequisitionTomeBlockEntity.INPUT, 8, LEFT_Y + 108));
        for (int i = 1; i < 3; i++) {
            addSlot(new TomeSlots.Eye(tomeSlots, i, 8 + i * 18, LEFT_Y + 108));
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inv, col + row * 9 + 9, 8 + col * 18, LEFT_Y + 139 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inv, col, 8 + col * 18, LEFT_Y + 197));
        }
    }

    public static void open(ServerPlayer player, GreaterRequisitionTomeBlockEntity tome) {
        InventariumCoreBlockEntity core = tome.core();
        List<ArchiveMenu.Entry> all = core == null ? List.of() : ArchiveMenu.entries(core.totals());
        BlockPos pos = tome.getBlockPos();
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new GreaterTomeMenu(id, inv, pos, all, tome, tome.slots()),
                Component.translatable("block.automagia.greater_requisition_tome")), buf -> {
            buf.writeBlockPos(pos);
            ArchiveMenu.write(buf, all);
        });
    }

    public BlockPos pos() {
        return pos;
    }

    public List<ArchiveMenu.Entry> all() {
        return all;
    }

    public int selected() {
        return selected;
    }

    public ItemStack selectedItem() {
        return selected >= 0 && selected < all.size() ? all.get(selected).item() : ItemStack.EMPTY;
    }

    public int amount() {
        return amount;
    }

    /** Runs on the client (the screen calls it before sending the click) and again on the server. */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        ItemStack sel = selectedItem();
        int stackSize = sel.isEmpty() ? 64 : sel.getMaxStackSize();
        switch (id) {
            case SELECT_CARRIED -> {
                ItemStack carried = getCarried();
                if (carried.isEmpty()) {
                    return false;
                }
                selected = -1;
                for (int i = 0; i < all.size() && selected < 0; i++) {
                    if (ItemStack.isSameItemSameComponents(all.get(i).item(), carried)) {
                        selected = i;
                    }
                }
                if (selected < 0) {
                    all.add(new ArchiveMenu.Entry(carried.copyWithCount(1), 0));
                    selected = all.size() - 1;
                }
                return true;
            }
            case MINUS, PLUS, MINUS_STACK, PLUS_STACK, MINUS_TEN, PLUS_TEN -> {
                int step = switch (id) {
                    case MINUS -> -1;
                    case PLUS -> 1;
                    case MINUS_STACK -> -stackSize;
                    case PLUS_STACK -> stackSize;
                    case MINUS_TEN -> -10;
                    default -> 10;
                };
                amount = Math.max(1, Math.min(GreaterRequisitionTomeBlockEntity.MAX_AMOUNT, amount + step));
                return true;
            }
            case ORDER, STOCK -> {
                if (tome != null && !sel.isEmpty()) {
                    ItemResource res = ItemResource.of(sel);
                    say(player, id == ORDER ? tome.addOrder(res, amount) : tome.toggleStock(res, amount));
                }
                return true;
            }
            default -> {
            }
        }
        if (id >= SELECT && id < SELECT + all.size()) {
            selected = id - SELECT;
            return true;
        }
        if (id >= STOCK_STEP && id < CANCEL_ORDER) {
            int i = (id - STOCK_STEP) / 4;
            int code = (id - STOCK_STEP) % 4;
            if (tome != null && i < tome.stock().size()) {
                int size = tome.stock().get(i).item().getMaxStackSize();
                tome.stockTarget(i, switch (code) {
                    case 0 -> -1;
                    case 1 -> 1;
                    case 2 -> -size;
                    default -> size;
                });
            }
            return true;
        }
        if (id >= CANCEL_ORDER && id < CANCEL_STOCK) {
            if (tome != null) {
                tome.removeOrder(id - CANCEL_ORDER);
            }
            return true;
        }
        if (id >= CANCEL_STOCK && id < SELECT) {
            if (tome != null) {
                tome.removeStock(id - CANCEL_STOCK);
            }
            return true;
        }
        return false;
    }

    private static void say(Player player, Component message) {
        player.sendOverlayMessage(message);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        boolean moved = index < 3 ? moveItemStackTo(stack, 3, slots.size(), true) : moveItemStackTo(stack, 0, 1, false);
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }

    @Override
    public boolean stillValid(Player player) {
        if (tome != null && (tome.isRemoved() || tome.getLevel() != player.level()
                || player.level().getBlockEntity(pos) != tome)) {
            return false;
        }
        return player.level().getBlockState(pos).is(AMRegistry.GREATER_REQUISITION_TOME.get())
                && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0;
    }
}
