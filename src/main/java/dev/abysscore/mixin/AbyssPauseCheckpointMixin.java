package dev.abysscore.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.abysscore.client.AbyssTickWatch;
import net.minecraft.client.server.IntegratedServer;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Opening/closing the pause screen is not a request for a full save sweep. */
@Mixin(IntegratedServer.class)
abstract class AbyssPauseCheckpointMixin {
    @Unique
    private boolean abyssCore$keepPauseCheckpoint(IntegratedServer server) {
        return Boolean.getBoolean("abyss.pauseCheckpoint") || server.isPublished()
                || !AbyssTickWatch.isAbyss(server);
    }

    @WrapOperation(method="tickServer", at=@At(value="INVOKE",
            target="Lnet/minecraft/client/server/IntegratedServer;saveEverything(ZZZ)Z"))
    private boolean abyssCore$skipPauseCheckpoint(IntegratedServer server, boolean suppressLog,
                                                   boolean flush, boolean force, Operation<Boolean> original) {
        if (flush || force || abyssCore$keepPauseCheckpoint(server)) return original.call(server,suppressLog,flush,force);
        // Only this IntegratedServer.tickServer call is bypassed. The normal
        // MinecraftServer autosave, explicit saves and final shutdown are untouched.
        return false;
    }

    @WrapOperation(method="tickServer", at=@At(value="INVOKE", remap=false,
            target="Lorg/slf4j/Logger;info(Ljava/lang/String;)V"))
    private void abyssCore$describePause(Logger logger,String originalMessage,Operation<Void> original) {
        if(abyssCore$keepPauseCheckpoint((IntegratedServer)(Object)this))original.call(logger,originalMessage);
        else logger.debug("Pausing Abyss Core; periodic and final checkpoints remain enabled");
    }
}
