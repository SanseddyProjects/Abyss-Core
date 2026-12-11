package dev.abysscore.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Local traverses connecting the summit, flank terraces and lower galleries. */
final class EscarpmentPaths {
    static final int TILE=6400;
    static final int CLIMB_HEIGHT = 15;
    private static final int BIN=128, SIDE=TILE/BIN, DROP=9, LOW=510;
    private static final int OPEN_FLANK_REACH=92;
    private final HighlandTerrain land;
    private final boolean fullDescent, cliffFaces, naturalDescents, brokenDescents;
    private final CoastTerrain coast;
    private final AtomicReferenceArray<Tile> cache=new AtomicReferenceArray<>(128);

    EscarpmentPaths(HighlandTerrain land, CoastTerrain coast, boolean fullDescent, boolean cliffFaces,
                    boolean naturalDescents, boolean brokenDescents) {
        this.land=land;this.coast=coast;this.fullDescent=fullDescent;this.cliffFaces=cliffFaces;
        this.naturalDescents=naturalDescents;
        this.brokenDescents=brokenDescents;
    }

    int shape(int x,int z,int original) {
        if(original<400||original>1760)return original;
        Segment[] candidates=candidates(x,z);
        if(candidates==null)return original;
        double dist0=Double.MAX_VALUE, edge0=0, floor=0, width=0, outside=0, rock=0;
        for(var s:candidates){
            double t=s.projection(x,z);
            double distance=Math.hypot(x-lerp(s.a.x,s.b.x,t),z-lerp(s.a.z,s.b.z,t));
            double wide=lerp(s.a.width,s.b.width,t);
            double edge=distance-wide;
            if(edge>=(naturalDescents?OPEN_FLANK_REACH:cliffFaces?66:24)||distance>=dist0)continue;
            dist0=distance;
            edge0=edge;
            floor=s.height(x,z,t);
            width=wide;
            if(cliffFaces){
                outside=(x-lerp(s.a.x,s.b.x,t))*s.outX+(z-lerp(s.a.z,s.b.z,t))*s.outZ;
                rock=lerp(s.rockA,s.rockB,t);
            }
        }
        if(dist0==Double.MAX_VALUE)return original;
        if(naturalDescents)return contour(x,z,original,dist0,edge0,floor,width,outside,rock);
        // The middle stays wide and walkable; only the outer talus is irregular.
        double scatter=land.noise(x,z,24,0x3B4D)*3;
        if(cliffFaces&&rock>0&&Math.abs(outside)>=dist0*.56&&edge0>1){
            // Profiling across (not along) the route: solid wall inboard, sharp lip outboard.
            // A broad lower rock bench rejoins regional strata away from the footway.
            double e=Math.max(0,edge0-1-scatter*.38);
            double rough=land.noise(x,z,76,0x721FD);
            double face=outside>0?Math.min(original,floor-38-11*rough):Math.max(original,floor+31+10*rough);
            double ledge=lerp(floor,face,smooth(e/(outside>0?2.8:3.7)));
            double crown=lerp(ledge,original,smooth((e-13)/42));
            double apron=Math.max(14,width+9+scatter);
            double plain=lerp(floor,original,smooth((edge0-1)/apron));
            return (int)Math.round(lerp(plain,crown,rock));
        }
        double apron=fullDescent&&original<floor?Math.max(8,12+scatter):Math.max(14,width+9+scatter);
        double blend=smooth((edge0-1)/apron);
        return (int)Math.round(lerp(floor,original,blend));
    }

    private int contour(int x,int z,int original,double distance,double edge,double floor,
                        double width,double outside,double strength) {
        if(edge<=0)return (int)Math.round(floor);
        double general=lerp(floor,original,smooth(edge/25));
        if(strength==0||Math.abs(outside)<1)return (int)Math.round(general);
        double ruffle=land.noise(x,z,22,0x3B4D)*3+land.noise(x,z,63,0x721FD)*5;
        double rim=Math.max(0,edge-4-ruffle);
        boolean open=outside>0;
        double shoulder=open?Math.min(original,floor-28-width*.78+ruffle)
                :Math.max(original,floor+21+width*.43+ruffle);
        double sides=lerp(floor,shoulder,smooth(rim/(open?7:13)));
        sides=lerp(sides,original,smooth((rim-16)/65));
        double lateral=smooth((Math.abs(outside)/distance-.28)/.46);
        return (int)Math.round(lerp(general,sides,strength*lateral));
    }

