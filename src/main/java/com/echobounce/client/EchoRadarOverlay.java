package com.echobounce.client;

import com.echobounce.EchoBounceOrbMod;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;

@Mod.EventBusSubscriber(modid = EchoBounceOrbMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EchoRadarOverlay {
    private static final int MAX_MARKERS = 256;
    private static final double BOX_PADDING = 0.025;
    private static final Map<BlockPos, Long> MARKERS = new LinkedHashMap<>();
    private static final BufferBuilder BUFFER = new BufferBuilder(256);
    private static final PoseStack WORLD_VIEW = new PoseStack();

    private static boolean capturedWorldView;
    private static ClientLevel markerLevel;
    private static long tick;

    private EchoRadarOverlay() {}

    /** Adds a radar result on the client main thread. */
    public static void show(ResourceKey<Level> dimension, List<BlockPos> positions, int durationTicks) {
        ClientLevel level = Minecraft.getInstance().level;
        syncLevel(level);
        if (level == null || !level.dimension().equals(dimension) || durationTicks <= 0) return;

        prune(level);
        long expiresAt = tick + durationTicks;
        for (BlockPos pos : positions) {
            if (level.isOutsideBuildHeight(pos) || isNoLongerOre(level, pos)) continue;
            // Reinsertion refreshes eviction order without shortening an earlier, longer ping.
            BlockPos key = pos.immutable();
            Long previous = MARKERS.remove(key);
            if (MARKERS.size() >= MAX_MARKERS) {
                var oldest = MARKERS.keySet().iterator();
                oldest.next();
                oldest.remove();
            }
            MARKERS.put(key, previous == null ? expiresAt : Math.max(previous, expiresAt));
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        syncLevel(level);
        if (level != null && !minecraft.isPaused()) {
            ++tick;
            prune(level);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel level && level == markerLevel) syncLevel(null);
    }

    private static void syncLevel(ClientLevel level) {
        // A different ClientLevel with the same dimension key (e.g. reconnect) must not reuse markers.
        if (markerLevel != level) {
            markerLevel = level;
            capturedWorldView = false;
            MARKERS.clear();
            tick = 0;
        }
    }

    private static void prune(ClientLevel level) {
        // Keep the expiry tick itself so a one-tick packet queued just before a tick can still render.
        MARKERS.entrySet().removeIf(entry -> entry.getValue() < tick || isNoLongerOre(level, entry.getKey()));
    }

    private static boolean isNoLongerOre(ClientLevel level, BlockPos pos) {
        LevelChunk chunk = level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false);
        return chunk != null && !chunk.getBlockState(pos).is(Tags.Blocks.ORES);
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        var stage = event.getStage();
        if (stage != RenderLevelStageEvent.Stage.AFTER_WEATHER && stage != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        syncLevel(Minecraft.getInstance().level);
        if (stage == RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            // Forge 1.20.1 supplies the world (yaw/pitch/roll) pose here. AFTER_LEVEL instead
            // supplies the projection-building stack, which makes the marks follow the screen.
            if (!MARKERS.isEmpty()) {
                var world = event.getPoseStack().last();
                WORLD_VIEW.last().pose().set(world.pose());
                WORLD_VIEW.last().normal().set(world.normal());
                capturedWorldView = true;
            }
            return;
        }
        // Draw on the main framebuffer after Fabulous transparency composition, using this frame's world pose.
        if (!capturedWorldView) return;
        capturedWorldView = false;
        if (MARKERS.isEmpty()) return;

        PoseStack pose = WORLD_VIEW;
        Vec3 camera = event.getCamera().getPosition();
        ShaderInstance previousShader = RenderSystem.getShader();
        float[] previousColor = RenderSystem.getShaderColor().clone();
        float previousWidth = RenderSystem.getShaderLineWidth();
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int blendRgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        int blendAlpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);

        try {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getRendertypeLinesShader);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            // Dark underlay keeps the cyan core readable over bright terrain, snow, and lava.
            RenderSystem.lineWidth(5.0f);
            drawBoxes(pose, camera, 0.02f, 0.14f, 0.18f);
            RenderSystem.lineWidth(2.5f);
            drawBoxes(pose, camera, 0.15f, 1.0f, 1.0f);
        } finally {
            RenderSystem.setShader(() -> previousShader);
            RenderSystem.setShaderColor(previousColor[0], previousColor[1], previousColor[2], previousColor[3]);
            RenderSystem.lineWidth(previousWidth);
            GL20.glBlendEquationSeparate(blendRgb, blendAlpha);
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            if (blend) RenderSystem.enableBlend();
            else RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull();
            else RenderSystem.disableCull();
            RenderSystem.depthMask(depthWrite);
            if (depthTest) RenderSystem.enableDepthTest();
            else RenderSystem.disableDepthTest();
        }
    }

    private static void drawBoxes(PoseStack pose, Vec3 camera, float red, float green, float blue) {
        BUFFER.begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
        try {
            for (BlockPos pos : MARKERS.keySet()) {
                // Subtract in doubles before the pose transforms these coordinates to floats.
                double x = pos.getX() - camera.x;
                double y = pos.getY() - camera.y;
                double z = pos.getZ() - camera.z;
                LevelRenderer.renderLineBox(pose, BUFFER, x - BOX_PADDING, y - BOX_PADDING, z - BOX_PADDING,
                        x + 1 + BOX_PADDING, y + 1 + BOX_PADDING, z + 1 + BOX_PADDING, red, green, blue, 1.0f);
            }
            BufferUploader.drawWithShader(BUFFER.end());
        } finally {
            if (BUFFER.building()) BUFFER.end().release();
        }
    }
}
