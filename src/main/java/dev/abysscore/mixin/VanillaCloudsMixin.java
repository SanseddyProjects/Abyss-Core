package dev.abysscore.mixin;

import dev.abysscore.client.CloudBankRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class VanillaCloudsMixin {
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void abyss$onlyOneCloudBank(CallbackInfo result) {
        if (CloudBankRenderer.replacesClouds(Minecraft.getInstance().gameRenderer.getMainCamera())) result.cancel();
    }
}