    boolean track(int x,int z,int height) {
        if(height<LOW-30||height>(fullDescent?1760:1670))return false;
        Segment[] candidates=candidates(x,z);
        if(candidates==null)return false;
        for(var s:candidates){
            double t=s.projection(x,z);
            if(Math.abs(height-s.height(x,z,t))>3)continue;
            double dx=x-lerp(s.a.x,s.b.x,t),dz=z-lerp(s.a.z,s.b.z,t);
            double safe=fullDescent?Math.max(4.2,lerp(s.a.width,s.b.width,t)*.78):4.2;
            if(dx*dx+dz*dz<safe*safe)return true;
        }
        return false;
    }

    boolean climbFace(int x, int z, int height) {
        if (!brokenDescents || height < LOW || height > 1530) return false;
        Segment[] segments = candidates(x, z);
        if (segments == null) return false;
        for (Segment s : segments) {
            if (s.fault == null) continue;
            double t = s.projection(x, z);
            double across = s.across(x, z, t);
            if (Math.abs(across) > Math.max(3, lerp(s.a.width, s.b.width, t) * .73)
                    || Math.abs(across - s.fault.vineOffset) > 2.4) continue;
            double fromLip = s.fault.fromLip(t * s.run, across);
            if ((Math.abs(fromLip) < 2 || s.fault.rise > 0 && Math.abs(fromLip + s.fault.ribWidth) < 2)
                    && Math.abs(height - s.height(x, z, t)) <= 1) return true;
        }
        return false;
    }

    boolean nearTrack(int x, int z, double margin) {
        Segment[] segments = candidates(x,z);
        if (segments == null) return false;
        for (var segment : segments) {
            double t = segment.projection(x,z);
            double dx = x - lerp(segment.a.x,segment.b.x,t);
            double dz = z - lerp(segment.a.z,segment.b.z,t);
            double reach = lerp(segment.a.width,segment.b.width,t) + margin;
            if (dx * dx + dz * dz < reach * reach) return true;
        }
        return false;
    }

    private Segment[] candidates(int x,int z){
        int tx=Math.floorDiv(x+TILE/2,TILE),tz=Math.floorDiv(z+TILE/2,TILE);
        return tile(tx,tz).at(x,z);
    }

    CoastTerrain.Centre centre(int tx,int tz){return coast.centre(tx,tz);}

    List<List<Point>> paths(int tx,int tz){return tile(tx,tz).paths;}

    private Tile tile(int tx,int tz) {
        long key=((long)tx<<32)^(tz&0xffffffffL);
        int slot=(int)MassifTerrain.mix(key)&(cache.length()-1);
        Tile tile=cache.get(slot);
        if(tile!=null&&tile.key==key)return tile;
        tile=new Tile(key,tx*TILE-TILE/2,tz*TILE-TILE/2);
        var centre=coast.centre(tx,tz);
        if(centre!=null&&centre.peak()>1080) {
            long h=land.hash(tx,tz,0xFA7C8L);
            double angle=HighlandTerrain.signed(h,3)*Math.PI;
            int attempts=naturalDescents?66:fullDescent?22:10;
            for(int i=0;i<attempts&&tile.paths.size()<2;i++){
                // A shorter or wider traverse can fit when a ravine blocks the usual contour.
                if(i==22&& !tile.paths.isEmpty())break;
                double direction=angle+i*2.39996323;
                var route=route(tile,centre,direction,h+i,i/22);
                if(route.size()<35)continue;
                if(tile.paths.stream().anyMatch(old->overlaps(old,route)))continue;
                tile.paths.add(route);
                double traveled = 0, nextFault = 105 + 75 * unit(h + i, 16);
                int faults = 0;
                for(int n=1;n<route.size();n++){
                    Point a=route.get(n-1), b=route.get(n);
                    double nx=b.z-a.z,nz=a.x-b.x,hyp=Math.hypot(nx,nz);
                    nx/=hyp;nz/=hyp;
                    if(nx*((a.x+b.x)*.5-centre.x())+nz*((a.z+b.z)*.5-centre.z())<0){nx=-nx;nz=-nz;}
                    // Fade the cliff into the natural crown over the first short approach.
                    double strengthA=cliffFaces?smooth((n-1)/9.0):0;
                    double strengthB=cliffFaces?smooth(n/9.0):0;
                    Fault fault = null;
                    if (brokenDescents && n > 5 && n < route.size() - 4 && hyp >= 27
                            && a.y - b.y >= 8 && traveled + hyp * .5 >= nextFault) {
                        long bits = land.hash(tx, tz, (h + i) ^ n * 0xD1B54A32D192ED03L);
                        fault = new Fault(hyp * (.52 + .11 * unit(bits, 0)), 4 + 5.2 * unit(bits, 1),
                                faults == 0 || unit(bits, 2) > .40 ? 5 + (int) (3 * unit(bits, 3)) : 0,
                                .38 * HighlandTerrain.signed(bits, 4), Math.TAU * unit(bits, 5),
                                1.65 * HighlandTerrain.signed(bits, 6));
                        nextFault = traveled + hyp * .5 + 150 + 235 * unit(bits, 7);
                        faults++;
                    }
                    tile.add(new Segment(a,b,nx,nz,strengthA,strengthB,hyp,fault),naturalDescents);
                    traveled += hyp;
                }
            }
        }
        tile.seal();
        cache.set(slot,tile);
        return tile;
    }

