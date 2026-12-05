package com.automagy.client;

import com.automagy.Automagy;
import com.automagy.golem.OverseerBlock;
import com.automagy.golem.OverseerBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * The overseer's eye: a six-pixel ball over the dish that bobs gently and turns to look where the block entity's
 * client tick points it (the golem it is sending, else the nearest golem, else idle glances).
 */
public class OverseerRenderer implements BlockEntityRenderer<OverseerBlockEntity> {
    private static final ResourceLocation EYE = Automagy.id("block/overseer_eye");
    /** Iris on the north face, as in the item model. */
    static final float[][] EYE_UV = {
            {0, 0, 6, 6}, {6, 6, 0, 12}, {0, 6, 6, 12}, {6, 6, 12, 12}, {6, 0, 12, 6}, {6, 6, 12, 0}};

    public OverseerRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(OverseerBlockEntity be, float partialTicks, PoseStack pose, MultiBufferSource buffers,
                       int packedLight, int packedOverlay) {
        if (!(be.getBlockState().getBlock() instanceof OverseerBlock)) {
            return;
        }
        Direction f = be.getBlockState().getValue(OverseerBlock.FACING);
        float yaw = be.prevYaw + Mth.wrapDegrees((be.yaw - be.prevYaw) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * partialTicks;
        float pitch = Mth.lerp(partialTicks, be.prevPitch, be.pitch);
        float time = be.getLevel() == null ? 0 : be.getLevel().getGameTime() + partialTicks;
        float bob = Mth.sin(time * 0.07F + (be.getBlockPos().asLong() & 63)) * 0.6F / 16;
        Vec3 centre = be.eyeCentre().subtract(Vec3.atLowerCornerOf(be.getBlockPos()));
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(EYE);
        Quaternionf look = new Quaternionf().rotateY(yaw).rotateX(pitch);
        pose.pushPose();
        pose.translate(centre.x + f.getStepX() * bob, centre.y + f.getStepY() * bob, centre.z + f.getStepZ() * bob);
        pose.mulPose(look);
        ModelCubes.cuboid(pose.last(), buffers.getBuffer(RenderType.cutout()), sprite, packedLight, look,
                -3, -3, -3, 3, 3, 3, EYE_UV);
        pose.popPose();
    }
}
