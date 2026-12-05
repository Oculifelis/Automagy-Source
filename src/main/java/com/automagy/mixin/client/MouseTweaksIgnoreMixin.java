package com.automagy.mixin.client;

import com.automagy.menu.MachineSlot;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Mouse Tweaks (when installed) skips ghost slots, so scrolling or dragging never rewrites a pattern. */
@Pseudo
@Mixin(targets = "yalter.mousetweaks.handlers.GuiContainerHandler", remap = false)
public abstract class MouseTweaksIgnoreMixin {
    @Inject(method = "isIgnored", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void automagia$skipGhosts(Slot slot, CallbackInfoReturnable<Boolean> cir) {
        if (slot instanceof MachineSlot machine && machine.virtual()) {
            cir.setReturnValue(true);
        }
    }
}