    private List<Point> route(Tile tile,CoastTerrain.Centre c,double angle,long hash,int variation) {
        int begin=Math.min(1500-variation*22,(int)c.peak()-75);
        int end=LOW+(int)(66*(.5+.5*HighlandTerrain.signed(hash,12)))+variation*24;
        if(begin-end<430)return List.of();
        int n=(begin-end)/DROP;
        var points=new ArrayList<Point>(n+1);
        double sweep=1.48+.38*(.5+.5*HighlandTerrain.signed(hash,1));
        if(variation!=0)sweep*=variation==1?.72:1.13;
        double sign=(hash&1)==0?1:-1;
        double phase=HighlandTerrain.signed(hash,4)*2;
        for(int i=0;i<=n;i++) {
            double progress=i/(double)n,y=begin-i*DROP;
            // A single lowering traverse along the flank. Changing the rate of
            // turn produces bends, but never folds one terrace over another.
            double direction=angle+sign*(sweep*progress+.052*(Math.sin(progress*12+phase)-Math.sin(phase)));
            double cos=Math.cos(direction),sin=Math.sin(direction);
            int min=390,max=3600;
            if(land.baseRelief((int)(c.x()+cos*min),(int)(c.z()+sin*min))<y
                    ||land.baseRelief((int)(c.x()+cos*max),(int)(c.z()+sin*max))>y)return List.of();
            for(int j=0;j<12&&max-min>1;j++){
                int mid=(min+max)>>>1;
                if(land.baseRelief((int)(c.x()+cos*mid),(int)(c.z()+sin*mid))>=y)min=mid; else max=mid;
            }
            double x=c.x()+cos*min,z=c.z()+sin*min;
            if(x<tile.x+48||x>tile.x+TILE-48||z<tile.z+48||z>tile.z+TILE-48)return List.of();
            double width=5.0+2.4*(.5+.5*Math.sin(i*.61+phase));
            if(i%11==0||i==n)width+=5.5;
            var newPoint=new Point(x,z,y,width);
            if(!points.isEmpty()) {
                var old=points.getLast();
                double length=distance(old,newPoint);
                if(length<16 || length>175)return List.of();
            }
            points.add(newPoint);
        }
        if(naturalDescents){
            var terraced=naturalTerraces(tile,c,points,hash);
            return followsRock(terraced)?terraced:List.of();
        }
        return fullDescent?withTerraces(tile,c,points):List.copyOf(points);
    }

    private boolean followsRock(List<Point> route){
        for(int i=1;i<route.size();i++){
            Point from=route.get(i-1),to=route.get(i);
            double run=distance(from,to);
            if(Math.abs(from.y-to.y)>run*.73)return false;
            int samples=(int)Math.ceil(run/5);
            for(int j=0;j<=samples;j++){
                double t=j/(double)samples;
                int x=(int)Math.round(lerp(from.x,to.x,t)),z=(int)Math.round(lerp(from.z,to.z,t));
                int rock=land.baseRelief(x,z);
                double floor=lerp(from.y,to.y,t);
                // Retry a different contour if this one cuts across a deep ravine.
                if(rock<415||floor-rock>102||rock>1745)return false;
            }
        }
        return true;
    }

