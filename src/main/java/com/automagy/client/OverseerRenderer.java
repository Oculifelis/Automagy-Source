package com.automagy.client;

import com.automagy.Automagy;
import com.automagy.golem.OverseerBlock;
import com.automagy.golem.OverseerBlockEntity;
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
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * The overseer's eye: a six-pixel ball over the dish that bobs gently and turns to look where the block entity's
 * client tick points it (the golem it is sending, else the nearest golem, else idle glances).
 */
public class OverseerRenderer implements BlockEntityRenderer<OverseerBlockEntity, OverseerRenderer.State> {
    private static final Identifier EYE = Automagy.id("block/overseer_eye");
    /** Iris on the north face, as in the item model. */
    static final float[][] EYE_UV = {
            {0, 0, 6, 6}, {6, 6, 0, 12}, {0, 6, 6, 12}, {6, 6, 12, 12}, {6, 0, 12, 6}, {6, 6, 12, 0}};

    public OverseerRenderer(BlockEntityRendererProvider.Context context) {
    }

    public static class State extends BlockEntityRenderState {
        public boolean valid;
        public float yaw, pitch, bob;
        public Vec3 centre = Vec3.ZERO;
        public Direction facing = Direction.UP;
        public CardinalLighting cardinal = CardinalLighting.DEFAULT;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(OverseerBlockEntity be, State state, float partialTicks, Vec3 camera,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTicks, camera, breakProgress);
        if (!(be.getBlockState().getBlock() instanceof OverseerBlock)) {
            state.valid = false;
            return;
        }
        state.valid = true;
        state.facing = be.getBlockState().getValue(OverseerBlock.FACING);
        state.yaw = be.prevYaw + Mth.wrapDegrees((be.yaw - be.prevYaw) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * partialTicks;
        state.pitch = Mth.lerp(partialTicks, be.prevPitch, be.pitch);
        long seed = be.getBlockPos().asLong();
        float time = be.getLevel() == null ? 0 : (be.getLevel().getGameTime() & 0xFFFFL) + partialTicks;
        state.bob = Mth.sin(time * 0.07F + (seed & 63)) * 0.6F;
        state.centre = be.eyeCentre().subtract(Vec3.atLowerCornerOf(be.getBlockPos()));
        if (be.getLevel() instanceof ClientLevel level) {
            state.cardinal = level.cardinalLighting();
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.valid) {
            return;
        }
        TextureAtlasSprite sprite = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(EYE);
        Quaternionf look = new Quaternionf().rotateY(state.yaw).rotateX(state.pitch);
        Direction f = state.facing;
        float bob = state.bob / 16;
        pose.pushPose();
        pose.translate(state.centre.x + f.getStepX() * bob, state.centre.y + f.getStepY() * bob, state.centre.z + f.getStepZ() * bob);
        pose.mulPose(look);
        int light = state.lightCoords;
        CardinalLighting cardinal = state.cardinal;
        collector.submitCustomGeometry(pose, RenderTypes.cutoutMovingBlock(), (last, vc) ->
                ModelCubes.cuboid(last, vc, sprite, light, cardinal, look, -3, -3, -3, 3, 3, 3, EYE_UV));
        pose.popPose();
    }
}
