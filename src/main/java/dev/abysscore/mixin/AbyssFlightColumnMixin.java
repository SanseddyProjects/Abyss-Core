package dev.abysscore.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.abysscore.world.AbyssFlightScope;
import io.github.pirut.chunks3.CubicLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Entity.class)
abstract class AbyssFlightColumnMixin {
    @WrapOperation(method = "setPosRaw", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getChunk(II)Lnet/minecraft/world/level/chunk/LevelChunk;"))
    private LevelChunk abyssCore$skipRedundantFlightColumn(Level level, int x, int z, Operation<LevelChunk> original) {
        // NeoForge's trailing ensure-loaded call discards the result. In an Abyss cube column,
        // collision, block reads and streaming belong to Chunks3, not to that placeholder column.
        // Leave the actual movement and tracking alone, and preserve the call outside the flight scope.
        if (AbyssFlightScope.activeFor(this) && CubicLevel.at(level, x << 4, z << 4) != null) {
            return null;
        }
        return original.call(level, x, z);
    }
}