    private List<Point> naturalTerraces(Tile tile,CoastTerrain.Centre c,List<Point> raw,long hash){
        var points=new ArrayList<Point>(raw.size());
        double phase=HighlandTerrain.signed(hash,7)*Math.PI;
        points.add(raw.getFirst());
        for(int i=1;i<raw.size()-1;i++){
            Point here=raw.get(i),before=raw.get(i-1),after=raw.get(i+1);
            // Round off angular contour changes, keeping the route anchored to the bed.
            double x=here.x*.72+(before.x+after.x)*.14;
            double z=here.z*.72+(before.z+after.z)*.14;
            points.add(new Point(x,z,here.y,5.6+1.6*Math.sin(i*.27+phase)+.8*Math.sin(i*.73)));
        }
        Point oldEnd=raw.getLast();
        points.add(new Point(oldEnd.x,oldEnd.z,oldEnd.y,21));

        Point first=points.getFirst();
        double inwardX=c.x()-first.x,inwardZ=c.z()-first.z;
        double radius=Math.hypot(inwardX,inwardZ);
        var result=new ArrayList<Point>(raw.size()+34);
        // Join ordinary plateau ground with a broad, gradually narrowing approach.
        for(int reach:new int[]{132,108,84,66,50}){
            double x=first.x+inwardX/radius*reach,z=first.z+inwardZ/radius*reach;
            int height=land.baseRelief((int)Math.round(x),(int)Math.round(z));
            if(height<first.y||height-first.y>reach*.39||!inside(tile,x,z))continue;
            result.add(new Point(x,z,height,5.5));
            result.add(new Point(lerp(x,first.x,.53),lerp(z,first.z,.53),lerp(height,first.y,.53),6.5));
            break;
        }
        int next=7+(int)(hash&3);
        for(int i=0;i<points.size();i++){
            Point here=points.get(i);
            boolean end=i==points.size()-1;
            if(!end && i>=next && i>0 && distance(here,points.get(i-1))>=29
                    && distance(here,points.get(i+1))>=(i==points.size()-2?41:29)){
                double breadth=14+6*(.5+.5*HighlandTerrain.signed(land.hash(i,(int)(hash>>32),0x6E571L),1));
                result.add(landingShoulder(here,points.get(i-1),12,breadth*.72));
                result.add(new Point(here.x,here.z,here.y,breadth));
                result.add(landingShoulder(here,points.get(i+1),12,breadth*.85));
                next=i+7+((int)(hash>>>(i&31))&7);
            }else if(end){
                double run=distance(here,result.getLast());
                if(run>=17)result.add(landingShoulder(here,points.get(i-1),Math.min(16,run-14),16));
                result.add(here);
            }else result.add(here);
        }
        return List.copyOf(result);
    }

    private List<Point> withTerraces(Tile tile, CoastTerrain.Centre c, List<Point> raw){
        var first=raw.getFirst();
        double inwardX=c.x()-first.x,inwardZ=c.z()-first.z;
        double radius=Math.hypot(inwardX,inwardZ);
        inwardX/=radius;inwardZ/=radius;
        var result=new ArrayList<Point>(raw.size()+32);
        // Tie the trail into actual plateau terrain before the exposed traverse.
        for(int reach:new int[]{108,84,66,50}){
            double x=first.x+inwardX*reach,z=first.z+inwardZ*reach;
            int top=land.baseRelief((int)Math.round(x),(int)Math.round(z));
            if(top<first.y || top-first.y>reach*.48 || !inside(tile,x,z))continue;
            int samples=(reach+7)/8;
            for(int i=0;i<samples;i++){
                double f=i/(double)samples;
                result.add(new Point(lerp(x,first.x,f),lerp(z,first.z,f),lerp(top,first.y,f),lerp(2.8,first.width,f)));
            }
            break;
        }
        for(int i=0;i<raw.size();i++){
            var here=raw.get(i);
            boolean landing=i>0 && i<raw.size()-1 && i%10==0 && distance(raw.get(i-1),here)>29 && distance(here,raw.get(i+1))>29;
            if(landing){
                var before=raw.get(i-1);var after=raw.get(i+1);
                result.add(landingShoulder(here,before,14,13));
                result.add(new Point(here.x,here.z,here.y,17));
                result.add(landingShoulder(here,after,14,13));
            }else if(i==raw.size()-1 && distance(raw.get(i-1),here)>30){
                result.add(landingShoulder(here,raw.get(i-1),13,13));
                result.add(new Point(here.x,here.z,here.y,17));
            }else result.add(here);
        }
        return List.copyOf(result);
    }

