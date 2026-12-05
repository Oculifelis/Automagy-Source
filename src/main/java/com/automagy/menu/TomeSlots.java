package com.automagy.menu;

import com.automagy.AMRegistry;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/** The requisition tomes' own slots: the one that takes items in, and the two for crystalline eyes. */
public final class TomeSlots {
    private TomeSlots() {
    }

    public static final class Input extends MachineSlot {
        public Input(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }
    }

    public static final class Eye extends MachineSlot {
        public Eye(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return stack.is(AMRegistry.CRYSTALLINE_EYE.get());
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }
}
