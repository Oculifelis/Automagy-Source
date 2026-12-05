package com.automagy.client;

import com.automagy.Automagy;
import com.automagy.golem.CongregatrixBlock;
import com.automagy.golem.CongregatrixBlockEntity;
import com.automagy.golem.ModelFacing;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;

/**
 * The congregatrix's crystal, floating in the top of the obelisk and bobbing slowly by about a pixel, and the slit window
 * below it, both in the colour of its mode, fading from one to the other when the mode changes.
 */
public class CongregatrixRenderer implements BlockEntityRenderer<CongregatrixBlockEntity> {
    private static final ResourceLocation GLOW = Automagy.id("block/congregatrix_glow");
    private static final float[] SIDE_POINT = {12, 1, 14, 2}, SIDE = {0, 0, 4, 3}, SIDE_TIP = {0, 4, 2, 6};
    /** The three crystal pieces of the upper model, in its own coordinates: from, to, then uvs N S W E U D. */
    private static final float[][] POINT_BOX = {{7, 10, 7}, {9, 11, 9}};
    private static final float[][] POINT_UV = {SIDE_POINT, SIDE_POINT, SIDE_POINT, SIDE_POINT, null, {12, 0, 14, 2}};
    private static final float[][] BODY_BOX = {{6, 11, 6}, {10, 14, 10}};
    private static final float[][] BODY_UV = {SIDE, SIDE, SIDE, SIDE, {4, 0, 8, 4}, {8, 0, 12, 4}};
    private static final float[][] TIP_BOX = {{7, 14, 7}, {9, 16, 9}};
    private static final float[][] TIP_UV = {SIDE_TIP, SIDE_TIP, SIDE_TIP, SIDE_TIP, {2, 4, 4, 6}, null};
    /** The slit window down tier 2's four sides (x and z 4..12, y 10..17 of the lower model), a hair proud of the stone. */
    private static final float SLIT_OUT = 0.05F;
    private static final float[][] SLIT_BOX = {{4 - SLIT_OUT, 10, 4 - SLIT_OUT}, {12 + SLIT_OUT, 17, 12 + SLIT_OUT}};
    private static final float[] SLIT = {0, 8, 8, 15};
    private static final float[][] SLIT_UV = {SLIT, SLIT, SLIT, SLIT, null, null};
    /** Mode colours: calling golems is Aqua's pale blue, calling creatures Terra's green. */
    public static final int GOLEM_TINT = 0xD2FFFF, CREATURE_TINT = 0xC8FF8C;

    /** The tint for a mode mix of 0 (golems) to 1 (creatures). */
    static int modeTint(float mix) {
        int r = Math.round(Mth.lerp(mix, GOLEM_TINT >> 16 & 255, CREATURE_TINT >> 16 & 255));
        int g = Math.round(Mth.lerp(mix, GOLEM_TINT >> 8 & 255, CREATURE_TINT >> 8 & 255));
        int b = Math.round(Mth.lerp(mix, GOLEM_TINT & 255, CREATURE_TINT & 255));
        return r << 16 | g << 8 | b;
    }

    public CongregatrixRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(CongregatrixBlockEntity be, float partialTicks, PoseStack pose, MultiBufferSource buffers,
                       int packedLight, int packedOverlay) {
        if (!(be.getBlockState().getBlock() instanceof CongregatrixBlock)) {
            return;
        }
        Direction facing = be.getBlockState().getValue(CongregatrixBlock.FACING);
        float time = be.getLevel() == null ? 0 : be.getLevel().getGameTime() + partialTicks;
        float dy = 16 + Mth.sin(time * 0.05F + (be.getBlockPos().asLong() & 63)) * 1.0F;
        // the crystal sits in the upper half: light it from there
        int light = be.getLevel() == null ? packedLight
                : LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(facing));
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(GLOW);
        Quaternionf turn = new Quaternionf().rotateY(-ModelFacing.rotY(facing) * Mth.DEG_TO_RAD)
                .rotateX(-ModelFacing.rotX(facing) * Mth.DEG_TO_RAD);
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(turn);
        pose.translate(-0.5, -0.5, -0.5);
        int tint = modeTint(be.modeMix(partialTicks));
        VertexConsumer vc = buffers.getBuffer(RenderType.cutout());
        piece(pose.last(), vc, sprite, light, turn, POINT_BOX, dy, POINT_UV, tint);
        piece(pose.last(), vc, sprite, light, turn, BODY_BOX, dy, BODY_UV, tint);
        piece(pose.last(), vc, sprite, light, turn, TIP_BOX, dy, TIP_UV, tint);
        piece(pose.last(), vc, sprite, light, turn, SLIT_BOX, 0, SLIT_UV, tint);
        pose.popPose();
    }

    private static void piece(PoseStack.Pose p, VertexConsumer out, TextureAtlasSprite sprite, int light,
                              Quaternionf turn, float[][] box, float dy, float[][] uv, int tint) {
        ModelCubes.cuboid(p, out, sprite, light, turn, box[0][0], box[0][1] + dy, box[0][2],
                box[1][0], box[1][1] + dy, box[1][2], uv, tint);
    }

    @Override
    public AABB getRenderBoundingBox(CongregatrixBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(1);
    }
}
