package dev.abysscore.world;

import dev.abysscore.AbyssCore;
import io.github.pirut.chunks3.far.Far;
import io.github.pirut.chunks3.gen.CubeGenerator;
import io.github.pirut.chunks3.gen.FarColumn;
import io.github.pirut.chunks3.gen.FarSurfacePacket;
import io.github.pirut.chunks3.gen.SurfaceGenerator.Tree;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.core.IdMap;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;

public final class MassifGenerator implements CubeGenerator {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), ROCK = Blocks.STONE.defaultBlockState(),
            BEDROCK = Blocks.BEDROCK.defaultBlockState(), LOAM = Blocks.DIRT.defaultBlockState(),
            GRASS = Blocks.GRASS_BLOCK.defaultBlockState(), WATER = Blocks.WATER.defaultBlockState(),
            GRAVEL = Blocks.GRAVEL.defaultBlockState(), PEBBLES = Blocks.COARSE_DIRT.defaultBlockState();
    private static final BlockState FALLING = WATER.setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL,8);
    private static final BlockState SHELF=Blocks.TUFF.defaultBlockState();
    private static final BlockState MOSS=Blocks.MOSS_BLOCK.defaultBlockState();
    private static final BlockState ANDESITE = Blocks.ANDESITE.defaultBlockState();
    private static final BlockState MOSSY_STONE = Blocks.MOSSY_COBBLESTONE.defaultBlockState();
    private static final BlockState ROOF_LICHEN=Blocks.GLOW_LICHEN.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(Direction.UP),true);
    private static final int FLOOR = MassifTerrain.FLOOR, CEILING = MassifTerrain.CEILING;
    private static final int CACHE_SIZE = 2048;
    private final java.util.function.IntBinaryOperator terrain;
    private final int generation;
    private final long seed;
    private final CoherentGeology coherent;
    private final AtomicReferenceArray<CoherentPlan> dryColumns;
    private final AtomicReferenceArray<CoherentPlan> wetColumns;
    private final AtomicReferenceArray<PaintedColumn> paintedColumns;
    private final AtomicReferenceArray<CoherentTile> coherentTiles;
    private final AtomicReferenceArray<CoherentLandmarks> coherentLandmarks;
    private final boolean legacySpillways;
    private final boolean stonyCliffs;
    private final SurfaceDecor decor;
    private final HighlandTerrain highland;
    private final VanillaSummits summits;
    private final CavernTerrain caves;
    private final HighlandFeatures wilderness;
    private final WoodlandFeatures woodland;
    private final StoneArches arches;
    private final SkyArches skyArches;
    private final MassifLandmarks landmarks;
    private final CavernLinks cavernLinks;
    private final FlankGeology flankGeology;
    private final FlankFlora flankFlora;
    private final RiverOutlets outlets;
    private final boolean rockyFlanks;
    private final boolean macroFlanks;
    private final boolean layeredWalls;
    private final boolean independent;
    private final boolean weathered;
    private final boolean naturalized;
    private final boolean structured;
    private final RegistryAccess registries;
    private final Holder<Biome> biome;
    private final Holder<Biome> subcloudBiome;
    private final List<Holder<Biome>> farBiomes;
    private final IdMap<Holder<Biome>> biomeIds;
    private final AtomicReferenceArray<Column> columns = new AtomicReferenceArray<>(CACHE_SIZE);
    private final AtomicReferenceArray<TreeFooting> donorFooting = new AtomicReferenceArray<>(8192);

    public MassifGenerator(long seed, Registry<Biome> biomes, int generation) {
        this(seed,biomes,generation,null);
    }

    public MassifGenerator(long seed, Registry<Biome> biomes, int generation, RegistryAccess access) {
        registries = access;
        this.generation = generation;
        this.seed = seed;
        boolean coherentGeneration = generation == 34;
        coherent = coherentGeneration ? new CoherentGeology(seed) : null;
        dryColumns = coherentGeneration ? new AtomicReferenceArray<>(8192) : null;
        wetColumns = coherentGeneration ? new AtomicReferenceArray<>(16384) : null;
        paintedColumns = coherentGeneration ? new AtomicReferenceArray<>(16384) : null;
        coherentTiles = coherentGeneration ? new AtomicReferenceArray<>(256) : null;
        coherentLandmarks = coherentGeneration ? new AtomicReferenceArray<>(512) : null;
        rockyFlanks = generation >= 24;
        macroFlanks = generation >= 25 && !coherentGeneration;
        layeredWalls = generation >= 26 && !coherentGeneration;
        independent = generation >= 27 && !coherentGeneration;
        weathered = generation >= 28;
        naturalized = generation >= 29;
        structured = generation >= 30;
        legacySpillways = generation < 18;
        stonyCliffs = generation >= 20;
        highland = generation >= 4 ? new HighlandTerrain(seed, generation>=11, generation>=13, generation>=14,
                generation>=15, generation==15 || generation==16, generation>=18, generation>=21, generation>=22,
                generation==23, rockyFlanks, generation>=31, coherent) : null;
        caves = generation >= 5 ? new CavernTerrain(highland, generation>=18) : null;
        cavernLinks=generation>=12?new CavernLinks(highland,caves,generation>=13,generation>=21):null;
        summits = generation >= 6 ? new VanillaSummits(highland,seed,java.util.Objects.requireNonNull(access), generation>=7,generation>=8,generation) : null;
        flankGeology = generation >= 23 && !coherentGeneration ? new FlankGeology(highland, rockyFlanks, summits, macroFlanks, layeredWalls,
                independent, weathered, naturalized, structured) : null;
        flankFlora = flankGeology == null ? null : new FlankFlora(highland, rockyFlanks, macroFlanks, layeredWalls, weathered,
                naturalized, structured, independent ? flankGeology::climbLane : null);
        terrain = summits != null ? summits::height : highland != null ? highland::height
                : generation >= 2 ? new CoastTerrain(seed)::height : new MassifTerrain(seed)::height;
        decor = generation >= 3 && summits == null ? new SurfaceDecor(seed, terrain) : null;
        wilderness = highland == null || summits != null ? null : new HighlandFeatures(highland, decor);
        woodland=generation>=11?new WoodlandFeatures(highland,summits,biomes,
                macroFlanks || coherentGeneration ? this::treeGround : null, layeredWalls || coherentGeneration):null;
        arches=generation>=11?new StoneArches(highland,summits):null;
        skyArches=generation==15?new SkyArches(highland,highland.coast)
                :generation>=33?new SkyArches(highland,highland.coast,true,
                        coherentGeneration ? this::primarySurface : null):null;
        landmarks = generation >= 16 ? new MassifLandmarks(highland, summits, generation>=17, generation>=19,
                coherentGeneration ? this::primarySurface : null) : null;
        outlets = weathered ? new RiverOutlets(summits, highland, this::baseSurface, coherentGeneration) : null;
        if (layeredWalls || coherentGeneration) summits.restrictTrees(this::donorTreeFits, this::donorCanopyFits);
        biome = biomes.getHolderOrThrow(switch (generation) {
            case 34 -> AbyssCore.COHERENT_GEOLOGY;
            case 33 -> AbyssCore.SKY_ARCHWAYS;
            case 32 -> AbyssCore.LAYERED_ECOLOGIES;
            case 31 -> AbyssCore.SHARP_ESCARPMENTS;
            case 30 -> AbyssCore.STRUCTURED_MASSIFS;
            case 29 -> AbyssCore.NATURAL_MASSIFS;
            case 28 -> AbyssCore.WEATHERED_MASSIFS;
            case 27 -> AbyssCore.VOLUMETRIC_MASSIFS;
            case 26 -> AbyssCore.LAYERED_WALLS;
            case 25 -> AbyssCore.MASSIF_FLANKS;
            case 24 -> AbyssCore.ROCKY_FLANKS;
            case 23 -> AbyssCore.FLANK_DESCENTS;
            case 22 -> AbyssCore.RIVER_VALLEYS;
            case 21 -> AbyssCore.NATURAL_DESCENTS;
            case 20 -> AbyssCore.STONY_CLIFFS;
            case 19 -> AbyssCore.BRANCHING_ISLES;
            case 18 -> AbyssCore.KARST_MASSIFS;
            case 17 -> AbyssCore.HANGING_ISLANDS;
            case 16 -> AbyssCore.ROOTED_MASSIFS;
            case 15 -> AbyssCore.ALPINE_RIDGES;
            case 14 -> AbyssCore.CLIFF_DESCENTS;
            case 13 -> AbyssCore.WALKABLE_DESCENTS;
            case 12 -> AbyssCore.DEEP_TERRACES;
            case 11 -> AbyssCore.ABYSS_WORLD;
            case 10 -> AbyssCore.LARGE_BIOMES;
            case 9 -> AbyssCore.WATERSHED_BIOME;
            case 8 -> AbyssCore.RIVER_BIOME;
            case 7 -> AbyssCore.SPILLWAY_BIOME;
            case 6 -> AbyssCore.SUMMIT_BIOME;
            case 5 -> AbyssCore.CAVERN_BIOME;
            case 4 -> AbyssCore.HIGHLAND_BIOME;
            case 3 -> AbyssCore.DECOR_BIOME;
            case 2 -> AbyssCore.COAST_BIOME;
            default -> AbyssCore.CARRIER_BIOME;
        });
        subcloudBiome = generation >= 32 ? biomes.getHolderOrThrow(AbyssCore.SUBCLOUD_ECOLOGY) : biome;
        biomeIds = biomes.asHolderIdMap();
        farBiomes = Collections.nCopies(16, biome);
    }

    public boolean keepsOpenWater(int x,int y,int z) {
        if(summits==null || summits.hydrology==null || y<1390 || y>1807)return false;
        int wet=summits.sample(x,z).water();
        return Math.abs((long)y-wet)<=1 && summits.hydrology.fractures(x,z);
    }

    @Override public String id() { return "abyss_core:massifs_v" + generation; }
    @Override public String farFingerprint() { return switch (generation) {
        case 34 -> "abyss-coherent-geology-v5";
        case 33 -> "abyss-sky-archways-v1";
        case 32 -> "abyss-layered-ecologies-v1";
        case 31 -> "abyss-sharp-escarpments-v1";
        case 30 -> "abyss-structured-massifs-v1";
        case 29 -> "abyss-natural-massifs-v1";
        case 28 -> "abyss-weathered-massifs-v1";
        case 27 -> "abyss-volumetric-massifs-v1";
        case 26 -> "abyss-layered-walls-v1";
        case 25 -> "abyss-massif-flanks-v2";
        case 24 -> "abyss-rocky-flanks-v1";
        case 23 -> "abyss-flank-descents-v3";
        case 22 -> "abyss-river-valleys-v1";
        case 21 -> "abyss-natural-descents-v1";
        case 20 -> "abyss-stony-cliffs-v1";
        case 19 -> "abyss-branching-isles-v1";
        case 18 -> "abyss-fractured-karst-v1";
        case 17 -> "abyss-hanging-islands-v1";
        case 16 -> "abyss-rooted-massifs-v1";
        case 15 -> "abyss-alpine-cloud-islands-v1";
        case 14 -> "abyss-cliff-descents-v1";
        case 13 -> "abyss-walkable-descents-v1";
        case 12 -> "abyss-cavern-links-v1";
        case 11 -> "abyss-escarpments-woodlands-v1";
        case 10 -> "abyss-watersheds-large-v2";
        case 9 -> "abyss-watersheds-v2";
        case 8 -> "abyss-rivers-runs-v2";
        case 7 -> "abyss-spillways-runs-v2";
        case 6 -> "abyss-vanilla-summits-runs-v1";
        case 5 -> "abyss-cavern-runs-v1";
        case 4 -> "abyss-highland-runs-v1";
        case 3 -> "abyss-decor-runs-v3";
        case 2 -> "abyss-coast-runs-v2";
        default -> "abyss-massifs-runs-v1";
    }; }
    @Override public int highestGenerated() { return CEILING; }
    @Override public int seaLevel() { return FLOOR; }
    @Override public boolean barren(int x, int z, int y) { return y < 0; }
    @Override public int surfaceY(int x, int z) {
        if (coherent != null) return coherentPlan(x, z, true).surface();
        int top = baseSurface(x, z);
        if (outlets != null) {
            var spill = outlets.at(x, z, summits.sample(x, z));
            if (spill != null) return spill.high();
        }
        return top;
    }

    private int baseSurface(int x, int z) {
        if (coherent != null) return coherentPlan(x, z, false).surface();
        if (highland == null) return terrain.applyAsInt(x, z);
        var summit = summits == null ? null : summits.sample(x, z);
        int ground, water;
        if (summit != null) {
            ground = summit.ground();
            water = summit.water();
        } else {
            var p=highland.sample(x,z);
            ground=p.ground();water=p.water();
        }
        int top = Math.max(ground, water);
        var cuts = caves == null ? List.<CavernTerrain.Cut>of() : caves.column(x, z, ground);
        for (var c : cuts) if (top >= c.openLow() && top <= c.openHigh()) top = c.openLow() - 1;
        if (flankGeology != null && summit != null && water <= ground) {
            var field = flankGeology.field(flankGeology.plan(x, z, x, z), x, z, summit);
            if (field != null) {
                if (!macroFlanks) top = field.surface(top);
                else if (top <= field.high) {
                    var hall = ground < 250 ? null : cavernLinks.column(x, z);
                    var site = new FlankFlora.Sample(ground, water, field, cuts, hall, false, true);
                    top = field.high;
                    while (top > MassifTerrain.FLOOR && !site.solid(top)) top--;
                }
            }
        }
        return generation < 17 ? top : landmarks.islandSurface(x, z, top);
    }
    private Holder<Biome> visibleSummitBiome(int x,int y,int z){
        var natural=summits.surfaceBiome(x,y,z);
        return woodland==null?natural:woodland.surfaceBiome(x,y,z,natural);
    }

    @Override public Holder<Biome> biome(int x, int y, int z) {
        if (coherent != null) return coherentBiome(x, y, z, coherentPlan(x, z, true));
        if(summits!=null && y>=1120) {
            var p=summits.sample(x,z);
            if(p.onSummit() && y>=p.ground()-VanillaSummits.EXTRA) return visibleSummitBiome(x,y,z);
        }
        if(generation>=32 && y>=0 && y<1015) {
            var profile=summits.sample(x,z);
            if(profile.ground()>=0 && profile.ground()<1015 && Math.abs((long)y-profile.ground())<=24) {
                int surface=baseSurface(x,z);
                if(y>=surface-4 && y<=surface+12 && lowerSurfaceSuitable(x,z,surface,profile,1))
                    return subcloudBiome;
            }
        }
        return biome;
    }
    @Override public boolean handlesInitialPopulation() { return true; }
    @Override public boolean zoomSnapshotsOffThread() { return true; }
    @Override public int lowestGround(int cubeX, int cubeZ) {
        return coherent == null ? column(cubeX, cubeZ).min() : coherentTile(cubeX, cubeZ).minSurface;
    }
    @Override public int lowestSurface(int cubeX, int cubeZ) {
        if (coherent != null) return coherentTile(cubeX, cubeZ).lowestFace;
        var c = column(cubeX, cubeZ);
        int first = c.flankCubes() == null ? -1 : c.flankCubes().nextSetBit(0);
        return Math.min(c.min(), first >= 0 ? FLOOR + first * 16
                : macroFlanks ? Integer.MAX_VALUE : c.flanks().low());
    }
    @Override public int highestSurface(int cubeX, int cubeZ) {
        return coherent == null ? column(cubeX, cubeZ).contentMax() : coherentTile(cubeX, cubeZ).contentMax;
    }

    private boolean hasFlank(Column c, int y0) {
        return macroFlanks ? c.flankCubes().get((y0 - FLOOR) >> 4)
                : y0 <= c.flanks().high() + FlankFlora.HEIGHT_MARGIN && y0 + 15 >= c.flanks().low()
                    || y0 <= c.climbMax() && y0 + 15 >= c.climbMin();
    }

    private enum CubeKind { OUTSIDE_WORLD, ABOVE_CONTENT, BURIED_ROCK, MIXED }

    record GeologyColumn(int ground, int water, FlankGeology.Field field, RockColumn volume) {
        boolean solid(int y) {
            return volume != null ? volume.at(y).isSolid() : field == null ? y <= ground : field.solid(y);
        }

        boolean wet(int y) {
            return volume == null ? y > ground && y <= water : !volume.at(y).getFluidState().isEmpty();
        }
    }

    GeologyColumn geologyColumn(int x, int z) {
        if (coherent != null) {
            var plan = coherentPlan(x, z, true);
            return new GeologyColumn(plan.profile.ground(), plan.profile.water(), null, plan.volume);
        }
        if (summits == null || flankGeology == null) return new GeologyColumn(terrain.applyAsInt(x, z), FLOOR, null, null);
        var profile = summits.sample(x, z);
        var field = flankGeology.field(flankGeology.plan(x, z, x, z), x, z, profile);
        return new GeologyColumn(profile.ground(), profile.water(), field, null);
    }

    String geologyProbe(int x, int y, int z, int level) {
        if (coherent != null) return coherentProbe(x, y, z, level);
        var geometry = geologyColumn(x, z);
        var profile = summits == null ? null : summits.sample(x, z);
        String selection = flankGeology == null ? "no flank profile in this generation" : flankGeology.describe(x, y, z, profile);
        if (geometry.field() == null) selection += " | no altered intervals at X/Z";
        else selection += " | altered bounds Y=" + geometry.field().low + ".." + geometry.field().high;
        int cy = (y >> 4) << 4;
        var c = column(x >> 4, z >> 4);
        boolean flank = cy >= FLOOR && cy <= CEILING && hasFlank(c, cy);
        var kind = classify(c, cy, flank);
        String stage = "stages=baseHeight->flankProfile"
                + (generation >= 11 ? "->cavernsAndLandmarks" : "")
                + (outlets != null ? "->riverOutlets" : "")
                + "->surfaceMaterials";
        var physical = generate(x >> 4, y >> 4, z >> 4).getBlockState(x & 15, y & 15, z & 15);
        return "seed=" + seed + " generation=" + generation + " " + stage + " | " + selection
                + " | inherited Y=" + geometry.ground() + " final surface Y=" + surfaceY(x, z)
                + " | rock at Y=" + y + " " + (y <= geometry.ground()) + " -> " + geometry.solid(y)
                + " | cube=" + kind + " (flank=" + flank + ", content max=" + c.contentMax()
                + ", lowest ground=" + c.min() + ", cliff min=" + c.cliffMin()
                + ", other cuts=" + c.cutMin() + ".." + c.cutMax() + ") | physical=" + physical
                + " | LOD 1=" + farProbeState(x, y, z, 0)
                + (level == 0 ? "" : " | LOD " + (1 << level) + "=" + farProbeState(x, y, z, level));
    }

    private CubeKind classify(Column c, int y0, boolean flank) {
        if (y0 + 15 < FLOOR || y0 > CEILING) return CubeKind.OUTSIDE_WORLD;
        if (y0 > c.contentMax()) return CubeKind.ABOVE_CONTENT;
        if (y0 > FLOOR && y0 + 15 < Math.min(c.min() - 3, c.cliffMin())
                && (!macroFlanks || !flank) && (y0 + 15 < c.cutMin() || y0 > c.cutMax()))
            return CubeKind.BURIED_ROCK;
        return CubeKind.MIXED;
    }

    private int primarySurface(int x, int z) {
        return coherent.rock(x, z, summits.height(x, z), highland).top();
    }

    private CoherentPlan coherentPlan(int x, int z, boolean wet) {
        var cache = wet ? wetColumns : dryColumns;
        long key = ((long) x << 32) ^ (z & 0xFFFFFFFFL);
        int slot = (int) MassifTerrain.mix(key) & (cache.length() - 1);
        var hit = cache.get(slot);
        if (hit != null && hit.key == key) return hit;
        CoherentPlan plan;
        if (wet) {
            var dry = coherentPlan(x, z, false);
            plan = coherentWater(x, z, dry);
        } else {
            var profile = summits.sample(x, z);
            var rock = coherent.rock(x, z, profile.ground(), highland);
            var volume = primaryVolume(rock);
            if (coherent.exposedWall(x, z))
                weatherWall(volume, x, z, rock.margin() >= 0 ? profile.ground() - 6 : rock.top());
            int cap = rock.margin() >= 0 ? profile.ground() - 28 : rock.top();
            coherentCaves(volume, x, z, rock.top(), cap);
            int surface = volume.build().top(BlockState::isSolid);
            for (var span : rockSpans(x, z, surface, 1))
                volume.paint(span.low(), span.high(), span.state(), BlockState::isAir);
            for (var span : coherentLandmarkPlan(x, z).spans(x, z, surface, 1, false,
                    profile.water() > profile.ground(), stonyCliffs))
                volume.paint(span.low(), span.high(), span.state(), BlockState::isAir);
            plan = new CoherentPlan(key, profile, volume.build(), null);
        }
        cache.set(slot, plan);
        return plan;
    }

    private MassifLandmarks.Plan coherentLandmarkPlan(int x, int z) {
        int cx = x >> 6, cz = z >> 6;
        long key = ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
        int slot = (int) MassifTerrain.mix(key) & (coherentLandmarks.length() - 1);
        var hit = coherentLandmarks.get(slot);
        if (hit != null && hit.key == key) return hit.plan;
        var plan = landmarks.intersecting(cx << 6, cz << 6, 64);
        coherentLandmarks.set(slot, new CoherentLandmarks(key, plan));
        return plan;
    }

    private static RockColumn.Builder primaryVolume(CoherentGeology.Rock rock) {
        var volume = new RockColumn.Builder();
        int[] bounds = rock.bounds();
        for (int i = 0; i < bounds.length; i += 2) volume.paint(bounds[i], bounds[i + 1], ROCK);
        volume.paint(FLOOR, FLOOR, BEDROCK);
        return volume;
    }

    private void weatherWall(RockColumn.Builder volume, int x, int z, int limit) {
        // Local facies crop out as oblique patches; they never add or remove a voxel.
        double fold = 162 * highland.noise(x, z, 340, 0xC923) + 52 * highland.noise(x, z, 99, 0x3D39);
        for (int i = 0; i < 3; i++) {
            double patch = highland.noise(x, z, 222 - 25 * i, 0x83FB + 123 * i);
            if (patch < -.22) continue;
            int at = (int) (330 + 328 * i + (i == 1 ? -.56 : 1) * fold);
            int thick = (int) (27 + 62 * patch);
            volume.paint(at, Math.min(limit, at + thick), patch > .30 ? SHELF : ANDESITE, state -> state == ROCK);
        }
    }

    private void coherentCaves(RockColumn.Builder volume, int x, int z, int surface, int cap) {
        for (var cut : caves.column(x, z, surface)) {
            volume.paint(cut.low() - 3, Math.min(cap, cut.high() + 3), cut.lining(), s -> s == ROCK);
            volume.paint(cut.low(), Math.min(cap, cut.openLow() - 1), cut.at(cut.low()), BlockState::isSolid);
            volume.paint(cut.openHigh() + 1, Math.min(cap, cut.high()), cut.at(cut.high()), BlockState::isSolid);
            if (cut.open()) {
                // A cave removes existing rock only; its lining cannot bridge open air.
                volume.paint(cut.openLow(), Math.min(cap, cut.openHigh()), AIR, BlockState::isSolid);
                var floor = cut.at(cut.openLow());
                if (!floor.isAir() && cut.openLow() < cap && volume.at(cut.openLow() - 1).isSolid())
                    volume.paint(cut.openLow(), cut.openLow(), floor, BlockState::isAir);
            }
        }
        var hall = surface < 250 ? null : cavernLinks.column(x, z);
        if (hall != null && hall.floor() + 2 <= cap) {
            volume.paint(hall.floor(), hall.floor(), galleryFloor(x, z), BlockState::isSolid);
            int roof = Math.min(cap, hall.roof());
            volume.paint(hall.floor() + 1, roof, AIR, BlockState::isSolid);
            if (hall.glow() && volume.at(roof + 1).isSolid())
                volume.paint(roof, roof, ROOF_LICHEN, BlockState::isAir);
        }
    }

    private CoherentPlan coherentWater(int x, int z, CoherentPlan dry) {
        var profile = dry.profile;
        int ground = profile.ground(), water = profile.water();
        if (ground < 700 && !coherent.nearCrown(x, z)) return dry;
        var spill = outlets.at(x, z, profile);
        boolean wetted = water > ground && dry.volume.at(ground).isSolid();
        if (!wetted && spill == null) return dry;
        var volume = new RockColumn.Builder(dry.volume);
        if (wetted) {
            volume.paint(ground - 1, ground, riverBed(x, z, water - ground), BlockState::isSolid);
            volume.paint(ground + 1, water, WATER, BlockState::isAir);
        }
        if (spill != null) {
            if (spill.falling()) {
                volume.paint(spill.low(), spill.high(), FALLING, BlockState::isAir);
            } else if (volume.at(spill.low() - 1).isSolid()) {
                if (spill.bank()) {
                    volume.paint(spill.low(), spill.high(), riverBed(x, z, 1), BlockState::isAir);
                } else {
                    // This is a shallow cut through the rim, not a bypass of the wall model.
                    volume.paint(spill.low(), spill.low(), riverBed(x, z, 1));
                    volume.paint(spill.low() + 1, spill.high(), WATER);
                    volume.paint(spill.high() + 1, Math.min(spill.trim() + 2, spill.high() + 5), AIR);
                }
            }
        }
        return new CoherentPlan(dry.key, profile, volume.build(), spill);
    }

    private RockColumn coherentMaterial(int x, int z) {
        long key = ((long) x << 32) ^ (z & 0xFFFFFFFFL);
        int slot = (int) MassifTerrain.mix(key) & (paintedColumns.length() - 1);
        var hit = paintedColumns.get(slot);
        if (hit != null && hit.key == key) return hit.volume;
        var plan = coherentPlan(x, z, true);
        var profile = plan.profile;
        int ground = profile.ground();
        var paint = new RockColumn.Builder(plan.volume);
        if (profile.onSummit() && plan.volume.at(ground).isSolid()
                && plan.volume.at(ground + 1).isAir() && profile.water() <= ground) {
            paintCrown(paint, x, z, profile);
        }
        int start = FLOOR;
        for (var run : plan.volume.runs()) {
            int floor = run.end() - 1;
            if (floor >= -100 && floor < 1420 && (floor != ground || !profile.onSummit())
                    && floor - start > 1 && run.state().isSolid()
                    && plan.volume.at(floor + 1).isAir() && plan.volume.at(floor + 2).isAir())
                paintShelf(paint, plan.volume, x, floor, z);
            start = run.end();
        }
        if (coherent.exposedWall(x, z)) paintTerraceTree(paint, x, z);
        var volume = paint.build();
        paintedColumns.set(slot, new PaintedColumn(key, volume));
        return volume;
    }

    private void paintCrown(RockColumn.Builder paint, int x, int z, VanillaSummits.Profile profile) {
        int y = profile.ground();
        int grade = coherentGrade(x, z, y);
        if (highland.alpine.contains(x, z, y)) {
            var cap = highland.alpine.cap(x, z, y, grade);
            paint.paint(y - 2, y - 1, cap.under(), s -> s == ROCK);
            paint.paint(y, y, cap.top(), s -> s == ROCK);
            if (cap.snow() != null) paint.paint(y + 1, y + 1, cap.snow(), BlockState::isAir);
            else if (cap.top() == GRASS) {
                var plant = alpinePlant(x, z);
                if (plant != null) paint.paint(y + 1, y + 1, plant, BlockState::isAir);
            }
        } else if (grade <= 5 && paint.at(y) == ROCK) {
            paint.paint(y - 3, y - 1, LOAM, s -> s == ROCK);
            var donor = summits.donor(x >> 4, (y - VanillaSummits.OFFSET) >> 4, z >> 4);
            var cap = donor.getBlockState(x & 15, y & 15, z & 15);
            paint.paint(y, y, cap.is(BlockTags.DIRT) || cap.is(Blocks.SAND) || cap.is(Blocks.GRAVEL) ? cap : GRASS);
            // Use the donor's flora, not its solid terrain, water or carved voxels.
            int ceiling = Math.min(CEILING, y + VanillaSummits.EXTRA);
            for (int cy = (y + 1) >> 4; cy <= ceiling >> 4; cy++) {
                var slice = summits.donor(x >> 4, cy - (VanillaSummits.OFFSET >> 4), z >> 4);
                for (int h = Math.max(y + 1, cy << 4); h <= Math.min((cy << 4) + 15, ceiling); h++) {
                    var state = slice.getBlockState(x & 15, h & 15, z & 15);
                    if ((SurfaceSupport.dependent(state) || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS))
                            && state.getFluidState().isEmpty())
                        paint.paint(h, h, state, BlockState::isAir);
                }
            }
        } else {
            paint.paint(y - 2, y, exposedRock(x, y, z), s -> s == ROCK);
        }
        for (var span : woodland.spans(x, z, y))
            paint.paint(span.low(), span.high(), span.state(),
                    s -> s.isAir() || span.state().is(BlockTags.LOGS) && s.is(BlockTags.SNOW));
    }

    private int coherentGrade(int x, int z, int y) {
        return Math.max(Math.max(Math.abs(y - summits.height(x - 1, z)), Math.abs(y - summits.height(x + 1, z))),
                Math.max(Math.abs(y - summits.height(x, z - 1)), Math.abs(y - summits.height(x, z + 1))));
    }

    private void paintShelf(RockColumn.Builder paint, RockColumn rock, int x, int y, int z) {
        boolean sheltered = !rock.all(y + 3, y + 17, BlockState::isAir);
        double patch = .72 * highland.noise(x, z, 58, 0xB34C) + .28 * highland.noise(x, z, 14, 0xCB10);
        if (patch < (sheltered ? -.32 : -.05)) return;
        if (!coherentPlan(x - 2, z, true).volume.at(y - 2).isSolid()
                || !coherentPlan(x + 2, z, true).volume.at(y - 2).isSolid()
                || !coherentPlan(x, z - 2, true).volume.at(y - 2).isSolid()
                || !coherentPlan(x, z + 2, true).volume.at(y - 2).isSolid()) return;
        paint.paint(y, y, patch > .16 || sheltered ? MOSS : PEBBLES, s -> s == ROCK || s == SHELF);
        long bits = highland.hash(x, z, 0x7E03F6L ^ y);
        if (patch > .19 && (bits & 127) < 8) growShelfVines(paint, x, y, z, bits);
        if ((bits & 15) > 4) return;
        BlockState plant = sheltered && (bits & 1) == 0 ? Blocks.BROWN_MUSHROOM.defaultBlockState()
                : (bits & 16) != 0 ? Blocks.FERN.defaultBlockState() : Blocks.SHORT_GRASS.defaultBlockState();
        paint.paint(y + 1, y + 1, plant, BlockState::isAir);
        if (sheltered && (bits & 31) < 3) {
            for (int roof = y + 5; roof <= y + 17; roof++) {
                if (!rock.at(roof).isSolid() || !rock.at(roof - 1).isAir()) continue;
                paint.paint(roof - 1, roof - 1, Blocks.HANGING_ROOTS.defaultBlockState(), BlockState::isAir);
                break;
            }
        }
    }

    private void growShelfVines(RockColumn.Builder paint, int x, int y, int z, long bits) {
        for (int i = 0; i < 4; i++) {
            var direction = Direction.from2DDataValue((i + (int) bits) & 3);
            int sx = x + direction.getStepX(), sz = z + direction.getStepZ();
            var wall = coherentPlan(sx, sz, true).volume;
            int at = y + 1;
            while (at <= y + 36 && wall.at(at).isSolid() && paint.at(at).isAir()) at++;
            if (at < y + 5 || at > y + 36 || !wall.all(at, at + 1, BlockState::isAir)
                    || !paint.at(at).isAir()) continue;
            var vine = Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(direction), true);
            paint.paint(y + 1, at - 1, vine);
            return;
        }
    }

    private void paintTerraceTree(RockColumn.Builder paint, int x, int z) {
        int cx = Math.floorDiv(x, 20), cz = Math.floorDiv(z, 20);
        long site = highland.hash(cx, cz, 0x861D3B4L);
        int tx = 20 * cx + 7 + (int) (site >>> 8 & 7), tz = 20 * cz + 7 + (int) (site >>> 15 & 7);
        int dx = x - tx, dz = z - tz;
        if ((site & 7) >= 3 || dx * dx + dz * dz > 36
                || highland.noise(tx, tz, 131, 0x1C0BA) < .09) return;
        var samples = treeGround(tx, tz, 6);
        var root = samples.at(tx, tz);
        for (var run : root.volume().runs().reversed()) {
            int y = run.end() - 1;
            if (y < 430 || y >= 1240 || !run.state().isSolid() || !root.floor(y)) continue;
            int height = 5 + (int) (site >>> 25 & 3);
            if (!TreeSupport.platform(samples, tx, tz, y, 2)
                    || !TreeSupport.crown(samples, tx, tz, y, height + 3, 5)) continue;
            var spans = new ArrayList<HighlandFeatures.Span>(2);
            new HangingIsland.Tree(tx, tz, y, height, false).spans(x, z, y, spans);
            for (var span : spans) paint.paint(span.low(), span.high(), span.state(),
                    s -> s.isAir() || span.state().is(BlockTags.LOGS) && s.is(BlockTags.LEAVES));
            return;
        }
    }

    private Holder<Biome> coherentBiome(int x, int y, int z, CoherentPlan plan) {
        int ground = plan.profile.ground();
        if (plan.profile.onSummit() && y >= ground - VanillaSummits.EXTRA)
            return visibleSummitBiome(x, y, z);
        if (y >= 0 && y < 1015) {
            for (int floor = Math.min(1014, y + 4); floor >= Math.max(0, y - 12); floor--) {
                if (plan.volume.at(floor).isSolid() && plan.volume.at(floor + 1).isAir()
                        && highland.noise(x, z, 58, 0xB34C) >= -.12) return subcloudBiome;
            }
        }
        return biome;
    }

    private CoherentTile coherentTile(int cx, int cz) {
        long key = ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
        int slot = (int) MassifTerrain.mix(key) & (coherentTiles.length() - 1);
        var hit = coherentTiles.get(slot);
        if (hit != null && hit.key == key) return hit;
        var cells = new RockColumn[256];
        int lo = CEILING, hi = FLOOR, face = CEILING, buriedThrough = CEILING;
        for (int i = 0; i < cells.length; i++) {
            int x = (cx << 4) + (i & 15), z = (cz << 4) + (i >> 4);
            var plan = coherentPlan(x, z, true);
            var column = coherentMaterial(x, z);
            cells[i] = column;
            lo = Math.min(lo, plan.surface());
            hi = Math.max(hi, column.top(s -> !s.isAir()));
            face = Math.min(face, column.lowestFace());
            buriedThrough = Math.min(buriedThrough, column.foundationRockTop());
        }
        var made = new CoherentTile(key, cells, lo, hi, face, buriedThrough);
        coherentTiles.set(slot, made);
        return made;
    }

    private static CubeKind coherentKind(CoherentTile tile, int y) {
        if (y > CEILING || y + 15 < FLOOR) return CubeKind.OUTSIDE_WORLD;
        if (y > tile.contentMax) return CubeKind.ABOVE_CONTENT;
        if (y > FLOOR && y + 15 <= tile.buriedThrough) return CubeKind.BURIED_ROCK;
        for (var cell : tile.cells) if (!cell.buried(y, y + 15)) return CubeKind.MIXED;
        return CubeKind.BURIED_ROCK;
    }

    private LevelChunkSection coherentCube(int cx, int cy, int cz) {
        if (cy < FLOOR >> 4 || cy > CEILING >> 4) return section(AIR);
        int y0 = cy << 4;
        var tile = coherentTile(cx, cz);
        switch (coherentKind(tile, y0)) {
            case OUTSIDE_WORLD, ABOVE_CONTENT -> { return section(AIR); }
            case BURIED_ROCK -> { return section(ROCK); }
            case MIXED -> { }
        }
        var states = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, AIR, PalettedContainer.Strategy.SECTION_STATES);
        var palette = new PalettedContainer<>(biomeIds, biome, PalettedContainer.Strategy.SECTION_BIOMES);
        var support = new SurfaceSupport.View((x, y, z) -> coherentMaterial(x, z).at(y), registries, biome);
        var pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < tile.cells.length; i++) {
            int x = i & 15, z = i >> 4;
            int start = FLOOR;
            for (var run : tile.cells[i].runs()) {
                if (!run.state().isAir()) {
                    for (int y = Math.max(y0, start); y < Math.min(y0 + 16, run.end()); y++) {
                        pos.set((cx << 4) + x, y, (cz << 4) + z);
                        states.getAndSetUnchecked(x, y - y0, z, supportedState(run.state(), support, pos));
                    }
                }
                if (run.end() >= y0 + 16) break;
                start = run.end();
            }
        }
        if (y0 + 15 >= 0)
            for (int z = 0; z < 4; z++) for (int x = 0; x < 4; x++) {
                int wx = (cx << 4) + x * 4 + 2, wz = (cz << 4) + z * 4 + 2;
                var plan = coherentPlan(wx, wz, true);
                for (int y = 0; y < 4; y++)
                    palette.getAndSetUnchecked(x, y, z, coherentBiome(wx, y0 + y * 4 + 2, wz, plan));
            }
        return new LevelChunkSection(states, palette);
    }

    private static BlockState supportedState(BlockState state, SurfaceSupport.View support, BlockPos pos) {
        if (SurfaceSupport.dependent(state)) return SurfaceSupport.validate(state, support, pos);
        if (state.hasProperty(SnowyDirtBlock.SNOWY)) {
            var above = support.getBlockState(pos.above());
            boolean snowy = above.is(BlockTags.SNOW) && (!SurfaceSupport.dependent(above)
                    || !SurfaceSupport.validate(above, support, pos.above()).isAir());
            return state.setValue(SnowyDirtBlock.SNOWY, snowy);
        }
        return state;
    }

    private void coherentFar(int level, int columnX, int columnZ, FarColumn out) {
        int step = 1 << level, size = 16 * step;
        int x0 = columnX * size, z0 = columnZ * size;
        var exact = step == 1 ? coherentTile(columnX, columnZ) : null;
        var cells = exact == null ? new RockColumn[256] : exact.cells;
        int low = CEILING, high = FLOOR;
        for (int i = 0; i < cells.length; i++) {
            int x = x0 + (i & 15) * step + step / 2, z = z0 + (i >> 4) * step + step / 2;
            if (exact == null) {
                var plan = coherentPlan(x, z, true);
                var volume = new RockColumn.Builder(plan.volume);
                var profile = plan.profile;
                int ground = profile.ground();
                if (profile.onSummit() && volume.at(ground).isSolid() && volume.at(ground + 1).isAir()) {
                    if (highland.alpine.contains(x, z, ground)) {
                        var cap = highland.alpine.cap(x, z, ground, coherentGrade(x, z, ground));
                        volume.paint(ground, ground, cap.top(), state -> state == ROCK);
                        if (cap.snow() != null) volume.paint(ground, ground, Blocks.SNOW_BLOCK.defaultBlockState());
                    } else if (coherentGrade(x, z, ground) <= 5) {
                        volume.paint(ground, ground, GRASS, state -> state == ROCK);
                    }
                    // Above 8 blocks the canopy previews are optional scenery.
                    // They must not plan dozens of exact footholds per far sample.
                    if (step <= 8)
                        for (var span : woodland.lodSpans(x, z, ground, step))
                            volume.paint(span.low(), span.high(), span.state(), BlockState::isAir);
                }
                cells[i] = volume.build();
            }
            low = Math.min(low, cells[i].lowestFace());
            high = Math.max(high, cells[i].top(state -> !state.isAir()));
        }
        int top = Math.floorDiv(high, size);
        int bottom = Math.max(top - Far.MAX_SECTIONS + 1, Math.floorDiv(Math.max(FLOOR, low - step), size));
        int base = bottom * size, rows = (top - bottom + 1) * 16;
        out.bottom = bottom;
        out.sections.clear();
        var palette = new ArrayList<>(farBiomes);
        var columns = new ArrayList<List<FarSurfacePacket.Run>>(256);
        var support = exact == null ? null
                : new SurfaceSupport.View((x, y, z) -> coherentMaterial(x, z).at(y), registries, biome);
        for (int i = 0; i < cells.length; i++) {
            int x = x0 + (i & 15) * step + step / 2, z = z0 + (i >> 4) * step + step / 2;
            var plan = coherentPlan(x, z, true);
            int surface = plan.surface();
            var runs = projectVolume(cells[i], step, base, rows, x, z, support);
            columns.add(runs);
            int row = Math.floorDiv(surface - base, step);
            out.drops[i] = (short) (row >= 0 && row < rows && lodTerrain(farState(runs, row))
                    ? Math.min(65535, (base + (row + 1) * step - surface - 1) * Far.DROP_UNIT) : 0);
            if ((i & 3) == 2 && ((i >> 4) & 3) == 2)
                palette.set((i >> 6) * 4 + ((i & 15) >> 2), coherentBiome(x, surface, z, plan));
        }
        out.packet = new FarSurfacePacket(level, bottom, rows, out.drops, biome, palette, columns);
    }

    private static List<FarSurfacePacket.Run> projectVolume(RockColumn column, int step, int base, int rows,
                                                            int x, int z, SurfaceSupport.View support) {
        List<FarSurfacePacket.Run> runs = new ArrayList<>(column.runs().size() + 1);
        int half = step / 2;
        int start = FLOOR;
        var pos = new BlockPos.MutableBlockPos();
        if (base + half < FLOOR) append(runs, Math.min(rows, Math.ceilDiv(FLOOR - base - half, step)), AIR);
        for (var span : column.runs()) {
            int from = Math.clamp(Math.ceilDiv(start - base - half, step), 0, rows);
            int to = Math.clamp(Math.ceilDiv(span.end() - base - half, step), from, rows);
            var state = span.state();
            if (from < to) {
                if (support != null && (SurfaceSupport.dependent(state) || state.hasProperty(SnowyDirtBlock.SNOWY))) {
                    for (int row = from; row < to; row++) {
                        pos.set(x, base + row, z);
                        append(runs, row + 1, supportedState(state, support, pos));
                    }
                } else append(runs, to, support == null && SurfaceSupport.dependent(state)
                        ? SurfaceSupport.replacement(state) : state);
            }
            start = span.end();
            if (to == rows) break;
        }
        if (runs.isEmpty() || runs.getLast().end() < rows) append(runs, rows, AIR);
        if (step > 1) {
            // Snap substantial solid/fluid tops to the containing row, then
            // let Chunks3's drop put the top at its real height. Centre-only
            // binning loses both steep edges and one-block grass/snow caps.
            int lo = FLOOR, startBody = FLOOR;
            BlockState cap = null;
            boolean liquid = false;
            var source = column.runs();
            for (int i = 0; i <= source.size(); i++) {
                boolean end = i == source.size();
                var span = end ? null : source.get(i);
                var next = span == null ? AIR : span.state();
                boolean occupied = lodTerrain(next);
                boolean nextLiquid = !next.getFluidState().isEmpty();
                if (cap != null && (!occupied || liquid != nextLiquid)) {
                    if (lo - startBody >= (liquid ? 1 : Math.max(2, step / 9))) {
                        int row = Math.floorDiv(lo - 1 - base, step);
                        if (row >= 0 && row < rows)
                            runs = overlayMatching(runs, row, row + 1, cap, s -> s.isAir() || lodTerrain(s));
                    }
                    cap = null;
                }
                if (occupied) {
                    if (cap == null) startBody = lo;
                    cap = next;
                    liquid = nextLiquid;
                }
                if (span == null) break;
                lo = span.end();
            }
        }
        return canonicalFarRuns(runs, rows);
    }

    private static boolean lodTerrain(BlockState state) {
        return !state.getFluidState().isEmpty() || state.isSolid() && !state.is(BlockTags.LEAVES);
    }

    private String coherentProbe(int x, int y, int z, int level) {
        var dry = coherentPlan(x, z, false);
        var wet = coherentPlan(x, z, true);
        var primary = coherent.rock(x, z, wet.profile.ground(), highland);
        var tile = coherentTile(x >> 4, z >> 4);
        var support = new SurfaceSupport.View((wx, wy, wz) -> coherentMaterial(wx, wz).at(wy), registries, biome);
        var pos = new BlockPos(x, y, z);
        var raw = supportedState(coherentMaterial(x, z).at(y), support, pos);
        var physical = coherentCube(x >> 4, y >> 4, z >> 4).getBlockState(x & 15, y & 15, z & 15);
        String exact = farProbeState(x, y, z, 0);
        var base = primaryVolume(primary);
        int cutCap = primary.margin() >= 0 ? wet.profile.ground() - 28 : primary.top();
        coherentCaves(base, x, z, primary.top(), cutCap);
        int ledge = base.build().top(BlockState::isSolid);
        var local = arches.spans(x, z, ledge);
        var sky = skyArches.spans(x, z, ledge);
        var features = coherentLandmarkPlan(x, z).spans(x, z, ledge, 1, false,
                wet.profile.water() > wet.profile.ground(), stonyCliffs);
        return "seed=" + seed + " generation=" + generation + " | " + primary.describe()
                + " | inherited Y=" + wet.profile.ground() + " water Y=" + wet.profile.water()
                + " final surface Y=" + wet.surface() + " | after caves/galleries=" + base.at(y)
                + " local arch=" + spansAt(local, y) + " sky arch=" + spansAt(sky, y)
                + " landmarks=" + spansAt(features, y) + " dry=" + dry.volume.at(y)
                + " hydrology=" + (wet.spill == null ? "watershed/none" : wet.spill)
                + " final volume=" + wet.volume.at(y) + " | cube=" + coherentKind(tile, (y >> 4) << 4)
                + " raw=" + raw + " physical=" + physical + " | LOD 1=" + exact
                + (level == 0 ? "" : " | LOD " + (1 << level) + "=" + farProbeState(x, y, z, level));
    }

    private static List<HighlandFeatures.Span> spansAt(List<HighlandFeatures.Span> spans, int y) {
        return spans.stream().filter(s -> y >= s.low() && y <= s.high()).toList();
    }

    private String farProbeState(int x, int y, int z, int level) {
        int step = 1 << level;
        var far = new FarColumn();
        farColumnCompact(level, Math.floorDiv(x, 16 * step), Math.floorDiv(z, 16 * step), far);
        int row = Math.floorDiv(y, step) - far.bottom * 16;
        return row < 0 || row >= far.packet.height() ? "outside packet"
                : far.packet.block(Math.floorDiv(x, step) & 15, row, Math.floorDiv(z, step) & 15).toString();
    }

    private record CoherentPlan(long key, VanillaSummits.Profile profile, RockColumn volume, RiverOutlets.Spill spill) {
        int surface() { return volume.top(s -> s.isSolid() || !s.getFluidState().isEmpty()); }
    }
    private record PaintedColumn(long key, RockColumn volume) {}
    private record CoherentLandmarks(long key, MassifLandmarks.Plan plan) {}
    private record CoherentTile(long key, RockColumn[] cells, int minSurface, int contentMax, int lowestFace,
                                int buriedThrough) {}

    @Override public LevelChunkSection generate(int cubeX, int cubeY, int cubeZ) {
        if (coherent != null) return coherentCube(cubeX, cubeY, cubeZ);
        var out = generateRaw(cubeX, cubeY, cubeZ);
        if (!weathered || !out.getStates().maybeHas(SurfaceSupport::dependent)) return out;
        var blocks = new RawCubes();
        blocks.recent = new CubeKey(cubeX, cubeY, cubeZ);
        blocks.section = out;
        blocks.cubes.put(blocks.recent, out);
        var view = new SurfaceSupport.View(blocks, registries, biome);
        var pos = new BlockPos.MutableBlockPos();
        boolean changed = false;
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            var state = out.getBlockState(x, y, z);
            if (!SurfaceSupport.dependent(state)) continue;
            pos.set((cubeX << 4) + x, (cubeY << 4) + y, (cubeZ << 4) + z);
            var supported = SurfaceSupport.validate(state, view, pos);
            if (state == supported) continue;
            out.setBlockState(x, y, z, supported, false);
            changed = true;
        }
        if (changed) out.recalcBlockCounts();
        return out;
    }

    private LevelChunkSection generateRaw(int cubeX, int cubeY, int cubeZ) {
        int y0 = cubeY << 4;
        if (y0 + 15 < FLOOR || y0 > CEILING) return section(AIR);
        Column c = column(cubeX, cubeZ);
        // Uniform palettes save touching all 4096 blocks in buried or empty cubes.
        boolean flankCube = hasFlank(c, y0);
        switch (classify(c, y0, flankCube)) {
            case OUTSIDE_WORLD, ABOVE_CONTENT -> { return section(AIR); }
            case BURIED_ROCK -> { return section(ROCK); }
            case MIXED -> { }
        }
        var out = section(AIR);
        LevelChunkSection donor = c.vanilla()==null || y0+15<1140 ? null
                : summits.donor(cubeX,cubeY-(VanillaSummits.OFFSET>>4),cubeZ);
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int i = z * 16 + x, top = c.tops()[i];
            int lo = Math.max(0, FLOOR - y0), hi = Math.min(15, top - y0);
            var face = c.cliffs() == null ? null : c.cliffs()[i];
            for (int y = lo; y <= hi; y++) {
                int depth = top - (y0 + y);
                BlockState state = y0 + y == FLOOR ? BEDROCK
                        : face != null && face.contains(y0 + y) ? face.rock((cubeX<<4)+x,y0+y,(cubeZ<<4)+z)
                        : generation>=11 && depth<=2 && !c.grassy()[i] ? exposedRock((cubeX<<4)+x,y0+y,(cubeZ<<4)+z)
                        : c.shore() != null && c.shore()[i] && depth <= 2 ?
                            (c.water()[i] > top || ((x + 2*z + top) & 3) == 0 ? GRAVEL : PEBBLES)
                        : c.grassy()[i] && depth <= 3 ? (depth == 0 ? GRASS : LOAM) : ROCK;
                out.setBlockState(x, y, z, state, false);
            }
            var alpine=c.alpine()==null?null:c.alpine()[i];
            if(alpine!=null){
                int delta=top-y0;
                for(int y=Math.max(0,delta-2);y<delta && y<16;y++)out.setBlockState(x,y,z,alpine.under(),false);
                if(delta>=0&&delta<16)out.setBlockState(x,delta,z,alpine.top(),false);
                if(delta>=-1&&delta<15&&alpine.snow()!=null)out.setBlockState(x,delta+1,z,alpine.snow(),false);
            } else if (donor!=null && c.vanilla()[i].onSummit()) {
                var p=c.vanilla()[i];
                if (p.core() || generation>=7) {
                    int skin=p.core()?VanillaSummits.SKIN:0;
                    int start=Math.max(0,top-y0-skin), end=Math.min(15,top-y0+VanillaSummits.EXTRA);
                    for(int y=start;y<=end;y++) {
                        BlockState existing=out.getBlockState(x,y,z);
                        BlockState source=donor.getBlockState(x,y,z);
                        BlockState painted=summitBlock(source,p,(cubeX<<4)+x,y0+y,(cubeZ<<4)+z);
                        if (painted.is(BlockTags.LOGS) && existing.is(BlockTags.SNOW))
                            out.setBlockState(x,y,z,painted,false);
                        else
                            out.setBlockState(x,y,z,painted,false);
                    }
                } else if (top-y0>=-3 && top-y0<=18) {
                    var topSection=summits.donor(cubeX,p.stock()>>4,cubeZ);
                    BlockState cap=topSection.getBlockState(x,p.stock()&15,z);
                    if (cap.isAir() || !cap.getFluidState().isEmpty()) cap=ROCK;
                    if (top-y0>=0 && top-y0<16) out.setBlockState(x,top-y0,z,cap,false);
                }
            }
            if (generation>=11 && top>=y0 && top<y0+16) {
                int wx=(cubeX<<4)+x,wz=(cubeZ<<4)+z;
                if(highland.track(wx,wz,top))out.setBlockState(x,top-y0,z,trailFloor(wx,wz,top),false);
            }
            if (generation >= 22 && c.water()[i] > top) {
                int wx=(cubeX<<4)+x,wz=(cubeZ<<4)+z,water=c.water()[i];
                BlockState bed=riverBed(wx,wz,water-top);
                for(int y=Math.max(y0,top-1);y<=Math.min(y0+15,top+VanillaSummits.EXTRA);y++)
                    out.setBlockState(x,y-y0,z,y<=top?bed:y<=water?WATER:AIR,false);
            } else if (c.water() != null && c.water()[i] > top && (c.vanilla()==null || generation>=8 && !c.vanilla()[i].onSummit())) {
                for (int y = Math.max(0, top - y0 + 1); y <= Math.min(15, c.water()[i] - y0); y++)
                    out.setBlockState(x,y,z,WATER,false);
            }
        }
        for (var piece : c.pieces()) {
            int y = piece.y() - y0;
            if (y >= 0 && y < 16) out.setBlockState(piece.x(), y, piece.z(), piece.state(), false);
        }
        if (stonyCliffs) applyStonyCliffs(out, c, cubeX, cubeY, cubeZ);
        if (generation < 19) applyLandmarks(out, c, y0);
        if (c.cuts()!=null && y0<=c.cutMax() && y0+15>=c.cutMin()) {
            for (int i=0;i<256;i++) {
                List<CavernTerrain.Cut> cuts=c.cuts().get(i);
                if(cuts.isEmpty()) continue;
                int x=i&15,z=i>>4,top=c.tops()[i];
                for (var cut : cuts) {
                    int from=Math.max(y0,cut.low()-3), to=Math.min(y0+15,Math.min(top,cut.high()+3));
                    for (int y=from;y<=to;y++) {
                        BlockState s = cavernBlock(cut, y);
                        out.setBlockState(x,y-y0,z,s,false);
                    }
                }
            }
        }
        if(c.falls()!=null) for(int i=0;i<256;i++){
            var fall=c.falls()[i];
            if(fall==null) continue;
            for(int y=Math.max(y0,fall.low());y<=Math.min(y0+15,fall.high());y++)
                out.setBlockState(i&15,y-y0,i>>4,FALLING,false);
        }
        if(c.grotto()!=null) for(int i=0;i<256;i++){
            var cut=c.grotto()[i];
            if(cut==null)continue;
            for(int y=Math.max(y0,cut.bottom());y<=Math.min(y0+15,cut.roof());y++)
                out.setBlockState(i&15,y-y0,i>>4,y<=cut.water()?WATER:AIR,false);
        }
        if(generation>=13) for(int i=0;i<256;i++){
            int top=c.tops()[i];
            if(y0>top+VanillaSummits.EXTRA || y0+15<top)continue;
            int wx=(cubeX<<4)+(i&15),wz=(cubeZ<<4)+(i>>4);
            if(!highland.track(wx,wz,top))continue;
            if(top>=y0)out.setBlockState(i&15,top-y0,i>>4,trailFloor(wx,wz,top),false);
            for(int y=Math.max(y0,top+1);y<=Math.min(y0+15,top+VanillaSummits.EXTRA);y++)
                out.setBlockState(i&15,y-y0,i>>4,AIR,false);
        }
        if(c.halls()!=null) for(int i=0;i<256;i++){
            var h=c.halls()[i];
            if(h==null) continue;
            for(int y=Math.max(y0,h.floor()-2);y<=Math.min(y0+15,h.roof());y++){
                int x=(cubeX<<4)+(i&15),z=(cubeZ<<4)+(i>>4);
                BlockState state=y<=h.floor()?(y==h.floor()?galleryFloor(x,z):ROCK):AIR;
                if(y==h.roof()&&h.glow()&&h.roof()+1<c.tops()[i]&&!openAt(c.cuts().get(i),y+1))
                    state=ROOF_LICHEN;
                out.setBlockState(i&15,y-y0,i>>4,state,false);
            }
        }
        if (generation >= 19 && !rockyFlanks) applyLandmarks(out, c, y0);
        if (flankCube)
            applyFlanks(out, c, cubeX << 4, y0, cubeZ << 4);
        for (var piece : c.trees()) {
            int y = piece.y() - y0;
            if (y >= 0 && y < 16) {
                BlockState existing = out.getBlockState(piece.x(), y, piece.z());
                if (existing.isAir() || piece.state().is(BlockTags.LOGS) && existing.is(BlockTags.SNOW))
                    out.setBlockState(piece.x(), y, piece.z(), piece.state(), false);
            }
        }
        if (rockyFlanks) applyLandmarks(out, c, y0);
        if (c.spills() != null) for (int cell = 0; cell < 256; cell++) {
            var spill = c.spills()[cell];
            if (spill == null) continue;
            int x = cell & 15, z = cell >> 4;
            int trim = spill.falling() || spill.bank() ? spill.high() : Math.max(spill.trim(), spill.high()) + 2;
            for (int y = Math.max(y0, spill.low()); y <= Math.min(y0 + 15, trim); y++) {
                var existing = out.getBlockState(x, y - y0, z);
                if (spill.falling() && !existing.isAir() && !SurfaceSupport.dependent(existing)) continue;
                var state = spill.falling() ? FALLING : spill.bank() || y == spill.low() ? riverBed(spill.x(), spill.z(), 1)
                        : y <= spill.high() ? WATER : AIR;
                out.setBlockState(x, y - y0, z, state, false);
            }
        }
        if (donor!=null && generation>=7) {
            // Derive the snowy grass state from the real covering block. In particular
            // vegetation and snow in the next 16-block section must not be discarded.
            LevelChunkSection donorAbove=null;
            for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                int cell=z*16+x,y=c.tops()[cell]-y0;
                if(y<0||y>=16||!c.vanilla()[cell].onSummit())continue;
                var state=out.getBlockState(x,y,z);
                if(!state.hasProperty(SnowyDirtBlock.SNOWY))continue;
                BlockState cover;
                if(y<15) cover=out.getBlockState(x,y+1,z);
                else if (flankGeology != null && highland.track((cubeX << 4) + x, (cubeZ << 4) + z, c.tops()[cell]))
                    cover = AIR;
                else {
                    var alpine=c.alpine()==null?null:c.alpine()[cell];
                    if(alpine!=null){
                        cover=alpine.snow()==null?AIR:alpine.snow();
                        for(var piece:c.pieces())if(piece.x()==x&&piece.z()==z&&piece.y()==y0+16)cover=piece.state();
                    }else{
                        if(donorAbove==null)donorAbove=summits.donor(cubeX,cubeY+1-(VanillaSummits.OFFSET>>4),cubeZ);
                        cover=donorAbove.getBlockState(x,0,z);
                    }
                    if (c.landmarks() != null && c.landmarks()[cell] != null)
                        for (var span : c.landmarks()[cell])
                            if (span.low() <= y0 + 16 && span.high() >= y0 + 16) cover = span.state();
                    var fall=c.falls()==null?null:c.falls()[cell];
                    if(fall!=null&&y0+16>=fall.low()&&y0+16<=fall.high())cover=FALLING;
                    var cut=c.grotto()==null?null:c.grotto()[cell];
                    if(cut!=null&&y0+16>=cut.bottom()&&y0+16<=cut.roof())cover=y0+16<=cut.water()?WATER:AIR;
                }
                boolean snowy=cover.is(BlockTags.SNOW);
                if(state.getValue(SnowyDirtBlock.SNOWY)!=snowy)
                    out.setBlockState(x,y,z,state.setValue(SnowyDirtBlock.SNOWY,snowy),false);
            }
        }
        out.recalcBlockCounts();
        if (donor!=null || generation>=32 && y0<1015 && y0+15>=0) {
            var palette=new PalettedContainer<>(biomeIds,biome,PalettedContainer.Strategy.SECTION_BIOMES);
            for (int qy=0;qy<4;qy++)for(int qz=0;qz<4;qz++)for(int qx=0;qx<4;qx++) {
                int cell=(qz*4+2)*16+qx*4+2;
                var p=c.vanilla()==null?null:c.vanilla()[cell];
                int wx=(cubeX<<4)+qx*4+2,wz=(cubeZ<<4)+qz*4+2;
                int wy=y0+qy*4+2;
                if(donor!=null && p!=null && p.onSummit() && wy>=p.ground()-VanillaSummits.EXTRA)
                    palette.getAndSetUnchecked(qx,qy,qz,generation<9?donor.getNoiseBiome(qx,qy,qz) :
                            visibleSummitBiome(wx,wy,wz));
                else if(generation>=32 && p!=null && !p.onSummit()) {
                    int surface=c.tops()[cell];
                    if(wy>=surface-4 && wy<=surface+12 && lowerSurfaceSuitable(wx,wz,surface,p,1))
                        palette.getAndSetUnchecked(qx,qy,qz,subcloudBiome);
                }
            }
            return new LevelChunkSection(out.getStates(),palette);
        }
        return out;
    }

    private LevelChunkSection section(BlockState fill) {
        var section = new LevelChunkSection(
                new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, fill, PalettedContainer.Strategy.SECTION_STATES),
                new PalettedContainer<>(biomeIds, biome, PalettedContainer.Strategy.SECTION_BIOMES));
        if (fill != AIR) section.recalcBlockCounts();
        return section;
    }

    private static void applyLandmarks(LevelChunkSection out, Column c, int y0) {
        if (c.landmarks() == null) return;
        for (int i = 0; i < 256; i++) {
            var spans = c.landmarks()[i];
            if (spans == null) continue;
            for (var span : spans) {
                for (int y = Math.max(y0, span.low()); y <= Math.min(y0 + 15, span.high()); y++)
                    out.setBlockState(i & 15, y - y0, i >> 4, span.state(), false);
            }
        }
    }

    private void applyStonyCliffs(LevelChunkSection out, Column c, int cx, int cy, int cz) {
        int y0 = cy << 4;
        for (int i = 0; i < 256; i++) {
            if (!c.stony()[i]) continue;
            int top = c.tops()[i] - y0;
            if (top < -2 || top > 15 + StonyCliffs.DEPTH - 1) continue;
            int x = i & 15, z = i >> 4;
            boolean soilCap = false;
            if (top <= 15) {
                if (top >= 0) soilCap = out.getBlockState(x, top, z).is(BlockTags.DIRT);
                else if (c.alpine()[i] != null) soilCap = c.alpine()[i].top().is(BlockTags.DIRT);
                else if (c.vanilla()[i].onSummit())
                    soilCap = summits.donor(cx, cy - 1 - (VanillaSummits.OFFSET >> 4), cz)
                            .getBlockState(x, top & 15, z).is(BlockTags.DIRT);
                else soilCap = c.grassy()[i];
            }
            for (int y = Math.max(0, top - StonyCliffs.DEPTH + 1); y <= Math.min(15, top + 2); y++) {
                var previous = out.getBlockState(x, y, z);
                var stone = StonyCliffs.replace(previous, top - y, soilCap);
                if (stone != previous) out.setBlockState(x, y, z, stone, false);
            }
        }
    }

    private Column column(int cx, int cz) {
        long key = ((long) cx << 32) | (cz & 0xFFFFFFFFL);
        int slot = (int) MassifTerrain.mix(key) & (CACHE_SIZE - 1);
        Column hit = columns.get(slot);
        if (hit != null && hit.key() == key) return hit;
        int[] flooded = stonyCliffs ? new int[18 * 18] : null;
        int[] padded = sampleGrid(1, cx, cz, flooded);
        int[] top = new int[256];
        boolean[] grass = new boolean[256];
        boolean[] stony = stonyCliffs ? new boolean[256] : null;
        boolean[] shore = highland == null ? null : new boolean[256];
        CliffFace[] cliffs = landmarks == null ? null : new CliffFace[256];
        int cliffMin = Integer.MAX_VALUE;
        VanillaSummits.Profile[] vanilla = summits==null ? null : new VanillaSummits.Profile[256];
        SummitHydrology.Fall[] falls = legacySpillways && summits!=null && summits.hydrology!=null
                ? new SummitHydrology.Fall[256] : null;
        var spills = outlets == null ? null : new RiverOutlets.Spill[256];
        int[] water = highland == null ? null : new int[256];
        var plan = landmarks == null ? MassifLandmarks.Plan.EMPTY : landmarks.intersecting(cx << 4, cz << 4, 16);
        @SuppressWarnings("unchecked")
        var landmarksByCell = plan == MassifLandmarks.Plan.EMPTY ? null : (List<HighlandFeatures.Span>[]) new List<?>[256];
        var flanks = flankPlan(cx << 4, cz << 4, 16);
        var flankFields = rockyFlanks && flanks != FlankGeology.Plan.EMPTY ? new FlankGeology.Field[256] : null;
        var flankCubes = macroFlanks ? new BitSet() : null;
        int flankTop = macroFlanks ? Integer.MIN_VALUE : flanks.high() + FlankFlora.HEIGHT_MARGIN;
        int landmarkTop = Integer.MIN_VALUE;
        AlpineTerrain.Cap[] alpine=generation>=15?new AlpineTerrain.Cap[256]:null;
        List<SurfaceDecor.Piece> highlandPieces = highland == null ? null : new ArrayList<>();
        List<SurfaceDecor.Piece> treePieces = layeredWalls ? new ArrayList<>() : List.of();
        SummitHydrology.Grotto[] grotto = legacySpillways && generation>=8 ? new SummitHydrology.Grotto[256] : null;
        CavernLinks.Hall[] halls=cavernLinks==null?null:new CavernLinks.Hall[256];
        List<List<CavernTerrain.Cut>> cuts = caves==null ? null : new ArrayList<>(256);
        int cutMin = macroFlanks ? Integer.MAX_VALUE : flanks.low();
        int cutMax = macroFlanks ? Integer.MIN_VALUE : flanks.high() + FlankFlora.HEIGHT_MARGIN;
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        int climbMin = Integer.MAX_VALUE, climbMax = Integer.MIN_VALUE;
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int i = z * 16 + x, g = (z + 1) * 18 + x + 1;
            top[i] = padded[g];
            grass[i] = grass(padded, g, 1);
            if (highland != null) {
                int wx=(cx<<4)+x, wz=(cz<<4)+z;
                if (cliffs != null) {
                    var face = cliffFace(padded, g, wx, wz, 1);
                    cliffs[i] = face;
                    if (face != null) cliffMin = Math.min(cliffMin, face.bottom());
                }
                if(summits!=null) {
                    var profile=summits.sample(wx,wz);
                    vanilla[i]=profile;
                    water[i]=profile.water();
                    if(generation>=32 && (!profile.onSummit() || profile.ground()<1162))
                        grass[i]=false;
                    boolean trail=highland.track(wx,wz,profile.ground());
                    if (trail && flankGeology != null && highland.escarpments.climbFace(wx, wz, top[i])) {
                        climbMin = Math.min(climbMin, top[i] + 1);
                        climbMax = Math.max(climbMax, top[i] + EscarpmentPaths.CLIMB_HEIGHT);
                    }
                    if (stony != null && !trail && profile.water() <= top[i])
                        stony[i] = exposedSoil(padded, flooded, g, 1);
                    if(falls!=null&&!trail) falls[i]=summits.hydrology.at(wx,wz,profile.ground());
                    if (spills != null && !trail) {
                        var spill = outlets.at(wx, wz, profile);
                        if (spill != null) {
                            spills[i] = spill;
                            cutMin = Math.min(cutMin, spill.low());
                            cutMax = Math.max(cutMax, Math.max(spill.high(), spill.trim()) + 2);
                        }
                    }
                    if(alpine!=null && !trail && profile.water()<=top[i] && highland.alpine.contains(wx,wz,top[i])){
                        int grade=grade(padded,g,1);
                        var cap=highland.alpine.cap(wx,wz,top[i],grade);
                        alpine[i]=cap;
                        if(cap.snow()==null && cap.top()==GRASS){
                            BlockState plant = alpinePlant(wx, wz);
                            if(plant!=null)highlandPieces.add(new SurfaceDecor.Piece(x,top[i]+1,z,plant));
                        }
                    }
                    if (flankFields != null) {
                        var field = flankGeology.field(flanks, wx, wz, profile);
                        flankFields[i] = field;
                        if (field != null && macroFlanks) {
                            int last = field.high + flankMargin();
                            if (independent) field.markCubes(flankCubes, FLOOR, flankMargin());
                            else flankCubes.set((field.low - 1 - FLOOR) >> 4, ((last - FLOOR) >> 4) + 1);
                            flankTop = Math.max(flankTop, last);
                        }
                    }
                    if (woodland != null && !trail && profile.water() <= profile.ground()) {
                        boolean exposed = !(rockyFlanks ? flankFields != null && changesCrown(flankFields[i], top[i])
                                : changesCrown(flanks, wx, wz, profile));
                        if (layeredWalls || exposed) {
                            var trees = layeredWalls ? treePieces : highlandPieces;
                            for(var span:woodland.spans(wx,wz,profile.ground()))for(int y=span.low();y<=span.high();y++)
                                trees.add(new SurfaceDecor.Piece(x,y,z,span.state()));
                        }
                        if (exposed) for(var span:rockSpans(wx,wz,profile.ground(),1))for(int y=span.low();y<=span.high();y++)
                            highlandPieces.add(new SurfaceDecor.Piece(x,y,z,span.state()));
                    }
                    if (landmarksByCell != null && (generation >= 19 || !trail && profile.water() <= top[i])) {
                        var spans = plan.spans(wx, wz, Math.max(top[i], profile.water()), 1, trail, profile.water() > top[i], stonyCliffs);
                        if (!spans.isEmpty()) landmarksByCell[i] = spans;
                        for (var span : spans) landmarkTop = Math.max(landmarkTop, span.high());
                    }
                    if(grotto!=null&&!trail) {
                        var slotG=summits.hydrology.grotto(wx,wz,profile.ground());
                        grotto[i]=slotG;
                        if(slotG!=null) {
                            cutMin=Math.min(cutMin,slotG.bottom());
                            cutMax=Math.max(cutMax,slotG.roof());
                        }
                    }
                } else {
                    var profile=highland.sample(wx,wz);
                    shore[i]=profile.shore();
                    water[i]=profile.water();
                }
                if(halls!=null && top[i]>=250){
                    var hall=cavernLinks.column(wx,wz);
                    if(hall!=null){halls[i]=hall;cutMin=Math.min(cutMin,hall.floor()-2);cutMax=Math.max(cutMax,hall.roof());}
                }
                if (shore[i]) grass[i]=false;
                if (caves!=null) {
                    var band=caves.column(wx,wz,top[i]);
                    cuts.add(band);
                    for (var cut:band) {
                        cutMin=Math.min(cutMin,cut.low()-3);
                        cutMax=Math.max(cutMax,cut.high()+3);
                        if (cut.openHigh()>=top[i]) grass[i]=false;
                    }
                }
                for (var span : wilderness==null?List.<HighlandFeatures.Span>of():wilderness.spans(wx,wz,Math.max(top[i],water[i]))) {
                    if (span.low() <= top[i]+2) grass[i]=false;
                    for (int y=span.low();y<=span.high();y++)
                        highlandPieces.add(new SurfaceDecor.Piece(x,y,z,span.state()));
                }
                if(generation>=32 && vanilla!=null && !vanilla[i].onSummit()
                        && (flankFields==null || flankFields[i]==null)
                        && !shore[i] && !highland.track(wx,wz,top[i])
                        && (spills==null || spills[i]==null) && (falls==null || falls[i]==null)
                        && (grotto==null || grotto[i]==null) && (halls==null || halls[i]==null)
                        && (landmarksByCell==null || landmarksByCell[i]==null)
                        && (cuts==null || cuts.get(i).stream().noneMatch(cut ->
                                cut.openLow()<=top[i] && cut.openHigh()>=top[i]))) {
                    for(var span:lowerSurfaceSpans(wx,wz,top[i],vanilla[i],1))
                        highlandPieces.add(new SurfaceDecor.Piece(x,span.low(),z,span.state()));
                }
            }
            min = Math.min(min, top[i]);
            max = Math.max(max, top[i]);
        }
        List<SurfaceDecor.Piece> pieces = decor == null ? List.of() : decor.column(cx,cz,top,grass,max);
        int contentMax = Math.max(Math.max(max, landmarkTop), Math.max(climbMax, flankTop));
        if (water != null) for (int y : water) contentMax = Math.max(contentMax,y);
        if (falls != null) for (var fall:falls) if(fall!=null) contentMax=Math.max(contentMax,fall.high());
        if (spills != null) for (var spill : spills) if (spill != null) contentMax = Math.max(contentMax, spill.high());
        if (vanilla != null) for (var p:vanilla)
            if(p.core() || generation>=7 && p.onSummit()) contentMax=Math.max(contentMax,Math.min(CEILING,p.ground()+VanillaSummits.EXTRA));
        if (highlandPieces != null && !highlandPieces.isEmpty()) {
            highlandPieces.addAll(pieces);
            // The rubble and roots own the upper blocks; ruin/plant plans never paint onto them.
            Collections.rotate(highlandPieces, pieces.size());
            pieces=List.copyOf(highlandPieces);
        }
        if(halls!=null)for(var hall:halls)if(hall!=null)contentMax=Math.max(contentMax,hall.floor());
        for (var piece : pieces) contentMax = Math.max(contentMax, piece.y());
        for (var piece : treePieces) contentMax = Math.max(contentMax, piece.y());
        var made = new Column(key, top, grass, shore, water, min, contentMax, pieces, treePieces, cuts, cutMin, cutMax,vanilla,falls,spills,
                grotto,halls,alpine,landmarksByCell,cliffs,cliffMin,stony,flanks,flankFields,flankCubes,climbMin,climbMax);
        columns.set(slot, made);
        return made;
    }

    private int[] sampleGrid(int v, int columnX, int columnZ, int[] flooded) {
        int[] samples = new int[18 * 18];
        int x0 = (columnX * 16 * v) + (v >> 1), z0 = (columnZ * 16 * v) + (v >> 1);
        for (int j = 0; j < 18; j++) for (int i = 0; i < 18; i++) {
            int x = x0 + (i - 1) * v, z = z0 + (j - 1) * v, cell = j * 18 + i;
            if (flooded == null) samples[cell] = terrain.applyAsInt(x, z);
            else {
                var profile = summits.sample(x, z);
                samples[cell] = profile.ground();
                flooded[cell] = Math.max(profile.ground(), profile.water());
            }
        }
        return samples;
    }

    private static int grade(int[] heights,int i,int step){
        int y=heights[i];
        return (Math.max(Math.max(Math.abs(heights[i-1]-y),Math.abs(heights[i+1]-y)),
                Math.max(Math.abs(heights[i-18]-y),Math.abs(heights[i+18]-y)))+step-1)/step;
    }

    private static boolean grass(int[] h, int i, int v) {
        if (h[i] < 0) return false;
        int slope = Math.max(Math.abs(h[i - 1] - h[i + 1]), Math.abs(h[i - 18] - h[i + 18]));
        return slope <= 7 * v;
    }

    private boolean lowerSurfaceSuitable(int x,int z,int surface,VanillaSummits.Profile profile,int scale) {
        if(generation<32 || surface<0 || surface>=1015 || profile.onSummit()
                || profile.ground()>=1080 || profile.water()>profile.ground()
                || profile.water()>surface
                || Math.abs((long)surface-profile.ground())>2) return false;
        int near=6*scale, far=18*scale;
        return levelWithin(x,z,profile.ground(),near,4*scale)
                && levelWithin(x,z,profile.ground(),far,10*scale);
    }

    private boolean levelWithin(int x,int z,int center,int distance,int limit) {
        return Math.abs((long)summits.height(x-distance,z)-center)<=limit
                && Math.abs((long)summits.height(x+distance,z)-center)<=limit
                && Math.abs((long)summits.height(x,z-distance)-center)<=limit
                && Math.abs((long)summits.height(x,z+distance)-center)<=limit;
    }

    private List<HighlandFeatures.Span> lowerSurfaceSpans(int x,int z,int surface,
                                                           VanillaSummits.Profile profile,int scale) {
        if(scale>16 || surface<0 || surface>=1015 || profile.onSummit()
                || profile.ground()>=1080 || profile.water()>profile.ground()
                || profile.water()>surface
                || Math.abs((long)surface-profile.ground())>2) return List.of();
        double patch=.68*highland.noise(x,z,84,0x4C4F574552L)
                +.32*highland.noise(x,z,27,0x5041544348L);
        if(patch<-.16 || !lowerSurfaceSuitable(x,z,surface,profile,scale)) return List.of();
        double wetness=.5+.5*highland.noise(x,z,61,0x574554L);
        BlockState cover=wetness>.38?MOSS:patch>.32?Blocks.ROOTED_DIRT.defaultBlockState()
                :Blocks.COARSE_DIRT.defaultBlockState();
        List<HighlandFeatures.Span> spans=new ArrayList<>(2);
        spans.add(new HighlandFeatures.Span(surface,surface,cover));
        if(scale>2) return spans;
        long bits=highland.hash(x,z,0x45434F4C4F4759L ^ surface*0x9E3779B97F4A7C15L);
        if((bits&15)>=4) return spans;
        BlockState plant;
        int choice=(int)(bits>>>9&7);
        if(wetness>.48 && surface<760 && choice<2)
            plant=(choice==0?Blocks.BROWN_MUSHROOM:Blocks.RED_MUSHROOM).defaultBlockState();
        else if(wetness>.35 && choice<5)
            plant=Blocks.FERN.defaultBlockState();
        else if(wetness>.42 && choice==5)
            plant=Blocks.AZALEA.defaultBlockState();
        else if(choice==6)
            plant=Blocks.MOSS_CARPET.defaultBlockState();
        else
            plant=Blocks.SHORT_GRASS.defaultBlockState();
        spans.add(new HighlandFeatures.Span(surface+1,surface+1,plant));
        return spans;
    }

    private static boolean exposedSoil(int[] heights, int[] flooded, int i, int scale) {
        return heights[i] >= 0 && StonyCliffs.exposed(0, 0, heights[i], scale,
                (x, z) -> flooded[i + (x + 18 * z) / scale], (x, z) -> heights[i + (x + 18 * z) / scale]);
    }

    @Override public void farColumn(int level, int columnX, int columnZ, FarColumn out) {
        farColumnCompact(level, columnX, columnZ, out);
        out.sections.addAll(out.packet.materialize(biomeIds));
    }

    @Override public void farColumnCompact(int level, int columnX, int columnZ, FarColumn out) {
        if (coherent != null) {
            coherentFar(level, columnX, columnZ, out);
            return;
        }
        int v = 1 << level, sectionWidth = 16 * v;
        int[] flooded = stonyCliffs ? new int[18 * 18] : null;
        int[] samples = sampleGrid(v, columnX, columnZ, flooded);
        FarDecor[] exposed = highland == null || summits!=null ? null : new FarDecor[256];
        VanillaSummits.Profile[] vanilla = summits==null ? null : new VanillaSummits.Profile[256];
        SummitHydrology.Fall[] falls = legacySpillways && summits!=null && summits.hydrology!=null && v<=32
                ? new SummitHydrology.Fall[256] : null;
        var spills = outlets == null || v > 4 ? null : new RiverOutlets.Spill[256];
        @SuppressWarnings("unchecked")
        var lowerSurfaces = generation>=32 && v<=16
                ? (List<HighlandFeatures.Span>[])new List<?>[256] : null;
        boolean someSummit=false;
        AlpineTerrain.Cap[] alpine=generation>=15?new AlpineTerrain.Cap[256]:null;
        CavernLinks.Hall[] farHalls=cavernLinks==null||v>8?null:new CavernLinks.Hall[256];
        FarOverlay[] geology=woodland==null || v>(skyArches==null?32:64)?null:new FarOverlay[256];
        int landmarkScale = generation >= 17 ? 64 : 16;
        var plan = landmarks == null || v > landmarkScale ? MassifLandmarks.Plan.EMPTY
                : landmarks.intersecting(columnX * sectionWidth, columnZ * sectionWidth, sectionWidth);
        @SuppressWarnings("unchecked")
        var landmarkSpans = plan == MassifLandmarks.Plan.EMPTY ? null : (List<HighlandFeatures.Span>[]) new List<?>[256];
        boolean coarseFlanks = macroFlanks && v >= 4;
        int x0 = columnX * sectionWidth, z0 = columnZ * sectionWidth;
        var flanks = coarseFlanks ? flankGeology.plan(x0, z0, x0 + sectionWidth - 1, z0 + sectionWidth - 1, v)
                : rockyFlanks && v > RockyFlanks.MAX_LOD_STEP ? FlankGeology.Plan.EMPTY
                : flankPlan(x0, z0, sectionWidth);
        var lodFlanks = coarseFlanks && flanks != FlankGeology.Plan.EMPTY ? new LodFlank[256] : null;
        var flankSamples = coarseFlanks || flankGeology == null || flanks == FlankGeology.Plan.EMPTY && v > 2
                ? null : new FlankSamples(flanks, v <= 2);
        var flankFields = flankSamples == null ? null : new FlankFlora.Sample[256];
        List<List<CavernTerrain.Cut>> farCuts = caves==null || v>64 ? null : new ArrayList<>(256);
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int z = 1; z <= 16; z++) for (int x = 1; x <= 16; x++) {
            int h = samples[z * 18 + x];
            lo = Math.min(lo,h); hi = Math.max(hi,h);
            int wx=(columnX*16+x-1)*v+(v>>1), wz=(columnZ*16+z-1)*v+(v>>1);
            int cell=(z-1)*16+x-1;
            var hall = farHalls == null || h < 250 ? null : cavernLinks.column(wx, wz);
            var bands = farCuts == null ? List.<CavernTerrain.Cut>of() : caves.column(wx, wz, h);
            if(vanilla!=null) {
                var p=summits.sample(wx,wz);
                vanilla[cell]=p;
                boolean trail=highland.track(wx,wz,h);
                if(alpine!=null&&!trail && p.water()<=h && highland.alpine.contains(wx,wz,h))
                    alpine[cell]=highland.alpine.cap(wx,wz,h,grade(samples,z*18+x,v));
                someSummit |= p.onSummit() && (alpine==null||alpine[cell]==null);
                if(p.core() || generation>=7 && p.onSummit()) hi=Math.max(hi,Math.min(CEILING,p.ground()+VanillaSummits.EXTRA));
                hi=Math.max(hi,p.water());
                var flank = flankSamples == null ? null : flankSamples.add(wx, wz, p, bands, hall);
                if (lodFlanks != null) {
                    var lod = lodFlank(flanks, wx, wz, p, bands, hall, v);
                    lodFlanks[cell] = lod;
                    if (lod != null) {
                        hi = Math.max(hi, lod.surface());
                        for (var span : lod.spans()) lo = Math.min(lo, span.low());
                    }
                }
                if (flank != null) {
                    flankFields[cell] = flank;
                    if (flank.field() != null) {
                        lo = Math.min(lo, flank.field().low - 1);
                        hi = Math.max(hi, flank.field().high + (v <= 4 ? farFlankMargin() : 0));
                    }
                    if (!rockyFlanks && flank.climb()) hi = Math.max(hi, h + EscarpmentPaths.CLIMB_HEIGHT);
                }
                if (geology != null && !trail && p.water() <= h) {
                    boolean intactSurface = (flank == null || !changesCrown(flank.field(), h))
                            && (lodFlanks == null || lodFlanks[cell] == null || lodFlanks[cell].surface() == h);
                    int treeSurface = layeredWalls && lodFlanks != null && lodFlanks[cell] != null
                            ? lodFlanks[cell].surface() : h;
                    var trees = layeredWalls || intactSurface ? woodland.lodSpans(wx, wz, treeSurface, v)
                            : List.<HighlandFeatures.Span>of();
                    var rocks = intactSurface ? rockSpans(wx, wz, h, v) : List.<HighlandFeatures.Span>of();
                    if(!trees.isEmpty()||!rocks.isEmpty())geology[cell]=new FarOverlay(trees,rocks);
                    for(var span:trees)hi=Math.max(hi,span.high());
                    for(var span:rocks)hi=Math.max(hi,span.high());
                }
                if (landmarkSpans != null && (generation >= 19 || !trail && p.water() <= h)) {
                    var spans = plan.spans(wx, wz, Math.max(h, p.water()), v, trail, p.water() > h, stonyCliffs);
                    if (!spans.isEmpty()) landmarkSpans[cell] = spans;
                    for (var span : spans) hi = Math.max(hi, span.high());
                }
                if (falls!=null&&!trail) {
                    var fall=summits.hydrology.at(wx,wz,h);
                    falls[(z-1)*16+x-1]=fall;
                    if(fall!=null)hi=Math.max(hi,fall.high());
                }
                if (spills != null && !trail) {
                    var spill = outlets.at(wx, wz, p);
                    if (spill != null) {
                        spills[cell] = spill;
                        lo = Math.min(lo, spill.low() - 1);
                        hi = Math.max(hi, spill.high());
                    }
                }
                if(lowerSurfaces!=null && !trail && p.water()<=p.ground()
                        && (flank==null || flank.field()==null) && hall==null
                        && bands.stream().noneMatch(cut -> cut.openLow()<=h && cut.openHigh()>=h)
                        && (landmarkSpans==null || landmarkSpans[cell]==null)
                        && (falls==null || falls[cell]==null) && (spills==null || spills[cell]==null)) {
                    var lower=lowerSurfaceSpans(wx,wz,h,p,v);
                    if(!lower.isEmpty()) {
                        lowerSurfaces[cell]=lower;
                        for(var span:lower)hi=Math.max(hi,span.high());
                    }
                }
            }
            if(hall!=null){
                farHalls[cell]=hall;
                lo=Math.min(lo,hall.floor()-2);hi=Math.max(hi,hall.floor());
            }
            if (farCuts!=null) {
                farCuts.add(bands);
                for (var cut:bands) if (cut.open()) lo=Math.min(lo,cut.low()-3*v);
            }
            if (exposed != null && h >= 990 && v <= 32) {
                var p=highland.sample(wx,wz);
                var spans = v<=16 ? wilderness.lodSpans(wx,wz,Math.max(h,p.water()),v) : List.<HighlandFeatures.Span>of();
                int peak = Math.max(h,p.water());
                for (var span : spans) peak=Math.max(peak,span.high());
                if (p.shore() || !spans.isEmpty()) exposed[(z-1)*16+x-1]=new FarDecor(p,spans,peak);
                hi=Math.max(hi,peak);
            }
        }
        int top = Math.floorDiv(hi, sectionWidth);
        int bottom = Math.max(Math.floorDiv(Math.max(FLOOR, lo - v), sectionWidth), top - Far.MAX_SECTIONS + 1);
        int base = bottom * sectionWidth, rows = (top - bottom + 1) * 16;
        out.bottom = bottom;
        out.sections.clear();
        boolean exactSummits = layeredWalls && v == 1 && someSummit;
        FarColumn source=someSummit && !exactSummits ? summits.far(level,columnX,columnZ) : null;
        var donorSlices = exactSummits ? new LevelChunkSection[top - bottom + 1] : null;

        // Native Chunks3 run representation: stone, optional grass cap, then air.
        List<List<FarSurfacePacket.Run>> columns = new ArrayList<>(256);
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int i = (z + 1) * 18 + x + 1, h = samples[i], cell = z * 16 + x;
            int wx = (columnX * 16 + x) * v + (v >> 1), wz = (columnZ * 16 + z) * v + (v >> 1);
            int solid = Math.clamp(Math.floorDiv(h - base, v) + 1, 0, rows);
            FarDecor detail=exposed==null?null:exposed[cell];
            int waterEnd = detail==null || detail.profile().water()<=h ? 0
                    : Math.clamp(Math.floorDiv(detail.profile().water()-base,v)+1,0,rows);
            boolean upperGrass = grass(samples, i, v);
            if(generation>=32)
                upperGrass &= vanilla[cell].onSummit() && vanilla[cell].ground()>=1162;
            boolean capped = solid > 0 && upperGrass && (detail==null || !detail.profile().shore());
            boolean shored = detail!=null && detail.profile().shore() && solid>0;
            int stoneEnd = (capped||shored) ? Math.max(0,solid - 1) : solid;
            List<FarSurfacePacket.Run> runs = new ArrayList<>(3);
            int dirtEnd = capped && v <= 2 ? Math.max(0, stoneEnd - 3 / v) : stoneEnd;
            if (dirtEnd > 0) runs.add(new FarSurfacePacket.Run(dirtEnd, ROCK));
            if (stoneEnd > dirtEnd) runs.add(new FarSurfacePacket.Run(stoneEnd, LOAM));
            if (capped) runs.add(new FarSurfacePacket.Run(solid, GRASS));
            if (shored) runs.add(new FarSurfacePacket.Run(solid, waterEnd==solid ? WATER : GRAVEL));
            int contentEnd=Math.max(solid,waterEnd);
            if (waterEnd>solid) runs.add(new FarSurfacePacket.Run(waterEnd,WATER));
            if (detail!=null && !detail.spans().isEmpty()) {
                int end=Math.clamp(Math.floorDiv(detail.peak()-base,v)+1,contentEnd,rows);
                BlockState[] cap=new BlockState[end-contentEnd];
                java.util.Arrays.fill(cap,AIR);
                for (var span : detail.spans()) {
                    int first=Math.max(0,Math.floorDiv(span.low()-base,v)-contentEnd);
                    int last=Math.min(cap.length-1,Math.floorDiv(span.high()-base,v)-contentEnd);
                    for (int k=first;k<=last;k++) cap[k]=span.state();
                }
                for (int a=0,b;a<cap.length;a=b) {
                    for (b=a+1;b<cap.length && cap[b]==cap[a];b++) {}
                    runs.add(new FarSurfacePacket.Run(contentEnd+b,cap[a]));
                }
                contentEnd=end;
            }
            if (contentEnd < rows) runs.add(new FarSurfacePacket.Run(rows, AIR));
            if (landmarks != null && v <= 8) {
                var face = cliffFace(samples, i, wx, wz, v);
                if (face != null) {
                    int from = Math.clamp(Math.floorDiv(face.bottom() - base + v - 1, v), 0, solid);
                    int to = Math.clamp(Math.floorDiv(face.top() - base, v) + 1, from, solid);
                    while (from < to) {
                        int height = base + from * v;
                        int next = Math.min(to, Math.floorDiv(face.nextBand(wx, height, wz) - base + v - 1, v));
                        BlockState rock = face.rock(wx,height,wz);
                        if (rock != ROCK) runs = overlay(runs, from, next, rock);
                        from = next;
                    }
                }
            }
            if (farCuts!=null) for (var cut : farCuts.get(cell)) {
                if (generation >= 18 && v == 1) {
                    if (!layeredWalls) runs = farCavern(runs, cut, base, rows, h);
                    continue;
                }
                if (!cut.open()) continue;
                int shift=(v>>1) - base;
                int a=Math.clamp(Math.floorDiv(cut.openLow()+shift,v),0,solid);
                int b=Math.clamp(Math.floorDiv(cut.openHigh()+shift,v)+1,a,solid);
                if (b<=a) continue;
                runs=overlay(runs,a,b,AIR);
                if (v<=16) {
                    if (a>0) runs=overlay(runs,a-1,a,cut.lining());
                    if (b<solid && cut.high()<h-3) runs=overlay(runs,b,b+1,cut.lining());
                }
            }
            if (generation>=8 && vanilla!=null && !vanilla[cell].onSummit() && vanilla[cell].water()>h) {
                int to=Math.clamp(Math.floorDiv(vanilla[cell].water()-base,v)+1,solid,rows);
                if(to>solid)runs=overlay(runs,solid,to,WATER);
            }
            var alpineCap=alpine==null?null:alpine[cell];
            if (exactSummits && alpineCap == null && vanilla[cell].onSummit())
                runs = farSummitSlice(runs, donorSlices, vanilla[cell], wx, wz, base, rows);
            if(source!=null && alpineCap==null && vanilla[cell].onSummit()) {
                var p=vanilla[cell];
                boolean inheritedCanopy = !weathered || v < 8 || lodFlanks == null || lodFlanks[cell] == null
                        || lodFlanks[cell].surface() == h;
                int shift=Math.floorDiv(VanillaSummits.OFFSET-base+(v>>1),v)+source.bottom*16;
                if(p.core() || generation>=7) {
                    int first=Math.max(0,solid-(p.core()?Math.max(1,(VanillaSummits.SKIN+v-1)/v):1));
                    if(source.packet!=null) {
                        int old=0;
                        for(int n=source.packet.firstRun(cell);n<source.packet.afterLastRun(cell);n++){
                            int a=Math.max(first,Math.min(rows,old+shift));
                            int b=Math.max(0,Math.min(rows,source.packet.runEnd(n)+shift));
                            BlockState state=source.packet.runState(n);
                            if (!inheritedCanopy && (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)
                                    || state.is(Blocks.SNOW_BLOCK))) state = b <= solid ? ROCK : AIR;
                            if (summits.hydrology!=null && state.is(Blocks.ICE) && p.water()!=Integer.MIN_VALUE
                                    && summits.hydrology.fractures((columnX*16+x)*v+(v>>1),(columnZ*16+z)*v+(v>>1))) state=WATER;
                            if(!state.getFluidState().isEmpty() && p.water()==Integer.MIN_VALUE)
                                state=b<=solid ? ROCK : AIR;
                            if(a<b) {
                                if(state.is(BlockTags.LOGS))
                                    runs=overlayMatching(runs,a,b,state,s -> s.isAir() || s.is(BlockTags.SNOW));
                                else runs=overlay(runs,a,b,state);
                            }
                            old=source.packet.runEnd(n);
                        }
                    } else {
                        for(int a=first;a<rows;a++){
                            int donorY=a-shift, donorSection=Math.floorDiv(donorY,16);
                            if(donorSection<0 || donorSection>=source.sections.size()) continue;
                            var ds=source.sections.get(donorSection);
                            var state=ds==null?AIR:ds.getBlockState(x,donorY&15,z);
                            if (summits.hydrology!=null && state.is(Blocks.ICE) && p.water()!=Integer.MIN_VALUE
                                    && summits.hydrology.fractures((columnX*16+x)*v+(v>>1),(columnZ*16+z)*v+(v>>1))) state=WATER;
                            if(!state.getFluidState().isEmpty() && p.water()==Integer.MIN_VALUE)
                                state=a<solid?ROCK:AIR;
                            if(state.is(BlockTags.LOGS))
                                runs=overlayMatching(runs,a,a+1,state,s -> s.isAir() || s.is(BlockTags.SNOW));
                            else runs=overlay(runs,a,a+1,state);
                        }
                    }
                } else if (solid>0 && source.packet!=null) {
                    int srcY=Math.floorDiv(p.stock(),v)-source.bottom*16;
                    if(srcY>=0 && srcY<source.packet.height()) {
                        var cap=source.packet.block(x,srcY,z);
                        if(!cap.isAir() && cap.getFluidState().isEmpty()) runs=overlay(runs,solid-1,solid,cap);
                    }
                }
            }
            if (generation >= 22 && vanilla[cell].water() > h) {
                int water=vanilla[cell].water();
                int bed=Math.floorDiv(h-base,v);
                int waterRow=Math.clamp(Math.floorDiv(water-base,v)+1,0,rows);
                if(bed>=0 && bed<rows)
                    runs=overlay(runs,Math.max(0,bed-(v==1?1:0)),bed+1,riverBed(wx,wz,water-h));
                if(solid<waterRow)runs=overlay(runs,solid,waterRow,WATER);
                else if(v<=8 && waterRow>0)runs=overlay(runs,waterRow-1,waterRow,WATER);
                int above=Math.clamp(Math.floorDiv(h+VanillaSummits.EXTRA-base,v)+1,waterRow,rows);
                if(waterRow<above)runs=overlay(runs,waterRow,above,AIR);
            }
            if(generation>=11&&solid>0){
                if(highland.track(wx,wz,h)){
                    runs=overlay(runs,solid-1,solid,trailFloor(wx,wz,h));
                    if(generation>=13 && solid<rows)runs=overlay(runs,solid,rows,AIR);
                }
                else if(alpineCap!=null){
                    if(v==1 && solid>1)runs=overlay(runs,Math.max(0,solid-3),solid-1,alpineCap.under());
                    runs=overlay(runs,solid-1,solid,alpineCap.top());
                    if(alpineCap.snow()!=null){
                        int snowAt=Math.floorDiv(h+1-base,v);
                        if(snowAt>=0&&snowAt<rows && (!weathered || v==1 || snowAt < solid))
                            runs=overlay(runs,snowAt,snowAt+1,v==1?alpineCap.snow():Blocks.SNOW_BLOCK.defaultBlockState());
                    } else if (independent && v == 1 && alpineCap.top() == GRASS && solid < rows) {
                        var plant = alpinePlant(wx, wz);
                        if (plant != null) runs = overlay(runs, solid, solid + 1, plant);
                    }
                }
                else if(!capped&&v<=8 && (generation<22||vanilla[cell].water()<=h))
                    runs=overlay(runs,solid-1,solid,exposedRock(wx,h,wz));
            }
            if(geology!=null&&geology[cell]!=null){
                var local=geology[cell];
                if (!layeredWalls) for(var tree:local.trees()) {
                    int from=Math.clamp(Math.floorDiv(tree.low()-base,v),0,rows);
                    int to=Math.clamp(Math.floorDiv(tree.high()-base,v)+1,from,rows);
                    if(tree.state().is(BlockTags.LOGS))
                        runs=overlayMatching(runs,from,to,tree.state(),s -> s.isAir() || s.is(BlockTags.SNOW));
                    else runs=overlay(runs,from,to,tree.state());
                }
                runs=overlaySpans(runs,local.rocks(),base,rows,v);
            }
            if (stonyCliffs && solid > 0 && vanilla[cell].water() <= h && !highland.track(wx, wz, h)
                    && exposedSoil(samples, flooded, i, v))
                runs = farStonyCliffs(runs, h, base, v, rows);
            if (layeredWalls && v == 1)
                for (var cut : farCuts.get(cell)) runs = farCavern(runs, cut, base, rows, h);
            if (!rockyFlanks && landmarkSpans != null && landmarkSpans[cell] != null)
                runs = overlaySpans(runs, landmarkSpans[cell], base, rows, v);
            if(falls!=null && falls[cell]!=null) {
                var fall=falls[cell];
                int a=Math.clamp(Math.floorDiv(fall.low()-base,v),0,rows);
                int b=Math.clamp(Math.floorDiv(fall.high()-base,v)+1,a,rows);
                if(a<b) runs=overlay(runs,a,b,FALLING);
            }
            if (legacySpillways && generation>=8 && v<=16) {
                var cut=highland.track(wx,wz,h)?null:summits.hydrology.grotto(wx,wz,h);
                if(cut!=null) {
                    int a=Math.clamp(Math.floorDiv(cut.bottom()-base,v),0,rows);
                    int to=Math.clamp(Math.floorDiv(cut.water()-base,v)+1,a,rows);
                    int b=Math.clamp(Math.floorDiv(cut.roof()-base,v)+1,to,rows);
                    if(a<to)runs=overlay(runs,a,to,WATER);
                    if(to<b)runs=overlay(runs,to,b,AIR);
                }
            }
            if(farHalls!=null&&farHalls[cell]!=null){
                var hall=farHalls[cell];
                int floor=Math.floorDiv(hall.floor()-base,v),roof=Math.floorDiv(hall.roof()-base,v);
                if(floor>=0&&floor<rows)runs=overlay(runs,Math.max(0,floor-2/v),floor+1,SHELF);
                int start=Math.clamp(floor+1,0,rows),end=Math.clamp(Math.max(floor+1,roof)+1,start,rows);
                if(end>start)runs=overlay(runs,start,end,AIR);
            }
            int surface = h;
            if (lodFlanks != null && lodFlanks[cell] != null) {
                var lod = lodFlanks[cell];
                runs = overlaySpans(runs, lod.spans(), base, rows, v);
                surface = lod.surface();
            }
            if (flankFields != null) {
                var site = flankFields[cell];
                var field = site.field();
                int first = macroFlanks ? field == null ? Integer.MAX_VALUE : field.low - 1
                        : flanks == FlankGeology.Plan.EMPTY ? Integer.MAX_VALUE : flanks.low() - 1;
                int last = (macroFlanks ? field == null ? Integer.MIN_VALUE : field.high : flanks.high())
                        + farFlankMargin();
                if (!rockyFlanks && site.climb()) {
                    first = Math.min(first, h + 1);
                    last = Math.max(last, h + EscarpmentPaths.CLIMB_HEIGHT);
                }
                // Use the cube's density at world Y samples, including both sides of any overhang.
                for (var span : flankSpans(flankSamples, site, wx, wz, Math.max(base, first),
                        Math.min(base + rows * v - 1, last), v)) {
                    int from = Math.clamp(Math.floorDiv(span.low() - base + v - 1, v), 0, rows);
                    int to = Math.clamp(Math.floorDiv(span.high() - base, v) + 1, 0, rows);
                    if (from < to) runs = macroFlanks && v == 1
                            ? overlayFlank(runs, from, to, span.state()) : overlay(runs, from, to, span.state());
                }
                if (v > 1 && field != null) surface = field.surface(h, v);
            }
            if (layeredWalls && geology != null && geology[cell] != null) {
                for (var tree : geology[cell].trees()) {
                    int from = Math.clamp(Math.floorDiv(tree.low() - base, v), 0, rows);
                    int to = Math.clamp(Math.floorDiv(tree.high() - base, v) + 1, from, rows);
                    if(tree.state().is(BlockTags.LOGS))
                        runs = overlayMatching(runs, from, to, tree.state(),
                                state -> state.isAir() || state.is(BlockTags.SNOW));
                    else runs = overlayMatching(runs, from, to, tree.state(), BlockState::isAir);
                }
            }
            if (rockyFlanks && landmarkSpans != null && landmarkSpans[cell] != null)
                runs = overlaySpans(runs, landmarkSpans[cell], base, rows, v);
            if (spills != null && spills[cell] != null) {
                var spill = spills[cell];
                int first = Math.clamp(Math.floorDiv(spill.low() - base, v), 0, rows);
                int end = Math.clamp(Math.floorDiv(spill.high() - base, v) + 1, first, rows);
                if (spill.falling()) runs = overlayMatching(runs, first, end, FALLING,
                        state -> state.isAir() || SurfaceSupport.dependent(state));
                else if (spill.bank()) runs = overlay(runs, first, end, riverBed(wx, wz, 1));
                else {
                    int bed = v == 1 ? Math.min(first + 1, end) : first;
                    runs = overlay(runs, first, bed, riverBed(wx, wz, 1));
                    runs = overlay(runs, bed, end, WATER);
                    int trim = Math.clamp(Math.floorDiv(Math.max(spill.high(), spill.trim()) + 2 - base, v) + 1, end, rows);
                    runs = overlay(runs, end, trim, AIR);
                }
            }
            if(lowerSurfaces!=null && lowerSurfaces[cell]!=null)
                runs=overlaySpans(runs,lowerSurfaces[cell],base,rows,v);
            columns.add(runs);
            int surfaceRow = Math.floorDiv(surface - base, v);
            out.drops[cell] = (short) (surfaceRow >= 0 && surfaceRow < rows
                    ? Math.min(65535, (base + (surfaceRow + 1) * v - (surface + 1)) * Far.DROP_UNIT) : 0);
        }
        var renderBiomes=farBiomes;
        if(source!=null || exactSummits || generation>=32) {
            renderBiomes=new ArrayList<>(farBiomes);
            for(int qz=0;qz<4;qz++)for(int qx=0;qx<4;qx++) {
                int x=qx*4+2,z=qz*4+2;
                int wx=(columnX*16+x)*v+(v>>1),wz=(columnZ*16+z)*v+(v>>1);
                var p=vanilla[z*16+x];
                if(p.onSummit()) {
                    var b=(generation>=9 || source == null || source.packet==null)
                            ?visibleSummitBiome(wx,p.ground(),wz):source.packet.biome(x,z);
                    renderBiomes.set(qz*4+qx,b);
                } else if(generation>=32) {
                    int surface=samples[(z+1)*18+x+1];
                    if(lowerSurfaceSuitable(wx,wz,surface,p,v))
                        renderBiomes.set(qz*4+qx,subcloudBiome);
                }
            }
        }
        if (weathered) validateFarCover(columns, v, x0, base, z0, rows);
        for (int cell = 0; cell < columns.size(); cell++)
            columns.set(cell, canonicalFarRuns(columns.get(cell), rows));
        out.packet = new FarSurfacePacket(level, bottom, rows, out.drops, biome, renderBiomes, columns);
    }

    private static List<FarSurfacePacket.Run> canonicalFarRuns(List<FarSurfacePacket.Run> runs, int rows) {
        if (rows <= 0) throw new IllegalArgumentException("Far column must have at least one row");
        if (runs.isEmpty()) return List.of(new FarSurfacePacket.Run(rows, AIR));
        List<FarSurfacePacket.Run> clean = new ArrayList<>(runs.size());
        int start = 0;
        for (var run : runs) {
            int end = Math.min(run.end(), rows);
            if (end <= start) continue;
            BlockState state = java.util.Objects.requireNonNull(run.state(), "Far column run state");
            int id = Block.getId(state);
            if (!clean.isEmpty() && Block.getId(clean.getLast().state()) == id) {
                clean.set(clean.size() - 1, new FarSurfacePacket.Run(end, state));
            } else {
                clean.add(new FarSurfacePacket.Run(end, state));
            }
            start = end;
            if (start == rows) break;
        }
        if (start < rows) {
            if (!clean.isEmpty() && Block.getId(clean.getLast().state()) == Block.getId(AIR))
                clean.set(clean.size() - 1, new FarSurfacePacket.Run(rows, AIR));
            else
                clean.add(new FarSurfacePacket.Run(rows, AIR));
        }
        return clean;
    }

    private void validateFarCover(List<List<FarSurfacePacket.Run>> columns, int step, int x0, int base, int z0, int rows) {
        var raw = new RawCubes();
        var view = new SurfaceSupport.View((x, y, z) -> {
            int lx = x - x0, lz = z - z0, row = y - base;
            return lx >= 0 && lx < 16 && lz >= 0 && lz < 16 && row >= 0 && row < rows
                    ? farState(columns.get(lz * 16 + lx), row) : raw.get(x, y, z);
        }, registries, biome);
        for (int cell = 0; cell < 256; cell++) {
            var runs = columns.get(cell);
            if (runs.stream().noneMatch(run -> SurfaceSupport.dependent(run.state()))) continue;
            List<FarSurfacePacket.Run> cleaned = new ArrayList<>(runs.size());
            int x = x0 + (cell & 15), z = z0 + (cell >> 4);
            int start = 0;
            for (var run : runs) {
                var state = run.state();
                if (!SurfaceSupport.dependent(state)) append(cleaned, run.end(), state);
                else if (step > 1) append(cleaned, run.end(), SurfaceSupport.replacement(state));
                else for (int row = start; row < run.end(); row++) {
                    var pos = new BlockPos(x, base + row, z);
                    append(cleaned, row + 1, SurfaceSupport.validate(state, view, pos));
                }
                start = run.end();
            }
            columns.set(cell, cleaned);
        }
    }

    private static BlockState farState(List<FarSurfacePacket.Run> runs, int row) {
        int lo = 0, hi = runs.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (row < runs.get(mid).end()) hi = mid;
            else lo = mid + 1;
        }
        return runs.get(lo).state();
    }

    private int flankMargin() {
        return weathered ? FlankFlora.WEATHERED_CLIMB_LIMIT
                : independent ? FlankFlora.LONG_CLIMB_LIMIT : FlankFlora.HEIGHT_MARGIN;
    }

    private int farFlankMargin() {
        return weathered ? FlankFlora.WEATHERED_CLIMB_LIMIT : FlankFlora.HEIGHT_MARGIN;
    }

    private record CubeKey(int x, int y, int z) {}

    private final class RawCubes implements SurfaceSupport.BlocksAt {
        private final HashMap<CubeKey, LevelChunkSection> cubes = new HashMap<>();
        private CubeKey recent;
        private LevelChunkSection section;

        @Override public BlockState get(int x, int y, int z) {
            int cx = x >> 4, cy = y >> 4, cz = z >> 4;
            if (recent == null || cx != recent.x() || cy != recent.y() || cz != recent.z()) {
                recent = new CubeKey(cx, cy, cz);
                section = cubes.computeIfAbsent(recent, p -> generateRaw(p.x(), p.y(), p.z()));
            }
            return section.getBlockState(x & 15, y & 15, z & 15);
        }
    }

    /** Sorted, gapless runs: recolor a single interval without materializing dense cubes. */
    private static List<FarSurfacePacket.Run> overlay(List<FarSurfacePacket.Run> before,int a,int b,BlockState paint) {
        List<FarSurfacePacket.Run> after=new ArrayList<>(before.size()+2);
        int start=0;
        for(var run:before) {
            int end=run.end();
            if(end<=a || start>=b) append(after,end,run.state());
            else {
                if(start<a) append(after,a,run.state());
                append(after,Math.min(end,b),paint);
                if(end>b) append(after,end,run.state());
            }
            start=end;
        }
        return after;
    }
    private static void append(List<FarSurfacePacket.Run> runs,int end,BlockState state) {
        if(!runs.isEmpty() && runs.getLast().state()==state) runs.removeLast();
        runs.add(new FarSurfacePacket.Run(end,state));
    }

    private static List<FarSurfacePacket.Run> farStonyCliffs(List<FarSurfacePacket.Run> runs, int top,
                                                           int base, int scale, int rows) {
        int surface = Math.floorDiv(top - base, scale);
        int low = Math.max(0, Math.floorDiv(top - StonyCliffs.DEPTH + 1 - base, scale));
        int high = Math.min(rows - 1, surface + (scale == 1 ? 2 : 0));
        if (high < low || surface < 0 || surface >= rows) return runs;
        boolean soilCap = false;
        for (var run : runs) {
            if (surface >= run.end()) continue;
            soilCap = run.state().is(BlockTags.DIRT);
            break;
        }
        int start = 0;
        var original = runs;
        for (var run : original) {
            int end = run.end();
            for (int row = Math.max(start, low); row <= high && row < end; row++) {
                var state = StonyCliffs.replace(run.state(), (surface - row) * scale, soilCap);
                if (state != run.state()) runs = overlay(runs, row, row + 1, state);
            }
            if (end > high) break;
            start = end;
        }
        return runs;
    }

    private static List<FarSurfacePacket.Run> farCavern(List<FarSurfacePacket.Run> runs, CavernTerrain.Cut cut,
                                                      int base, int rows, int ground) {
        int next = Math.max(base, cut.low() - 3);
        int end = Math.min(base + rows - 1, Math.min(ground, cut.high() + 3));
        while (next <= end) {
            int y = next;
            BlockState material = cavernBlock(cut, y);
            while (++next <= end && cavernBlock(cut, next) == material) { }
            runs = overlay(runs, y - base, next - base, material);
        }
        return runs;
    }

    private BlockState summitBlock(BlockState state, VanillaSummits.Profile column, int x, int y, int z) {
        if (!state.getFluidState().isEmpty() && column.water() < y) return y > column.ground() ? AIR : ROCK;
        if (summits.hydrology != null && state.is(Blocks.ICE) && Math.abs((long) y - column.water()) <= 1
                && summits.hydrology.fractures(x, z)) return WATER;
        return state;
    }

    private List<FarSurfacePacket.Run> farSummitSlice(List<FarSurfacePacket.Run> runs, LevelChunkSection[] slices,
                                                      VanillaSummits.Profile column, int x, int z, int base, int rows) {
        int ground = column.ground();
        int first = Math.max(Math.max(base, 1136), ground - (column.core() ? VanillaSummits.SKIN : 0));
        int last = Math.min(Math.min(CEILING, base + rows - 1), ground + VanillaSummits.EXTRA);
        BlockState previous = null;
        int start = first;
        for (int y = first; y <= last; y++) {
            int slot = (y - base) >> 4;
            var slice = slices[slot];
            if (slice == null)
                slices[slot] = slice = summits.donor(x >> 4, (y - VanillaSummits.OFFSET) >> 4, z >> 4);
            var state = summitBlock(slice.getBlockState(x & 15, y & 15, z & 15), column, x, y, z);
            if (state == previous) continue;
            if (previous != null) {
                if(previous.is(BlockTags.LOGS))
                    runs=overlayMatching(runs,start-base,y-base,previous,s -> s.isAir() || s.is(BlockTags.SNOW));
                else runs=overlay(runs,start-base,y-base,previous);
            }
            start = y;
            previous = state;
        }
        if(previous==null)return runs;
        if(previous.is(BlockTags.LOGS))
            return overlayMatching(runs,start-base,last+1-base,previous,s -> s.isAir() || s.is(BlockTags.SNOW));
        return overlay(runs,start-base,last+1-base,previous);
    }

    private static BlockState cavernBlock(CavernTerrain.Cut cut, int y) {
        return y >= cut.low() && y <= cut.high() ? cut.at(y) : cut.lining();
    }

    private BlockState galleryFloor(int x,int z){
        double wear=highland.noise(x,z,17,0x89B02)+.30*highland.noise(x,z,6,0x22BA1);
        if(wear>.29)return SHELF;
        if(wear<-.38)return Blocks.ANDESITE.defaultBlockState();
        return ROCK;
    }

    private BlockState trailFloor(int x,int z,int y){
        if (flankGeology != null) {
            double cover = highland.noise(x, z, 43, 0x37791L) + .43 * highland.noise(x, z, 12, 0x6719L);
            return cover > -.06 ? GRASS : exposedRock(x,y,z);
        }
        double wear=highland.noise(x,z,24,0x37791)+.26*highland.noise(x,z,9,0x6719);
        if(wear>.29)return generation>=21?Blocks.ANDESITE.defaultBlockState():GRAVEL;
        if(wear>-.22)return PEBBLES;
        return exposedRock(x,y,z);
    }

    private BlockState riverBed(int x, int z, int depth) {
        double sediment=highland.noise(x,z,24,0xF892L)+.32*highland.noise(x,z,8,0xB67A);
        if(depth>=3 && sediment<-.16)return Blocks.CLAY.defaultBlockState();
        if(depth<=2 && sediment>.24)return Blocks.SAND.defaultBlockState();
        return sediment<-.41?PEBBLES:GRAVEL;
    }

    private BlockState alpinePlant(int x, int z) {
        int pick = (int) (highland.hash(x, z, 0x7622ABL) & 63);
        if (pick < 10) return Blocks.SHORT_GRASS.defaultBlockState();
        if (pick < 14) return Blocks.FERN.defaultBlockState();
        if (pick == 14) return Blocks.AZURE_BLUET.defaultBlockState();
        if (pick == 15) return Blocks.MOSS_CARPET.defaultBlockState();
        return null;
    }

    private BlockState exposedRock(int x,int y,int z){
        double band=Math.sin(y/13.0+highland.noise(x,z,84,0x13AB)*2.1);
        double field=highland.noise(x,z,23,0x8B24)+.3*band;
        if(field>.36)return Blocks.ANDESITE.defaultBlockState();
        if(field<-.43)return Blocks.TUFF.defaultBlockState();
        return ROCK;
    }

    private CliffFace cliffFace(int[] heights, int i, int x, int z, int scale) {
        int top = heights[i] - 4;
        if (top < 1110) return null;
        int lowestNeighbor = Math.min(Math.min(heights[i - 1], heights[i + 1]),
                Math.min(heights[i - 18], heights[i + 18]));
        if (top - lowestNeighbor < 4 * scale) return null;
        int bottom = Math.max(1080, lowestNeighbor + 1);
        int offset = (int) Math.round(18 * highland.noise(x, z, 83, 0xD721L));
        double damp = highland.noise(x, z, 39, 0x5C80DL) + .25 * highland.noise(x, z, 12, 0x8ABDL);
        return new CliffFace(bottom, top, offset, damp, structured, x, z);
    }

    private record CliffFace(int bottom, int top, int offset, double damp, boolean structured, int x, int z) {
        private static final int BAND_HEIGHT = 11;

        boolean contains(int y) { return y >= bottom && y <= top; }

        int nextBand(int x, int y, int z) {
            if (!structured) return (Math.floorDiv(y + offset, BAND_HEIGHT) + 1) * BAND_HEIGHT - offset;
            int period = 7 + Math.floorMod((int) Math.round(damp * 13) + x * 17 + z * 23, 7);
            return (Math.floorDiv(y + offset, period) + 1) * period - offset;
        }

        BlockState rock(int x, int y, int z) {
            if (structured) {
                double local = .58 * Math.sin(x / 17.0 + z / 31.0 + y / 13.0)
                        + .31 * Math.sin(x / 5.0 - z / 7.0 - y / 37.0)
                        + .18 * Math.sin(y / 13.0 + damp);
                if (local > .52) return ANDESITE;
                if (local < -.48) return SHELF;
                if (damp > .34 && local > -.05 && local < .18) return MOSSY_STONE;
                return ROCK;
            }
            int band = Math.floorDiv(y + offset, BAND_HEIGHT);
            double shade = Math.sin(band * 1.61) + damp;
            if (damp > .39 && shade < .02) return MOSSY_STONE;
            if (shade < -.70) return SHELF;
            if (shade > .65) return ANDESITE;
            return ROCK;
        }
    }

    private List<HighlandFeatures.Span> rockSpans(int x,int z,int ground,int scale){
        var local=scale<=32?arches.spans(x,z,ground):List.<HighlandFeatures.Span>of();
        if(skyArches==null)return local;
        var sky=skyArches.spans(x,z,ground);
        if(local.isEmpty())return sky;
        if(sky.isEmpty())return local;
        var both=new ArrayList<>(local);
        both.addAll(sky);
        return both;
    }

    private static List<FarSurfacePacket.Run> overlaySpans(List<FarSurfacePacket.Run> runs,List<HighlandFeatures.Span> spans,int base,int rows,int v){
        for(var span:spans){
            int a=Math.clamp(Math.floorDiv(span.low()-base,v),0,rows);
            int b=Math.clamp(Math.floorDiv(span.high()-base,v)+1,a,rows);
            if(a<b)runs=overlay(runs,a,b,span.state());
        }
        return runs;
    }
    private static boolean openAt(List<CavernTerrain.Cut> cuts,int y){
        for(var cut:cuts)if(y>=cut.openLow()&&y<=cut.openHigh())return true;
        return false;
    }

    private FlankGeology.Plan flankPlan(int x, int z, int width) {
        // The extra X/Z reach lets the same plant and its supporting ground be sampled across cube edges.
        return flankGeology == null ? FlankGeology.Plan.EMPTY : flankGeology.plan(x - 6, z - 6, x + width + 5, z + width + 5);
    }

    private FlankFlora.Samples treeGround(int x, int z, int radius) {
        if (coherent != null) return (wx, wz) -> {
            var plan = coherentPlan(wx, wz, true);
            return new FlankFlora.Sample(plan.profile.ground(), plan.profile.water(), null,
                    List.of(), null, false, false, plan.volume);
        };
        return new FlankSamples(flankGeology.plan(x - radius, z - radius, x + radius, z + radius), false);
    }

    private boolean donorCanopyFits(int x, int z, int y, Tree kind) {
        if (!summits.sample(x, z).onSummit() || highland.alpine.contains(x, z, y)) return false;
        if (kind == Tree.SEQUOIA) return donorTreeFits(x, z, y, kind);
        if (coherent != null) {
            var volume = coherentPlan(x, z, true).volume;
            return volume.all(y - 2, y, BlockState::isSolid) && volume.at(y + 1).isAir();
        }
        var wall = flankGeology.wallColumn(x, z, summits.sample(x, z));
        return wall == null || wall.solid(y, y) && wall.solid(y - 2, y) && !wall.solid(y + 1, y);
    }

    private boolean donorTreeFits(int x, int z, int y, Tree kind) {
        var column = summits.sample(x, z);
        if (y != column.ground() || !column.onSummit() || highland.alpine.contains(x, z, y)) return false;
        int roots, height, spread;
        switch (kind) {
            case SEQUOIA -> { roots = 6; height = 43; spread = 12; }
            case DARK_OAK, JUNGLE, MANGROVE -> { roots = 4; height = 30; spread = 8; }
            default -> { roots = 2; height = 17; spread = 5; }
        }
        long key = ((long) x << 32) ^ (z & 0xFFFFFFFFL);
        int slot = (int) MassifTerrain.mix(key) & (donorFooting.length() - 1);
        var hit = donorFooting.get(slot);
        if (hit != null && hit.key() == key && hit.roots() == roots) return hit.allowed();
        var samples = treeGround(x, z, spread);
        boolean allowed = TreeSupport.platform(samples, x, z, y, roots) && TreeSupport.crown(samples, x, z, y, height, spread);
        donorFooting.set(slot, new TreeFooting(key, roots, allowed));
        return allowed;
    }

    private LodFlank lodFlank(FlankGeology.Plan plan, int x, int z, VanillaSummits.Profile column,
                             List<CavernTerrain.Cut> cuts, CavernLinks.Hall hall, int scale) {
        int ground = column.ground();
        if (column.water() > ground || column.riverBank()) return null;
        var center = flankGeology.field(plan, x, z, column);
        var probes = new FlankGeology.Field[scale < 64 ? 1 : layeredWalls && scale >= 128 ? 9 : 5];
        probes[0] = center;
        if (probes.length > 1) {
            int probe = scale / 4, i = 1;
            int increment = probes.length == 9 ? probe : 2 * probe;
            for (int dz = -probe; dz <= probe; dz += increment)
                for (int dx = -probe; dx <= probe; dx += increment) {
                    if (dx == 0 && dz == 0) continue;
                    probes[i++] = flankGeology.field(plan, x + dx, z + dz, summits.sample(x + dx, z + dz));
                }
        }
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (var field : probes) {
            if (field == null) continue;
            low = Math.min(low, field.low);
            high = Math.max(high, field.high);
        }
        if (low > high) return null;
        var site = new FlankFlora.Sample(ground, column.water(), center, cuts, hall, false, true);
        int first = Math.floorDiv(low, scale) * scale, last = Math.floorDiv(high, scale) * scale;
        int surface = ground >= last + scale ? ground : Integer.MIN_VALUE;
        var spans = new ArrayList<HighlandFeatures.Span>();
        BlockState previous = null;
        int end = last;
        for (int y = last; y >= first; y -= scale) {
            boolean baseRock = y <= ground;
            boolean exactCoverage = independent || layeredWalls && scale >= 64;
            int added = 0, columns = 0, centerRock = 0, centerCut = 0, cap = y;
            int centerTop = Math.min(ground, y + scale - 1);
            for (int i = 0; i < probes.length; i++) {
                var field = probes[i];
                if (field == null || y + scale <= field.low || y > field.high) continue;
                int rock = 0, cut = 0;
                if (exactCoverage) {
                    var coverage = independent ? field.coverage(y, scale) : field.wallCoverage(y, scale);
                    if (coverage == null) continue;
                    rock = coverage.added();
                    cut = coverage.cut();
                    cap = Math.max(cap, coverage.cap());
                    if (i == 0) centerTop = coverage.naturalTop();
                } else {
                    for (int quarter = 1; quarter <= 3; quarter++) {
                        int height = y + quarter * (scale / 4);
                        int change = field.change(height);
                        if (change > 0) {
                            rock++;
                            cap = Math.max(cap, height);
                        }
                        if (change < 0) cut++;
                    }
                }
                if (rock > 0) columns++;
                added += rock;
                if (i == 0) {
                    centerRock = rock;
                    centerCut = cut;
                }
            }
            // Side probes preserve a broad body that straddles the center sample. A recess
            // needs coverage in the center to keep a remote cavity from cutting a solid rim.
            boolean addition = exactCoverage ? centerRock * 5 >= scale || columns >= 2 && added * 2 >= scale
                    : centerRock >= 2 || columns >= 2 && added >= 4;
            boolean preserved = site.preserved(y + scale / 2);
            boolean cut = exactCoverage ? centerCut * 2 > Math.min(scale, ground - y + 1) : centerCut >= 2;
            boolean rock = preserved ? baseRock : baseRock ? !cut || !independent && exactCoverage && addition : addition;
            if (surface == Integer.MIN_VALUE && rock)
                surface = baseRock ? Math.max(preserved ? Math.min(ground, y + scale - 1) : centerTop,
                        addition && !(independent && cut) ? cap : y) : cap;
            BlockState state = rock == baseRock ? null : rock ? ROCK : AIR;
            if (state == previous) continue;
            if (previous != null) spans.add(new HighlandFeatures.Span(y + scale, end, previous));
            end = y;
            previous = state;
        }
        if (previous != null) spans.add(new HighlandFeatures.Span(first, end, previous));
        if (surface == Integer.MIN_VALUE) surface = Math.min(ground, first - 1);
        return surface == ground && spans.isEmpty() ? null : new LodFlank(surface, spans);
    }

    private boolean changesCrown(FlankGeology.Plan plan, int x, int z, VanillaSummits.Profile profile) {
        int ground = profile.ground();
        return plan != FlankGeology.Plan.EMPTY && ground + 1 >= plan.low() && ground <= plan.high()
                && changesCrown(flankGeology.field(plan, x, z, profile), ground);
    }

    private static boolean changesCrown(FlankGeology.Field field, int ground) {
        return field != null && (!field.solid(ground) || field.solid(ground + 1));
    }

    private void applyFlanks(LevelChunkSection out, Column c, int x0, int y0, int z0) {
        var samples = new FlankSamples(c.flanks(), rockyFlanks || y0 <= c.climbMax() && y0 + 15 >= c.climbMin());
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int i = z * 16 + x, wx = x0 + x, wz = z0 + z;
            if (c.flankFields() == null) samples.add(wx, wz, c.vanilla()[i], c.cuts().get(i), c.halls()[i]);
            else samples.add(wx, wz, c.vanilla()[i], c.cuts().get(i), c.halls()[i], c.flankFields()[i]);
        }
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int wx = x0 + x, wz = z0 + z;
            for (var span : flankSpans(samples, samples.at(wx, wz), wx, wz, y0, y0 + 15, 1)) {
                for (int y = span.low(); y <= span.high(); y++) {
                    if (rockyFlanks && span.state() != ROCK && span.state() != AIR) {
                        var block = out.getBlockState(x, y - y0, z);
                        boolean soil = span.state().is(Blocks.MOSS_BLOCK) || span.state() == GRASS;
                        if (soil ? !block.isSolid() : !block.isAir()) continue;
                    }
                    out.setBlockState(x, y - y0, z, span.state(), false);
                }
            }
        }
    }

    private static List<FarSurfacePacket.Run> overlayFlank(List<FarSurfacePacket.Run> runs, int from, int to, BlockState state) {
        if (state == ROCK || state == AIR) return overlay(runs, from, to, state);
        boolean soil = state == GRASS || state.is(Blocks.MOSS_BLOCK);
        return overlayMatching(runs, from, to, state, soil ? BlockState::isSolid : BlockState::isAir);
    }

    private static List<FarSurfacePacket.Run> overlayMatching(List<FarSurfacePacket.Run> runs, int from, int to,
                                                               BlockState state, java.util.function.Predicate<BlockState> matches) {
        if (from == to) return runs;
        int start = 0;
        var result = runs;
        for (var run : runs) {
            int end = run.end();
            if (end > from && start < to && matches.test(run.state()))
                result = overlay(result, Math.max(start, from), Math.min(end, to), state);
            if (end >= to) break;
            start = end;
        }
        return result;
    }

    private List<HighlandFeatures.Span> flankSpans(FlankFlora.Samples samples, FlankFlora.Sample site,
                                                  int x, int z, int low, int high, int scale) {
        var field = site.field();
        if (low > high || field == null && scale > 4) return List.of();
        var spans = new ArrayList<HighlandFeatures.Span>();
        if (field != null) {
            boolean coarse = rockyFlanks && scale >= 4;
            int first = (coarse ? Math.floorDiv(Math.max(low, field.low), scale)
                    : Math.ceilDiv(Math.max(low, field.low), scale)) * scale;
            int limit = Math.min(high, field.high);
            int start = first;
            BlockState previous = null;
            for (int y = first; y <= limit; y += scale) {
                int sampleY = coarse ? y + scale / 2 : y;
                boolean rock = coarse ? field.solidInCell(y, scale) : field.solid(y);
                BlockState state = rock == (sampleY <= site.ground()) || site.preserved(sampleY) ? null : rock ? ROCK : AIR;
                if (state == previous) continue;
                if (previous != null) spans.add(new HighlandFeatures.Span(start, y - scale, previous));
                start = y;
                previous = state;
            }
            if (previous != null) spans.add(new HighlandFeatures.Span(start, Math.floorDiv(limit, scale) * scale, previous));
        }
        flankFlora.decorate(spans, samples, site, x, z, low, high, scale);
        return spans;
    }

    private final class FlankSamples implements FlankFlora.Samples {
        private final FlankGeology.Plan plan;
        private final boolean climbs;
        private final HashMap<Long, FlankFlora.Sample> sites = new HashMap<>();

        FlankSamples(FlankGeology.Plan plan, boolean climbs) {
            this.plan = plan;
            this.climbs = climbs;
        }

        FlankFlora.Sample add(int x, int z, VanillaSummits.Profile column, List<CavernTerrain.Cut> cuts,
                              CavernLinks.Hall hall) {
            return add(x, z, column, cuts, hall, flankGeology.field(plan, x, z, column));
        }

        FlankFlora.Sample add(int x, int z, VanillaSummits.Profile column, List<CavernTerrain.Cut> cuts,
                              CavernLinks.Hall hall, FlankGeology.Field field) {
            int ground = column.ground(), water = column.water();
            boolean climb = climbs && water <= ground && (rockyFlanks
                    ? field != null && (highland.hash(x, z, 0x7E03F6L) & 7) < (weathered ? 6 : 3)
                            && (macroFlanks || highland.escarpments.nearTrack(x, z, 57))
                    : highland.escarpments.climbFace(x, z, ground));
            var sample = new FlankFlora.Sample(ground, water, field, cuts, hall, climb, rockyFlanks);
            sites.put(key(x, z), sample);
            return sample;
        }

        @Override public FlankFlora.Sample at(int x, int z) {
            var site = sites.get(key(x, z));
            if (site != null) return site;
            var p = summits.sample(x, z);
            var hall = p.ground() < 250 ? null : cavernLinks.column(x, z);
            return add(x, z, p, caves.column(x, z, p.ground()), hall);
        }

        private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xFFFFFFFFL); }
    }
    private record FarOverlay(List<HighlandFeatures.Span> trees,List<HighlandFeatures.Span> rocks){}
    private record TreeFooting(long key, int roots, boolean allowed) {}
    private record LodFlank(int surface, List<HighlandFeatures.Span> spans) {}
    private record Column(long key, int[] tops, boolean[] grassy, boolean[] shore, int[] water, int min,
                          int contentMax, List<SurfaceDecor.Piece> pieces, List<SurfaceDecor.Piece> trees,
                          List<List<CavernTerrain.Cut>> cuts,
                          int cutMin, int cutMax, VanillaSummits.Profile[] vanilla, SummitHydrology.Fall[] falls,
                          RiverOutlets.Spill[] spills,
                          SummitHydrology.Grotto[] grotto, CavernLinks.Hall[] halls, AlpineTerrain.Cap[] alpine,
                          List<HighlandFeatures.Span>[] landmarks, CliffFace[] cliffs, int cliffMin, boolean[] stony,
                          FlankGeology.Plan flanks, FlankGeology.Field[] flankFields, BitSet flankCubes,
                          int climbMin, int climbMax) {}
    private record FarDecor(HighlandTerrain.Profile profile, List<HighlandFeatures.Span> spans, int peak) {}
}
