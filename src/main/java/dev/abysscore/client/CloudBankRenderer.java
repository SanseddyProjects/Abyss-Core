package dev.abysscore.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.abysscore.AbyssCore;
import java.io.IOException;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL14C;

@EventBusSubscriber(modid = AbyssCore.ID, value = Dist.CLIENT)
public final class CloudBankRenderer {
    private static final float BOTTOM = 1015F, TOP = 1240F;
    private static ShaderInstance shader;
    private static TextureTarget sceneDepth;
    private static final Matrix4f INV = new Matrix4f();
    private static final BooleanSupplier EXTERNAL_SHADER = externalShaderCheck();
    private CloudBankRenderer() {}

    public static boolean replacesClouds(Camera camera) {
        return shader != null && !EXTERNAL_SHADER.getAsBoolean() && AbyssFog.active(camera);
    }

    private static BooleanSupplier externalShaderCheck() {
        if (!ModList.get().isLoaded("iris")) return () -> false;
        try {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var instance = api.getMethod("getInstance").invoke(null);
            var active = api.getMethod("isShaderPackInUse");
            return () -> {
                try {
                    return (boolean) active.invoke(instance);
                } catch (ReflectiveOperationException e) {
                    return true;
                }
            };
        } catch (ReflectiveOperationException | LinkageError e) {
            return () -> true;
        }
    }

    @EventBusSubscriber(modid = AbyssCore.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Shaders {
        @SubscribeEvent
        public static void register(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(AbyssCore.ID, "cloud_bank"),
                    DefaultVertexFormat.POSITION), built -> {
                        shader = built;
                        if (sceneDepth != null) {
                            sceneDepth.destroyBuffers();
                            sceneDepth = null;
                        }
                    });
        }
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !replacesClouds(event.getCamera())) return;
        var mc = Minecraft.getInstance();
        var target = mc.getMainRenderTarget();
        if (target.getDepthTextureId() <= 0 || target.viewWidth <= 0 || target.viewHeight <= 0) return;
        if (sceneDepth == null) sceneDepth = new TextureTarget(target.width, target.height, true, Minecraft.ON_OSX);
        else if (sceneDepth.width != target.width || sceneDepth.height != target.height)
            sceneDepth.resize(target.width, target.height, Minecraft.ON_OSX);
        // Copy opaque terrain depth once. The cloud pass sees both native cubes and Chunks3 LOD.
        sceneDepth.copyDepthFrom(target);
        target.bindWrite(true);
        var pos = event.getCamera().getPosition();
        float tick = mc.getTimer().getGameTimeDeltaPartialTick(false);
        var level = mc.level;
        float sun = level.getSunAngle(tick);
        float daylight = Mth.clamp((Mth.cos(sun) + .22F) / .56F, 0F, 1F);
        daylight = .21F + .79F * daylight * daylight * (3F - 2F * daylight);
        var previous = RenderSystem.getShader();
        boolean depthOn = GL11C.glIsEnabled(GL11C.GL_DEPTH_TEST);
        boolean depthWrites = GL11C.glGetBoolean(GL11C.GL_DEPTH_WRITEMASK);
        boolean blendOn = GL11C.glIsEnabled(GL11C.GL_BLEND);
        int srcRgb = GL11C.glGetInteger(GL14C.GL_BLEND_SRC_RGB);
        int dstRgb = GL11C.glGetInteger(GL14C.GL_BLEND_DST_RGB);
        int srcAlpha = GL11C.glGetInteger(GL14C.GL_BLEND_SRC_ALPHA);
        int dstAlpha = GL11C.glGetInteger(GL14C.GL_BLEND_DST_ALPHA);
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
            float storm = Mth.clamp(level.getRainLevel(tick) * .75F + level.getThunderLevel(tick) * .35F, 0F, 1F);
            float wind = (float) ((level.getGameTime() + (double) tick) * .05);
            shader.safeGetUniform("AbyssWeather").set(daylight, storm, wind);
            shader.safeGetUniform("AbyssSun").set(-Mth.sin(sun), Mth.cos(sun), 0F);
            shader.safeGetUniform("AbyssBand").set(BOTTOM, TOP);
            shader.safeGetUniform("AbyssDepthScale").set((float) target.viewWidth / target.width,
                    (float) target.viewHeight / target.height);
            shader.safeGetUniform("AbyssRoof").set(AbyssFog.caveRoofMasksSky(event.getCamera()) ? 1F : 0F);
            shader.setSampler("AbyssDepth", sceneDepth.getDepthTextureId());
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
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            if (blendOn) RenderSystem.enableBlend();
            else RenderSystem.disableBlend();
        }
    }
}
