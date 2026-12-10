package dev.abysscore.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.abysscore.world.AbyssFarWorkerWake;
import dev.abysscore.world.MassifGenerator;
import io.github.pirut.chunks3.gen.CubeGenerator;
import io.github.pirut.chunks3.far.FarServer;
import io.github.pirut.chunks3.far.FarWorkers;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = FarServer.class, remap = false)
abstract class AbyssFarServerWakeMixin {
    @Shadow @Final private CubeGenerator generator;
    @Unique private static final boolean abyssCore$blockingWake = Boolean.getBoolean("abyss.keepBlockingFarWake");

    @WrapOperation(method = "nearWaiting", at = @At(value = "INVOKE",
            target = "Lio/github/pirut/chunks3/far/FarWorkers;hold(Z)V"))
    private void abyssCore$holdWithoutServerWait(FarWorkers workers, boolean held, Operation<Void> original) {
        if (!abyssCore$blockingWake && generator instanceof MassifGenerator) {
            ((AbyssFarWorkerWake) (Object) workers).abyssCore$holdWithoutWaiting(held);
        } else original.call(workers, held);
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lio/github/pirut/chunks3/far/FarWorkers;giveWay(I)V"))
    private void abyssCore$resumeWithoutServerWait(FarWorkers workers, int taken, Operation<Void> original) {
        if (!abyssCore$blockingWake && generator instanceof MassifGenerator) {
            ((AbyssFarWorkerWake) (Object) workers).abyssCore$giveWayWithoutWaiting(taken);
        } else original.call(workers, taken);
    }
}
