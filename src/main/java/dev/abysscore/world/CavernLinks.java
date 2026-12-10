package dev.abysscore.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Deterministic walkable galleries from flank terraces to actual open chambers. */
final class CavernLinks {
    private static final int SIZE=EscarpmentPaths.TILE, BIN=128, SIDE=SIZE/BIN;
    private static final int REACH=5;
    private static final double MAX_EROSION_WIDTH=1.27;
    private final HighlandTerrain land;
    private final CavernTerrain caves;
    private final boolean fullDescent, naturalDescents;
    private final AtomicReferenceArray<Tile> cells=new AtomicReferenceArray<>(96);

    CavernLinks(HighlandTerrain land,CavernTerrain caves){this(land,caves,false);}
    CavernLinks(HighlandTerrain land,CavernTerrain caves,boolean fullDescent){this(land,caves,fullDescent,false);}
    CavernLinks(HighlandTerrain land,CavernTerrain caves,boolean fullDescent,boolean naturalDescents){
        this.land=land;this.caves=caves;this.fullDescent=fullDescent;this.naturalDescents=naturalDescents;
    }

    Hall column(int x,int z) {
        int tx=Math.floorDiv(x+SIZE/2,SIZE),tz=Math.floorDiv(z+SIZE/2,SIZE);
        var pieces=tile(tx,tz).at(x,z);
        if(pieces==null)return null;
        Segment use=null;
        double best=100,tBest=0,crossSection=0;
        double erosion=naturalDescents?land.noise(x,z,23,0x71BCL)*.18+land.noise(x,z,9,0xA721L)*.09:0;
        for(var p:pieces){
            double t=p.project(x,z);
            double distance=Math.hypot(x-lerp(p.a.x,p.b.x,t),z-lerp(p.a.z,p.b.z,t));
            double width=lerp(p.startWidth,p.endWidth,t)*(1+erosion);
            if(distance<width && distance<best){use=p;best=distance;tBest=t;crossSection=width;}
        }
        if(use==null)return null;
        int floor=(int)Math.round(lerp(use.a.y,use.b.y,tBest));
        // Recessed shoulders and an arched roof. Along the actual centre there
        // are always at least four clear blocks above the track.
        double across=Math.clamp(best/crossSection,0,1);
        double extra=lerp(use.startHeight,use.endHeight,tBest);
        int height=3+(int)Math.round((4+extra)*Math.sqrt(1-across*across));
        if(naturalDescents)height=Math.max(3,height+(int)Math.round(erosion*(5+extra*.45)));
        long fleck=land.hash(x,z,0x52E95L);
        boolean glow=(fleck&31)==0 && across>.30 && across<.82;
        int roof=floor+height;
        if(fullDescent){
            int surface=land.relief(x,z);
            if(land.track(x,z,surface)){
                if(Math.abs(floor-surface)<=(naturalDescents?1:4)){
                    // The apron still has the exterior trail's exact block height.
                    // Cutting an adjacent gallery must not punch a hole in a lower landing.
                    floor=surface;
                    roof=Math.max(roof,floor+3);
                }else if(floor<surface){
                    roof=Math.min(roof,surface-2);
                    if(roof<floor+2)return null;
                }
            }
        }
        return new Hall(floor,roof,glow);
    }

