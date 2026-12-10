package dev.abysscore.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Long, eroded voids and chambers cut into the same rock massifs, not a dimension. */
final class CavernTerrain {
    static final int LOW = -1720, HIGH = 1060;
    private static final int REGION = 4608, CACHE = 256;
    private static final BlockState AIR=Blocks.AIR.defaultBlockState(), STONE=Blocks.STONE.defaultBlockState();
    private static final BlockState TUFF=Blocks.TUFF.defaultBlockState(), ANDESITE=Blocks.ANDESITE.defaultBlockState();
    private static final BlockState CALCITE=Blocks.CALCITE.defaultBlockState(), DRIP=Blocks.DRIPSTONE_BLOCK.defaultBlockState();
    private static final BlockState MOSS=Blocks.MOSS_BLOCK.defaultBlockState(), ROOT=Blocks.ROOTED_DIRT.defaultBlockState();
    private static final BlockState ICE=Blocks.PACKED_ICE.defaultBlockState(), SNOW=Blocks.SNOW_BLOCK.defaultBlockState();
    private static final BlockState LICHEN=Blocks.GLOW_LICHEN.defaultBlockState()
            .setValue(MultifaceBlock.getFaceProperty(Direction.DOWN), true);
    private final HighlandTerrain terrain;
    private final KarstNetwork karst;
    private final AtomicReferenceArray<Region> regions = new AtomicReferenceArray<>(CACHE);

    CavernTerrain(HighlandTerrain terrain) { this(terrain, false); }

    CavernTerrain(HighlandTerrain terrain, boolean chamberNetwork) {
        this.terrain = terrain;
        karst = chamberNetwork ? new KarstNetwork(terrain) : null;
    }

    List<Cut> column(int x,int z,int ground) {
        if (ground<LOW) return List.of();
        if (karst != null) {
            var cuts = karst.column(x, z, ground);
            if (cuts.isEmpty()) return cuts;
            cuts.sort(Comparator.comparingInt(Cut::low));
            return finish(cuts, x, z, ground);
        }
        int ix=Math.floorDiv(x+REGION/2,REGION), iz=Math.floorDiv(z+REGION/2,REGION);
        ArrayList<Cut> cuts=null;
        double warp = 0, undulate=0, grit=0;
        boolean sampled=false;
        for(int rz=iz-1;rz<=iz+1;rz++) for(int rx=ix-1;rx<=ix+1;rx++) {
            for (Passage p : region(rx,rz).passages()) {
                double px=x-p.x(), pz=z-p.z();
                if (Math.max(Math.abs(px),Math.abs(pz))>p.length()+p.radius()+260) continue;
                double u=px*p.c()+pz*p.s(), v=pz*p.c()-px*p.s();
                if (Math.abs(u)>p.length()+160 || Math.abs(v)>p.radius()+235) continue;
                if (!sampled) {
                    warp=terrain.noise(x,z,127,0x510)*29+terrain.noise(x,z,44,0x651)*9;
                    undulate=terrain.noise(x,z,176,0x3916)*34+terrain.noise(x,z,53,0x1291)*11;
                    grit=terrain.noise(x,z,29,0x66F4)*11+terrain.noise(x,z,11,0x0539)*4;
                    sampled=true;
                }
                double along=Math.abs(u)/p.length();
                if (along>=1) continue;
                double serpentine=79*Math.sin(u/p.wavelength()+p.phase())
                        +29*Math.sin(u/179.0-.5*p.phase());
                double stretch=1 + .26*Math.sin(u/313.0+p.phase()) + .13*Math.sin(u/91.0);
                double across=(v-serpentine+warp)/(p.radius()*stretch);
                double f=1-across*across-along*along;
                if (f<=0) continue;
                double cross=Math.sqrt(f);
                double y=p.y()+p.pitch()*u/p.length()+100*Math.sin(u/630.0+p.phase())+undulate;
                double half=p.height()*cross*(.87+.17*Math.sin(u/208.0+p.phase()));
                int lo=Math.max(LOW,(int)Math.ceil(y-half+grit));
                int hi=Math.min(HIGH,(int)Math.floor(y+half+.4*grit));
                // No sinkholes in inhabited plateaus; narrow lips remain at open cliffs.
                int cap=ground>1104 ? ground-22 : terrain.track(x,z,ground)?ground-8:ground;
                if (lo>cap || hi-lo<3) continue;
                hi=Math.min(hi,cap);
                if (cuts==null) cuts=new ArrayList<>(4);
                cuts.add(new Cut(lo,hi,0,0,p.style(),STONE,false));
            }
        }
        if(cuts==null)return List.of();
        cuts.sort(Comparator.comparingInt(Cut::low));
        // A shaft may connect adjacent conduits where both have an X/Z overlap.
        int tx=Math.floorDiv(x,157), tz=Math.floorDiv(z,157);
        long vent=terrain.hash(tx,tz,0x806BL);
        double tx0=tx*157+78+38*HighlandTerrain.signed(vent,5), tz0=tz*157+78+38*HighlandTerrain.signed(vent,6);
        if(cuts.size()>1 && (vent&3)!=0 && Math.hypot(x-tx0,z-tz0)<25+8*HighlandTerrain.signed(vent,7)) {
            var bridges=new ArrayList<Cut>();
            for(int i=1;i<cuts.size();i++) {
                var a=cuts.get(i-1); var q=cuts.get(i);
                int gap=q.low()-a.high();
                if (gap>3 && gap<420)
                    bridges.add(new Cut(a.high()-1,q.low()+1,0,0,q.style(),STONE,false));
            }
            if(!bridges.isEmpty()) { cuts.addAll(bridges); cuts.sort(Comparator.comparingInt(Cut::low)); }
        }
        return finish(cuts, x, z, ground);
    }

