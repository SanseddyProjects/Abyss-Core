package dev.abysscore.world;

import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;

/** Vanilla horizontal climate scales; the actual hydrology determines wet biomes. */
final class SummitClimate {
    private final Registry<Biome> biomes;
    private final MultiNoiseBiomeSource source;
    private final Climate.Sampler sampler;
    private final int horizontalScale;
    private final AtomicReferenceArray<Cell> cache=new AtomicReferenceArray<>(8192);

    SummitClimate(RegistryAccess access,long seed,boolean large) {
        biomes=access.registryOrThrow(Registries.BIOME);
        horizontalScale=large?4:1;
        var settings=access.registryOrThrow(Registries.NOISE_SETTINGS)
                .getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD);
        var original=RandomState.create(settings.value(),access.lookupOrThrow(Registries.NOISE),seed).sampler();
        sampler=new Climate.Sampler(original.temperature(),original.humidity(),original.continentalness(),original.erosion(),
                DensityFunctions.constant(0.0),original.weirdness(),original.spawnTarget());
        source=MultiNoiseBiomeSource.createFromPreset(access.registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
    }

    Holder<Biome> land(int x,int z) {
        int qx=Math.floorDiv(QuartPos.fromBlock(x),horizontalScale);
        int qz=Math.floorDiv(QuartPos.fromBlock(z),horizontalScale);
        long key=((long)qx<<32)^(qz&0xffffffffL);
        int slot=(int)MassifTerrain.mix(key)&(cache.length()-1);
        var cached=cache.get(slot);
        if(cached!=null&&cached.key()==key)return cached.biome();
        var point=sampler.sample(qx,16,qz);
        var raw=source.getNoiseBiome(point);
        if(aquatic(raw)) {
            raw=source.getNoiseBiome(new Climate.TargetPoint(point.temperature(),point.humidity(),
                    Climate.quantizeCoord(.32f),point.erosion(),point.depth(),Climate.quantizeCoord(.3f)));
            if(aquatic(raw))
                raw=biomes.getHolderOrThrow(point.temperature()<Climate.quantizeCoord(-.45f)?Biomes.SNOWY_PLAINS:Biomes.PLAINS);
        }
        cache.set(slot,new Cell(key,raw));
        return raw;
    }

    private static boolean aquatic(Holder<Biome> b){
        return b.is(BiomeTags.IS_OCEAN)||b.is(BiomeTags.IS_BEACH)||b.is(BiomeTags.IS_RIVER);
    }

    Holder<Biome> surface(int x,int z,boolean wet) {
        var dry=land(x,z);
        return wet?biomes.getHolderOrThrow(dry.value().getBaseTemperature()<.15f?Biomes.FROZEN_RIVER:Biomes.RIVER):dry;
    }

    private record Cell(long key,Holder<Biome> biome){}
}
