package dev.abysscore.mixin;

import dev.abysscore.client.AbyssFog;
import dev.abysscore.client.CloudBankRenderer;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL20C;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The pinned Chunks3 beta.12 native color path; no changes to depth, culling or shader packs. */
@Mixin(targets = "io.github.pirut.chunks3.client.FarGpu$Program", remap = false)
abstract class FarMistMixin {
    @Shadow @Final private int id;
    @Unique private int abyss$mistLocation = Integer.MIN_VALUE;
    @Unique private int abyss$weatherLocation = -1;
    @Unique private int abyss$caveLocation = -1;

    @ModifyVariable(method = "link", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private static String abyss$addMist(String source) {
        String anchor = "fog = max(fog, earth_edge);";
        String uniform = "uniform vec4 earth_FogColor;";
        if (!source.contains(anchor) || !source.contains(uniform) || !source.contains("earth_worldY")) return source;
        String apply = "if (fog > 0.0) colour.rgb = mix(colour.rgb, earth_FogColor.rgb, fog * earth_FogColor.a);";
        if (!source.contains(apply)) return source;
        return source.replace(uniform, uniform + """
                
                uniform ivec3 earth_CameraBlock;
                uniform vec3 earth_CameraFraction;
                uniform float abyss_Mist;
                uniform float abyss_Cave;
                uniform vec3 abyss_Weather;
                """ + CloudBankRenderer.surfaceShader())
            .replace(anchor, anchor + """

                vec4 abyssCover = vec4(0.0);
                #if defined(EARTH_RELIEF) || defined(EARTH_ATMOSPHERE)
                if (abyss_Mist > 0.5) {
                    vec3 eye = vec3(earth_CameraBlock) + earth_CameraFraction;
                    vec3 delta = vec3(earth_position.x, earth_worldY, earth_position.z);
                    abyssCover = abyss_cloud(eye, delta, earth_FogColor.rgb, abyss_Weather);
                }
                #endif
                """)
            .replace(apply, """
                // The Abyss sky is clear beyond the cloud bank. Preserve only the
                // native fades at the actual horizontal and vertical LOD borders.
                if (abyss_Mist > 0.5) {
                    fog = max(earth_edge, 1.0 - viewFade);
                    fog = max(fog, abyss_Cave * smoothstep(47.0,620.0,earth_distance));
                }
                """ + apply + "\n    colour.rgb = mix(colour.rgb, abyssCover.rgb, abyssCover.a);");
    }
    @Inject(method = "location(Ljava/lang/String;)I", at = @At("RETURN"))
    private void abyss$mistUniform(String name, CallbackInfoReturnable<Integer> result) {
        if (!"earth_FogColor".equals(name)) return;
        if (abyss$mistLocation == Integer.MIN_VALUE) {
            abyss$mistLocation = GL20C.glGetUniformLocation(id, "abyss_Mist");
            abyss$weatherLocation = GL20C.glGetUniformLocation(id, "abyss_Weather");
            abyss$caveLocation = GL20C.glGetUniformLocation(id, "abyss_Cave");
        }
        if (abyss$mistLocation < 0) return;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        GL20C.glUniform1f(abyss$mistLocation, AbyssFog.active(camera) ? 1F : 0F);
        if (abyss$caveLocation >= 0) GL20C.glUniform1f(abyss$caveLocation, AbyssFog.caveDensity(camera));
        if (abyss$weatherLocation >= 0)
            GL20C.glUniform3f(abyss$weatherLocation, CloudBankRenderer.daylight(),
                    CloudBankRenderer.rain(), CloudBankRenderer.windSeconds());
    }
}
