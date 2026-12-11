package dev.abysscore.world;

import io.github.pirut.chunks3.gen.FarColumn;
import io.github.pirut.chunks3.gen.OverworldGenerator;
import io.github.pirut.chunks3.gen.SurfaceGenerator.Surface;
import io.github.pirut.chunks3.gen.SurfaceGenerator.Tree;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.tags.BlockTags;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Clip Chunks3's stock Overworld to the plateau crowns, translated without scaling or rotation. */
final class VanillaSummits {
    static final int OFFSET = 1456, SKIN = 18, EXTRA = 48;
    private static final int CACHE = 1024;
    private final HighlandTerrain terrain;
    private final OverworldGenerator vanilla;
    private final OverworldGenerator donor;
    private final boolean reliefBack, riversBack;
    private final Watersheds watersheds;
    private final SummitClimate climate;
    private final AtomicReferenceArray<ShapedColumn> shapes=new AtomicReferenceArray<>(8192);
    final SummitHydrology hydrology;
    private final AtomicReferenceArray<DonorCube> cubes = new AtomicReferenceArray<>(CACHE);
    private TreeFooting treeFooting;
    private TreeFooting canopyFooting;

    @FunctionalInterface
    interface TreeFooting { boolean allowed(int x, int z, int y, Tree kind); }

    void restrictTrees(TreeFooting exact, TreeFooting canopy) {
        treeFooting = exact;
        canopyFooting = canopy;
    }

    VanillaSummits(HighlandTerrain terrain,long seed,RegistryAccess access,boolean reliefBack,boolean riversBack,int generation) {
        this.terrain=terrain;
        watersheds=generation>=9?new Watersheds(terrain,generation>=22,generation>=28):null;
        climate=generation>=9?new SummitClimate(access,seed,generation>=10):null;
        vanilla=new OverworldGenerator(seed,access);
        this.reliefBack=reliefBack;
        this.riversBack=riversBack;
        donor=reliefBack?new OverworldGenerator(seed,access):vanilla;
        if(reliefBack)((SummitDonor)(Object)donor).abyssCore$setSummitShape(new SummitDonor.Shape(){
            @Override public void ground(int x,int z,int[] out){
                Profile p=shaped(x,z);
                // Match the real world altitude so decoration on the flank is not clipped or sheared.
                int y=Math.clamp(p.ground()-OFFSET,-320,310);
                out[0]=y;
                out[1]=p.water()>p.ground() && p.water()-OFFSET>y?p.water()-OFFSET:Integer.MIN_VALUE;
            }
            @Override public Holder<Biome> biome(int x,int z){return climate==null?stockBiome(x,z):surfaceBiome(x,0,z);}
            @Override public Surface cover(Surface s,int x,int z,int slope){
                int ground=shaped(x,z).ground();
                if(terrain.track(x,z,ground))return new Surface(s.biome(),s.top(),s.under(),0,0,0,0,0,false,s.broadleaf(),false);
                if(generation>=11&&s.trees()>=15)
                    s=new Surface(s.biome(),s.top(),s.under(),s.trees()*2/3,s.spruce(),s.birch(),
                            s.grass(),s.flowers(),s.ferns(),s.broadleaf(),s.scrub());
                // Grassland stays mostly open, with clusters of spruce on sheltered slopes.
                if(s.biome().is(Biomes.SNOWY_PLAINS) && s.top().is(BlockTags.DIRT) && slope<=5 && shaped(x,z).onSummit()){
                    double grove=terrain.noise(x,z,96,0xF0175L);
                    int density=grove>-.1?(int)Math.round(6+grove*20):s.trees();
                    s = new Surface(s.biome(),s.top(),s.under(),density,10,0,
                            Math.max(175,s.grass()),s.flowers(),true,s.broadleaf(),s.scrub());
                }
                if (canopyFooting != null && s.trees() > 0 && (slope > 3 || !canopyFooting.allowed(x, z, ground, s.broadleaf())))
                    return new Surface(s.biome(), s.top(), s.under(), 0, s.spruce(), s.birch(),
                            s.grass(), s.flowers(), s.ferns(), s.broadleaf(), s.scrub());
                return s;
            }
            @Override public boolean treeFits(int x, int y, int z, Tree kind) {
                return treeFooting == null || treeFooting.allowed(x, z, y + OFFSET, kind);
            }
        });
        hydrology=reliefBack?new SummitHydrology(terrain,this,riversBack):null;
    }