    private List<Cut> finish(List<Cut> cuts, int x, int z, int ground) {
        var merged=new ArrayList<Cut>(cuts.size());
        for(var c:cuts) {
            if(!merged.isEmpty() && c.low()<=merged.getLast().high()+3) {
                var a=merged.removeLast();
                var style=(a.high()-a.low()>=c.high()-c.low())?a.style():c.style();
                merged.add(new Cut(a.low(),Math.max(a.high(),c.high()),0,0,style,STONE,false));
            } else merged.add(c);
        }
        long pebble=terrain.hash(x,z,0x901E);
        for (int i=0;i<merged.size();i++) {
            Cut c=merged.get(i);
            Style style=c.style();
            int lift=0,drop=0;
            int a=Math.floorDiv(x,57), b=Math.floorDiv(z,57);
            long shape=terrain.hash(a,b,0xC478L+i*461L);
            double sx=a*57+28+11*HighlandTerrain.signed(shape,1),sz=b*57+28+11*HighlandTerrain.signed(shape,2);
            double radius=4.4+3.9*(1+HighlandTerrain.signed(shape,3));
            double f=1-Math.hypot(sx-x,sz-z)/radius;
            int height=c.high()-c.low()+1;
            if (f>0 && height >= (karst == null ? 17 : 25)) {
                double core=Math.pow(f, .83);
                if ((shape&7)==1 && f>.45 && c.high()<ground-3 && (karst == null || height >= 68)) {
                    lift=(int)(height*Math.min(1,core*2.15));
                } else {
                    lift=(int)(core*(8+20*(1+HighlandTerrain.signed(shape,4))*.5));
                    drop=c.high()>=ground-1 ? 0 : (int)(core*(7+24*(1+HighlandTerrain.signed(shape,5))*.5));
                }
                if (karst != null && lift < height) {
                    lift = Math.min(lift, height / 3);
                    drop = Math.min(drop, height / 3);
                }
            }
            boolean lichen=(pebble&31)==0 && lift==0 && style!=Style.ICE;
            double patch=terrain.noise(x,z,32,0x13CC);
            BlockState lining=switch(style) {
                case MOSS -> patch>.12?MOSS:patch>-.26?ROOT:TUFF;
                case ICE -> patch>-.2?ICE:patch>-.55?SNOW:ANDESITE;
                case KARST -> patch>-.26?CALCITE:DRIP;
                case STONE -> patch>-.43?TUFF:ANDESITE;
            };
            merged.set(i,new Cut(c.low(),c.high(),Math.min(height,lift),Math.min(height,drop),style,lining,lichen));
        }
        return List.copyOf(merged);
    }

    private Region region(int cx,int cz) {
        long key=((long)cx<<32)^(cz&0xffffffffL);
        int slot=(int)MassifTerrain.mix(key)&(CACHE-1);
        Region old=regions.get(slot);
        if(old!=null && old.key()==key)return old;
        long rng=terrain.hash(cx,cz,0xF2901L);
        boolean home=cx==0 && cz==0;
        var list=new ArrayList<Passage>(4);
        if(home || (rng&15)!=0) {
            double x=cx*(double)REGION+HighlandTerrain.signed(rng,1)*490;
            double z=cz*(double)REGION+HighlandTerrain.signed(rng,2)*410;
            double angle=home?.19:HighlandTerrain.signed(rng,3)*Math.PI;
            if (home) { x=140; z=280; }
            double phase=HighlandTerrain.signed(rng,4)*2;
            list.add(pass(x,350,z,angle,home?3520:2320+HighlandTerrain.signed(rng,7)*550,138,123,144,632,phase, home?Style.KARST:style(rng,7)));
            list.add(pass(x-210,-160,z+270,angle+.51,1930,132,142,-380,475,phase+.5, home?Style.MOSS:style(rng,13)));
            list.add(pass(x+440,-845,z-190,angle-.74,2170,177,150,-150,512,phase-.85,home?Style.ICE:style(rng,21)));
            list.add(pass(x-110,-1260,z+170,angle+.28,1560,156,135,210,529,phase+1.6,Style.STONE));
        }
        var made=new Region(key,List.copyOf(list));
        regions.set(slot,made);
        return made;
    }

    private static Passage pass(double x,double y,double z,double angle,double length,double r,
            double height,double pitch,double wave,double phase,Style style) {
        return new Passage(x,y,z,Math.cos(angle),Math.sin(angle),length,r,height,pitch,wave,phase,style);
    }
    private static Style style(long h,int shift) { return Style.values()[(int)(h>>>shift)&3]; }

    enum Style { STONE,MOSS,ICE,KARST }
    record Cut(int low,int high,int lift,int drop,Style style,BlockState lining,boolean lichen) {
        int openLow() { return low+lift; }
        int openHigh() { return high-drop; }
        boolean open() { return openLow()<=openHigh(); }
        BlockState at(int y) {
            if (y<openLow() || y>openHigh()) return spike();
            if (lichen && y==openLow() && openHigh()-openLow()>2) return LICHEN;
            return AIR;
        }
        private BlockState spike() {
            return switch(style) {
                case ICE -> ICE; case KARST -> DRIP; case MOSS -> TUFF; default -> ANDESITE;
            };
        }
    }
    private record Region(long key,List<Passage> passages) {}
    private record Passage(double x,double y,double z,double c,double s,double length,double radius,
                           double height,double pitch,double wavelength,double phase,Style style) {}
}
