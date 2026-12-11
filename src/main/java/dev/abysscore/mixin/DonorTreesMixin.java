package dev.abysscore.mixin;

import dev.abysscore.world.SummitDonor;
import io.github.pirut.chunks3.gen.SurfaceGenerator;
import io.github.pirut.chunks3.gen.SurfaceGenerator.Surface;
import io.github.pirut.chunks3.gen.SurfaceGenerator.Tree;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "io.github.pirut.chunks3.gen.Trees", remap = false)
abstract class DonorTreesMixin {
    @Shadow @Final private SurfaceGenerator gen;

    @Inject(method = "fits", at = @At("RETURN"), cancellable = true)
    private void abyssCore$treeFooting(Surface surface, Tree kind, @Coerce Object regional,
                                      int x, int y, int z, int water, CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() && gen instanceof SummitDonor donor && !donor.abyssCore$allowsTree(x, y, z, kind))
            result.setReturnValue(false);
    }
}
