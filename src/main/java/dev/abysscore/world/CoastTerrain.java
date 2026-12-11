package dev.abysscore.world;

import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Seeded arrangement of massive plateaus above a continuous abyss. Each body has
 * a wide foot and a series of eroded benches; a sparse independent population of
 * spires never determines the spacing of the large landforms.
 */
final class CoastTerrain {
    static final int CELL = 6400;
    private static final int CACHE = 1024;
    private static final int FLOOR = MassifTerrain.FLOOR, CEILING = MassifTerrain.CEILING;
    private final long seed;
    private final boolean cloudIslands;
    private final boolean fracturedCoast;
    private final boolean softSlopes;
    private final boolean sharpBoundary;
    private final CoherentGeology coherent;
    private final AtomicReferenceArray<Cell> cells = new AtomicReferenceArray<>(CACHE);

    CoastTerrain(long seed) { this(seed,false); }
    CoastTerrain(long seed,boolean cloudIslands) { this(seed, cloudIslands, false); }

    CoastTerrain(long seed, boolean cloudIslands, boolean fracturedCoast) {
        this(seed, cloudIslands, fracturedCoast, false);
    }

    CoastTerrain(long seed, boolean cloudIslands, boolean fracturedCoast, boolean softSlopes) {
        this(seed, cloudIslands, fracturedCoast, softSlopes, false);
    }

    CoastTerrain(long seed, boolean cloudIslands, boolean fracturedCoast, boolean softSlopes,
                 boolean sharpBoundary) {
        this(seed, cloudIslands, fracturedCoast, softSlopes, sharpBoundary, null);
    }

    CoastTerrain(long seed, boolean cloudIslands, boolean fracturedCoast, boolean softSlopes,
                 boolean sharpBoundary, CoherentGeology coherent) {
        this.seed = seed;
        this.cloudIslands = cloudIslands;
        this.fracturedCoast = fracturedCoast;
        this.softSlopes = softSlopes;
        this.sharpBoundary = sharpBoundary;
        this.coherent = coherent;
    }

