package com.automagy.client;

import com.automagy.Automagy;
import com.automagy.xp.MendingFontBlock;
import com.automagy.xp.MendingFontBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.AABB;

/** The liquid in the Mending Font: a glowing surface inside the walls that rises and sinks with what it holds. */
public class MendingFontRenderer implements BlockEntityRenderer<MendingFontBlockEntity> {
    private static final ResourceLocation STILL = Automagy.id("block/concentrate_still");
    /** The inside of the walls, in sixteenths. */
    static final float IN0 = 3, IN1 = 13;

    public MendingFontRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(MendingFontBlockEntity be, float partialTicks, PoseStack pose, MultiBufferSource buffers,
                       int packedLight, int packedOverlay) {
        float fill = be.shownFill(partialTicks);
        if (fill <= 0.001F) {
            return;
        }
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(STILL);
        float y = MendingFontBlock.surfaceY(fill) / 16;
        VertexConsumer vc = buffers.getBuffer(RenderType.translucent());
        surface(pose.last(), vc, sprite, y);
        gauge(pose.last(), vc, sprite, fill, LightTexture.FULL_BRIGHT);
    }

    static void surface(PoseStack.Pose p, VertexConsumer out, TextureAtlasSprite sprite, float y) {
        float a = IN0 / 16, b = IN1 / 16;
        float u0 = sprite.getU(a), u1 = sprite.getU(b), v0 = sprite.getV(a), v1 = sprite.getV(b);
        int light = LightTexture.FULL_BRIGHT;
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
        out.addVertex(p, x, y, z).setColor(255, 255, 255, 255).setUv(tu, tv).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(p, nx, 0, nz);
    }

    private static void vertex(PoseStack.Pose p, VertexConsumer out, int light, float x, float y, float z, float u, float v) {
        out.addVertex(p, x, y, z).setColor(255, 255, 255, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(p, 0, 1, 0);
    }

    @Override
    public AABB getRenderBoundingBox(MendingFontBlockEntity be) {
        return new AABB(be.getBlockPos());
    }
}
