package dev.abysscore.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Descents laid into flank contours, with broad rest terraces between the switchbacks. */
final class EscarpmentPaths {
    static final int TILE=6400;
    private static final int BIN=128, SIDE=TILE/BIN, DROP=9, LOW=510;
    private final HighlandTerrain land;
    private final boolean fullDescent, cliffFaces;
    private final CoastTerrain coast;
    private final AtomicReferenceArray<Tile> cache=new AtomicReferenceArray<>(128);

    EscarpmentPaths(HighlandTerrain land,CoastTerrain coast,boolean fullDescent,boolean cliffFaces){
        this.land=land;this.coast=coast;this.fullDescent=fullDescent;this.cliffFaces=cliffFaces;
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
            if(edge>=(cliffFaces?66:24)||distance>=dist0)continue;
            dist0=distance;
            edge0=edge;
            floor=lerp(s.a.y,s.b.y,t);
            width=wide;
            if(cliffFaces){
                outside=(x-lerp(s.a.x,s.b.x,t))*s.outX+(z-lerp(s.a.z,s.b.z,t))*s.outZ;
                rock=lerp(s.rockA,s.rockB,t);
            }
        }
        if(dist0==Double.MAX_VALUE)return original;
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

    boolean track(int x,int z,int height) {
        if(height<LOW-30||height>(fullDescent?1760:1670))return false;
        Segment[] candidates=candidates(x,z);
        if(candidates==null)return false;
        for(var s:candidates){
            double t=s.projection(x,z);
            if(Math.abs(height-lerp(s.a.y,s.b.y,t))>3)continue;
            double dx=x-lerp(s.a.x,s.b.x,t),dz=z-lerp(s.a.z,s.b.z,t);
            double safe=fullDescent?Math.max(4.2,lerp(s.a.width,s.b.width,t)*.78):4.2;
            if(dx*dx+dz*dz<safe*safe)return true;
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
            for(int i=0;i<(fullDescent?22:10)&&tile.paths.size()<2;i++){
                double direction=angle+i*2.39996323;
                var route=route(tile,centre,direction,h+i);
                if(route.size()<35)continue;
                if(tile.paths.stream().anyMatch(old->overlaps(old,route)))continue;
                tile.paths.add(route);
                for(int n=1;n<route.size();n++){
                    Point a=route.get(n-1), b=route.get(n);
                    double nx=b.z-a.z,nz=a.x-b.x,hyp=Math.hypot(nx,nz);
                    nx/=hyp;nz/=hyp;
                    if(nx*((a.x+b.x)*.5-centre.x())+nz*((a.z+b.z)*.5-centre.z())<0){nx=-nx;nz=-nz;}
                    // Fade the cliff into the natural crown over the first short approach.
                    double strengthA=cliffFaces?smooth((n-1)/9.0):0;
                    double strengthB=cliffFaces?smooth(n/9.0):0;
                    tile.add(new Segment(a,b,nx,nz,strengthA,strengthB));
                }
            }
        }
        tile.seal();
        cache.set(slot,tile);
        return tile;
    }

    private List<Point> route(Tile tile,CoastTerrain.Centre c,double angle,long hash) {
        int begin=Math.min(1500,(int)c.peak()-75);
        int end=LOW+(int)(66*(.5+.5*HighlandTerrain.signed(hash,12)));
        if(begin-end<430)return List.of();
        int n=(begin-end)/DROP;
        var points=new ArrayList<Point>(n+1);
        double sweep=1.48+.38*(.5+.5*HighlandTerrain.signed(hash,1));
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
        return fullDescent?withTerraces(tile,c,points):List.copyOf(points);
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
    record Point(double x,double z,double y,double width){}
    private record Segment(Point a,Point b,double outX,double outZ,double rockA,double rockB){
        double projection(int x,int z){
            double dx=b.x-a.x,dz=b.z-a.z;
            return Math.clamp(((x-a.x)*dx+(z-a.z)*dz)/(dx*dx+dz*dz),0,1);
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
        void add(Segment s){
            double reach=(s.rockA>0||s.rockB>0?66:24)+Math.max(s.a.width,s.b.width);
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
