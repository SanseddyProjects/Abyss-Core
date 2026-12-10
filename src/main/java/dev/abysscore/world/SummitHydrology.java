package dev.abysscore.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Routed spillways and noise-broken ice along the donor climate boundaries. */
final class SummitHydrology {
    private static final int GRID=160, TRAVEL=215;
    private static final int[][] DIR={{1,0},{-1,0},{0,1},{0,-1}};
    private final HighlandTerrain terrain;
    private final VanillaSummits summit;
    private final boolean freeFalls;
    private final AtomicReferenceArray<Tile> outlets=new AtomicReferenceArray<>(1024);
    private final AtomicReferenceArray<Temp> climate=new AtomicReferenceArray<>(2048);

    SummitHydrology(HighlandTerrain terrain,VanillaSummits summit,boolean freeFalls){this.terrain=terrain;this.summit=summit;this.freeFalls=freeFalls;}

    Fall at(int x,int z,int ground) {
        if(ground>1650 || ground< -3600)return null;
        int gx=Math.floorDiv(x,GRID),gz=Math.floorDiv(z,GRID);
        Fall best=null;
        for(int rz=gz-2;rz<=gz+2;rz++)for(int rx=gx-2;rx<=gx+2;rx++) {
            if(rx!=gx&&rz!=gz && Math.abs(rx-gx)+Math.abs(rz-gz)>3)continue;
            int xlo=rx*GRID-11,xhi=xlo+GRID+22,zlo=rz*GRID-11,zhi=zlo+GRID+22;
            if((x<xlo||x>=xhi)&&(z<zlo||z>=zhi))continue;
            Outlet p=outlet(rx,rz);
            if(p==null) continue;
            int d=(x-p.x())*p.dx()+(z-p.z())*p.dz();
            if(d<0 || d>=p.crosses().size())continue;
            Cross c=p.crosses().get(d);
            if(c==null)continue;
            int side=(z-p.z())*p.dx()-(x-p.x())*p.dz();
            int fringe=(int)Math.round(terrain.noise(x,z,17,0xF40B)*1.25);
            if(Math.abs(side)>c.radius()+fringe || ground>c.high()+2)continue;
            int bottom=c.low()==Integer.MIN_VALUE?Math.min(c.high(),ground+1):c.low();
            if(best==null||c.high()>best.high())best=new Fall(bottom,c.high(),d<p.first()+3);
        }
        return best;
    }

    Outlet outlet(int gx,int gz) {
        long key=((long)gx<<32)^(gz&0xffffffffL);
        int slot=(int)MassifTerrain.mix(key)&(outlets.length()-1);
        Tile cached=outlets.get(slot);
        if(cached!=null && cached.key()==key)return cached.outlet();
        int ox=gx*GRID,oz=gz*GRID;
        int lo=Integer.MAX_VALUE,hi=Integer.MIN_VALUE;
        for(int dz=0;dz<=GRID;dz+=80)for(int dx=0;dx<=GRID;dx+=80) {
            int g=terrain.relief(ox+dx,oz+dz);
            lo=Math.min(lo,g);hi=Math.max(hi,g);
        }
        Outlet found=null;
        if(freeFalls){
            found=hi>=1110&&lo<1580?crestSpring(ox,oz,gx,gz):null;
            outlets.set(slot,new Tile(key,found));
            return found;
        }
        if(hi>=1438 && lo<1510) {
            long seed=terrain.hash(gx,gz,0x102854);
            int bestScore=0;
            for(int i=0;i<36;i++) {
                int col=i%6,row=i/6;
                int x=ox+12+col*26+(int)(HighlandTerrain.signed(seed,i+1)*8);
                int z=oz+12+row*26+(int)(HighlandTerrain.signed(seed,i+41)*8);
                int height=terrain.relief(x,z);
                if(height<1450 || height>1568)continue;
                int steep=0, bestDir=-1;
                for(int d=0;d<DIR.length;d++){
                    int[] v=DIR[d];
                    int dest=terrain.relief(x+v[0]*110,z+v[1]*110);
                    if(height-dest>steep){steep=height-dest;bestDir=d;}
                }
                if(bestDir<0||steep<78) continue;
                var origin=summit.sample(x,z);
                if(origin.water()<=origin.ground())continue;
                Outlet trial=route(x,z,DIR[bestDir],origin.water(),seed^i);
                if(trial==null)continue;
                int score=trial.drop() - trial.first()*2;
                if(score>bestScore){found=trial;bestScore=score;}
            }
        }
        outlets.set(slot,new Tile(key,found));
        return found;
    }

    private Outlet route(int x,int z,int[] dir,int water,long seed) {
        ArrayList<Cross> spans=new ArrayList<>(TRAVEL);
        int at=water,begin=-1,drop=0;
        int wide=2+(int)((seed>>>9)&3);
        for(int d=0;d<TRAVEL;d++){
            int wx=x+dir[0]*d,wz=z+dir[1]*d;
            var p=summit.sample(wx,wz);
            int ground=p.ground();
            if(begin<0 && p.water()>ground){
                if (Math.abs(p.water()-at)>5)return null;
                at=p.water();spans.add(null);
                if(d>48)return null;
                continue;
            }
            if(ground>at+2 || ground<-3600)break;
            if(begin<0)begin=d;
            int radius=Math.max(1,wide+(int)Math.round(Math.sin(d/13.0+seed%9)*1.3));
            spans.add(new Cross(at,radius,Integer.MIN_VALUE));
            if(ground+1<at) at=ground+1;
            drop=Math.max(drop,water-at);
            if(drop>720 || (d-begin>32 && spans.get(d-24)!=null && spans.get(d-24).high()-at<3))break;
        }
        if(begin<0 || drop<82 || spans.size()-begin<10)return null;
        return new Outlet(x,z,dir[0],dir[1],water,begin,drop,java.util.Collections.unmodifiableList(spans));
    }