    List<Link> links(int tx,int tz){return tile(tx,tz).links;}
    private Tile tile(int tx,int tz) {
        long key=((long)tx<<32)^(tz&0xffffffffL);
        int slot=Math.floorMod((int)MassifTerrain.mix(key),cells.length());
        var cached=cells.get(slot);
        if(cached!=null&&cached.key==key)return cached;
        var tile=new Tile(key,tx*SIZE-SIZE/2,tz*SIZE-SIZE/2);
        var centre=land.escarpments.centre(tx,tz);
        if(centre!=null)for(var trail:land.escarpments.paths(tx,tz)){
            Link link=null;
            for(int offset:naturalDescents?new int[]{0}:new int[]{0,6,12}){
                if(offset>=trail.size())break;
                var e=trail.get(trail.size()-1-offset);
                int x=(int)Math.round(e.x()),z=(int)Math.round(e.z());
                int y=land.relief(x,z);
                link=plan(tile,new Point(x,y,z),centre);
                if(link!=null)break;
            }
            if(link==null&&fullDescent){
                var end=trail.getLast();int x=(int)Math.round(end.x()),z=(int)Math.round(end.z());
                link=lowerGallery(tile,new Point(x,land.relief(x,z),z),centre);
            }
            if(link==null)continue;
            boolean overlap=false;
            for(var old:tile.links)if(near(old,link)){overlap=true;break;}
            if(overlap)continue;
            tile.links.add(link);
            double previousWidth=5.1;
            int previousHeight=3;
            for(int i=1;i<link.points.size();i++){
                var a=link.points.get(i-1);var b=link.points.get(i);
                long hash=land.hash(a.x,a.z,0x19B1L);
                boolean room=link.formedChamber&&i>=link.points.size()-3;
                double width=room?(i==link.points.size()-2?18:11):i<3?4.7:3.6+((hash>>>16)&3)*.25;
                int extra=room?9:(hash&15)==0?2:0;
                if(naturalDescents && i<=7){
                    // The lower terrace meets a broad rocky mouth that narrows into the gallery.
                    width=5.1+3.1*Math.sin(i*Math.PI/8);
                    extra=i<=4?3:1;
                }
                tile.add(new Segment(a,b,naturalDescents?previousWidth:width,width,
                        naturalDescents?previousHeight:extra,extra),naturalDescents);
                previousWidth=width;
                previousHeight=extra;
            }
        }
        tile.finish();
        cells.set(slot,tile);
        return tile;
    }

    private Link plan(Tile tile,Point entry,CoastTerrain.Centre c){
        double heading=Math.atan2(c.z()-entry.z,c.x()-entry.x);
        var picks=new ArrayList<Target>();
        for(int ir=0;ir<23;ir++){
            int length=160+ir*43;
            for(int ia=0;ia<29;ia++){
                double angle=heading+(ia==0?0:((ia+1)/2)*.128*((ia&1)==0?-1:1));
                double ux=Math.cos(angle),uz=Math.sin(angle);
                int x=(int)Math.round(entry.x+length*ux),z=(int)Math.round(entry.z+length*uz);
                if(!tile.inside(x,z))continue;
                int ground=land.relief(x,z);
                for(var cut:caves.column(x,z,ground)){
                    int y=cut.openLow()-1,drop=entry.y-y;
                    if(cut.lift()>1||drop<(fullDescent?210:26)||drop>(fullDescent?500:360)||drop>length*.58||cut.openHigh()-y<15||ground-y<18)continue;
                    if(land.track(x,z,ground))continue;
                    int ex=x+(int)Math.round(ux*9),ez=z+(int)Math.round(uz*9);
                    if(chamberFloor(ex,y,ez,4)==Integer.MIN_VALUE)continue;
                    int score=Math.abs(drop-(fullDescent?340:145))+length/5+ia*4;
                    picks.add(new Target(new Point(x,y,z),cut.openHigh(),score,ux,uz));
                }
            }
        }
        picks.sort(Comparator.comparingInt(Target::score));
        for(var target:picks){
            var landing=landing(tile,target);
            if(landing==null)continue;
            if(naturalDescents && Math.abs(landing.point.y-target.end.y)>.52*Math.hypot(
                    landing.point.x-target.end.x,landing.point.z-target.end.z))continue;
            var route=galleryRoute(tile,entry,target.end);
            if(!route.isEmpty()){
                var joined=new ArrayList<>(route);
                joined.add(landing.point);
                return new Link(List.copyOf(joined),target.roof,landing.aheadX,landing.aheadZ,false);
            }
        }
        return null;
    }

    /** A cut in intact rock is a fallback when a natural chamber cannot be reached at a safe grade. */
    private Link lowerGallery(Tile tile,Point entry,CoastTerrain.Centre centre){
        double heading=Math.atan2(centre.z()-entry.z,centre.x()-entry.x);
        int y=Math.min(170,entry.y-290);
        for(double turn:new double[]{0,.32,-.32,.62,-.62})for(int run:new int[]{650,780,930,1050}){
            double ux=Math.cos(heading+turn),uz=Math.sin(heading+turn);
            Point portal=advance(entry,run,y,ux,uz);
            Point middle=advance(entry,run+17,y-2,ux,uz);
            Point end=advance(entry,run+43,y-4,ux,uz);
            if(!roomCovered(tile,middle)||!roomCovered(tile,end))continue;
            var route=galleryRoute(tile,entry,portal);
            if(route.isEmpty())continue;
            var joined=new ArrayList<>(route);joined.add(middle);joined.add(end);
            Link link=new Link(List.copyOf(joined),end.y+13,end.x,end.z,true);
            if(tile.links.stream().noneMatch(old->near(old,link)))return link;
        }
        return null;
    }

