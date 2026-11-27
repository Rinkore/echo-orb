package com.echobounce.client;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Procedural dual-ring renderer for EchoBounceOrbEntity.
 * Outer ring color dynamically reflects the next queued rune;
 * becomes translucent and spins rapidly during WrapDelay.
 */
public class EchoBounceOrbRenderer extends EntityRenderer<EchoBounceOrbEntity> {

    private static final ResourceLocation RING_TEXTURE =
            new ResourceLocation("minecraft", "textures/misc/white.png");

    public EchoBounceOrbRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(EchoBounceOrbEntity entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();

        float time = entity.tickCount + partialTicks;
        float size = entity.getHitboxSize();
        boolean wrapDelay = entity.isWrapDelayActive();

        poseStack.translate(0.0, size * 0.5, 0.0);
        float scale = size * 1.15f;
        poseStack.scale(scale, scale, scale);

        int ringArgb = entity.getRingColor();
        int r = (ringArgb >> 16) & 0xFF;
        int g = (ringArgb >> 8) & 0xFF;
        int b = ringArgb & 0xFF;
        int alpha = wrapDelay ? 110 : 230;

        VertexConsumer vc = buffer.getBuffer(RenderType.entityTranslucent(RING_TEXTURE));

        // Inner core ring
        poseStack.pushPose();
        poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
        poseStack.mulPose(Axis.ZP.rotationDegrees(time * (wrapDelay ? 14.0f : 4.0f)));
        drawRing(poseStack, vc, 0.18f, 0.30f, 20, 220, 245, 255, wrapDelay ? 120 : 240, packedLight);
        poseStack.popPose();

        // Outer rune-colored ring
        poseStack.pushPose();
        poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
        poseStack.mulPose(Axis.ZP.rotationDegrees(-time * (wrapDelay ? 18.0f : 6.0f)));
        drawRing(poseStack, vc, 0.36f, 0.50f, 24, r, g, b, alpha, packedLight);
        poseStack.popPose();

        poseStack.popPose();
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    private static void drawRing(PoseStack poseStack, VertexConsumer vc, float innerR, float outerR,
                                 int segments, int r, int g, int b, int a, int light) {
        Matrix4f mat = poseStack.last().pose();
        Matrix3f norm = poseStack.last().normal();

        for (int i = 0; i < segments; i++) {
            float a0 = (float) (2.0 * Math.PI * i / segments);
            float a1 = (float) (2.0 * Math.PI * (i + 1) / segments);

            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

            vc.vertex(mat, c0 * innerR, s0 * innerR, 0).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 0, 1).endVertex();
            vc.vertex(mat, c0 * outerR, s0 * outerR, 0).color(r, g, b, a).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 0, 1).endVertex();
            vc.vertex(mat, c1 * outerR, s1 * outerR, 0).color(r, g, b, a).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 0, 1).endVertex();
            vc.vertex(mat, c1 * innerR, s1 * innerR, 0).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 0, 1).endVertex();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(EchoBounceOrbEntity entity) {
        return RING_TEXTURE;
    }
}