    int height(int x, int z) {
        if (coherent != null) return coherent.height(x, z);
        double wx = x + value(x / 1790.0, z / 1790.0, 0xDDE72L) * 405
                      + value(x / 720.0, z / 720.0, 0xAD829L) * 72;
        double wz = z + value(x / 1790.0, z / 1790.0, 0xF5BAC2L) * 405
                      + value(x / 720.0, z / 720.0, 0xBA303L) * 72;
        int gx = (int) Math.floor((wx + CELL * .5) / CELL);
        int gz = (int) Math.floor((wz + CELL * .5) / CELL);
        double bottom = FLOOR + 18 + 37 * (.5 + .5 * value(x / 1050.0, z / 1050.0, 0xB49EDL));
        double rim = value(x / 520.0, z / 520.0, 0xF01CADL);
        double hill = value(x / 640.0, z / 640.0, 0x0598AL) * 145
                    + value(x / 210.0, z / 210.0, 0x05ACBL) * 38
                    + value(x / 56.0, z / 56.0, 0xD3062L) * 7;
        double result = bottom;
        for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
            Cell c = cell(gx + i, gz + j);
            if (c.body != null) result = Math.max(result, bodyHeight(c.body, wx, wz, bottom, rim, hill));
            if (c.buttress != null) result = Math.max(result, bodyHeight(c.buttress, wx, wz, bottom, rim, hill * .65));
            if (c.needle != null) result = Math.max(result, c.needle.height(wx, wz, bottom, rim, hill * .12));
        }
        return Math.min(CEILING, (int) Math.floor(result));
    }

    private double bodyHeight(Body body, double x, double z, double floor, double rim, double hill) {
        return fracturedCoast ? body.shelves(x, z, floor, rim, hill, softSlopes, sharpBoundary)
                : body.height(x, z, floor, rim, hill, sharpBoundary);
    }

    /** Side-islands rise out of the cloud sea with a real rock base underneath. */
    int outcrop(int x,int z) {
        if(coherent != null || !cloudIslands)return FLOOR;
        int gx=Math.floorDiv(x+CELL/2,CELL),gz=Math.floorDiv(z+CELL/2,CELL);
        double result=FLOOR;
        for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++)
            for(var s:cell(gx+dx,gz+dz).stacks())result=Math.max(result,s.height(x,z));
        return (int)Math.floor(result);
    }

    java.util.List<Centre> stackCenters(int cx,int cz){
        if (coherent != null) return coherent.neighbours(cx, cz);
        var centers=new java.util.ArrayList<Centre>();
        for(var s:cell(cx,cz).stacks())centers.add(new Centre(s.x(),s.z(),s.top()));
        return java.util.List.copyOf(centers);
    }

    Centre centre(int cx,int cz){
        if (coherent != null) return coherent.centre(cx, cz);
        var b=cell(cx,cz).body();
        return b==null?null:new Centre(b.x(),b.z(),b.peak());
    }

    Body mainBody(int cx, int cz) { return cell(cx, cz).body(); }

    record Centre(double x,double z,double peak){}

    private Cell cell(int cx, int cz) {
        long key = ((long) cx << 32) | (cz & 0xFFFFFFFFL);
        int index = (int) MassifTerrain.mix(key) & (CACHE - 1);
        Cell hit = cells.get(index);
        if (hit != null && hit.key == key) return hit;
        long rng = MassifTerrain.mix(seed ^ key ^ 0xAB988CA473E4L);
        boolean home = cx == 0 && cz == 0;
        double x = cx * (double) CELL + (home ? -180 : 1750 * signed(rng, 1));
        double z = cz * (double) CELL + (home ? 450 : 1750 * signed(rng, 2));
        boolean wide = home || unit(rng, 4) < .68;
        boolean present = home || unit(rng, 3) < .83;
        double radius = home ? 3280 : wide ? 2570 + 860 * unit(rng, 5) : 1730 + 650 * unit(rng, 5);
        double angle = home ? .33 : Math.PI * unit(rng, 6);
        double peak = home ? 1570 : 680 + 930 * unit(rng, 7);
        Body body = present ? Body.of(x, z, radius, home ? .70 : .56 + .4 * unit(rng, 8), angle, peak,
                wide ? .08 : -.015, false) : null;

        // A broad lobe moves the same foothill sideways and drops the summit into a ridge.
        double side = angle + (unit(rng, 9) < .5 ? 1 : -1) * (1.0 + unit(rng, 10));
        Body buttress = present && (home || unit(rng, 11) < .51) ? Body.of(
                x + Math.cos(side) * radius * .43, z + Math.sin(side) * radius * .43,
                radius * (.61 + unit(rng, 12) * .19), .55, side, peak - 315, .015, false) : null;

        // One isolated spire in only some macro-regions, well away from its host's centre.
        double nr = 410 + 260 * unit(rng, 14), na = unit(rng, 15) * 2 * Math.PI;
        Body needle = !home && unit(rng, 13) < .24 ? Body.of(
                x + Math.cos(na) * 2820, z + Math.sin(na) * 2820,
                nr, .62 + .27 * unit(rng, 16), na, -1100 + 1840 * unit(rng, 17), 0, true) : null;
        var stacks=new Stack[0];
        if(cloudIslands && body!=null && (home||unit(rng,44)>.39)){
            stacks=new Stack[home?5:3];
            double sideAngle=angle+Math.PI*.50;
            for(int i=0;i<stacks.length;i++){
                double direction=sideAngle+(.10+Math.abs(signed(rng,52+i))*.55)*((i&1)==0?1:-1);
                if(i>=2)direction+=Math.PI+(i>=4?.80:0);
                if(i==1||i==3)direction+=.31;
                double dirX=Math.cos(direction),dirZ=Math.sin(direction);
                double lo=0,hi=radius*1.7;
                for(int n=0;n<11;n++){
                    double mid=(lo+hi)*.5, sx=x+dirX*mid,sz=z+dirZ*mid;
                    double surface=body.height(sx,sz,FLOOR,0,0,sharpBoundary);
                    if(buttress!=null)surface=Math.max(surface,buttress.height(sx,sz,FLOOR,0,0,sharpBoundary));
                    if(surface>985)lo=mid;else hi=mid;
                }
                double width=128+unit(rng,67+i)*133;
                double distance=hi+width+134+unit(rng,81+i)*172;
                double tangent=direction+Math.PI*.5 + signed(rng,97+i)*.42;
                stacks[i]=new Stack(x+dirX*distance,z+dirZ*distance,width,.62+unit(rng,72+i)*.23,Math.cos(tangent),Math.sin(tangent),
                        Math.min(1548,Math.max(1225,peak-95-unit(rng,92+i)*186)),rng+i*0x9E3779B97F4A7C15L);
            }
        }
        Cell made = new Cell(key, body, buttress, needle,stacks);
        cells.set(index, made);
        return made;
    }

    private record Cell(long key, Body body, Body buttress, Body needle,Stack[] stacks) {}
    private record Stack(double x,double z,double width,double aspect,double cos,double sin,double top,long key){
        double height(int wx,int wz){
            double dx=wx-x,dz=wz-z;
            if(Math.abs(dx)>1.57*width||Math.abs(dz)>1.57*width)return FLOOR;
            double a=(dx*cos+dz*sin)/width,b=(dz*cos-dx*sin)/(width*aspect);
            double distance=Math.hypot(a,b);
            if(distance>1.82)return FLOOR;
            double th=Math.atan2(b,a);
            double d=distance*(1+.105*Math.sin(3*th+6*unit(key,0))+.085*Math.cos(5*th+4*unit(key,1))
                    +.028*Math.sin(11*th+4*unit(key,2)));
            if(d>=1.40)return FLOOR;
            double shoulder=smooth((1.40-d)/.45);
            double bandY=top-380+Math.sin(4*th+unit(key,3)*5)*21;
            double outer=smooth((1.090-d)/.100),inner=smooth((.94-d)/.086);
            double lift=Math.sin(dx*.041+unit(key,4)*6)*11+Math.cos(dz*.048-dx*.020)*9;
            return FLOOR+(bandY-FLOOR)*shoulder+(top-bandY-58)*outer+(58+lift)*inner;
        }
    }

    record Body(double x, double z, double radius, double aspect, double cos,
                        double sin, double peak, double shelf, boolean needle) {
        static Body of(double x, double z, double radius, double aspect, double angle,
                       double peak, double shelf, boolean needle) {
            return new Body(x,z,radius,aspect,Math.cos(angle),Math.sin(angle),peak,shelf,needle);
        }

        double height(double wx, double wz, double bottom, double rim, double hill) {
            return height(wx, wz, bottom, rim, hill, false);
        }

        double height(double wx, double wz, double bottom, double rim, double hill, boolean sharpBoundary) {
            double dx = wx - x, dz = wz - z;
            if (Math.abs(dx) >= radius * 1.06 || Math.abs(dz) >= radius * 1.06) return bottom;
            double a = (dx * cos + dz * sin) / radius, b = (dz * cos - dx * sin) / (radius * aspect);
            double distance = Math.sqrt(a * a + b * b);
            double d = distance * (1 + rim * (needle ? .04 : .053));
            double angle = Math.atan2(b, a);
            double edge = sharpBoundary && !needle ? edgeField(distance, angle, rim) : 1 - d;
            if (edge <= 0) return bottom;
            double body;
            if (needle) {
                body = .20 * smooth((1 - d) / .48) + .80 * smooth((.65 - d) / .50);
            } else {
                // Sloping talus, two offset shelves, then summit; shifts are spatially continuous
                // and prevent horizontal rims at fixed world Y.
                double step = rim * .050;
                body = .15 * smooth((1 - d) / .23)
                     + .21 * smooth((.91 + step - d) / .13)
                     + .27 * smooth((.78 + step * .7 + shelf * .26 - d) / .14)
                     + .25 * smooth((.64 + step * .45 + shelf - d) / .14)
                     + .12 * smooth((1 - d) / (.63 - shelf));
            }
            if (sharpBoundary && !needle) {
                body = Math.max(body, edgeRim(edge, rim));
            }
            return bottom + (peak + hill - bottom) * body;
        }

        double shelves(double wx, double wz, double bottom, double rim, double hill, boolean softSlopes) {
            return shelves(wx, wz, bottom, rim, hill, softSlopes, false);
        }

        double shelves(double wx, double wz, double bottom, double rim, double hill, boolean softSlopes,
                       boolean sharpBoundary) {
            double dx = wx - x, dz = wz - z;
            if (Math.abs(dx) >= radius * 1.23 || Math.abs(dz) >= radius * 1.23) return bottom;
            double a = (dx * cos + dz * sin) / radius, b = (dz * cos - dx * sin) / (radius * aspect);
            double distance = Math.hypot(a, b);
            if (distance > 1.23) return bottom;
            double arc = Math.atan2(b, a);
            double d = distance * (1 + .071 * Math.sin(3 * arc + cos)
                    + .063 * Math.cos(5 * arc + sin) + .038 * Math.sin(9 * arc + rim * 1.5) + .036 * rim);
            double edge = sharpBoundary && !needle ? edgeField(distance, arc, rim) : 1 - d;
            if (edge <= 0) return bottom;
            double faults = .027 * Math.sin(4 * arc + 2 * cos) + .014 * rim;
            double rock = .29 * smooth((1 - d) / .20)
                    + .31 * smooth((.92 - d) / .155)
                    + .327 * smooth((.79 - d) / .148);
            if (softSlopes) {
                rock += .027 * smooth((.692 + faults * .8 - d) / .079)
                      + .026 * smooth((.625 - faults * .6 - d) / .079)
                      + .020 * smooth((.567 + faults * .5 - d) / .067);
            } else {
                rock = rock + .027 * smooth((.67 + faults - d) / .032)
                    + .026 * smooth((.601 - faults * .8 - d) / .026)
                    + .020 * smooth((.549 + faults * .7 - d) / .028);
            }
            if (sharpBoundary && !needle) {
                rock = Math.max(rock, edgeRim(edge, rim));
            }
            return bottom + (peak + hill * .52 - bottom) * rock;
        }

        private static double edgeRim(double edge, double warp) {
            return (.975 + .008 * warp) * smooth((.26 - edge) / .02);
        }

        private double edgeField(double distance, double angle, double warp) {
            double deformation = .035 * Math.sin(3 * angle + cos * 2)
                    + .027 * Math.cos(5 * angle + sin * 3)
                    + .015 * Math.sin(11 * angle + warp * 1.5) + .014 * warp;
            return 1 - distance * (1 + deformation);
        }
    }

    private double value(double x, double z, long salt) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double t = smooth(x - ix), s = smooth(z - iz);
        return mix(mix(valueAt(ix,iz,salt), valueAt(ix+1,iz,salt), t),
                   mix(valueAt(ix,iz+1,salt), valueAt(ix+1,iz+1,salt), t), s);
    }

    private double valueAt(int x, int z, long salt) {
        return signed(seed ^ salt ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xD1B54A32D192ED03L), 0);
    }

    private static double unit(long bits, int channel) {
        return (MassifTerrain.mix(bits + channel * 0x9E3779B97F4A7C15L) >>> 11) * 0x1.0p-53;
    }

    private static double signed(long bits, int channel) { return 2 * unit(bits, channel) - 1; }
    private static double mix(double a, double b, double t) { return a + (b - a) * t; }
    private static double smooth(double t) { t = Math.clamp(t, 0, 1); return t * t * (3 - 2 * t); }
}
