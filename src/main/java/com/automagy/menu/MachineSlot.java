package com.automagy.menu;

import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;

/**
 * A slot of the machine rather than of a store or the player. Sorting mods leave it alone: the ones that go by class
 * get the classes from compat/SortCompat, and the ones that ask isFake (ClientSort) are told here. isFake is only used
 * for drawing in the game itself.
 */
public abstract class MachineSlot extends Slot {
    protected MachineSlot(Container container, int index, int x, int y) {
        super(container, index, x, y);
    }

    @Override
    public boolean isFake() {
        return true;
    }

    /** True for a slot that never takes or gives an item by a plain click, such as a ghost. */
    public boolean virtual() {
        return false;
    }
}
