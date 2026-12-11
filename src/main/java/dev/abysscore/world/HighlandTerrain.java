package dev.abysscore.world;

import java.util.concurrent.atomic.AtomicReferenceArray;

/** Landform envelope from CoastTerrain with eroded upland ridges and short headwater streams. */
final class HighlandTerrain {
    static final int DRY = Integer.MIN_VALUE;
    private static final int CELL = 768, CACHE = 256;
    final CoastTerrain coast;
    private final long seed;
    private final boolean cliffFaces;
    private final boolean fracturedCoast;
    private final boolean softSlopes;
    private final boolean geometryDescents;
    private final boolean sharpBoundary;
    private final CoherentGeology coherent;
    final AlpineTerrain alpine;
    final EscarpmentPaths escarpments;
    private final AtomicReferenceArray<Reach> rivers = new AtomicReferenceArray<>(CACHE);

    HighlandTerrain(long seed) { this(seed,false); }

    HighlandTerrain(long seed,boolean rugged) { this(seed,rugged,false); }

    HighlandTerrain(long seed,boolean rugged,boolean fullDescent) { this(seed,rugged,fullDescent,false); }

    HighlandTerrain(long seed,boolean rugged,boolean fullDescent,boolean cliffFaces) {
        this(seed,rugged,fullDescent,cliffFaces,false);
    }

    HighlandTerrain(long seed,boolean rugged,boolean fullDescent,boolean cliffFaces,boolean alpineSurface) {
        this(seed, rugged, fullDescent, cliffFaces, alpineSurface, alpineSurface);
    }

    HighlandTerrain(long seed,boolean rugged,boolean fullDescent,boolean cliffFaces,boolean alpineSurface,
                    boolean rootedOutcrops) {
        this(seed, rugged, fullDescent, cliffFaces, alpineSurface, rootedOutcrops, false);
    }

    HighlandTerrain(long seed, boolean rugged, boolean fullDescent, boolean cliffFaces, boolean alpineSurface,
                    boolean rootedOutcrops, boolean fracturedCoast) {
        this(seed, rugged, fullDescent, cliffFaces, alpineSurface, rootedOutcrops, fracturedCoast, false);
    }

    HighlandTerrain(long seed, boolean rugged, boolean fullDescent, boolean cliffFaces, boolean alpineSurface,
                    boolean rootedOutcrops, boolean fracturedCoast, boolean naturalDescents) {
        this(seed, rugged, fullDescent, cliffFaces, alpineSurface, rootedOutcrops, fracturedCoast, naturalDescents, false);
    }

    HighlandTerrain(long seed, boolean rugged, boolean fullDescent, boolean cliffFaces, boolean alpineSurface,
                    boolean rootedOutcrops, boolean fracturedCoast, boolean naturalDescents, boolean softSlopes) {
        this(seed, rugged, fullDescent, cliffFaces, alpineSurface, rootedOutcrops, fracturedCoast,
                naturalDescents, softSlopes, false);
    }

    HighlandTerrain(long seed, boolean rugged, boolean fullDescent, boolean cliffFaces, boolean alpineSurface,
                    boolean rootedOutcrops, boolean fracturedCoast, boolean naturalDescents, boolean softSlopes,
                    boolean brokenDescents) {
        this(seed, rugged, fullDescent, cliffFaces, alpineSurface, rootedOutcrops, fracturedCoast, naturalDescents,
                softSlopes, brokenDescents, false);
    }

    HighlandTerrain(long seed, boolean rugged, boolean fullDescent, boolean cliffFaces, boolean alpineSurface,
                    boolean rootedOutcrops, boolean fracturedCoast, boolean naturalDescents, boolean softSlopes,
                    boolean brokenDescents, boolean geometryDescents) {
        this(seed, rugged, fullDescent, cliffFaces, alpineSurface, rootedOutcrops, fracturedCoast, naturalDescents,
                softSlopes, brokenDescents, geometryDescents, false);
    }

    HighlandTerrain(long seed, boolean rugged, boolean fullDescent, boolean cliffFaces, boolean alpineSurface,
                    boolean rootedOutcrops, boolean fracturedCoast, boolean naturalDescents, boolean softSlopes,
                    boolean brokenDescents, boolean geometryDescents, boolean sharpBoundary) {
        this(seed, rugged, fullDescent, cliffFaces, alpineSurface, rootedOutcrops, fracturedCoast,
                naturalDescents, softSlopes, brokenDescents, geometryDescents, sharpBoundary, null);
    }

    HighlandTerrain(long seed, boolean rugged, boolean fullDescent, boolean cliffFaces, boolean alpineSurface,
                    boolean rootedOutcrops, boolean fracturedCoast, boolean naturalDescents, boolean softSlopes,
                    boolean brokenDescents, boolean geometryDescents, boolean sharpBoundary, CoherentGeology coherent) {
        this.seed=seed;
        this.cliffFaces=cliffFaces;
        this.fracturedCoast = fracturedCoast;
        this.softSlopes = softSlopes;
        this.geometryDescents = geometryDescents;
        this.sharpBoundary = sharpBoundary;
        this.coherent = coherent;
        coast=new CoastTerrain(seed,rootedOutcrops,fracturedCoast,softSlopes,sharpBoundary,coherent);
        alpine=alpineSurface?new AlpineTerrain(this):null;
        escarpments=rugged?new EscarpmentPaths(this,coast,fullDescent,cliffFaces,naturalDescents,brokenDescents):null;
    }

