package com.automagy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jetbrains.annotations.Nullable;

/**
 * Draws model cuboids the way a block model would: coordinates in sixteenths, a {@code [u0, v0, u1, v1]} per face in
 * the sprite's sixteenths (flipped ranges flip the face, as in a model file), faces shaded by where they point once
 * {@code turn} is applied.
 */
final class ModelCubes {
    /** Face order for the uv array. */
    static final int NORTH = 0, SOUTH = 1, WEST = 2, EAST = 3, UP = 4, DOWN = 5;

    private ModelCubes() {
    }

    static void cuboid(PoseStack.Pose p, VertexConsumer out, TextureAtlasSprite sprite, int light,
                       Quaternionf turn, float x0, float y0, float z0, float x1, float y1, float z1, float[][] uv) {
        cuboid(p, out, sprite, light, turn, x0, y0, z0, x1, y1, z1, uv, 0xFFFFFF);
    }

    /** As above, every face multiplied by {@code tint} (0xRRGGBB). */
    static void cuboid(PoseStack.Pose p, VertexConsumer out, TextureAtlasSprite sprite, int light,
                       Quaternionf turn, float x0, float y0, float z0, float x1, float y1, float z1, float[][] uv, int tint) {
        float a = x0 / 16, b = y0 / 16, c = z0 / 16, d = x1 / 16, e = y1 / 16, f = z1 / 16;
        face(p, out, sprite, light, turn, uv[NORTH], tint, d, b, c, a, b, c, a, e, c, d, e, c, 0, 0, -1);
        face(p, out, sprite, light, turn, uv[SOUTH], tint, a, b, f, d, b, f, d, e, f, a, e, f, 0, 0, 1);
        face(p, out, sprite, light, turn, uv[WEST], tint, a, b, c, a, b, f, a, e, f, a, e, c, -1, 0, 0);
        face(p, out, sprite, light, turn, uv[EAST], tint, d, b, f, d, b, c, d, e, c, d, e, f, 1, 0, 0);
        face(p, out, sprite, light, turn, uv[UP], tint, a, e, f, d, e, f, d, e, c, a, e, c, 0, 1, 0);
        face(p, out, sprite, light, turn, uv[DOWN], tint, a, b, c, d, b, c, d, b, f, a, b, f, 0, -1, 0);
    }

    private static void face(PoseStack.Pose p, VertexConsumer out, TextureAtlasSprite sprite, int light,
                             Quaternionf turn, float @Nullable [] uv, int tint, float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float x4, float y4, float z4, float nx, float ny, float nz) {
        if (uv == null) {
            return;
        }
        float ua = sprite.getU(uv[0] / 16), va = sprite.getV(uv[1] / 16), ub = sprite.getU(uv[2] / 16), vb = sprite.getV(uv[3] / 16);
        float shade = Math.min(1.0F, shade(turn.transform(new Vector3f(nx, ny, nz))));
        int color = 0xFF000000 | Math.round(shade * (tint >> 16 & 255)) << 16 | Math.round(shade * (tint >> 8 & 255)) << 8
                | Math.round(shade * (tint & 255));
        vertex(p, out, color, light, x1, y1, z1, ua, vb, nx, ny, nz);
        vertex(p, out, color, light, x2, y2, z2, ub, vb, nx, ny, nz);
        vertex(p, out, color, light, x3, y3, z3, ub, va, nx, ny, nz);
        vertex(p, out, color, light, x4, y4, z4, ua, va, nx, ny, nz);
    }

    /** Vanilla's fixed face shading (up 1, down 0.5, north/south 0.8, east/west 0.6), blended for a turned normal. */
    private static float shade(Vector3f n) {
        return n.x * n.x * 0.6F + n.z * n.z * 0.8F + n.y * n.y * (n.y > 0 ? 1.0F : 0.5F);
    }

    private static void vertex(PoseStack.Pose p, VertexConsumer out, int color, int light, float x, float y, float z, float u, float v,
                               float nx, float ny, float nz) {
        out.addVertex(p, x, y, z).setColor(color >> 16 & 255, color >> 8 & 255, color & 255, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(p, nx, ny, nz);
    }
}
