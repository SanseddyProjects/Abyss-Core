package dev.abysscore.mixin;

import dev.abysscore.AbyssCore;
import dev.abysscore.world.MassifGenerator;
import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.gen.CubeGenerator;
import java.nio.file.Path;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Cubic.class, remap = false)
abstract class CubicGeneratorMixin {
    // Beta.12 has global explicit registration, but no per-preset factory.
    // Keep Chunks3's normal carrier adoption and select ours only for its saved marker biome.
    @Inject(method = "open", at = @At("HEAD"), cancellable = true)
    private static void abyssCore$selectPrototype(ServerLevel level, Path folder, CallbackInfoReturnable<CubeGenerator> result) {
        if (!level.dimension().equals(Level.OVERWORLD) || !level.dimensionTypeRegistration().is(Cubic.CUBIC_TYPE)) return;
        var source = level.getChunkSource().getGenerator().getBiomeSource();
        var biomes = source.possibleBiomes();
        if (biomes.size() != 1) return;
        var marker = biomes.iterator().next();
        int generation = marker.is(AbyssCore.COHERENT_GEOLOGY) ? 34 : marker.is(AbyssCore.SKY_ARCHWAYS) ? 33 :
                marker.is(AbyssCore.LAYERED_ECOLOGIES) ? 32 :
                marker.is(AbyssCore.STRUCTURED_MASSIFS) ? 30 : marker.is(AbyssCore.NATURAL_MASSIFS) ? 29 : marker.is(AbyssCore.WEATHERED_MASSIFS) ? 28 : marker.is(AbyssCore.VOLUMETRIC_MASSIFS) ? 27 :
                marker.is(AbyssCore.LAYERED_WALLS) ? 26 :
                marker.is(AbyssCore.MASSIF_FLANKS) ? 25 : marker.is(AbyssCore.ROCKY_FLANKS) ? 24 :
                marker.is(AbyssCore.FLANK_DESCENTS) ? 23 :
                marker.is(AbyssCore.RIVER_VALLEYS) ? 22 : marker.is(AbyssCore.NATURAL_DESCENTS) ? 21 : marker.is(AbyssCore.STONY_CLIFFS) ? 20 : marker.is(AbyssCore.BRANCHING_ISLES) ? 19 : marker.is(AbyssCore.KARST_MASSIFS) ? 18 : marker.is(AbyssCore.HANGING_ISLANDS) ? 17 : marker.is(AbyssCore.ROOTED_MASSIFS) ? 16 : marker.is(AbyssCore.ALPINE_RIDGES) ? 15 : marker.is(AbyssCore.CLIFF_DESCENTS) ? 14 : marker.is(AbyssCore.WALKABLE_DESCENTS) ? 13 : marker.is(AbyssCore.DEEP_TERRACES) ? 12 : marker.is(AbyssCore.ABYSS_WORLD) ? 11 : marker.is(AbyssCore.LARGE_BIOMES) ? 10 : marker.is(AbyssCore.WATERSHED_BIOME) ? 9 : marker.is(AbyssCore.RIVER_BIOME) ? 8 : marker.is(AbyssCore.SPILLWAY_BIOME) ? 7 : marker.is(AbyssCore.SUMMIT_BIOME) ? 6 : marker.is(AbyssCore.CAVERN_BIOME) ? 5 : marker.is(AbyssCore.HIGHLAND_BIOME) ? 4 : marker.is(AbyssCore.DECOR_BIOME) ? 3 : marker.is(AbyssCore.COAST_BIOME) ? 2 : 1;
        if (marker.is(AbyssCore.SHARP_ESCARPMENTS)) generation = 31;
        if (generation == 1 && !marker.is(AbyssCore.CARRIER_BIOME)) return;
        result.setReturnValue(new MassifGenerator(level.getSeed(), level.registryAccess().registryOrThrow(Registries.BIOME), generation, level.registryAccess()));
    }
}
