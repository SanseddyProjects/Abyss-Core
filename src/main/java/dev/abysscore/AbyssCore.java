package dev.abysscore;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.fml.common.Mod;

@Mod(AbyssCore.ID)
public final class AbyssCore {
    public static final String ID = "abyss_core";
    public static final ResourceKey<Biome> NATURAL_DESCENTS = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "natural_descents"));
    public static final ResourceKey<Biome> STONY_CLIFFS = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "stony_cliffs"));
    public static final ResourceKey<Biome> BRANCHING_ISLES = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "branching_isles"));
    public static final ResourceKey<Biome> KARST_MASSIFS = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "karst_massifs"));
    public static final ResourceKey<Biome> HANGING_ISLANDS = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "hanging_islands"));
    public static final ResourceKey<Biome> ROOTED_MASSIFS = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "rooted_massifs"));
    public static final ResourceKey<Biome> ALPINE_RIDGES = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "alpine_ridges"));
    public static final ResourceKey<Biome> CLIFF_DESCENTS = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "cliff_descents"));
    public static final ResourceKey<Biome> WALKABLE_DESCENTS = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "walkable_descents"));
    public static final ResourceKey<Biome> DEEP_TERRACES = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "deep_terraces"));
    public static final ResourceKey<Biome> ABYSS_WORLD = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "world_above_abyss"));
    public static final ResourceKey<Biome> LARGE_BIOMES = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "large_biomes"));
    public static final ResourceKey<Biome> WATERSHED_BIOME = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "watersheds"));
    public static final ResourceKey<Biome> RIVER_BIOME = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "highland_rivers"));
    public static final ResourceKey<Biome> SPILLWAY_BIOME = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "spillways"));
    public static final ResourceKey<Biome> SUMMIT_BIOME = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "vanilla_summits"));
    public static final ResourceKey<Biome> CAVERN_BIOME = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "caverns"));
    public static final ResourceKey<Biome> HIGHLAND_BIOME = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "highlands"));
    public static final ResourceKey<Biome> DECOR_BIOME = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "massifs_v3"));
    public static final ResourceKey<Biome> COAST_BIOME = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "massifs_v2"));
    public static final ResourceKey<Biome> CARRIER_BIOME = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ID, "massifs"));

    public static boolean hasSummitBiomes(Holder<Biome> marker) {
        return marker.is(SUMMIT_BIOME) || marker.is(SPILLWAY_BIOME) || marker.is(RIVER_BIOME)
                || marker.is(WATERSHED_BIOME) || marker.is(LARGE_BIOMES) || marker.is(ABYSS_WORLD)
                || marker.is(DEEP_TERRACES) || marker.is(WALKABLE_DESCENTS) || marker.is(CLIFF_DESCENTS)
                || marker.is(ALPINE_RIDGES) || marker.is(ROOTED_MASSIFS) || marker.is(HANGING_ISLANDS)
                || marker.is(KARST_MASSIFS) || marker.is(BRANCHING_ISLES) || marker.is(STONY_CLIFFS)
                || marker.is(NATURAL_DESCENTS);
    }
}