    private boolean roomCovered(Tile tile,Point p){
        for(int dz=-22;dz<=22;dz+=22)for(int dx=-22;dx<=22;dx+=22){
            int x=p.x+dx,z=p.z+dz;
            if(!tile.inside(x,z)||land.relief(x,z)<p.y+23)return false;
        }
        return true;
    }
    private static Point advance(Point p,int length,int y,double ux,double uz){
        return new Point((int)Math.round(p.x+length*ux),y,(int)Math.round(p.z+length*uz));
    }

    private Landing landing(Tile tile,Target target){
        var b=target.end;
        for(int len:new int[]{11,15,20,26}){
            int x=(int)Math.round(b.x+target.ux*len),z=(int)Math.round(b.z+target.uz*len);
            int y=chamberFloor(x,b.y,z,6);
            if(y==Integer.MIN_VALUE||!tile.inside(x,z))continue;
            int noGap=0,previous=y,lastX=x,lastZ=z;
            for(int f=4;f<=12;f++){
                int xx=(int)Math.round(x+target.ux*f),zz=(int)Math.round(z+target.uz*f);
                int y2=chamberFloor(xx,previous,zz,1);
                // At a diagonal, verify one of the two cardinal middle steps.
                if(y2==Integer.MIN_VALUE || (lastX!=x&&lastZ!=z&&xx!=lastX&&zz!=lastZ
                        && chamberFloor(lastX,previous,zz,1)==Integer.MIN_VALUE
                        && chamberFloor(xx,previous,lastZ,1)==Integer.MIN_VALUE))break;
                previous=y2;lastX=xx;lastZ=zz;noGap++;
            }
            if(noGap>=8)return new Landing(new Point(x,y,z),lastX,lastZ);
        }
        return null;
    }

    private int chamberFloor(int x,int y,int z,int variation){
        int ground=land.relief(x,z),floor=Integer.MIN_VALUE,delta=variation+1;
        for(var cut:caves.column(x,z,ground)) {
            int own=cut.openLow()-1, diff=Math.abs(own-y);
            if(diff<delta && cut.openHigh()>Math.max(y,own)+11 && cut.lift()<2) {floor=own;delta=diff;}
        }
        return floor;
    }

    private List<Point> galleryRoute(Tile tile,Point entry,Point end){
        int direction=(land.hash(entry.x,entry.z,0x1759L)&1)==0?1:-1;
        for(int bend:naturalDescents?new int[]{39*direction,-39*direction,0}:new int[]{0,23,-23}){
            var route=curve(tile,entry,end,bend);
            if(!route.isEmpty())return route;
        }
        return List.of();
    }