    private Outlet crestSpring(int ox,int oz,int gx,int gz) {
        long seed=terrain.hash(gx,gz,0x71AAAL);
        // Sparse actual escarpments get springs. Keep their source pools out of broad upland valleys.
        if((seed&7)>3)return null;
        Outlet best=null;
        int score=0;
        for(int z=oz+9;z<oz+GRID;z+=19) for(int x=ox+9;x<ox+GRID;x+=19) {
            int g=terrain.relief(x,z);
            if(g<1180||g>1650)continue;
            int y=g+1;
            for(int[] dir:DIR) {
                int back=terrain.relief(x-dir[0]*9,z-dir[1]*9);
                if(back<g+5 || back>g+132)continue;
                int next=terrain.relief(x+dir[0]*2,z+dir[1]*2);
                int foot=terrain.relief(x+dir[0]*12,z+dir[1]*12);
                if(next>g-6 || foot>g-77)continue;
                int right=terrain.relief(x-dir[1]*7,z+dir[0]*7);
                int left=terrain.relief(x+dir[1]*7,z-dir[0]*7);
                if(right<g-29||left<g-29||right>g+30||left>g+30)continue;
                int quality=g-foot-Math.abs(right-left)/2;
                if(quality<=score)continue;
                ArrayList<Cross> spans=new ArrayList<>(16);
                int width=6+(int)((seed>>>9)&3);
                for(int d=0;d<=12;d++){
                    int top=y-(int)Math.round(.55*d*d);
                    int radius=Math.max(3,width-(d>>2)+(int)Math.round(Math.sin(.65*d+seed%5)));
                    spans.add(new Cross(top,radius,Integer.MIN_VALUE));
                }
                best=new Outlet(x,z,dir[0],dir[1],y,0,g-foot,java.util.Collections.unmodifiableList(spans));
                score=quality;
            }
        }
        return best;
    }

    /** Carve only a short source cavity under the rock. The hills above it are unchanged. */
    Grotto grotto(int x,int z,int ground) {
        if(!freeFalls || ground<1140 || ground>1730)return null;
        int gx=Math.floorDiv(x,GRID),gz=Math.floorDiv(z,GRID);
        Grotto best=null;
        for(int rz=gz-1;rz<=gz+1;rz++)for(int rx=gx-1;rx<=gx+1;rx++){
            if(x<rx*GRID-16 || x>rx*GRID+GRID+16 || z<rz*GRID-16 || z>rz*GRID+GRID+16)continue;
            var p=outlet(rx,rz);
            if(p==null)continue;
            int d=(x-p.x())*p.dx()+(z-p.z())*p.dz();
            int side=(z-p.z())*p.dx()-(x-p.x())*p.dz();
            if(d>0 || d<-14 || ground<p.water()-2)continue;
            double radius=6.9-Math.max(0,-d-7)*.4;
            double arch=1.0-side*side/(radius*radius);
            if(arch<=0)continue;
            int roof=p.water()+3+(int)(5*Math.sqrt(arch));
            int bottom=p.water()-1;
            if(best==null||p.water()>best.water())best=new Grotto(bottom,p.water(),roof);
        }
        return best;
    }
    boolean fractures(int x,int z) {
        int gx=Math.floorDiv(x,12),gz=Math.floorDiv(z,12),warm=1000;
        if(!cold(gx,gz))return true;
        for(int dz=-7;dz<=7;dz++)for(int dx=-7;dx<=7;dx++) {
            int dist=dx*dx+dz*dz;
            if(dist>=warm||dist>64)continue;
            if(!cold(gx+dx,gz+dz))warm=dist;
        }
        if(warm==1000)return false;
        double meters=12*Math.sqrt(warm);
        double coverage=Math.clamp((meters-8)/87.0,0,1);
        double floes=.52+.35*terrain.noise(x,z,10.5,0xCE4E)+.13*terrain.noise(x,z,4.0,0xF105);
        return floes>coverage;
    }

    private boolean cold(int gx,int gz){
        long key=((long)gx<<32)^(gz&0xffffffffL);
        int slot=(int)MassifTerrain.mix(key)&(climate.length()-1);
        Temp t=climate.get(slot);
        if(t!=null&&t.key()==key)return t.cold();
        boolean v=summit.stockBiome(gx*12+6,gz*12+6).value().getBaseTemperature()<.155F;
        climate.set(slot,new Temp(key,v));
        return v;
    }

    record Grotto(int bottom,int water,int roof) {}
    record Fall(int low,int high,boolean lip) {}
    record Outlet(int x,int z,int dx,int dz,int water,int first,int drop,List<Cross> crosses) {}
    record Cross(int high,int radius,int low) {}
    private record Tile(long key,Outlet outlet) {}
    private record Temp(long key,boolean cold) {}
}
