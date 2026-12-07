package com.automagy.mixin.client;

import com.automagy.block.RedcrystalBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.client.renderer.block.model.multipart.MultiPart;
import net.minecraft.client.renderer.block.model.multipart.Selector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.MultiPartBakedModel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.apache.commons.lang3.tuple.Pair;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The game bakes a multipart model again for every block state, each with its own copy of every condition. Redcrystals
 * have many thousands of states, so theirs share one list per block. The list is the same for every state, and each state
 * still gets its own model, because the model's cache of matching parts is not safe to share between threads.
 */
@Mixin(MultiPart.class)
public abstract class MultiPartMixin {
    @Shadow
    @Final
    private StateDefinition<Block, BlockState> definition;
    @Shadow
    @Final
    private List<Selector> selectors;
    @Unique
    private volatile List<Pair<Predicate<BlockState>, BakedModel>> automagia$parts;

    @Inject(method = "bake", at = @At("HEAD"), cancellable = true)
    private void automagia$shareParts(ModelBaker baker, Function<Material, TextureAtlasSprite> sprites, ModelState state,
                                      CallbackInfoReturnable<BakedModel> cir) {
        if (!(definition.getOwner() instanceof RedcrystalBlock)
                || state != net.minecraft.client.resources.model.BlockModelRotation.X0_Y0) {
            return;
        }
        List<Pair<Predicate<BlockState>, BakedModel>> cached = automagia$parts;
        if (cached == null) {
            synchronized (this) {
                cached = automagia$parts;
                if (cached == null) {
                    List<Pair<Predicate<BlockState>, BakedModel>> parts = new ArrayList<>(selectors.size());
                    for (Selector selector : selectors) {
                        BakedModel model = selector.getVariant().bake(baker, sprites, state);
                        if (model != null) {
                            parts.add(Pair.of(selector.getPredicate(definition), model));
                        }
                    }
                    if (parts.isEmpty()) {
                        return;
                    }
                    cached = List.copyOf(parts);
                    automagia$parts = cached;
                }
            }
        }
        cir.setReturnValue(new MultiPartBakedModel(cached));
    }
}
