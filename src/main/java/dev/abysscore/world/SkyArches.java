package dev.abysscore.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.IntBinaryOperator;
import net.minecraft.world.level.block.Blocks;

/** Rare natural stone spans across certified gaps between real, steep-sided rock islands. */
final class SkyArches {
    private static final int TILE=6400;
    private static final int[] OFFSETS={-6,0,6};
    private final HighlandTerrain land;
    private final CoastTerrain coast;
    private final boolean sparse;
    private final IntBinaryOperator rockSurface;
    private final AtomicReferenceArray<Entry> cache=new AtomicReferenceArray<>(256);
    SkyArches(HighlandTerrain land,CoastTerrain coast){this(land,coast,false);}
    SkyArches(HighlandTerrain land,CoastTerrain coast,boolean sparse){
        this(land, coast, sparse, null);
    }
    SkyArches(HighlandTerrain land,CoastTerrain coast,boolean sparse,IntBinaryOperator rockSurface){
        this.land=land;this.coast=coast;this.sparse=sparse;
        this.rockSurface = rockSurface;
    }

    List<HighlandFeatures.Span> spans(int x,int z,int ground){
        if(ground>1580 && rockSurface == null)return List.of();
        int tx=Math.floorDiv(x+TILE/2,TILE),tz=Math.floorDiv(z+TILE/2,TILE);
        // Outcrops around a massif may cross its own macro-cell boundary.
        for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++){
            if(rockSurface == null && (Math.abs(x-(tx+dx)*TILE)>4500 || Math.abs(z-(tz+dz)*TILE)>4500))continue;
            var a=arch(tx+dx,tz+dz);
            if(a==null||x<a.minX||x>a.maxX||z<a.minZ||z>a.maxZ)continue;
            double rx=x-a.x,rz=z-a.z;
            double u=(rx*a.dx+rz*a.dz)/a.length;
            if(u<0 || u>1)continue;
            double bridge=4*u*(1-u);
            double bend=land.noise(x,z,41,0xBB7C1L)*2.1;
            double v=Math.abs(-a.dz*rx+a.dx*rz-bend);
            double width=a.width*(1-.39*bridge);
            if(v>width)continue;
            double edge=v/width;
            double rise = rockSurface == null ? 7 : Math.min(42, a.length * .13);
            int hi=(int)Math.floor(a.y0+(a.y1-a.y0)*u+rise*bridge - 2.8*edge*edge + bend);
            double midThickness = rockSurface == null ? 8 : 20;
            int lo=Math.max(ground+1,(int)Math.ceil(hi-(midThickness+39*(1-bridge))*(1-.38*edge)+bend));
            if(lo>hi)continue;
            int mid=Math.min(hi,lo+Math.max(1,(hi-lo)/2));
            if(hi-lo<=2)return List.of(new HighlandFeatures.Span(lo,hi,Blocks.ANDESITE.defaultBlockState()));
            return List.of(new HighlandFeatures.Span(lo,mid,Blocks.TUFF.defaultBlockState()),
                    new HighlandFeatures.Span(mid+1,hi-1,Blocks.ANDESITE.defaultBlockState()),
                    new HighlandFeatures.Span(hi,hi,(edge<.78&&bend>-.60?Blocks.MOSS_BLOCK:Blocks.STONE).defaultBlockState()));
        }
        return List.of();
    }

    private Arch arch(int tx,int tz){
        long key=((long)tx<<32)^(tz&0xffffffffL);
        int slot=(int)MassifTerrain.mix(key)&(cache.length()-1);
        var hit=cache.get(slot);
        if(hit!=null&&hit.key==key)return hit.arch;
        var centers=coast.stackCenters(tx,tz);
        var main=coast.centre(tx,tz);
        Arch best=null;
        long regionHash=land.hash(tx,tz,0x2BADL);
        boolean selected=(tx==0&&tz==0) || (sparse ? (regionHash&7)==0 : (regionHash&3)!=0);
        if(main!=null && selected){
            if (rockSurface != null)
                best = connectNeighbours(tx, tz, main);
            for(int i=0;i<centers.size();i++){
                var a=centers.get(i);
                for(int j=-1;j<centers.size();j++){
                    if(j==i)continue;
                    var b=j<0?main:centers.get(j);
                    var candidate=connect(a,b);
                    if(candidate!=null && (best==null || candidate.score>best.score))best=candidate;
                }
            }
        }
        cache.set(slot,new Entry(key,best));
        return best;
    }

    private Arch connectNeighbours(int tx, int tz, CoastTerrain.Centre main) {
        Arch best = null;
        // Inspect only half the neighbour pairs, so a bridge cannot be planned twice.
        for (int[] offset : new int[][]{{1, 0}, {0, 1}}) {
            var other = coast.centre(tx + offset[0], tz + offset[1]);
            if (other == null) continue;
            var bridge = connect(main, other);
            if (bridge != null && (best == null || bridge.score > best.score)) best = bridge;
        }
        return best;
    }

    private Arch connect(CoastTerrain.Centre a,CoastTerrain.Centre b){
        double dx=b.x()-a.x(),dz=b.z()-a.z(),dist=Math.hypot(dx,dz);
        if(dist<220 || dist>(rockSurface == null ? 4100 : 7800))return null;
        dx/=dist;dz/=dist;
        int previousHigh=-1;
        double bestScore=-1000;
        Arch best=null;
        // A span must cross clear air at cloud height; both ends still sit inside solid rock.
        int gap=0,deepest=9999;
        for(int d=0;d<=dist;d+=8){
            int x=(int)Math.round(a.x()+d*dx),z=(int)Math.round(a.z()+d*dz);
            int y=land.relief(x,z);
            if(y>=1220){
                if(previousHigh>=16 && gap>=48 && deepest<1100
                        && d-previousHigh>=(rockSurface == null ? 75 : 126) && d-previousHigh<=420){
                    double x0=a.x()+(previousHigh-12)*dx,z0=a.z()+(previousHigh-12)*dz;
                    double len=d+12-(previousHigh-12);
                    double x1=x0+dx*len,z1=z0+dz*len;
                    int y0=foot(x0,z0,dx,dz),y1=foot(x1,z1,dx,dz);
                    int maxY = rockSurface == null ? 1510 : 1610;
                    if(y0>=1200&&y1>=1200&&y0<=maxY&&y1<=maxY&&Math.abs(y1-y0)<Math.min(56,len*.32)){
                        double score=90-Math.abs(180-len)*.46-Math.abs(y1-y0)*.62;
                        if(score>bestScore && open(x0,z0,dx,dz,len,y0,y1)){
                            bestScore=score;
                            double width = rockSurface == null ? 10.5 : 59 + (land.hash(x, z, 0xC183A) & 15);
                            double pad = rockSurface == null ? 14 : width + 5;
                            best=new Arch(x0,z0,dx,dz,len,y0,y1,width,score,Math.min(x0,x1)-pad,Math.max(x0,x1)+pad,Math.min(z0,z1)-pad,Math.max(z0,z1)+pad);
                        }
                    }
                }
                gap=0;deepest=9999;previousHigh=d;
            }else if(previousHigh>=0){gap+=8;deepest=Math.min(deepest,y);}
        }
        return best;
    }

    private boolean open(double x,double z,double dx,double dz,double len,int y0,int y1){
        int open=0;
        for(int i=2;i<=8;i++){
            int wx=(int)Math.round(x+dx*len*i*.1),wz=(int)Math.round(z+dz*len*i*.1);
            int ground = rockSurface == null ? land.relief(wx,wz) : rockSurface.applyAsInt(wx, wz);
            if(ground < y0+(y1-y0)*i*.1-26)open++;
        }
        return open>=5;
    }
    private int foot(double x,double z,double dx,double dz){
        int y=Integer.MAX_VALUE;
        for(int off:OFFSETS){
            int distance = rockSurface == null ? off : off * 3;
            int bx=(int)Math.round(x-dz*distance),bz=(int)Math.round(z+dx*distance);
            int h=rockSurface == null ? land.relief(bx,bz) : rockSurface.applyAsInt(bx, bz);
            if(land.track(bx,bz,h))return Integer.MIN_VALUE;
            y=Math.min(y,h);
        }
        return y;
    }
    private record Entry(long key,Arch arch){}
    private record Arch(double x,double z,double dx,double dz,double length,int y0,int y1,double width,double score,
                        double minX,double maxX,double minZ,double maxZ){}
}
