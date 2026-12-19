package com.automagy.focus;

import com.automagy.AMRegistry;
import com.automagy.menu.MachineSlot;
import com.automagy.menu.RunicListMenu;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.casters.ICaster;
import com.leclowndu93150.thaumaturge.api.recipe.ArcaneCraftingTransaction;
import com.leclowndu93150.thaumaturge.api.recipe.ArcaneWorkbenchContext;
import com.leclowndu93150.thaumaturge.api.recipe.IArcaneCraftingStore;
import com.leclowndu93150.thaumaturge.content.recipe.workbench.ArcaneCraftingInput;
import com.leclowndu93150.thaumaturge.content.workbench.InventoryArcaneWorkbench;
import com.leclowndu93150.thaumaturge.content.workbench.MenuArcaneWorkbench;
import com.leclowndu93150.thaumaturge.content.workbench.SlotCrystalEssentia;
import com.leclowndu93150.thaumaturge.content.workbench.WorkbenchCraftingStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import com.leclowndu93150.thaumaturge.api.transaction.Transaction;
import org.anti_ad.mc.ipn.api.IPNPlayerSideOnly;

/**
 * The crafting focus's grid: Thaumaturge's arcane workbench layout (3x3 grid, six crystal slots) with no wand slot, since
 * the caster that opened it pays. Crafts go through Thaumaturge's own virtual workbench, so every arcane recipe, its
 * research gate and its vis and crystal costs work as at a placed workbench.
 */
@IPNPlayerSideOnly
public class FocusCraftingMenu extends AbstractContainerMenu {
    static final int RESULT = 0;
    private static final int GRID_END = 1 + InventoryArcaneWorkbench.CRAFTING_SLOTS + InventoryArcaneWorkbench.CRYSTAL_SLOTS;
    private static final int WAND = InventoryArcaneWorkbench.WAND_SLOT;

    private final InventoryArcaneWorkbench grid = new InventoryArcaneWorkbench();
    private final ResultContainer result = new ResultContainer();
    private final Player player;
    private final int casterSlot;
    private final float craftVis;
    private final FocusCrafting.Upgrades upgrades;
    private final DataSlot visLow = DataSlot.standalone();
    private boolean updating;
    private boolean resultArcane;

