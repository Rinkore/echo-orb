package com.echobounce.client;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.echobounce.fx.OrbVisuals;
import com.echobounce.fx.OrbVisuals.Style;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.EnumMap;
import java.util.Map;

/** Tier-specific lens cradled by gyroscopic rune arcs and travelling wavefronts. */
public final class EchoBounceOrbRenderer extends EntityRenderer<EchoBounceOrbEntity> {
    private static final ResourceLocation WHITE = texture("white");
    private static final float[] HALO_RADII = {0.25f, 0.48f, 0.68f, 0.89f, 1.08f};
    private static final int[] HALO_ALPHA = {112, 91, 39, 13, 0};
    private static final Map<Style, ResourceLocation> BODIES = new EnumMap<>(Style.class);

    static {
        for (Style style : Style.values()) BODIES.put(style, texture(style.path));
    }

    public EchoBounceOrbRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(EchoBounceOrbEntity entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        Style style = OrbVisuals.style(entity.getVisualVariant());
        boolean hover = entity.isVisualHovering();
        float time = entity.tickCount + partialTicks;
        float size = entity.getHitboxSize();
        float oscillation = Mth.sin(time * (hover ? 0.37f : 0.22f));
        float scale = size * (1.05f + oscillation * 0.035f);
        int glint = style.glint;
        int rune = entity.getRingColor() & 0xFFFFFF;
        float phase = time * (hover ? 0.18f : 0.095f);

        poseStack.pushPose();
        poseStack.translate(0.0, size * 0.5, 0.0);
        poseStack.scale(scale, scale, scale);
        // The marked lens keeps its silhouette from any viewing angle.
        poseStack.pushPose();
        poseStack.mulPose(entityRenderDispatcher.cameraOrientation());
        poseStack.mulPose(Axis.ZP.rotationDegrees(oscillation * (hover ? 14.0f : 7.0f)));
        VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(BODIES.get(style)));
        square(poseStack.last(), body, 0.46f, 0.0f, 0xFFFFFF, 255, LightTexture.FULL_BRIGHT);
        poseStack.popPose();

        VertexConsumer effects = buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE));
        poseStack.pushPose();
        poseStack.mulPose(entityRenderDispatcher.cameraOrientation());
        // Soft emissive halo behind the lens. The body stays full-bright; the halo falls
        // to transparent at its edge rather than washing out the rune-colored arcs.
        float haloScale = 1.0f + oscillation * 0.07f;
        for (int i = 0; i < HALO_RADII.length - 1; i++) {
            glowBand(poseStack.last(), effects, HALO_RADII[i] * haloScale, HALO_RADII[i + 1] * haloScale,
                    style.glow, HALO_ALPHA[i], HALO_ALPHA[i + 1]);
        }
        // Two staggered fronts travel outward, fading before the next echoes begin.
        for (int i = 0; i < 2; i++) {
            float step = (time / (hover ? 13.0f : 24.0f) + i / 2.0f) % 1.0f;
            float radius = 0.40f + step * 0.38f;
            int opacity = (int) ((1.0f - step) * (1.0f - step) * (hover ? 155 : 104));
            arc(poseStack.last(), effects, radius, 0.014f, -0.017f, phase - i, 5.35f, 22,
                    style.glow, opacity);
        }
        poseStack.mulPose(Axis.YP.rotationDegrees(41.0f + oscillation * 12.0f));
        poseStack.mulPose(Axis.XP.rotationDegrees(20.0f));
        float gap = 0.38f;
        for (int i = 0; i < 3; i++) {
            float start = -phase + i * (float) (2 * Math.PI / 3);
            arc(poseStack.last(), effects, 0.55f, 0.039f, 0, start, 2.094f - gap, 9, rune, 216);
            arc(poseStack.last(), effects, 0.55f, 0.020f, 0.001f, start, 0.28f, 3, glint, 231);
        }
        poseStack.popPose();
        poseStack.popPose();
        super.render(entity, entityYaw, partialTicks, poseStack, buffers, packedLight);
    }

    private static void square(PoseStack.Pose pose, VertexConsumer out, float r, float z,
                               int color, int alpha, int light) {
        vertex(pose.pose(), pose.normal(), out, -r, -r, z, color, alpha, 0, 1, light);
        vertex(pose.pose(), pose.normal(), out, r, -r, z, color, alpha, 1, 1, light);
        vertex(pose.pose(), pose.normal(), out, r, r, z, color, alpha, 1, 0, light);
        vertex(pose.pose(), pose.normal(), out, -r, r, z, color, alpha, 0, 0, light);
    }

    private static void arc(PoseStack.Pose pose, VertexConsumer out, float inner, float width, float z,
                            float start, float sweep, int segments, int color, int alpha) {
        Matrix4f p = pose.pose();
        Matrix3f n = pose.normal();
        float outer = inner + width;
        for (int i = 0; i < segments; i++) {
            float a = start + sweep * i / segments;
            float b = start + sweep * (i + 1) / segments;
            float ax = Mth.cos(a), ay = Mth.sin(a), bx = Mth.cos(b), by = Mth.sin(b);
            vertex(p, n, out, ax * inner, ay * inner, z, color, alpha, 0, 0, LightTexture.FULL_BRIGHT);
            vertex(p, n, out, ax * outer, ay * outer, z, color, alpha, 0, 1, LightTexture.FULL_BRIGHT);
            vertex(p, n, out, bx * outer, by * outer, z, color, alpha, 1, 1, LightTexture.FULL_BRIGHT);
            vertex(p, n, out, bx * inner, by * inner, z, color, alpha, 1, 0, LightTexture.FULL_BRIGHT);
        }
    }

    private static void glowBand(PoseStack.Pose pose, VertexConsumer out, float inner, float outer,
                                 int color, int innerAlpha, int outerAlpha) {
        for (int i = 0; i < 24; i++) {
            float a = i * Mth.TWO_PI / 24, b = (i + 1) * Mth.TWO_PI / 24;
            float ax = Mth.cos(a), ay = Mth.sin(a), bx = Mth.cos(b), by = Mth.sin(b);
            float z = -0.035f;
            vertex(pose.pose(), pose.normal(), out, ax * inner, ay * inner, z, color, innerAlpha, 0, 0, LightTexture.FULL_BRIGHT);
            vertex(pose.pose(), pose.normal(), out, ax * outer, ay * outer, z, color, outerAlpha, 0, 1, LightTexture.FULL_BRIGHT);
            vertex(pose.pose(), pose.normal(), out, bx * outer, by * outer, z, color, outerAlpha, 1, 1, LightTexture.FULL_BRIGHT);
            vertex(pose.pose(), pose.normal(), out, bx * inner, by * inner, z, color, innerAlpha, 1, 0, LightTexture.FULL_BRIGHT);
        }
    }

    private static void vertex(Matrix4f matrix, Matrix3f normal, VertexConsumer out, float x, float y, float z,
                               int color, int alpha, int u, int v, int light) {
        out.vertex(matrix, x, y, z).color((color >> 16) & 255, (color >> 8) & 255, color & 255, alpha)
                .uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(normal, 0, 0, 1).endVertex();
    }

    private static ResourceLocation texture(String name) {
        return new ResourceLocation(EchoBounceOrbMod.MOD_ID, "textures/entity/orb/" + name + ".png");
    }

    @Override
    public ResourceLocation getTextureLocation(EchoBounceOrbEntity entity) {
        return BODIES.get(OrbVisuals.style(entity.getVisualVariant()));
    }
}
