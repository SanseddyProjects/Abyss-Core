package dev.abysscore.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.world.level.block.Blocks;

/** Rare eroded rock ribs with two buried feet and a genuine air opening. */
final class StoneArches {
    static final int CELL=640;
    private final HighlandTerrain land;
    private final VanillaSummits summit;
    private final AtomicReferenceArray<Entry> cache=new AtomicReferenceArray<>(512);

    StoneArches(HighlandTerrain land,VanillaSummits summit){this.land=land;this.summit=summit;}

    List<HighlandFeatures.Span> spans(int x,int z,int ground){
        if(ground<900||ground>1730)return List.of();
        var arch=arch(Math.floorDiv(x+CELL/2,CELL),Math.floorDiv(z+CELL/2,CELL));
        if(arch==null)return List.of();
        double dx=x-arch.x,dz=z-arch.z;
        if(Math.max(Math.abs(dx),Math.abs(dz))>60)return List.of();
        double u=dx*arch.cos+dz*arch.sin,v=-dx*arch.sin+dz*arch.cos;
        double warp=land.noise(x,z,27,17813)*2.8;
        double half=arch.half, leg=arch.leg;
        double across=Math.abs(v-(3*Math.sin(u/24)+warp));
        double length=Math.abs(u);
        double footing=Math.exp(-Math.pow((length-half-4)/8,2))*3.5;
        if(length>half+leg+warp || across>arch.depth+footing) return List.of();
        double shape=Math.sqrt(Math.max(0,1-Math.pow(u/(half+leg+3),2)));
        double crown=arch.base+(arch.height+12)*shape+warp*1.6-across*.48;
        boolean hollow=length<half+warp*.45;
        double insideRatio=Math.min(1,length/half);
        int start=hollow?Math.max(ground+1,(int)Math.ceil(arch.base+(arch.height-3)*Math.sqrt(1-insideRatio*insideRatio)+2+warp)):ground+1;
        int end=(int)Math.floor(crown);
        if(end<=start || (!hollow&&end-ground<=2))return List.of();
        var spans=new ArrayList<HighlandFeatures.Span>(4);
        for(int y=start;y<=end;){
            int band=Math.floorDiv(y+(int)(warp*2),6);
            int next=Math.min(end,(band+1)*6-(int)(warp*2)-1);
            if(next<y)next=y;
            var stone=(band&3)==1?Blocks.TUFF:((band&3)==2?Blocks.ANDESITE:Blocks.STONE);
            spans.add(new HighlandFeatures.Span(y,next,stone.defaultBlockState()));
            y=next+1;
        }
        if(across<arch.depth*.8 && land.noise(x,z,15,671)>.26)
            spans.add(new HighlandFeatures.Span(end,end,Blocks.MOSS_BLOCK.defaultBlockState()));
        return spans;
    }

    Arch arch(int cx,int cz){
        long key=((long)cx<<32)^(cz&0xffffffffL);
        int slot=(int)MassifTerrain.mix(key)&(cache.length()-1);
        var hit=cache.get(slot);
        if(hit!=null&&hit.key==key)return hit.arch;
        long rng=land.hash(cx,cz,0xF1178L);
        Arch found=null;
        if((rng&3)==0 || cx==0&&cz==0){
            for(int i=0;i<24;i++){
                long h=MassifTerrain.mix(rng+i*0x9E3779B97F4A7C15L);
                int x=cx*CELL+(int)(HighlandTerrain.signed(h,1)*190),z=cz*CELL+(int)(HighlandTerrain.signed(h,2)*190);
                int y=land.relief(x,z);
                if(y<960||y>1665)continue;
                double angle=HighlandTerrain.signed(h,3)*Math.PI;
                double cos=Math.cos(angle),sin=Math.sin(angle);
                int half=21+(int)((h>>>17)&7),height=24+(int)((h>>>20)&15),leg=9+(int)((h>>>31)&3);
                int lo=y,hi=y;
                boolean valid=true;
                for(int u=-half-leg;u<=half+leg;u+=6)for(int side=-8;side<=8;side+=8){
                    int xx=(int)Math.round(x+u*cos-side*sin),zz=(int)Math.round(z+u*sin+side*cos);
                    var p=summit.sample(xx,zz);
                    if(p.water()>p.ground()||land.track(xx,zz,p.ground()))valid=false;
                    lo=Math.min(lo,p.ground());hi=Math.max(hi,p.ground());
                }
                if(!valid||hi-lo>height*.7)continue;
                found=new Arch(x,z,Math.max(hi-height/3,y-3),cos,sin,half,height,leg,6+((h>>>37)&3));
                break;
            }
        }
        cache.set(slot,new Entry(key,found));
        return found;
    }

    record Arch(int x,int z,int base,double cos,double sin,int half,int height,int leg,double depth){}
    private record Entry(long key,Arch arch){}
}