    public FocusCraftingMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, buf.readVarInt(), 0f, FocusCrafting.Upgrades.NONE);
    }

    FocusCraftingMenu(int id, Inventory inv, int casterSlot, float craftVis, FocusCrafting.Upgrades upgrades) {
        super(AMRegistry.FOCUS_CRAFTING_MENU.get(), id);
        this.player = inv.player;
        this.casterSlot = casterSlot;
        this.craftVis = craftVis;
        this.upgrades = upgrades;
        addSlot(new Result(result, 0, 160, 64));
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                addSlot(new Slot(grid, col + row * 3, 41 + col * 23, 41 + row * 23));
            }
        }
        for (int i = 0; i < MenuArcaneWorkbench.PRIMAL_ORDER.size(); i++) {
            addSlot(new SlotCrystalEssentia(grid, InventoryArcaneWorkbench.CRAFTING_SLOTS + i, MenuArcaneWorkbench.CRYSTAL_X[i],
                    MenuArcaneWorkbench.CRYSTAL_Y[i], MenuArcaneWorkbench.PRIMAL_ORDER.get(i)));
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(held(inv, col + row * 9 + 9, 16 + col * 18, 151 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(held(inv, col, 16 + col * 18, 209));
        }
        addDataSlot(visLow);
        if (!player.level().isClientSide()) {
            restoreStored();
            grid.addChangedListener(this::updateResult);
            updateResult();
        }
    }

    /** A slot of the player's, locked when it holds the caster. */
    private Slot held(Inventory inv, int index, int x, int y) {
        return index == casterSlot ? new RunicListMenu.Locked(inv, index, x, y) : new Slot(inv, index, x, y);
    }

    public boolean visLow() {
        return visLow.get() != 0;
    }

    private ItemStack caster() {
        return player.getInventory().getItem(casterSlot);
    }

    private ItemStack focus() {
        ItemStack caster = caster();
        return caster.getItem() instanceof ICaster c ? c.getFocusStack(caster) : ItemStack.EMPTY;
    }

    private ArcaneWorkbenchContext context(ServerPlayer sp) {
        return ArcaneWorkbenchContext.virtual(sp, sp.getUUID(), sp.getUUID());
    }

    private void updateResult() {
        if (updating || !(player instanceof ServerPlayer sp)) {
            return;
        }
        updating = true;
        try {
            grid.setItem(WAND, caster().copy());
            ItemStack out = ItemStack.EMPTY;
            boolean low = false;
            resultArcane = false;
            ArcaneCraftingTransaction.Result arcane = ArcaneCraftingTransaction.preview(context(sp), sp, grid.asArcaneCraftInput());
            if (arcane.successful()) {
                resultArcane = true;
                if (surcharge() && !canPaySurcharge(sp, arcane.cost())) {
                    low = true;
                } else {
                    out = arcane.output();
                }
            } else {
                out = vanilla(sp).map(r -> r.value().assemble(grid.asCraftInput(), sp.registryAccess())).orElse(ItemStack.EMPTY);
            }
            result.setItem(0, out);
            visLow.set(low ? 1 : 0);
        } finally {
            grid.setItem(WAND, ItemStack.EMPTY);
            updating = false;
        }
    }

    private boolean canPaySurcharge(ServerPlayer sp, com.leclowndu93150.thaumaturge.api.recipe.ArcaneCraftCost cost) {
        if (cost.paidFromWand()) {
            ItemStack trial = caster().copy();
            if (!(trial.getItem() instanceof ICaster c) || !c.consumeVis(trial, sp, craftVis, true, false)) {
                return false;
            }
            grid.setItem(WAND, trial);
            return ArcaneCraftingTransaction.preview(context(sp), sp, grid.asArcaneCraftInput()).successful();
        }
        if (!(caster().getItem() instanceof ICaster c)) {
            return false;
        }
        float mod = c.getConsumptionModifier(caster(), sp, true);
        float total = (mod > 0 ? cost.auraVis() / mod : 0) + craftVis;
        return c.consumeVis(caster(), sp, total, true, true);
    }

    private boolean surcharge() {
        return !upgrades.gratis() && craftVis > 0 && caster().getItem() instanceof ICaster;
    }

    private Optional<RecipeHolder<CraftingRecipe>> vanilla(ServerPlayer sp) {
        return sp.level().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid.asCraftInput(), sp.level());
    }

    /** One craft, consuming the grid; empty if nothing could be made. */
    private ItemStack craft(ServerPlayer sp) {
        if (result.getItem(0).isEmpty() || !(caster().getItem() instanceof ICaster caster)) {
            return ItemStack.EMPTY;
        }
        updating = true;
        ItemStack out = ItemStack.EMPTY;
        boolean auraSurcharge = false;
        try (Transaction tx = Transaction.openRoot()) {
            grid.setItem(WAND, caster().copy());
            if (resultArcane) {
                ArcaneCraftingInput.Positioned pos = grid.asPositionedArcaneCraftInput();
                WorkbenchCraftingStore store = new WorkbenchCraftingStore(grid, sp, pos.left(), pos.top(),
                        pos.input().width(), pos.input().height());
                ArcaneCraftingTransaction.Result r = ArcaneCraftingTransaction.craft(context(sp), sp, pos.input(), store, tx);
                if (r.successful()) {
                    out = r.output();
                    if (surcharge()) {
                        ItemStack paid = grid.getItem(WAND);
                        if (r.cost().paidFromWand()) {
                            if (!(paid.getItem() instanceof ICaster c) || !c.consumeVis(paid, sp, craftVis, true, false)) {
                                out = ItemStack.EMPTY;
                            }
                        } else {
                            float mod = caster.getConsumptionModifier(paid, sp, true);
                            float total = (mod > 0 ? r.cost().auraVis() / mod : 0) + craftVis;
                            if (!caster.consumeVis(paid, sp, total, true, true)) {
                                out = ItemStack.EMPTY;
                            } else {
                                auraSurcharge = true;
                            }
                        }
                    }
                }
            } else {
                Optional<RecipeHolder<CraftingRecipe>> recipe = vanilla(sp);
                if (recipe.isPresent()) {
                    CraftingInput.Positioned pos = grid.asPositionedCraftInput();
                    WorkbenchCraftingStore store = new WorkbenchCraftingStore(grid, sp, pos.left(), pos.top(),
                            pos.input().width(), pos.input().height());
                    ItemStack made = recipe.get().value().assemble(pos.input(), sp.registryAccess());
                    if (store.consume(new IArcaneCraftingStore.Consumption(pos.input().items(),
                            recipe.get().value().getRemainingItems(pos.input()), AspectList.EMPTY, grid.wandStack()), tx)) {
                        out = made;
                    }
                }
            }
            if (!out.isEmpty()) {
                tx.commit();
            }
        } finally {
            ItemStack paid = grid.getItem(WAND);
            if (!out.isEmpty() && !paid.isEmpty()) {
                player.getInventory().setItem(casterSlot, paid);
            }
            grid.setItem(WAND, ItemStack.EMPTY);
            updating = false;
        }
        if (!out.isEmpty()) {
            if (auraSurcharge) {
                caster.consumeVis(caster(), sp, craftVis, true, false);
            }
            out.onCraftedBy(sp.level(), sp, out.getCount());
        }
        updateResult();
        return out;
    }

    @Override
    public void clicked(int slotId, int button, ClickType input, Player who) {
        // the caster holds the grid open, so a number or offhand key can't pull it away
        if (input == ClickType.SWAP && button == casterSlot) {
            return;
        }
        if (slotId != RESULT) {
            super.clicked(slotId, button, input, who);
            return;
        }
        if (!(who instanceof ServerPlayer sp)) {
            return;
        }
        if (input == ClickType.QUICK_MOVE) {
            for (int n = 0; n < 64; n++) {
                ItemStack made = craft(sp);
                if (made.isEmpty()) {
                    break;
                }
                if (!moveItemStackTo(made, GRID_END, slots.size(), true)) {
                    who.drop(made, false);
                    break;
                }
                if (!made.isEmpty()) {
                    who.drop(made, false);
                }
            }
        } else if (input == ClickType.PICKUP) {
            ItemStack carried = getCarried();
            ItemStack shown = result.getItem(0);
            if (shown.isEmpty() || (!carried.isEmpty() && (!ItemStack.isSameItemSameComponents(carried, shown)
                    || carried.getCount() + shown.getCount() > carried.getMaxStackSize()))) {
                return;
            }
            ItemStack made = craft(sp);
            if (!made.isEmpty()) {
                if (carried.isEmpty()) {
                    setCarried(made);
                } else {
                    carried.grow(made.getCount());
                }
            }
        }
    }

    /** A double click gathers matching items, but never the result, which has to be paid for. */
    @Override
    public boolean canTakeItemForPickAll(ItemStack carried, Slot slot) {
        return slot.container != result && super.canTakeItemForPickAll(carried, slot);
    }

    @Override
    public ItemStack quickMoveStack(Player who, int index) {
        Slot slot = slots.get(index);
        if (index == RESULT || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        boolean moved = index < GRID_END ? moveItemStackTo(stack, GRID_END, slots.size(), true)
                : moveItemStackTo(stack, 1 + InventoryArcaneWorkbench.CRAFTING_SLOTS, GRID_END, false)
                || moveItemStackTo(stack, 1, 1 + InventoryArcaneWorkbench.CRAFTING_SLOTS, false);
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
    public boolean stillValid(Player who) {
        return caster().getItem() instanceof ICaster && FocusCrafting.node(focus()) != null;
    }

    @Override
    public void removed(Player who) {
        super.removed(who);
        if (who.level().isClientSide()) {
            return;
        }
        List<ItemStack> left = new ArrayList<>();
        for (int i = 0; i < WAND; i++) {
            left.add(grid.removeItemNoUpdate(i));
        }
        ItemStack casterStack = caster();
        if (upgrades.storage() && casterStack.getItem() instanceof ICaster c && FocusCrafting.node(focus()) != null) {
            ItemStack focus = c.getFocusStack(casterStack).copy();
            focus.set(AMRegistry.STORED_GRID.get(), ItemContainerContents.fromItems(left));
            c.setFocus(casterStack, focus);
            return;
        }
        boolean dropOnly = !who.isAlive() || (who instanceof ServerPlayer sp && sp.hasDisconnected());
        left.forEach(s -> {
            if (!s.isEmpty() && (dropOnly || !who.getInventory().add(s))) {
                who.drop(s, false);
            }
        });
    }

    /** A storage-upgraded focus puts back what was left in the grid last time. */
    private void restoreStored() {
        ItemStack casterStack = caster();
        if (!(casterStack.getItem() instanceof ICaster c)) {
            return;
        }
        ItemStack focus = c.getFocusStack(casterStack);
        ItemContainerContents stored = focus.get(AMRegistry.STORED_GRID.get());
        if (stored == null) {
            return;
        }
        NonNullList<ItemStack> items = NonNullList.withSize(WAND, ItemStack.EMPTY);
        stored.copyInto(items);
        for (int i = 0; i < WAND; i++) {
            grid.setItem(i, items.get(i));
        }
        ItemStack emptied = focus.copy();
        emptied.remove(AMRegistry.STORED_GRID.get());
        c.setFocus(casterStack, emptied);
    }

    /** The result: taking from it is handled in clicked. */
    public static final class Result extends MachineSlot {
        Result(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean virtual() {
            return true;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }
    }
}
