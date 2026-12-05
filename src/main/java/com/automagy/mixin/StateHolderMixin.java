package com.automagy.mixin;

import com.automagy.block.RedcrystalBlock;
import com.automagy.block.RedcrystalStates;
import com.google.common.collect.Table;
import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import java.util.Map;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Redcrystal states find their neighbours by counting ({@link RedcrystalStates}) and hold no table of them. Not applied
 * with FerriteCore, which replaces every state's table ({@link com.automagy.MixinGate}).
 */
@Mixin(StateHolder.class)
public abstract class StateHolderMixin<O, S> {
    @Shadow
    @Final
    protected O owner;
    @Shadow
    @Final
    private Reference2ObjectArrayMap<Property<?>, Comparable<?>> values;
    @Shadow
    private Table<Property<?>, Comparable<?>, S> neighbours;

    @SuppressWarnings("unchecked")
    @Inject(method = "populateNeighbours", at = @At("HEAD"), cancellable = true)
    private void automagia$countNeighbours(Map<Map<Property<?>, Comparable<?>>, S> all, CallbackInfo ci) {
        if (neighbours == null && owner instanceof RedcrystalBlock) {
            RedcrystalStates table = RedcrystalStates.of(this, values, all);
            if (table != null) {
                neighbours = (Table<Property<?>, Comparable<?>, S>) (Table<?, ?, ?>) table;
                ci.cancel();
            }
        }
    }
}
