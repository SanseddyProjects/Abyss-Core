package dev.abysscore.world;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Small, self-contained plateau catchments. Flow uses actual relief, never chunk
 * load order. Grid margins keep both the water and its banks away from tile seams.
 */
final class Watersheds {
    private static final int TILE=768, STEP=16, SIDE=43, N=SIDE*SIDE, PAD=48, BIN=32, BINS=TILE/BIN;
    private static final int MIN_Y=1200, BANK=12;
    private final HighlandTerrain land;
    private final AtomicReferenceArray<Tile> cache=new AtomicReferenceArray<>(128);

    Watersheds(HighlandTerrain land) { this.land=land; }

    HighlandTerrain.Profile sample(int x,int z,int ground) {
        if(ground<MIN_Y-20) return dry(ground);
        int tx=Math.floorDiv(x+TILE/2,TILE),tz=Math.floorDiv(z+TILE/2,TILE);
        long key=((long)tx<<32)^(tz&0xffffffffL);
        int slot=(int)MassifTerrain.mix(key)&(cache.length()-1);
        Tile tile=cache.get(slot);
        if(tile==null||tile.key!=key) {
            tile=build(key,tx*TILE-TILE/2,tz*TILE-TILE/2);
            cache.set(slot,tile);
        }
        var pieces=tile.at(x,z);
        if(pieces==null)return dry(ground);
        Segment best=null;
        double bestDistance=Double.POSITIVE_INFINITY,bestT=0,bestWidth=0,bestEdge=Double.POSITIVE_INFINITY;
        for(var s:pieces) {
            double t=s.projection(x,z);
            double distance=Math.hypot(x-lerp(s.a.x,s.b.x,t),z-lerp(s.a.z,s.b.z,t));
            double width=lerp(s.a.width,s.b.width,t);
            double edge=distance-width;
            if(edge>=BANK)continue;
            // Keep the union wet, choose the nearest centreline at junctions.
            if(best==null || (edge<0 && (bestEdge>=0 || distance<bestDistance))
                    || (edge>=0 && bestEdge>=0 && edge<bestEdge)) {
                best=s;bestDistance=distance;bestT=t;bestWidth=width;bestEdge=edge;
            }
        }
        if(best==null)return dry(ground);
        int water=(int)Math.round(lerp(best.a.y,best.b.y,bestT));
        if(bestEdge<0) {
            double into=1-bestDistance/bestWidth;
            int depth=2+(into>.6 && bestWidth>5.0?1:0);
            return new HighlandTerrain.Profile(water-depth,water,true);
        }
        double t=Math.clamp(bestEdge/BANK,0,1);
        int bank=(int)Math.round(lerp(water+1,ground,t*t*(3-2*t)));
        return new HighlandTerrain.Profile(bank,HighlandTerrain.DRY,bestEdge<3);
    }