    int relief(int x,int z) {
        int original=baseRelief(x,z);
        if(cliffFaces && !fracturedCoast && original>390 && original<1515){
            // Weathered beds in the surrounding flanks. Keep high plateau watersheds
            // and the uninhabited basin untouched; the actual footway is graded later.
            double strat=noise(x,z,318,0xF5A9)*26+noise(x,z,71,0x41C7)*7;
            double units=(original+strat)/52.0,whole=Math.floor(units);
            double terrace=(whole+smooth((units-whole-.44)/.115))*52-strat;
            double amount=smooth((original-390)/115.0)*smooth((1515-original)/108.0);
            original=(int)Math.round(original+(terrace-original)*amount);
        }
        if(alpine!=null)original=Math.max(original,coast.outcrop(x,z));
        return escarpments==null || geometryDescents || sharpBoundary ? original : escarpments.shape(x,z,original);
    }

    boolean track(int x,int z,int y){return !geometryDescents&&!sharpBoundary&&escarpments!=null&&escarpments.track(x,z,y);}

    int baseRelief(int x, int z) {
        int base = coast.height(x, z);
        if (fracturedCoast) return fracturedRelief(x, z, base);
        if (base < 940) return base;
        double warp = noise(x,z,230,31) * 47;
        double ridge = Math.pow(1.0 - Math.abs(noise(x+warp,z-warp,188,11)), 2.8);
        double shoulders = noise(x,z,320,18) * 47 + noise(x,z,96,23) * 15 + noise(x,z,31,43) * 4;
        double hill = shoulders + ridge * 50 * smooth((noise(x,z,380,29)+.85)/1.45);
        if(escarpments!=null) {
            double region=noise(x,z,540,87351);
            double bend=noise(x,z,142,9702)*67;
            if(region>.04) {
                double spine=1-Math.abs(noise(x+bend,z-bend,134,79931));
                double peaks=Math.pow(spine,5.6)*smooth((region-.04)/.44);
                hill+=peaks*(78+70*smooth((noise(x,z,200,129)+.4)/.9));
                hill+=noise(x,z,34,3812)*17*peaks;
            } else if(region<-.17) {
                double slot=Math.abs(noise(x-bend*.38,z+bend*.62,182,239027));
                hill-=74*smooth((.29-slot)/.29)*smooth((-region-.17)/.54);
            }
        }
        int shaped=(int)Math.round(Math.min(MassifTerrain.CEILING - 42, base + hill * smooth((base-940)/340.0)));
        return alpine==null?shaped:alpine.erode(x,z,base,shaped);
    }

    int unclippedCrown(int x, int z) {
        return fracturedRelief(x, z, coherent.crown(x, z));
    }

    private int fracturedRelief(int x, int z, int base) {
        if (base < 940) return base;
        if (softSlopes) return rollingRelief(x, z, base);
        double shoulders = smooth((base - 940) / 370.0);
        double bend = noise(x, z, 330, 0xC229L) * 114;
        double valley = Math.abs(noise(x + bend, z - bend, 385, 0x2F426L));
        double ravines = Math.abs(noise(x - bend, z + bend, 157, 0xA631L));
        double mountains = smooth((noise(x, z, 660, 0x9DE1L) + .14) / .58);
        double crests = 1 - Math.abs(noise(x + bend * .7, z, 181, 0xBD6A3L));
        double erosion = -77 * smooth((.31 - valley) / .31)
                - 35 * smooth((.14 - ravines) / .14) * mountains;
        double uplift = mountains * Math.pow(crests, 3.2) * 118;
        double roughness = noise(x, z, 88, 0x9835L) * 17 + noise(x, z, 28, 0x3A91L) * 6;
        return Math.min(MassifTerrain.CEILING - 42,
                (int) Math.round(base + shoulders * (uplift + erosion + roughness)));
    }

    private int rollingRelief(int x, int z, int base) {
        double shoulders = smooth((base - 940) / 370.0);
        double bend = noise(x, z, 460, 0xC229L) * 110;
        double valley = Math.abs(noise(x + bend, z - bend, 460, 0x2F426L));
        double ridge = 1 - Math.abs(noise(x + bend * .62, z - bend * .62, 305, 0xBD6A3L));
        double highland = smooth((noise(x, z, 780, 0x9DE1L) + .14) / .65);
        double hills = 83 * ridge * ridge * highland + 25 * noise(x, z, 210, 0x9835L);
        double gullies = -54 * smooth((.44 - valley) / .44);
        double detail = 6 * noise(x, z, 83, 0x9835L) + 1.8 * noise(x, z, 27, 0x3A91L);
        return Math.min(MassifTerrain.CEILING - 42,
                (int) Math.round(base + shoulders * (hills + gullies + detail)));
    }