    private static Point landingShoulder(Point from,Point toward,double distance,double width){
        double t=distance/distance(from,toward);
        return new Point(lerp(from.x,toward.x,t),lerp(from.z,toward.z,t),from.y,width);
    }
    private static boolean inside(Tile tile,double x,double z){
        return x>=tile.x+48&&z>=tile.z+48&&x<tile.x+TILE-48&&z<tile.z+TILE-48;
    }

    private static boolean overlaps(List<Point> a,List<Point> b){
        for(var p:a)for(var q:b) if(distance(p,q)<95)return true;
        return false;
    }

    private static double distance(Point a,Point b){return Math.hypot(a.x-b.x,a.z-b.z);}
    private static double smooth(double t){t=Math.clamp(t,0,1);return t*t*(3-2*t);}
    private static double lerp(double a,double b,double t){return a+(b-a)*t;}
    private static double unit(long bits,int part){return .5 + .5 * HighlandTerrain.signed(bits,part);}
    record Point(double x,double z,double y,double width){}
    private record Fault(double lip, double ribWidth, int rise, double skew, double phase, double vineOffset) {
        double fromLip(double along, double across) {
            double offset = Math.clamp(across, -18, 18);
            double shift = Math.clamp(offset * skew + 1.05 * Math.sin(offset * .58 + phase), -3.2, 3.2);
            return along - lip - shift;
        }
    }

    private record Segment(Point a,Point b,double outX,double outZ,double rockA,double rockB,double run,Fault fault){
        double projection(int x,int z){
            double dx=b.x-a.x,dz=b.z-a.z;
            return Math.clamp(((x-a.x)*dx+(z-a.z)*dz)/(dx*dx+dz*dz),0,1);
        }

        double across(int x, int z, double t) {
            return (x - lerp(a.x, b.x, t)) * outX + (z - lerp(a.z, b.z, t)) * outZ;
        }

        double height(int x, int z, double t) {
            if (fault == null || t == 0 || t == 1) return lerp(a.y, b.y, t);
            // A thin fracture face separates rock benches at different heights.
            double offset = fault.fromLip(t * run, across(x, z, t));
            double drop = offset >= 0 ? 1 : 0;
            double rib = fault.rise > 0 && offset >= -fault.ribWidth ? 1 - drop : 0;
            return lerp(a.y, b.y, t * .20 + drop * .80) + fault.rise * rib;
        }
    }

    private static final class Tile {
        final long key;
        final int x,z;
        final List<List<Point>> paths=new ArrayList<>();
        private List<Segment>[] draft;
        private Segment[][] bins=new Segment[SIDE*SIDE][];
        @SuppressWarnings("unchecked") Tile(long key,int x,int z){
            this.key=key;this.x=x;this.z=z;draft=(List<Segment>[])new List<?>[SIDE*SIDE];
        }
        Segment[] at(int x,int z){return bins[(z-this.z)/BIN*SIDE+(x-this.x)/BIN];}
        void add(Segment s,boolean naturalDescents){
            double reach=(naturalDescents?OPEN_FLANK_REACH:s.rockA>0||s.rockB>0?66:24)+Math.max(s.a.width,s.b.width);
            int x0=Math.max(0,(int)Math.floor((Math.min(s.a.x,s.b.x)-reach-x)/BIN));
            int z0=Math.max(0,(int)Math.floor((Math.min(s.a.z,s.b.z)-reach-z)/BIN));
            int x1=Math.min(SIDE-1,(int)Math.floor((Math.max(s.a.x,s.b.x)+reach-x)/BIN));
            int z1=Math.min(SIDE-1,(int)Math.floor((Math.max(s.a.z,s.b.z)+reach-z)/BIN));
            for(int bz=z0;bz<=z1;bz++)for(int bx=x0;bx<=x1;bx++){
                int i=bz*SIDE+bx;
                if(draft[i]==null)draft[i]=new ArrayList<>();
                draft[i].add(s);
            }
        }
        void seal(){
            for(int i=0;i<bins.length;i++) if(draft[i]!=null)bins[i]=draft[i].toArray(Segment[]::new);
            draft=null;
        }
    }
}