    private Tile build(long key,int x0,int z0) {
        var tile=new Tile(key,x0,z0);
        int[] h=new int[N], next=new int[N], rain=new int[N], origin=new int[N], length=new int[N];
        int[] counts=new int[MassifTerrain.CEILING+1], sorted=new int[N];
        Arrays.fill(next,-1);
        for(int i=0;i<N;i++) {
            h[i]=Math.clamp(land.relief(x(i,x0),z(i,z0)),0,MassifTerrain.CEILING);
            counts[h[i]]++;origin[i]=i;
        }
        for(int i=counts.length-2;i>=0;i--)counts[i]+=counts[i+1];
        for(int i=0;i<N;i++)sorted[--counts[h[i]]]=i;
        for(int i=0;i<N;i++) {
            int gx=i%SIDE,gz=i/SIDE;
            if(gx==0||gz==0||gx==SIDE-1||gz==SIDE-1||h[i]<MIN_Y)continue;
            rain[i]=1;
            double steep=0;
            for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++) {
                if(dx==0&&dz==0)continue;
                int j=i+dz*SIDE+dx;
                double slope=(h[i]-h[j])/(dx!=0&&dz!=0?1.41421356:1);
                if(slope>steep){steep=slope;next[i]=j;}
            }
        }
        int sink=-1,score=0;
        for(int i:sorted) {
            int j=next[i];
            if(j<0) {
                int gx=i%SIDE,gz=i/SIDE;
                int value=length[i]+Math.min(140,rain[i]);
                if(gx>=2&&gz>=2&&gx<SIDE-2&&gz<SIDE-2&&length[i]>=128&&rain[i]>=24&&value>score) {
                    score=value;sink=i;
                }
                continue;
            }
            // Avoid carving straight down a cliff or across a cell boundary.
            if(h[i]-h[j]>9)continue;
            rain[j]+=rain[i];
            int d=(i%SIDE==j%SIDE||i/SIDE==j/SIDE)?16:23;
            if(length[i]+d>length[j]){length[j]=length[i]+d;origin[j]=origin[i];}
        }
        if(sink<0)return tile;
        List<Integer> trunk=route(origin[sink],sink,next);
        if(trunk.size()<8)return tile;
        addRoute(tile,trunk,h,rain,true);
        boolean[] main=new boolean[N];
        for(int i:trunk)main[i]=true;
        int branch=-1,join=-1,branchLength=0;
        for(int i=0;i<N;i++) {
            int j=next[i];
            if(j<0||main[i]||!main[j]||h[i]-h[j]>9||length[i]<58||rain[i]<7)continue;
            if(length[i]>branchLength){branchLength=length[i];branch=origin[i];join=j;}
        }
        if(branch>=0)addRoute(tile,route(branch,join,next),h,rain,false);
        return tile;
    }

    private static List<Integer> route(int start,int end,int[] next) {
        var path=new ArrayList<Integer>();
        for(int i=start;i>=0;i=next[i]) { path.add(i);if(i==end)return path; }
        return List.of();
    }

    private void addRoute(Tile tile,List<Integer> route,int[] h,int[] rain,boolean trunk) {
        if(route.size()<2)return;
        List<Point> points=new ArrayList<>();
        int first=route.getFirst();
        double shift=0;
        for(int k=0;k<route.size();k++) {
            int i=route.get(k),x=x(i,tile.x),z=z(i,tile.z);
            double width=Math.clamp(2+Math.sqrt(rain[i])*.43,2.25,6);
            if(trunk&&k==route.size()-1)width=Math.min(9,width+2.5);
            // Keep outlet and junction coordinates fixed. Small bends between grid
            // vertices avoid a staircase in plan view without rerouting over ridges.
            var point=new Point(x,z,h[i]-1,width);
            if(k>0) {
                Point a=points.getLast();
                double dx=point.x-a.x,dz=point.z-a.z;
                shift=land.noise(x,z,73,963)*5;
                points.add(new Point((a.x+point.x)*.5-dz/STEP*shift,(a.z+point.z)*.5+dx/STEP*shift,
                        (a.y+point.y)*.5,(a.width+point.width)*.5));
            }
            points.add(point);
        }
        // Fixed endpoints guarantee the tributary shares the trunk's level at its mouth.
        // Leave original grid elevations in place at confluences by rounding corners only
        // via midpoints, not horizontally shifting the actual junction nodes.
        for(int j=1;j<points.size();j++) tile.add(new Segment(points.get(j-1),points.get(j)));
    }

    private static HighlandTerrain.Profile dry(int y){return new HighlandTerrain.Profile(y,HighlandTerrain.DRY,false);}
    private static int x(int i,int origin){return origin+PAD+(i%SIDE)*STEP;}
    private static int z(int i,int origin){return origin+PAD+(i/SIDE)*STEP;}
    private static double lerp(double a,double b,double t){return a+(b-a)*t;}
    private record Point(double x,double z,double y,double width){}
    private record Segment(Point a,Point b){
        double projection(int x,int z) {
            double dx=b.x-a.x,dz=b.z-a.z;
            return Math.clamp(((x-a.x)*dx+(z-a.z)*dz)/(dx*dx+dz*dz),0,1);
        }
    }
    private static final class Tile {
        final long key;
        final int x,z;
        final List<Segment>[] bins;
        @SuppressWarnings("unchecked") Tile(long key,int x,int z){
            this.key=key;this.x=x;this.z=z;bins=(List<Segment>[])new List<?>[BINS*BINS];
        }
        List<Segment> at(int x,int z){return bins[(z-this.z)/BIN*BINS+(x-this.x)/BIN];}
        void add(Segment s){
            double radius=BANK+Math.max(s.a.width,s.b.width);
            int x0=(int)Math.floor((Math.min(s.a.x,s.b.x)-radius-x)/BIN);
            int z0=(int)Math.floor((Math.min(s.a.z,s.b.z)-radius-z)/BIN);
            int x1=(int)Math.floor((Math.max(s.a.x,s.b.x)+radius-x)/BIN);
            int z1=(int)Math.floor((Math.max(s.a.z,s.b.z)+radius-z)/BIN);
            for(int bz=Math.max(0,z0);bz<=Math.min(BINS-1,z1);bz++)
                for(int bx=Math.max(0,x0);bx<=Math.min(BINS-1,x1);bx++){
                    int i=bz*BINS+bx;
                    if(bins[i]==null)bins[i]=new ArrayList<>();
                    bins[i].add(s);
                }
        }
    }
}
