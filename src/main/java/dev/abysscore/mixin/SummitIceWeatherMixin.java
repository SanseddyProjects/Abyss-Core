package dev.abysscore.mixin;

import dev.abysscore.world.MassifGenerator;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Biome.class)
abstract class SummitIceWeatherMixin {
    @Inject(method="shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Z)Z",
            at=@At("HEAD"),cancellable=true)
    private void abyssCore$keepIceChannelsOpen(LevelReader level, BlockPos pos, boolean checkNeighbors,
                                              CallbackInfoReturnable<Boolean> result) {
        if(level instanceof ServerLevel server && CubicLevel.of(server) instanceof ServerCubeWorld world
                && world.generator() instanceof MassifGenerator terrain
                && terrain.keepsOpenWater(pos.getX(),pos.getY(),pos.getZ())) result.setReturnValue(false);
    }
}
