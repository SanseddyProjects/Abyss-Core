package dev.abysscore.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.abysscore.AbyssCore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11C;

@EventBusSubscriber(modid = AbyssCore.ID, value = Dist.CLIENT)
public final class CloudBankRenderer {
    private static ShaderInstance shader;
    private static final Matrix4f INV = new Matrix4f();
    private CloudBankRenderer() {}

    public static boolean replacesClouds(net.minecraft.client.Camera camera) {
        return shader != null && AbyssFog.active(camera);
    }

    public static String surfaceShader() {
        return Source.GLSL;
    }

    private static final class Source {
        private static final String GLSL = read();
        private static String read() {
            try (var in = CloudBankRenderer.class.getResourceAsStream("/assets/abyss_core/shaders/include/cloud_bank.glsl")) {
                if (in == null) throw new IOException("Missing cloud_bank.glsl");
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new IllegalStateException("Could not load Abyss cloud shading", e);
            }
        }
    }

    @EventBusSubscriber(modid = AbyssCore.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Shaders {
        @SubscribeEvent
        public static void register(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(AbyssCore.ID, "cloud_bank"),
                    DefaultVertexFormat.POSITION), built -> shader = built);
        }
    }

    public static float daylight() {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return 1F;
        float t = mc.getTimer().getGameTimeDeltaPartialTick(false);
        float s = Mth.clamp((Mth.cos(mc.level.getSunAngle(t)) + .2F) / .46F, 0F, 1F);
        return .25F + .75F * s*s*(3F - 2F*s);
    }

    public static float windSeconds() {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return 0F;
        return (float)((mc.level.getGameTime() + (double)mc.getTimer().getGameTimeDeltaPartialTick(false)) * .05);
    }

    public static float rain() {
        var mc = Minecraft.getInstance();
        return mc.level == null ? 0F : mc.level.getRainLevel(mc.getTimer().getGameTimeDeltaPartialTick(false));
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY || shader == null
                || !AbyssFog.active(event.getCamera())) return;
        var pos = event.getCamera().getPosition();
        var previous = RenderSystem.getShader();
        // Background only: loaded chunks, entities and native LOD write over this.
        boolean depthOn = GL11C.glIsEnabled(GL11C.GL_DEPTH_TEST);
        boolean depthWrites = GL11C.glGetBoolean(GL11C.GL_DEPTH_WRITEMASK);
        boolean blendOn = GL11C.glIsEnabled(GL11C.GL_BLEND);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            RenderSystem.setShader(() -> shader);
            INV.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).invert();
            shader.safeGetUniform("AbyssInvViewProj").set(INV);
            shader.safeGetUniform("AbyssEye").set((float)pos.x, (float)pos.y, (float)pos.z);
            float[] color = RenderSystem.getShaderFogColor();
            shader.safeGetUniform("AbyssSky").set(color[0], color[1], color[2]);
            shader.safeGetUniform("AbyssWeather").set(daylight(), rain(), windSeconds());
            shader.safeGetUniform("AbyssRoof").set(AbyssFog.caveRoofMasksSky(event.getCamera()) ? 1F : 0F);
            var quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            quad.addVertex(-1, -1, 0);
            quad.addVertex( 1, -1, 0);
            quad.addVertex( 1,  1, 0);
            quad.addVertex(-1,  1, 0);
            BufferUploader.drawWithShader(quad.buildOrThrow());
        } finally {
            RenderSystem.setShader(() -> previous);
            RenderSystem.depthMask(depthWrites);
            if (depthOn) RenderSystem.enableDepthTest();
            if (!blendOn) RenderSystem.disableBlend();
        }
    }
}
