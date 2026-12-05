package com.automagy.client;

import com.automagy.Automagy;
import com.automagy.xp.MendingFontBlock;
import com.automagy.xp.MendingFontBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The liquid in the Mending Font: a glowing surface inside the walls that rises and sinks with what it holds. */
public class MendingFontRenderer implements BlockEntityRenderer<MendingFontBlockEntity, MendingFontRenderer.State> {
    private static final Identifier STILL = Automagy.id("block/concentrate_still");
    /** The inside of the walls, in sixteenths. */
    static final float IN0 = 3, IN1 = 13;

    public MendingFontRenderer(BlockEntityRendererProvider.Context context) {
    }

    public static class State extends BlockEntityRenderState {
        public float fill;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(MendingFontBlockEntity be, State state, float partialTicks, Vec3 camera,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTicks, camera, breakProgress);
        state.fill = be.shownFill(partialTicks);
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.fill <= 0.001F) {
            return;
        }
        TextureAtlasSprite sprite = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(STILL);
        float y = MendingFontBlock.surfaceY(state.fill) / 16;
        float fill = state.fill;
        collector.submitCustomGeometry(pose, RenderTypes.translucentMovingBlock(), (last, vc) -> {
            surface(last, vc, sprite, y);
            gauge(last, vc, sprite, fill, LightCoordsUtil.pack(15, 15));
        });
    }

    static void surface(PoseStack.Pose p, VertexConsumer out, TextureAtlasSprite sprite, float y) {
        float a = IN0 / 16, b = IN1 / 16;
        float u0 = sprite.getU(a), u1 = sprite.getU(b), v0 = sprite.getV(a), v1 = sprite.getV(b);
        int light = LightCoordsUtil.pack(15, 15);
        vertex(p, out, light, a, y, b, u0, v1);
        vertex(p, out, light, b, y, b, u1, v1);
        vertex(p, out, light, b, y, a, u1, v0);
        vertex(p, out, light, a, y, a, u0, v0);
    }

    /** The liquid in the four gauge windows, at the surface's height, drawn on each window's back so it reads through
     *  the glass. Each side is the north one turned about the block's middle, so the winding stays the same. */
    static void gauge(PoseStack.Pose p, VertexConsumer out, TextureAtlasSprite sprite, float fill, int light) {
        float top = MendingFontBlock.gaugeTop(fill);
        if (top <= MendingFontBlock.GAUGE_Y0) {
            return;
        }
        float a = MendingFontBlock.GAUGE_U0 / 16, b = MendingFontBlock.GAUGE_U1 / 16;
        float y0 = MendingFontBlock.GAUGE_Y0 / 16, y1 = top / 16, d = MendingFontBlock.GAUGE_DEPTH / 16;
        float u0 = sprite.getU(a), u1 = sprite.getU(b), v0 = sprite.getV(1 - y1), v1 = sprite.getV(1 - y0);
        for (int side = 0; side < 4; side++) {
            side(p, out, light, side, a, y0, d, u0, v1);
            side(p, out, light, side, b, y0, d, u1, v1);
            side(p, out, light, side, b, y1, d, u1, v0);
            side(p, out, light, side, a, y1, d, u0, v0);
        }
    }

    /** A wall-local point (u across the wall as seen from outside, d in from the outside) on side 0 north, 1 east,
     *  2 south, 3 west, with that side's outward normal. */
    private static void side(PoseStack.Pose p, VertexConsumer out, int light, int side, float u, float y, float d,
                             float tu, float tv) {
        float x, z;
        int nx = 0, nz = 0;
        switch (side) {
            case 0 -> { x = 1 - u; z = d; nz = -1; }
            case 1 -> { x = 1 - d; z = 1 - u; nx = 1; }
            case 2 -> { x = u; z = 1 - d; nz = 1; }
            default -> { x = d; z = u; nx = -1; }
        }
        out.addVertex(p, x, y, z).setColor(0xFFFFFFFF).setUv(tu, tv).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(p, nx, 0, nz);
    }

    private static void vertex(PoseStack.Pose p, VertexConsumer out, int light, float x, float y, float z, float u, float v) {
        out.addVertex(p, x, y, z).setColor(0xFFFFFFFF).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(p, 0, 1, 0);
    }

    @Override
    public AABB getRenderBoundingBox(MendingFontBlockEntity be) {
        return new AABB(be.getBlockPos());
    }
}
