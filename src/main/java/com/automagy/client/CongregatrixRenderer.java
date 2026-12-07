package com.automagy.client;

import com.automagy.Automagy;
import com.automagy.golem.CongregatrixBlock;
import com.automagy.golem.CongregatrixBlockEntity;
import com.automagy.golem.ModelFacing;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * The congregatrix's crystal, floating in the top of the obelisk and bobbing slowly by about a pixel, and the slit window
 * below it, both in the colour of its mode, fading from one to the other when the mode changes.
 */
public class CongregatrixRenderer implements BlockEntityRenderer<CongregatrixBlockEntity, CongregatrixRenderer.State> {
    private static final Identifier GLOW = Automagy.id("block/congregatrix_glow");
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

    public static class State extends BlockEntityRenderState {
        public boolean valid;
        public Direction facing = Direction.UP;
        public float bob;
        public int tint = GOLEM_TINT;
        public CardinalLighting cardinal = CardinalLighting.DEFAULT;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(CongregatrixBlockEntity be, State state, float partialTicks, Vec3 camera,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTicks, camera, breakProgress);
        if (!(be.getBlockState().getBlock() instanceof CongregatrixBlock)) {
            state.valid = false;
            return;
        }
        state.valid = true;
        state.facing = be.getBlockState().getValue(CongregatrixBlock.FACING);
        float time = be.getLevel() == null ? 0 : (be.getLevel().getGameTime() & 0xFFFFL) + partialTicks;
        state.bob = Mth.sin(time * 0.05F + (be.getBlockPos().asLong() & 63)) * 1.0F;
        state.tint = modeTint(be.modeMix(partialTicks));
        if (be.getLevel() instanceof ClientLevel level) {
            state.cardinal = level.cardinalLighting();
            // the crystal sits in the upper half: light it from there
            state.lightCoords = net.minecraft.client.renderer.LevelRenderer.getLightCoords(level,
                    be.getBlockPos().relative(state.facing));
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.valid) {
            return;
        }
        TextureAtlasSprite sprite = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(GLOW);
        Quaternionf turn = new Quaternionf().rotateY(-ModelFacing.rotY(state.facing) * Mth.DEG_TO_RAD)
                .rotateX(-ModelFacing.rotX(state.facing) * Mth.DEG_TO_RAD);
        float dy = 16 + state.bob;
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(turn);
        pose.translate(-0.5, -0.5, -0.5);
        int light = state.lightCoords;
        CardinalLighting cardinal = state.cardinal;
        int tint = state.tint;
        collector.submitCustomGeometry(pose, RenderTypes.cutoutMovingBlock(), (last, vc) -> {
            piece(last, vc, sprite, light, cardinal, turn, POINT_BOX, dy, POINT_UV, tint);
            piece(last, vc, sprite, light, cardinal, turn, BODY_BOX, dy, BODY_UV, tint);
            piece(last, vc, sprite, light, cardinal, turn, TIP_BOX, dy, TIP_UV, tint);
            piece(last, vc, sprite, light, cardinal, turn, SLIT_BOX, 0, SLIT_UV, tint);
        });
        pose.popPose();
    }

    private static void piece(PoseStack.Pose p, com.mojang.blaze3d.vertex.VertexConsumer out, TextureAtlasSprite sprite, int light,
                              CardinalLighting cardinal, Quaternionf turn, float[][] box, float dy, float[][] uv, int tint) {
        ModelCubes.cuboid(p, out, sprite, light, cardinal, turn, box[0][0], box[0][1] + dy, box[0][2],
                box[1][0], box[1][1] + dy, box[1][2], uv, tint);
    }

    @Override
    public AABB getRenderBoundingBox(CongregatrixBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(1);
    }
}
