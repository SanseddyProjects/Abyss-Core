package dev.abysscore.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Self-contained giant tree and outcrop plans, clipped only when each cube is written. */
final class HighlandFeatures {
    private static final int CELL=80;
    private static final BlockState LOG=Blocks.DARK_OAK_LOG.defaultBlockState();
    private static final BlockState[] WOOD={
        LOG.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X), LOG,
        LOG.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z)};
    private static final BlockState OAK=Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true);
    private static final BlockState DARK=Blocks.DARK_OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true);
    private static final BlockState ROCK=Blocks.ANDESITE.defaultBlockState();
    private static final BlockState STONE=Blocks.STONE.defaultBlockState();
    private static final BlockState MOSS=Blocks.MOSS_BLOCK.defaultBlockState();
    private final HighlandTerrain terrain;
    private final SurfaceDecor ruins;
    // 1024 slots with bounded footprint and immutable plans.
    private final AtomicReferenceArray<CellPlan> cache = new AtomicReferenceArray<>(1024);

    HighlandFeatures(HighlandTerrain terrain,SurfaceDecor ruins) { this.terrain=terrain; this.ruins=ruins; }

    List<Span> spans(int x,int z,int ground) {
        if (ground<1030) return List.of();
        Plan p=plan(Math.floorDiv(x,CELL),Math.floorDiv(z,CELL));
        if (p==null || Math.abs(x-p.x)>p.radius || Math.abs(z-p.z)>p.radius) return List.of();
        ArrayList<Span> out=new ArrayList<>(4);
        long h=terrain.hash(x,z,0x3905);
        for (Shape s:p.shapes) s.emit(x,z,ground,h,out);
        return out;
    }

    List<Span> lodSpans(int x,int z,int ground,int scale) {
        List<Span> detail=spans(x,z,ground);
        if (ground<1030 || scale<4) return detail;
        Plan p=plan(Math.floorDiv(x,CELL),Math.floorDiv(z,CELL));
        if (p==null || p.crownY==0 || Math.floorDiv(x,scale)!=Math.floorDiv(p.x,scale)
                || Math.floorDiv(z,scale)!=Math.floorDiv(p.z,scale)) return detail;
        // A trunk is thinner than a coarse sample. Retain the stem in the grid
        // cell that owns its anchor instead of leaving a floating crown.
        int connect=p.crownY-1;
        if (connect<=ground) return detail;
        var coarse=new ArrayList<>(detail);
        coarse.add(new Span(ground+1,connect,LOG));
        coarse.add(new Span(connect+1,connect+5,DARK));
        return coarse;
    }

    private Plan plan(int cx,int cz) {
        long key=((long)cx<<32)^(cz&0xffffffffL);
        int slot=(int)MassifTerrain.mix(key)&(cache.length()-1);
        var hit=cache.get(slot);
        if (hit!=null && hit.key==key) return hit.plan;
        long h=terrain.hash(cx,cz,0x4209);
        Plan result=null;
        double grove=terrain.noise(cx*CELL,cz*CELL,280,0xEF8);
        boolean rock=(h&15)<=2;
        boolean tree=!rock && (h>>>8&255)< 83+111*grove;
        if (rock||tree) {
            for (int attempt=0;attempt<5;attempt++) {
                long n=MassifTerrain.mix(h+attempt*0x9E3779B97F4A7C15L);
                int x=cx*CELL+CELL/2+(int)(HighlandTerrain.signed(n,1)*11);
                int z=cz*CELL+CELL/2+(int)(HighlandTerrain.signed(n,2)*11);
                var site=terrain.sample(x,z);
                int y=site.ground();
                if (y<1115 || site.shore() || y+43>MassifTerrain.CEILING) continue;
                var r=ruins.ruinAt(x,z);
                if (r!=null && Math.abs(x-r.x())<29 && Math.abs(z-r.z())<29) continue;
                int slope=0;
                for (int j=-1;j<=1;j++) for(int i=-1;i<=1;i++) {
                    var q=terrain.sample(x+i*5,z+j*5);
                    if (q.shore()) slope=999;
                    slope=Math.max(slope,Math.abs(y-q.ground()));
                }
                if (slope>(rock?13:4)) continue;
                result=rock?rock(x,y,z,n):tree(x,y,z,n);
                break;
            }
        }
        cache.set(slot,new CellPlan(key,result));
        return result;
    }

    private static Plan tree(int x,int y,int z,long h) {
        var shape=new ArrayList<Shape>();
        int trunk=23+(int)((h>>>17)&7), radius=13+(int)((h>>>23)&3);
        double turn=HighlandTerrain.signed(h,4)*Math.PI;
        double dx=2.3*Math.cos(turn), dz=2.3*Math.sin(turn);
        // Foliage first; later log passes own overlaps. Canopies are groups of lobes, not a sphere.
        shape.add(new Lobe(x+dx,y+trunk+2,z+dz,7.8,5.6,7.1, OAK));
        var boughs=new ArrayList<Shape>();
        for (int i=0;i<6;i++) {
            double a=turn+i*Math.PI*2/6+HighlandTerrain.signed(h,i+5)*.24;
            double v=6.9+2.25*HighlandTerrain.signed(h,i+20);
            double bX=x+v*Math.cos(a)+dx*.68,bZ=z+v*Math.sin(a)+dz*.68;
            int by=y+trunk-5+(i%3)*2;
            shape.add(new Lobe(bX,by,bZ,4.4+i%2,3.8+(i%3)*.65,4.7, (i%2==0?OAK:DARK)));
            shape.add(new Lobe(bX+Math.cos(a)*2.5,by-2,bZ+Math.sin(a)*2.5,3.1,2.7,3.4,DARK));
            boughs.add(new Limb(x+dx*.5,y+trunk-10+i%3,z+dz*.5,bX,by-1,bZ,1.35,.67,WOOD[Math.abs(Math.cos(a))>.63?0:2]));
        }
        shape.addAll(boughs);
        shape.add(new Limb(x,y-2,z,x+dx*.4,y+11,z+dz*.4,2.85,1.85,LOG));
        shape.add(new Limb(x+dx*.4,y+10,z+dz*.4,x+dx,y+trunk+2,z+dz,1.92,.75,LOG));
        for (int i=0;i<6;i++) {
            double a=turn+i*Math.PI*2/6, r=4.4+(i%3)*.9;
            shape.add(new Limb(x,y+3,z,x+Math.cos(a)*r,y-1,z+Math.sin(a)*r,1.45,.64,WOOD[Math.abs(Math.cos(a))>.63?0:2]));
        }
        return new Plan(x,z,Math.max(20,radius),y+trunk-2,List.copyOf(shape));
    }

    private static Plan rock(int x,int y,int z,long h) {
        var shape=new ArrayList<Shape>();
        double a=HighlandTerrain.signed(h,1)*Math.PI;
        for (int i=0;i<6;i++) {
            double d=(i-2.5)*3.05;
            double cx=x+Math.cos(a)*d+2*HighlandTerrain.signed(h,3+i);
            double cz=z+Math.sin(a)*d+2*HighlandTerrain.signed(h,17+i);
            double ry=(i==3?9:4)+2.5*HighlandTerrain.signed(h,25+i);
            shape.add(new Lobe(cx,y+ry*.22,cz,4.2,ry,3.85,i%3==0?ROCK:STONE));
        }
        return new Plan(x,z,17,0,List.copyOf(shape));
    }

    record Span(int low,int high,BlockState state) {}
    private record CellPlan(long key,Plan plan) {}
    private record Plan(int x,int z,int radius,int crownY,List<Shape> shapes) {}
    private interface Shape { void emit(int x,int z,int g,long hash,List<Span> out); }

    private record Lobe(double x,double y,double z,double rx,double ry,double rz,BlockState state) implements Shape {
        public void emit(int x,int z,int g,long hash,List<Span> out) {
            double dx=(x-this.x)/rx,dz=(z-this.z)/rz;
            double jag=(state==STONE||state==ROCK?.18:.14)*HighlandTerrain.signed(hash,(int)y);
            double f=1-dx*dx-dz*dz+jag;
            if(f<=0)return;
            double dy=ry*Math.sqrt(f);
            int low=Math.max(g+1,(int)Math.ceil(y-dy)),high=(int)Math.floor(y+dy);
            if(low>high)return;
            if ((state==STONE||state==ROCK) && ((hash>>>5)&3)==0) {
                if(low<high)out.add(new Span(low,high-1,state));
                out.add(new Span(high,high,MOSS));
            } else out.add(new Span(low,high,state));
        }
    }

    private record Limb(double ax,double ay,double az,double bx,double by,double bz,double r0,double r1,BlockState state) implements Shape {
        public void emit(int x,int z,int g,long hash,List<Span> out) {
            if (x<Math.min(ax,bx)-r0 || x>Math.max(ax,bx)+r0 || z<Math.min(az,bz)-r0 || z>Math.max(az,bz)+r0) return;
            double dx=bx-ax,dy=by-ay,dz=bz-az,len=dx*dx+dy*dy+dz*dz;
            int lo=Math.max(g+1,(int)Math.floor(Math.min(ay,by)-r0));
            int hi=(int)Math.ceil(Math.max(ay,by)+r0);
            int start=-1;
            for(int y=lo;y<=hi;y++) {
                double t=Math.clamp(((x-ax)*dx+(y-ay)*dy+(z-az)*dz)/len,0,1);
                double px=ax+t*dx-x,py=ay+t*dy-y,pz=az+t*dz-z,r=r0+(r1-r0)*t;
                if(px*px+py*py+pz*pz<=r*r) { if(start<0) start=y; }
                else if(start>=0) {out.add(new Span(start,y-1,state));start=-1;}
            }
            if(start>=0)out.add(new Span(start,hi,state));
        }
    }
}