    Profile sample(int x,int z) {
        if(reliefBack)return shaped(x,z);
        int base=terrain.relief(x,z);
        if(base<=1080 || (!riversBack&&base<=1160))return new Profile(base,base,0,Integer.MIN_VALUE);
        double t=Math.clamp((base-1160)/290.0,0,1);
        t=t*t*(3-2*t);
        int stock=vanilla.surfaceY(x,z);
        int top=Math.min(MassifTerrain.CEILING-EXTRA,(int)Math.round(base+t*(stock+OFFSET-base)));
        int water=Integer.MIN_VALUE;
        if(t==1) {
            int w=vanilla.waterY(x,z);
            if(w>stock && w+OFFSET<=MassifTerrain.CEILING && basinInside(x,z)) water=w+OFFSET;
        }
        return new Profile(top,stock,t,water);
    }

    private Profile shaped(int x,int z) {
        int base=terrain.relief(x,z);
        if(base<=1080 || (!riversBack&&base<=1160))return new Profile(base,base,0,Integer.MIN_VALUE);
        long key=((long)x<<32)^(z&0xffffffffL);
        int slot=(int)MassifTerrain.mix(key)&(shapes.length()-1);
        var hit=shapes.get(slot);
        if(hit!=null&&hit.key()==key)return hit.profile();
        double t=Math.clamp((base-1160)/290.0,0,1);
        if (riversBack) {
            var river=watersheds==null?terrain.sample(x,z):watersheds.sample(x,z,base);
            int h=river.ground(), water=river.water();
            if(terrain.track(x,z,base)){h=base;water=Integer.MIN_VALUE;}
            if(water>h && h>=1404)t=1;
            var p=new Profile(h,Math.clamp(h-OFFSET,-320,310),t,water,river.shore(),river.riverMargin());
            shapes.set(slot,new ShapedColumn(key,p));
            return p;
        }
        int h=base, water=Integer.MIN_VALUE;
        if(t==1) {
            int stock=vanilla.surfaceY(x,z), wet=vanilla.waterY(x,z);
            if(wet>stock && basinInside(x,z)) {
                // Inherit the donor's wet footprint, but use the old relief as
                // the water surface. Only the wet bed is cut into the plateau.
                int depth=Math.clamp(wet-stock,1,14);
                int low=base,high=base;
                for(int dz=-4;dz<=4;dz+=4)for(int dx=-4;dx<=4;dx+=4) {
                    if(dx==0&&dz==0)continue;
                    int rim=terrain.relief(x+dx,z+dz);
                    low=Math.min(low,rim);high=Math.max(high,rim);
                }
                // Shallow hollows and shelves hold water; steep hills do not
                // become a water blanket. Gravity-driven outlets begin there.
                if(high-low<=8) {
                    water=Math.min(base,low+2);
                    h=water-depth;
                }
            }
        }
        var p=new Profile(h,Math.clamp(h-OFFSET,-320,310),t,water);
        shapes.set(slot,new ShapedColumn(key,p));
        return p;
    }

    Holder<Biome> stockBiome(int x,int z) { return vanilla.biome(x,vanilla.surfaceY(x,z),z); }
    boolean stockWet(int x,int z) { return vanilla.waterY(x,z)>vanilla.surfaceY(x,z); }

    // Do not import artificially clipped seas at the edge of a massif.
    private boolean basinInside(int x,int z) {
        return terrain.relief(x+12,z)>=1450 && terrain.relief(x-12,z)>=1450
            && terrain.relief(x,z+12)>=1450 && terrain.relief(x,z-12)>=1450;
    }

    int height(int x,int z) { return sample(x,z).ground(); }
    Holder<Biome> surfaceBiome(int x,int y,int z) {
        if(climate==null)return vanilla.biome(x,y-OFFSET,z);
        var p=sample(x,z);
        return climate.surface(x,z,p.water()>p.ground());
    }
    LevelChunkSection donor(int cx,int cy,int cz) {
        int slot=(int)MassifTerrain.mix(cx*0x9E3779B97F4A7C15L ^ cy*0xC2B2AE3D27D4EB4FL ^ cz*0x165667B19E3779F9L)&(CACHE-1);
        var hit=cubes.get(slot);
        if(hit!=null && hit.x()==cx && hit.y()==cy && hit.z()==cz)return hit.section();
        var section=donor.generate(cx,cy,cz);
        cubes.set(slot,new DonorCube(cx,cy,cz,section));
        return section;
    }

    FarColumn far(int level,int x,int z) {
        var out=new FarColumn();
        donor.farColumnCompact(level,x,z,out);
        return out;
    }

    Watersheds.Outlet outlet(int x, int z) { return watersheds.outlet(x, z); }

    record Profile(int ground, int stock, double blend, int water, boolean riverBank, double riverMargin) {
        Profile(int ground,int stock,double blend,int water) {
            this(ground,stock,blend,water,false,Double.POSITIVE_INFINITY);
        }
        boolean onSummit(){return blend>0;}
        boolean core(){return blend==1;}
    }
    private record ShapedColumn(long key,Profile profile) {}
    private record DonorCube(int x,int y,int z,LevelChunkSection section) {}
}
