package dev.abysscore.world;

import dev.abysscore.AbyssCore;
import io.github.pirut.chunks3.far.Far;
import io.github.pirut.chunks3.gen.CubeGenerator;
import io.github.pirut.chunks3.gen.FarColumn;
import io.github.pirut.chunks3.gen.FarSurfacePacket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.core.Holder;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.MultifaceBlock;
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
    private static final BlockState ANDESITE = Blocks.ANDESITE.defaultBlockState();
    private static final BlockState MOSSY_STONE = Blocks.MOSSY_COBBLESTONE.defaultBlockState();
    private static final BlockState ROOF_LICHEN=Blocks.GLOW_LICHEN.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(Direction.UP),true);
    private static final int FLOOR = MassifTerrain.FLOOR, CEILING = MassifTerrain.CEILING;
    private static final int CACHE_SIZE = 2048;
    private final java.util.function.IntBinaryOperator terrain;
    private final int generation;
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
    private final Holder<Biome> biome;
    private final List<Holder<Biome>> farBiomes;
    private final IdMap<Holder<Biome>> biomeIds;
    private final AtomicReferenceArray<Column> columns = new AtomicReferenceArray<>(CACHE_SIZE);

    public MassifGenerator(long seed, Registry<Biome> biomes, int generation) {
        this(seed,biomes,generation,null);
    }

    public MassifGenerator(long seed, Registry<Biome> biomes, int generation, RegistryAccess access) {
        this.generation = generation;
        legacySpillways = generation < 18;
        stonyCliffs = generation >= 20;
        highland = generation >= 4 ? new HighlandTerrain(seed, generation>=11, generation>=13, generation>=14,
                generation>=15, generation==15 || generation==16, generation>=18, generation>=21) : null;
        caves = generation >= 5 ? new CavernTerrain(highland, generation>=18) : null;
        cavernLinks=generation>=12?new CavernLinks(highland,caves,generation>=13,generation>=21):null;
        summits = generation >= 6 ? new VanillaSummits(highland,seed,java.util.Objects.requireNonNull(access), generation>=7,generation>=8,generation) : null;
        terrain = summits != null ? summits::height : highland != null ? highland::height
                : generation >= 2 ? new CoastTerrain(seed)::height : new MassifTerrain(seed)::height;
        decor = generation >= 3 && summits == null ? new SurfaceDecor(seed, terrain) : null;
        wilderness = highland == null || summits != null ? null : new HighlandFeatures(highland, decor);
        woodland=generation>=11?new WoodlandFeatures(highland,summits,biomes):null;
        arches=generation>=11?new StoneArches(highland,summits):null;
        skyArches=generation==15?new SkyArches(highland,highland.coast):null;
        landmarks = generation >= 16 ? new MassifLandmarks(highland, summits, generation>=17, generation>=19) : null;
        biome = biomes.getHolderOrThrow(switch (generation) {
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
        if (highland == null) return terrain.applyAsInt(x, z);
        int ground, top;
        if(summits!=null) {
            var p=summits.sample(x,z);
            ground=p.ground();top=Math.max(ground,p.water());
        } else {
            var p=highland.sample(x,z);
            ground=p.ground();top=Math.max(ground,p.water());
        }
        if (caves != null) {
            for (var c : caves.column(x,z,ground)) {
                if (top>=c.openLow() && top<=c.openHigh()) top=c.openLow()-1;
            }
        }
        return generation < 17 ? top : landmarks.islandSurface(x, z, top);
    }
    private Holder<Biome> visibleSummitBiome(int x,int y,int z){
        var natural=summits.surfaceBiome(x,y,z);
        return woodland==null?natural:woodland.surfaceBiome(x,y,z,natural);
    }

    @Override public Holder<Biome> biome(int x, int y, int z) {
        if(summits!=null && y>=1120) {
            var p=summits.sample(x,z);
            if(p.onSummit() && y>=p.ground()-VanillaSummits.EXTRA) return visibleSummitBiome(x,y,z);
        }
        return biome;
    }
    @Override public boolean handlesInitialPopulation() { return true; }
    @Override public boolean zoomSnapshotsOffThread() { return true; }
    @Override public int lowestGround(int cubeX, int cubeZ) { return column(cubeX, cubeZ).min(); }
    @Override public int lowestSurface(int cubeX, int cubeZ) { return lowestGround(cubeX, cubeZ); }
    @Override public int highestSurface(int cubeX, int cubeZ) { return column(cubeX, cubeZ).contentMax(); }

    @Override public LevelChunkSection generate(int cubeX, int cubeY, int cubeZ) {
        int y0 = cubeY << 4;
        if (y0 + 15 < FLOOR || y0 > CEILING) return section(AIR);
        Column c = column(cubeX, cubeZ);
        if (y0 > c.contentMax()) return section(AIR);
        // Uniform palettes save touching all 4096 blocks in buried or empty cubes.
        if (y0 > FLOOR && y0 + 15 < Math.min(c.min() - 3, c.cliffMin())
                && (y0+15 < c.cutMin() || y0 > c.cutMax())) return section(ROCK);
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
                        : face != null && face.contains(y0 + y) ? face.rock(y0 + y)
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
                        var s=donor.getBlockState(x,y,z);
                        if (!s.getFluidState().isEmpty() && p.water()<y+y0)
                            s=y+y0>top ? AIR : ROCK;
                        if (summits.hydrology!=null && s.is(Blocks.ICE) && Math.abs((long)y+y0-p.water())<=1
                                && summits.hydrology.fractures((cubeX<<4)+x,(cubeZ<<4)+z)) s=WATER;
                        out.setBlockState(x,y,z,s,false);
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
            if (c.water() != null && c.water()[i] > top && (c.vanilla()==null || generation>=8 && !c.vanilla()[i].onSummit())) {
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
        if (generation >= 19) applyLandmarks(out, c, y0);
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
        if (donor!=null) {
            var palette=new PalettedContainer<>(biomeIds,biome,PalettedContainer.Strategy.SECTION_BIOMES);
            for (int qy=0;qy<4;qy++)for(int qz=0;qz<4;qz++)for(int qx=0;qx<4;qx++) {
                var p=c.vanilla()[(qz*4+2)*16+qx*4+2];
                if(p.onSummit() && y0+qy*4+2>=p.ground()-VanillaSummits.EXTRA)
                    palette.getAndSetUnchecked(qx,qy,qz,generation<9?donor.getNoiseBiome(qx,qy,qz) :
                            visibleSummitBiome((cubeX<<4)+qx*4+2,y0+qy*4+2,(cubeZ<<4)+qz*4+2));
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
        int[] water = highland == null ? null : new int[256];
        var plan = landmarks == null ? MassifLandmarks.Plan.EMPTY : landmarks.intersecting(cx << 4, cz << 4, 16);
        @SuppressWarnings("unchecked")
        var landmarksByCell = plan == MassifLandmarks.Plan.EMPTY ? null : (List<HighlandFeatures.Span>[]) new List<?>[256];
        int landmarkTop = Integer.MIN_VALUE;
        AlpineTerrain.Cap[] alpine=generation>=15?new AlpineTerrain.Cap[256]:null;
        List<SurfaceDecor.Piece> highlandPieces = highland == null ? null : new ArrayList<>();
        SummitHydrology.Grotto[] grotto = legacySpillways && generation>=8 ? new SummitHydrology.Grotto[256] : null;
        CavernLinks.Hall[] halls=cavernLinks==null?null:new CavernLinks.Hall[256];
        List<List<CavernTerrain.Cut>> cuts = caves==null ? null : new ArrayList<>(256);
        int cutMin=Integer.MAX_VALUE,cutMax=Integer.MIN_VALUE;
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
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
                    boolean trail=highland.track(wx,wz,profile.ground());
                    if (stony != null && !trail && profile.water() <= top[i])
                        stony[i] = exposedSoil(padded, flooded, g, 1);
                    if(falls!=null&&!trail) falls[i]=summits.hydrology.at(wx,wz,profile.ground());
                    if(alpine!=null && !trail && profile.water()<=top[i] && highland.alpine.contains(wx,wz,top[i])){
                        int grade=grade(padded,g,1);
                        var cap=highland.alpine.cap(wx,wz,top[i],grade);
                        alpine[i]=cap;
                        if(cap.snow()==null && cap.top()==GRASS){
                            long rng=highland.hash(wx,wz,0x7622ABL);
                            int pick=(int)(rng&63);
                            BlockState plant=pick<10?Blocks.SHORT_GRASS.defaultBlockState()
                                    :pick<14?Blocks.FERN.defaultBlockState()
                                    :pick==14?Blocks.AZURE_BLUET.defaultBlockState()
                                    :pick==15?Blocks.MOSS_CARPET.defaultBlockState():null;
                            if(plant!=null)highlandPieces.add(new SurfaceDecor.Piece(x,top[i]+1,z,plant));
                        }
                    }
                    if(woodland!=null&&!trail&&profile.water()<=profile.ground()){
                        for(var span:woodland.spans(wx,wz,profile.ground()))for(int y=span.low();y<=span.high();y++)
                            highlandPieces.add(new SurfaceDecor.Piece(x,y,z,span.state()));
                        for(var span:rockSpans(wx,wz,profile.ground(),1))for(int y=span.low();y<=span.high();y++)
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
            }
            min = Math.min(min, top[i]);
            max = Math.max(max, top[i]);
        }
        List<SurfaceDecor.Piece> pieces = decor == null ? List.of() : decor.column(cx,cz,top,grass,max);
        int contentMax = Math.max(max, landmarkTop);
        if (water != null) for (int y : water) contentMax = Math.max(contentMax,y);
        if (falls != null) for (var fall:falls) if(fall!=null) contentMax=Math.max(contentMax,fall.high());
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
        var made = new Column(key, top, grass, shore, water, min, contentMax, pieces, cuts, cutMin, cutMax,vanilla,falls,grotto,halls,alpine,landmarksByCell,cliffs,cliffMin,stony);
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

    private static boolean exposedSoil(int[] heights, int[] flooded, int i, int scale) {
        return heights[i] >= 0 && StonyCliffs.exposed(0, 0, heights[i], scale,
                (x, z) -> flooded[i + (x + 18 * z) / scale], (x, z) -> heights[i + (x + 18 * z) / scale]);
    }

    @Override public void farColumn(int level, int columnX, int columnZ, FarColumn out) {
        farColumnCompact(level, columnX, columnZ, out);
        out.sections.addAll(out.packet.materialize(biomeIds));
    }

    @Override public void farColumnCompact(int level, int columnX, int columnZ, FarColumn out) {
        int v = 1 << level, sectionWidth = 16 * v;
        int[] flooded = stonyCliffs ? new int[18 * 18] : null;
        int[] samples = sampleGrid(v, columnX, columnZ, flooded);
        FarDecor[] exposed = highland == null || summits!=null ? null : new FarDecor[256];
        VanillaSummits.Profile[] vanilla = summits==null ? null : new VanillaSummits.Profile[256];
        SummitHydrology.Fall[] falls = legacySpillways && summits!=null && summits.hydrology!=null && v<=32
                ? new SummitHydrology.Fall[256] : null;
        boolean someSummit=false;
        AlpineTerrain.Cap[] alpine=generation>=15?new AlpineTerrain.Cap[256]:null;
        CavernLinks.Hall[] farHalls=cavernLinks==null||v>8?null:new CavernLinks.Hall[256];
        FarOverlay[] geology=woodland==null || v>(skyArches==null?32:64)?null:new FarOverlay[256];
        int landmarkScale = generation >= 17 ? 64 : 16;
        var plan = landmarks == null || v > landmarkScale ? MassifLandmarks.Plan.EMPTY
                : landmarks.intersecting(columnX * sectionWidth, columnZ * sectionWidth, sectionWidth);
        @SuppressWarnings("unchecked")
        var landmarkSpans = plan == MassifLandmarks.Plan.EMPTY ? null : (List<HighlandFeatures.Span>[]) new List<?>[256];
        List<List<CavernTerrain.Cut>> farCuts = caves==null || v>64 ? null : new ArrayList<>(256);
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int z = 1; z <= 16; z++) for (int x = 1; x <= 16; x++) {
            int h = samples[z * 18 + x];
            lo = Math.min(lo,h); hi = Math.max(hi,h);
            int wx=(columnX*16+x-1)*v+(v>>1), wz=(columnZ*16+z-1)*v+(v>>1);
            if(vanilla!=null) {
                var p=summits.sample(wx,wz);
                int cell=(z-1)*16+x-1;
                vanilla[cell]=p;
                boolean trail=highland.track(wx,wz,h);
                if(alpine!=null&&!trail && p.water()<=h && highland.alpine.contains(wx,wz,h))
                    alpine[cell]=highland.alpine.cap(wx,wz,h,grade(samples,z*18+x,v));
                someSummit |= p.onSummit() && (alpine==null||alpine[cell]==null);
                if(p.core() || generation>=7 && p.onSummit()) hi=Math.max(hi,Math.min(CEILING,p.ground()+VanillaSummits.EXTRA));
                hi=Math.max(hi,p.water());
                if(geology!=null&&!trail&&p.water()<=h){
                    var trees=woodland.lodSpans(wx,wz,h,v);
                    var rocks=rockSpans(wx,wz,h,v);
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
            }
            if(farHalls!=null&&h>=250){
                var hall=cavernLinks.column(wx,wz);
                farHalls[(z-1)*16+x-1]=hall;
                if(hall!=null){lo=Math.min(lo,hall.floor()-2);hi=Math.max(hi,hall.floor());}
            }
            if (farCuts!=null) {
                var bands=caves.column(wx,wz,h);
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
        FarColumn source=someSummit ? summits.far(level,columnX,columnZ) : null;

        // Native Chunks3 run representation: stone, optional grass cap, then air.
        List<List<FarSurfacePacket.Run>> columns = new ArrayList<>(256);
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int i = (z + 1) * 18 + x + 1, h = samples[i], cell = z * 16 + x;
            int wx = (columnX * 16 + x) * v + (v >> 1), wz = (columnZ * 16 + z) * v + (v >> 1);
            int solid = Math.clamp(Math.floorDiv(h - base, v) + 1, 0, rows);
            FarDecor detail=exposed==null?null:exposed[cell];
            int waterEnd = detail==null || detail.profile().water()<=h ? 0
                    : Math.clamp(Math.floorDiv(detail.profile().water()-base,v)+1,0,rows);
            boolean capped = solid > 0 && grass(samples, i, v) && (detail==null || !detail.profile().shore());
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
                        int next = Math.min(to, Math.floorDiv(face.nextBand(height) - base + v - 1, v));
                        BlockState rock = face.rock(height);
                        if (rock != ROCK) runs = overlay(runs, from, next, rock);
                        from = next;
                    }
                }
            }
            if (farCuts!=null) for (var cut : farCuts.get(cell)) {
                if (generation >= 18 && v == 1) {
                    runs = farCavern(runs, cut, base, rows, h);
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
            if(source!=null && alpineCap==null && vanilla[cell].onSummit()) {
                var p=vanilla[cell];
                int shift=Math.floorDiv(VanillaSummits.OFFSET-base+(v>>1),v)+source.bottom*16;
                if(p.core() || generation>=7) {
                    int first=Math.max(0,solid-(p.core()?Math.max(1,(VanillaSummits.SKIN+v-1)/v):1));
                    if(source.packet!=null) {
                        int old=0;
                        for(int n=source.packet.firstRun(cell);n<source.packet.afterLastRun(cell);n++){
                            int a=Math.max(first,Math.min(rows,old+shift));
                            int b=Math.max(0,Math.min(rows,source.packet.runEnd(n)+shift));
                            BlockState state=source.packet.runState(n);
                            if (summits.hydrology!=null && state.is(Blocks.ICE) && p.water()!=Integer.MIN_VALUE
                                    && summits.hydrology.fractures((columnX*16+x)*v+(v>>1),(columnZ*16+z)*v+(v>>1))) state=WATER;
                            if(!state.getFluidState().isEmpty() && p.water()==Integer.MIN_VALUE)
                                state=b<=solid ? ROCK : AIR;
                            if(a<b) runs=overlay(runs,a,b,state);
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
                            runs=overlay(runs,a,a+1,state);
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
                        if(snowAt>=0&&snowAt<rows)runs=overlay(runs,snowAt,snowAt+1,v==1?alpineCap.snow():Blocks.SNOW_BLOCK.defaultBlockState());
                    }
                }
                else if(!capped&&v<=8)runs=overlay(runs,solid-1,solid,exposedRock(wx,h,wz));
            }
            if(geology!=null&&geology[cell]!=null){
                var local=geology[cell];
                runs=overlaySpans(runs,local.trees(),base,rows,v);
                runs=overlaySpans(runs,local.rocks(),base,rows,v);
            }
            if (stonyCliffs && solid > 0 && vanilla[cell].water() <= h && !highland.track(wx, wz, h)
                    && exposedSoil(samples, flooded, i, v))
                runs = farStonyCliffs(runs, h, base, v, rows);
            if (landmarkSpans != null && landmarkSpans[cell] != null)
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
            columns.add(runs);
            out.drops[cell] = (short) (solid > 0
                    ? Math.min(65535, (base + solid * v - (h + 1)) * Far.DROP_UNIT) : 0);
        }
        var renderBiomes=farBiomes;
        if(source!=null) {
            renderBiomes=new ArrayList<>(farBiomes);
            for(int qz=0;qz<4;qz++)for(int qx=0;qx<4;qx++) {
                int x=qx*4+2,z=qz*4+2;
                if(!vanilla[z*16+x].onSummit())continue;
                int wx=(columnX*16+x)*v+(v>>1),wz=(columnZ*16+z)*v+(v>>1);
                var b=(generation>=9 || source.packet==null)?visibleSummitBiome(wx,vanilla[z*16+x].ground(),wz):source.packet.biome(x,z);
                renderBiomes.set(qz*4+qx,b);
            }
        }
        out.packet = new FarSurfacePacket(level, bottom, rows, out.drops, biome, renderBiomes, columns);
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
        double wear=highland.noise(x,z,24,0x37791)+.26*highland.noise(x,z,9,0x6719);
        if(wear>.29)return generation>=21?Blocks.ANDESITE.defaultBlockState():GRAVEL;
        if(wear>-.22)return PEBBLES;
        return exposedRock(x,y,z);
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
        return new CliffFace(bottom, top, offset, damp);
    }

    private record CliffFace(int bottom, int top, int offset, double damp) {
        private static final int BAND_HEIGHT = 11;

        boolean contains(int y) { return y >= bottom && y <= top; }

        int nextBand(int y) {
            return (Math.floorDiv(y + offset, BAND_HEIGHT) + 1) * BAND_HEIGHT - offset;
        }

        BlockState rock(int y) {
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
    private record FarOverlay(List<HighlandFeatures.Span> trees,List<HighlandFeatures.Span> rocks){}
    private record Column(long key, int[] tops, boolean[] grassy, boolean[] shore, int[] water, int min,
                          int contentMax, List<SurfaceDecor.Piece> pieces, List<List<CavernTerrain.Cut>> cuts,
                          int cutMin, int cutMax, VanillaSummits.Profile[] vanilla, SummitHydrology.Fall[] falls,
                          SummitHydrology.Grotto[] grotto, CavernLinks.Hall[] halls, AlpineTerrain.Cap[] alpine,
                          List<HighlandFeatures.Span>[] landmarks, CliffFace[] cliffs, int cliffMin, boolean[] stony) {}
    private record FarDecor(HighlandTerrain.Profile profile, List<HighlandFeatures.Span> spans, int peak) {}
}