    private List<Point> curve(Tile tile,Point a,Point b,int bend){
        int dx=b.x-a.x,dz=b.z-a.z;
        double length=Math.hypot(dx,dz),nx=-dz/length,nz=dx/length;
        int n=(int)Math.ceil(length/9);
        var points=new ArrayList<Point>(n+1);
        int minRoof=Integer.MAX_VALUE;
        for(int i=0;i<=n;i++){
            double t=i/(double)n,angle=Math.PI*t;
            int x=(int)Math.round(lerp(a.x,b.x,t)+Math.sin(angle)*nx*bend);
            int z=(int)Math.round(lerp(a.z,b.z,t)+Math.sin(angle)*nz*bend);
            // Flatten the entry apron and last few blocks before the cave floor.
            double q=naturalDescents?Math.clamp((i*length/n-48)/(length-82),0,1)
                    :Math.clamp((t-.038)/.91,0,1);
            int y=(int)Math.round(lerp(a.y,b.y,q));
            if(!tile.inside(x,z))return List.of();
            var point=new Point(x,y,z);
            if(i>0){
                var p=points.getLast();
                double run=Math.hypot(p.x-x,p.z-z);
                if(run<5 || p.y-y>run*(naturalDescents?.68:.82))return List.of();
                // Test not only the vertices but the intervening and side roof.
                int samples=(int)Math.ceil(run/2.5);
                for(int s=1;s<=samples;s++){
                    double f=s/(double)samples;
                    int xx=(int)Math.round(lerp(p.x,x,f)),zz=(int)Math.round(lerp(p.z,z,f));
                    int yy=(int)Math.round(lerp(p.y,y,f));
                    int raw=land.relief(xx,zz);
                    double progress=(i-1+f)/n;
                    int tolerance=progress<.11?4:0;
                    if(raw<yy-tolerance || (progress>.13 && raw<yy+8))return List.of();
                    if(progress>.12 && land.track(xx,zz,raw) && raw-yy<14)return List.of();
                    if(progress>.28&&progress<.75)minRoof=Math.min(minRoof,raw-yy);
                }
            }
            points.add(point);
        }
        return minRoof<9?List.of():List.copyOf(points);
    }

    private static boolean near(Link a,Link b){
        for(int i=0;i<a.points.size();i+=3)for(int j=0;j<b.points.size();j+=3){
            var p=a.points.get(i);var q=b.points.get(j);
            if(Math.abs(p.y-q.y)<18 && Math.hypot(p.x-q.x,p.z-q.z)<15)return true;
        }
        return false;
    }
    private static double lerp(double a,double b,double t){return a+(b-a)*t;}
    record Point(int x,int y,int z){}
    record Hall(int floor,int roof,boolean glow){}
    record Link(List<Point> points,int chamberRoof,int aheadX,int aheadZ,boolean formedChamber){}
    private record Target(Point end,int roof,int score,double ux,double uz){}
    private record Landing(Point point,int aheadX,int aheadZ){}
    private record Segment(Point a,Point b,double startWidth,double endWidth,int startHeight,int endHeight){
        double project(int x,int z){
            double dx=b.x-a.x,dz=b.z-a.z;
            return Math.clamp(((x-a.x)*dx+(z-a.z)*dz)/(dx*dx+dz*dz),0,1);
        }
    }

    private static final class Tile {
        final long key;
        final int x,z;
        final List<Link> links=new ArrayList<>();
        private List<Segment>[] draft;
        private final Segment[][] bins=new Segment[SIDE*SIDE][];
        @SuppressWarnings("unchecked") Tile(long key,int x,int z){
            this.key=key;this.x=x;this.z=z;draft=(List<Segment>[])new List<?>[SIDE*SIDE];
        }
        boolean inside(int x,int z){return x>=this.x+REACH+1&&x<this.x+SIZE-REACH-1&&z>=this.z+REACH+1&&z<this.z+SIZE-REACH-1;}
        Segment[] at(int x,int z){return bins[(z-this.z)/BIN*SIDE+(x-this.x)/BIN];}
        void add(Segment s,boolean eroded){
            double width=Math.max(s.startWidth,s.endWidth);
            int reach=Math.max(REACH,(int)Math.ceil(width*(eroded?MAX_EROSION_WIDTH:1)));
            int x0=Math.max(0,Math.floorDiv(Math.min(s.a.x,s.b.x)-reach-x,BIN));
            int z0=Math.max(0,Math.floorDiv(Math.min(s.a.z,s.b.z)-reach-z,BIN));
            int x1=Math.min(SIDE-1,Math.floorDiv(Math.max(s.a.x,s.b.x)+reach-x,BIN));
            int z1=Math.min(SIDE-1,Math.floorDiv(Math.max(s.a.z,s.b.z)+reach-z,BIN));
            for(int iz=z0;iz<=z1;iz++)for(int ix=x0;ix<=x1;ix++){
                int cell=iz*SIDE+ix;
                if(draft[cell]==null)draft[cell]=new ArrayList<>();
                draft[cell].add(s);
            }
        }
        void finish(){
            for(int i=0;i<bins.length;i++)if(draft[i]!=null)bins[i]=draft[i].toArray(Segment[]::new);
            draft=null;
        }
    }
}