    int height(int x, int z) { return sample(x, z).ground(); }

    Profile sample(int x, int z) {
        int ground = relief(x,z);
        if (ground < 1010) return new Profile(ground,DRY,false);
        Channel c = channel(Math.floorDiv(x+CELL/2,CELL),Math.floorDiv(z+CELL/2,CELL));
        if (c == null) return new Profile(ground,DRY,false);
        double s = c.along(x,z), t = c.across(x,z);
        double use = Math.clamp(s,-c.length,c.length);
        double dist = Math.hypot(s-use,t-c.center(use));
        double width = c.width(use);
        if (dist >= width + 27) return new Profile(ground,DRY,false);
        if (dist < width) {
            double into = Math.max(0,1.0-dist/width);
            int depth = 1 + (into > .52 ? 1 : 0) + (into > .86 && (c.bits & 1)==0 ? 1 : 0);
            return new Profile(c.water-depth,c.water,true);
        }
        // The entire rim is at least the water level; it blends back into the old hills.
        double blend = smooth((dist-width)/27);
        int rim = c.water + (int)Math.floor(1.05 + .9 * noise(x,z,21,59));
        int bank = (int)Math.round(rim + (ground-rim) * blend);
        if (dist < width+3.0) bank = Math.max(bank,c.water);
        return new Profile(bank,DRY,dist<width+3.5);
    }

    private Channel channel(int cx,int cz) {
        long key = ((long)cx<<32)^(cz&0xffffffffL);
        int slot = (int)MassifTerrain.mix(key)&(CACHE-1);
        Reach previous = rivers.get(slot);
        if (previous != null && previous.key==key) return previous.channel;
        long rng = hash(cx,cz,10419);
        Channel best = null;
        int range = Integer.MAX_VALUE;
        boolean home = cx==0 && cz==0;
        if (home || (rng & 7) < 5) for (int attempt=0;attempt<(home?8:4);attempt++) {
            long k = MassifTerrain.mix(rng + attempt * 0x9E3779B97F4A7C15L);
            int ax = cx*CELL + (int)(signed(k,1)*74), az = cz*CELL + (int)(signed(k,2)*86);
            double angle = signed(k,3)*Math.PI;
            double half = (home?192:138)+25*signed(k,4);
            var probe = new Channel(ax,az,Math.cos(angle),Math.sin(angle),half,0,k);
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, sum=0, count=0;
            for (int j=-5;j<=5;j++) {
                double d = j*half*.2, t = probe.center(d);
                for (int side : new int[]{-9,0,9}) {
                    int x=(int)Math.round(ax+d*probe.cos-(t+side)*probe.sin);
                    int z=(int)Math.round(az+d*probe.sin+(t+side)*probe.cos);
                    int y=relief(x,z);
                    lo=Math.min(lo,y); hi=Math.max(hi,y); sum+=y; count++;
                }
            }
            if (lo < 1110 || hi+4 >= MassifTerrain.CEILING || hi-lo > (home?110:74) || hi-lo>=range) continue;
            best = new Channel(ax,az,probe.cos,probe.sin,half,Math.max(lo-2,Math.min(hi-1,sum/count-2)),k);
            range = hi-lo;
        }
        rivers.set(slot,new Reach(key,best));
        return best;
    }

    double noise(double x,double z,double size,long salt) {
        double sx=x/size, sz=z/size;
        int ix=(int)Math.floor(sx), iz=(int)Math.floor(sz);
        double a=smooth(sx-ix),b=smooth(sz-iz);
        double low=signed(hash(ix,iz,salt),0)*(1-a)+signed(hash(ix+1,iz,salt),0)*a;
        double high=signed(hash(ix,iz+1,salt),0)*(1-a)+signed(hash(ix+1,iz+1,salt),0)*a;
        return low+(high-low)*b;
    }

    long hash(int x,int z,long salt) { return MassifTerrain.mix(seed ^ x*0x9E3779B97F4A7C15L ^ z*0xC2B2AE3D27D4EB4FL ^ salt); }
    static double signed(long h,int n) { return ((MassifTerrain.mix(h+n*0x632BE59BD9B4E019L)>>>11)*0x1.0p-53)*2-1; }
    private static double smooth(double t) { t=Math.clamp(t,0,1); return t*t*(3-2*t); }
    record Profile(int ground, int water, boolean shore, double riverMargin) {
        Profile(int ground, int water, boolean shore) { this(ground, water, shore, Double.POSITIVE_INFINITY); }
    }
    private record Reach(long key,Channel channel) {}
    private record Channel(int x,int z,double cos,double sin,double length,int water,long bits) {
        double along(int x,int z) { return (x-this.x)*cos+(z-this.z)*sin; }
        double across(int x,int z) { return -(x-this.x)*sin+(z-this.z)*cos; }
        double center(double d) {
            return 29*Math.sin(d/57+signed(bits,6)*2)+12*Math.sin(d/24+signed(bits,7)*2);
        }
        double width(double d) {
            return 4.4+1.35*Math.sin(d/36+signed(bits,8)*2)+2.4*Math.pow(Math.abs(d)/length,6);
        }
    }
}
