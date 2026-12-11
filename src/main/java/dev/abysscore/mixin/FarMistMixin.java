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
    @Unique private int abyss$caveLocation = -1;
    @Unique private int abyss$cloudLocation = -1;

    @ModifyVariable(method = "link", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private static String abyss$addMist(String source) {
        String anchor = "fog = max(fog, earth_edge);";
        String uniform = "uniform vec4 earth_FogColor;";
        if (!source.contains(anchor) || !source.contains(uniform)) return source;
        String apply = "if (fog > 0.0) colour.rgb = mix(colour.rgb, earth_FogColor.rgb, fog * earth_FogColor.a);";
        if (!source.contains(apply)) return source;
        return source.replace(uniform, uniform + """
                
                uniform float abyss_Mist;
                uniform float abyss_Cave;
                uniform float abyss_CloudFog;
                """)
            .replace(apply, """
                // Clouds are composited once using scene depth. Preserve the native LOD fades.
                if (abyss_Mist > 0.5) {
                    fog = max(earth_edge, 1.0 - viewFade);
                    fog = max(fog, abyss_Cave * smoothstep(47.0,620.0,earth_distance));
                    fog = max(fog, abyss_CloudFog * smoothstep(145.0,700.0,earth_distance));
                }
                """ + apply);
    }
    @Inject(method = "location(Ljava/lang/String;)I", at = @At("RETURN"))
    private void abyss$mistUniform(String name, CallbackInfoReturnable<Integer> result) {
        if (!"earth_FogColor".equals(name)) return;
        if (abyss$mistLocation == Integer.MIN_VALUE) {
            abyss$mistLocation = GL20C.glGetUniformLocation(id, "abyss_Mist");
            abyss$caveLocation = GL20C.glGetUniformLocation(id, "abyss_Cave");
            abyss$cloudLocation = GL20C.glGetUniformLocation(id, "abyss_CloudFog");
        }
        if (abyss$mistLocation < 0) return;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        GL20C.glUniform1f(abyss$mistLocation, CloudBankRenderer.replacesClouds(camera) ? 1F : 0F);
        if (abyss$caveLocation >= 0) GL20C.glUniform1f(abyss$caveLocation, AbyssFog.caveDensity(camera));
        if (abyss$cloudLocation >= 0) GL20C.glUniform1f(abyss$cloudLocation, AbyssFog.cloudDensity(camera));
    }
}
