package dev.abysscore.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.PinkPetalsBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Regional woodland palette and immutable, coordinate-seeded native block tree plans. */
final class WoodlandFeatures {
    private static final int GRID=44, REACH=24, ALPINE_GRID=21, ALPINE_REACH=13;
    private static final BlockState SNOW=Blocks.SNOW.defaultBlockState();
    private static final BlockState MOSS=Blocks.MOSS_CARPET.defaultBlockState();
    private final HighlandTerrain terrain;
    private final VanillaSummits summits;
    private final TreeGround treeGround;
    private final boolean layeredWalls;
    private final Holder<Biome>[] biomes;
    private final AtomicReferenceArray<Entry> plans=new AtomicReferenceArray<>(2048);
    private final AtomicReferenceArray<Entry> alpinePlans=new AtomicReferenceArray<>(4096);

    @SuppressWarnings("unchecked")
    WoodlandFeatures(HighlandTerrain terrain, VanillaSummits summits, Registry<Biome> registry,
                     TreeGround treeGround, boolean layeredWalls) {
        this.terrain=terrain;
        this.summits=summits;
        this.treeGround=treeGround;
        this.layeredWalls=layeredWalls;
        biomes=(Holder<Biome>[])new Holder<?>[Style.values().length];
        for(Style style:Style.values()) biomes[style.ordinal()]=registry.getHolderOrThrow(ResourceKey.create(
                Registries.BIOME,ResourceLocation.fromNamespaceAndPath("abyss_core","woodland_"+style.id)));
    }

    /** Donor continues to see vanilla climate; only the outer world palette is replaced. */
    Holder<Biome> surfaceBiome(int x,int y,int z,Holder<Biome> nativeBiome) {
        if(terrain.alpine!=null && !nativeBiome.is(BiomeTags.IS_RIVER)) {
            int ground=summits.height(x,z);
            if(terrain.alpine.contains(x,z,ground))return biomes[(terrain.alpine.snowInCrown(x,z,ground)?Style.WINTER:Style.CONIFER).ordinal()];
        }
        Style s=style(x,z,nativeBiome);
        return s==null?nativeBiome:biomes[s.ordinal()];
    }

    private Style style(int x,int z,Holder<Biome> b) {
        if(b.is(BiomeTags.IS_RIVER)||b.is(BiomeTags.IS_OCEAN)||b.is(BiomeTags.IS_BEACH)
                ||b.is(BiomeTags.IS_BADLANDS)||b.is(Biomes.DESERT)||b.is(Biomes.FROZEN_PEAKS)
                ||b.is(Biomes.JAGGED_PEAKS)||b.is(Biomes.STONY_PEAKS)||b.is(Biomes.SNOWY_SLOPES)
                ||b.is(Biomes.ICE_SPIKES)||b.is(Biomes.MUSHROOM_FIELDS))return null;
        double zone=terrain.noise(x,z,770,0xF0245L), special=terrain.noise(x,z,430,0xB80F7L);
        if(b.is(Biomes.SNOWY_TAIGA)||b.is(Biomes.GROVE)||(b.is(Biomes.SNOWY_PLAINS)&&zone>.12))return Style.WINTER;
        if(b.value().getBaseTemperature()<.15f)return null;
        if(b.is(BiomeTags.IS_JUNGLE)||b.is(Biomes.MANGROVE_SWAMP))return Style.TROPICAL;
        if(b.is(Biomes.CHERRY_GROVE))return Style.EASTERN;
        if(b.is(BiomeTags.IS_TAIGA))return b.is(Biomes.OLD_GROWTH_SPRUCE_TAIGA)&&special>.50?Style.ANCIENT:Style.CONIFER;
        if(b.is(Biomes.FLOWER_FOREST))return zone>-.12?Style.EASTERN:Style.AUTUMN;
        if(b.is(Biomes.DARK_FOREST))return special>.16?Style.ANCIENT:Style.AUTUMN;
        if(b.is(BiomeTags.IS_FOREST)||b.is(Biomes.WINDSWEPT_FOREST)) {
            if(special>.63)return Style.ANCIENT;
            if(zone>.39&&b.value().getBaseTemperature()>.65f)return Style.TROPICAL;
            return zone<-.34?Style.CONIFER:Style.AUTUMN;
        }
        if(b.is(Biomes.PLAINS)||b.is(Biomes.SUNFLOWER_PLAINS)||b.is(Biomes.MEADOW)) {
            if(zone>.52)return special>.22?Style.EASTERN:Style.AUTUMN;
            if(zone<-.66&&special<-.16)return Style.CONIFER;
        }
        return null;
    }

    List<HighlandFeatures.Span> spans(int x,int z,int ground) {return lodSpans(x,z,ground,1);}

    List<HighlandFeatures.Span> lodSpans(int x,int z,int ground,int scale) {
        if(ground<1162||scale>32)return List.of();
        int half=scale>>1, x0=x-half,z0=z-half;
        int x1=x0+scale-1,z1=z0+scale-1;
        List<HighlandFeatures.Span> out=terrain.alpine==null?null:alpineSpans(x,z,ground,scale,x0,z0,x1,z1);
        long rng=terrain.hash(x,z,0xE312L);
        for(int gz=Math.floorDiv(z0-REACH-4,GRID);gz<=Math.floorDiv(z1+REACH+4,GRID);gz++)
            for(int gx=Math.floorDiv(x0-REACH-4,GRID);gx<=Math.floorDiv(x1+REACH+4,GRID);gx++) {
                // Planned roots are within seven blocks of the cell centre.
                if(x0>gx*GRID+GRID/2+REACH+7||x1<gx*GRID+GRID/2-REACH-7
                        ||z0>gz*GRID+GRID/2+REACH+7||z1<gz*GRID+GRID/2-REACH-7)continue;
                Plan p=plan(gx,gz);
                if(p==null||x0>p.x+REACH||x1<p.x-REACH||z0>p.z+REACH||z1<p.z-REACH)continue;
                if(scale<=2) {
                    if(out==null)out=new ArrayList<>(8);
                    int clip = layeredWalls ? p.y - 1 : ground;
                    for(var shape:p.crown)shape.emit(x,z,clip,rng,out);
                    for(var shape:p.wood)shape.emit(x,z,clip,rng,out);
                    if(scale==1)for(var detail:p.details)detail.emit(x,z,clip,rng,out);
                } else {
                    if(p.y+p.height<=ground)continue;
                    int distanceX=Math.max(Math.max(x0-p.x,p.x-x1),0),distanceZ=Math.max(Math.max(z0-p.z,p.z-z1),0);
                    // Coarsest cells keep only cells whose crown has sufficient projected coverage.
                    int radius=p.style.radius;
                    if(distanceX*distanceX+distanceZ*distanceZ>radius*radius)continue;
                    boolean root=x0<=p.x&&p.x<=x1&&z0<=p.z&&p.z<=z1;
                    if(!root && Math.hypot(x-p.x,z-p.z)>radius+.18*scale)continue;
                    if(out==null)out=new ArrayList<>(5);
                    int crownBase=p.y+(p.style.cone?p.height/3:p.height*2/3);
                    int crownTop=Math.min(p.y+p.height,(int)(p.y+p.height-.27*Math.hypot(x-p.x,z-p.z)));
                    if(root && crownBase>ground+1)out.add(new HighlandFeatures.Span(ground+1,crownBase-1,p.style.log));
                    if(crownTop>=Math.max(crownBase,ground+1))
                        out.add(new HighlandFeatures.Span(Math.max(crownBase,ground+1),crownTop,p.style.leaf));
                    if(root&&p.style==Style.WINTER&&crownTop+1>ground)
                        out.add(new HighlandFeatures.Span(crownTop+1,crownTop+1,SNOW));
                }
            }
        if(scale==1 && ((rng>>>19)&31)<3) {
            var profile=summits.sample(x,z);
            if(profile.onSummit()&&profile.water()<=ground&&soilSlope(x,z,ground,3)<=5) {
                Style s=terrain.alpine!=null && terrain.alpine.contains(x,z,ground)?null:style(x,z,summits.surfaceBiome(x,ground,z));
                if(s!=null) {
                    BlockState plant=switch(s) {
                        case CONIFER,WINTER -> ((rng&3)==0?MOSS:Blocks.FERN.defaultBlockState());
                        case EASTERN -> Blocks.PINK_PETALS.defaultBlockState().setValue(PinkPetalsBlock.AMOUNT,1+(int)((rng>>>7)&3));
                        case TROPICAL -> ((rng&3)==0?MOSS:Blocks.FERN.defaultBlockState());
                        case ANCIENT -> ((rng&3)==0?Blocks.BROWN_MUSHROOM.defaultBlockState():MOSS);
                        case AUTUMN -> ((rng&3)==0?Blocks.BROWN_MUSHROOM.defaultBlockState():WoodlandBlocks.autumnLitter());
                    };
                    if(out==null)out=new ArrayList<>(1);
                    // Tree roots/trunks win over ground dressing at the same coordinate.
                    out.addFirst(new HighlandFeatures.Span(ground+1,ground+1,plant));
                }
            }
        }
        return out==null?List.of():out;
    }

    private int soilSlope(int x,int z,int y,int r) {
        int slope=0;
        for(int j=-1;j<=1;j++)for(int i=-1;i<=1;i++) {
            if(i==0&&j==0)continue;
            var near=summits.sample(x+i*r,z+j*r);
            if(near.water()>near.ground())return Integer.MAX_VALUE;
            slope=Math.max(slope,Math.abs(near.ground()-y));
        }
        return slope;
    }

    private Plan plan(int gx,int gz) {
        long key=((long)gx<<32)^(gz&0xffffffffL);
        int slot=(int)MassifTerrain.mix(key)&(plans.length()-1);
        Entry cached=plans.get(slot);
        if(cached!=null&&cached.key==key)return cached.tree;
        Plan result=null;
        for(int retry=0;retry<3;retry++) {
            long rng=terrain.hash(gx,gz,0x2AE347L+retry*0x918DL);
            int x=gx*GRID+GRID/2+(int)((rng>>>28)&15)-7,z=gz*GRID+GRID/2+(int)((rng>>>42)&15)-7;
            var profile=summits.sample(x,z);
            int y=profile.ground();
            if(!profile.onSummit()||y<1180||y+44>MassifTerrain.CEILING||profile.water()>y||terrain.track(x,z,y))continue;
            if(terrain.alpine!=null && terrain.alpine.contains(x,z,y))break;
            Style style=style(x,z,summits.surfaceBiome(x,y,z));
            if(style==null)continue;
            double clearing=terrain.noise(x,z,121,0x36C75L);
            int chance=style==Style.ANCIENT?20:style==Style.WINTER?40:style==Style.TROPICAL?78:60;
            if((rng&127)>=chance+31*clearing)break;
            if(!layeredWalls && soilSlope(x,z,y,7)>(style==Style.ANCIENT?5:style==Style.CONIFER||style==Style.WINTER?8:6))continue;
            var samples = layeredWalls ? treeGround.around(x, z, REACH) : null;
            int roots = layeredWalls ? Math.max(3, (style.radius + 1) / 3) : style == Style.ANCIENT ? 4 : 3;
            int rootY = layeredWalls ? TreeSupport.floorNear(samples.at(x, z), y, 62) : y;
            if (layeredWalls && (rootY < 1120 || rootY + 45 > MassifTerrain.CEILING)) continue;
            var candidate = make(style, x, rootY, z, rng);
            if (!supported(candidate, REACH, roots, samples)) continue;
            result = candidate;
            break;
        }
        plans.set(slot,new Entry(key,result));
        return result;
    }

    private List<HighlandFeatures.Span> alpineSpans(int x,int z,int ground,int scale,int x0,int z0,int x1,int z1){
        if(ground<1190)return null;
        int pad=ALPINE_REACH+6;
        ArrayList<HighlandFeatures.Span> out=null;
        long rng=terrain.hash(x,z,0x40AFE1L);
        for(int gz=Math.floorDiv(z0+ALPINE_GRID/2-pad,ALPINE_GRID);gz<=Math.floorDiv(z1+ALPINE_GRID/2+pad,ALPINE_GRID);gz++)
            for(int gx=Math.floorDiv(x0+ALPINE_GRID/2-pad,ALPINE_GRID);gx<=Math.floorDiv(x1+ALPINE_GRID/2+pad,ALPINE_GRID);gx++){
                Plan p=alpinePlan(gx,gz);
                if(p==null||x0>p.x+ALPINE_REACH||x1<p.x-ALPINE_REACH||z0>p.z+ALPINE_REACH||z1<p.z-ALPINE_REACH)continue;
                if(scale<=2){
                    if(out==null)out=new ArrayList<>(8);
                    int clip = layeredWalls ? p.y - 1 : ground;
                    for(var shape:p.crown)shape.emit(x,z,clip,rng,out);
                    for(var shape:p.wood)shape.emit(x,z,clip,rng,out);
                }else{
                    boolean root=x0<=p.x&&p.x<=x1&&z0<=p.z&&p.z<=z1;
                    double d=Math.hypot(x-p.x,z-p.z);
                    if(!root&&d>8+scale*.23)continue;
                    int crownBase=p.y+(p.style.cone?p.height/3:p.height/2), crownTop=p.y+p.height-(root?0:(int)(d*.95));
                    if(crownTop<=ground)continue;
                    if(out==null)out=new ArrayList<>(5);
                    if(root&&crownBase>ground+1)out.add(new HighlandFeatures.Span(ground+1,crownBase-1,p.style.log));
                    if(crownTop>=Math.max(crownBase,ground+1))
                        out.add(new HighlandFeatures.Span(Math.max(crownBase,ground+1),crownTop,p.crown.getFirst() instanceof Lobe l?l.state:p.style.leaf));
                    if(root&&p.style==Style.WINTER&&scale<=8)
                        out.add(new HighlandFeatures.Span(crownTop+1,crownTop+1,SNOW));
                }
            }
        return out;
    }

    private Plan alpinePlan(int gx,int gz){
        long key=((long)gx<<32)^(gz&0xffffffffL);
        int slot=(int)MassifTerrain.mix(key)&(alpinePlans.length()-1);
        var hit=alpinePlans.get(slot);
        if(hit!=null&&hit.key==key)return hit.tree;
        Plan result=null;
        long h=terrain.hash(gx,gz,0x43D96L);
        int x=gx*ALPINE_GRID+(int)Math.floorMod(h>>>21,13)-6,z=gz*ALPINE_GRID+(int)Math.floorMod(h>>>40,13)-6;
        var p=summits.sample(x,z);
        int y=p.ground();
        if(y<1731 && terrain.alpine.contains(x,z,y) && p.water()<=y){
            double glade=terrain.noise(x,z,87,0x39B52L);
            boolean snowy=terrain.alpine.snowInCrown(x,z,y);
            double upper=Math.clamp((y-1635)/94.0,0,1);
            double chance=(.87+.47*glade)*(1-.88*upper);
            if((h&255)<256*chance && !terrain.track(x,z,y) && (layeredWalls || soilSlope(x,z,y,4)<=14)){
                double grove=terrain.noise(x,z,104,0x5D730L)+.32*terrain.noise(x,z,41,0x7F12L);
                boolean copper=grove>(snowy?.16:-.16) && ((h>>>14)&7)<(snowy?5:7);
                var samples = layeredWalls ? treeGround.around(x, z, ALPINE_REACH) : null;
                int rootY = layeredWalls ? TreeSupport.floorNear(samples.at(x, z), y, 57) : y;
                if (!layeredWalls || rootY >= 1120 && rootY + 38 <= MassifTerrain.CEILING) {
                    var candidate = copper&&!snowy&&y<1495&&(h>>>45&7)<5
                            ? makeCopperGrove(x,rootY,z,h) : makeAlpine(copper,snowy,x,rootY,z,h,upper);
                    if (supported(candidate, ALPINE_REACH, layeredWalls ? 2 + candidate.height / 17 : 2, samples))
                        result = candidate;
                }
            }
        }
        alpinePlans.set(slot,new Entry(key,result));
        return result;
    }

    private Plan makeCopperGrove(int x,int y,int z,long h){
        var crown=new ArrayList<Shape>();
        var wood=new ArrayList<Shape>();
        var log=Style.AUTUMN.log;
        var leaf=WoodlandBlocks.larchNeedles();
        int height=20+(int)Math.floorMod(h>>>25,11);
        double turn=HighlandTerrain.signed(h,4)*Math.PI;
        double dx=Math.cos(turn),dz=Math.sin(turn);
        double cx=x+dx*3.1,cz=z+dz*3.1;
        wood.add(new Limb(x,y-2,z,cx,y+height-4,cz,2.1,1.08,log));
        crown.add(new Lobe(cx,y+height-3,cz,5.9,3.8,5.1,leaf,false));
        for(int i=0;i<5;i++){
            double a=turn+i*2.39996323;
            double vx=Math.cos(a),vz=Math.sin(a);
            double t=5.1+HighlandTerrain.signed(h,20+i)*1.6;
            double ex=cx+vx*t,ez=cz+vz*t,ey=y+height-6+HighlandTerrain.signed(h,12+i)*2.8;
            wood.add(new Limb(cx,y+height*.48,cz,ex,ey,ez,1.30,.64,axis(log,vx,vz)));
            crown.add(new Lobe(ex,ey+.70,ez,3.7,2.9,3.4,leaf,false));
        }
        return new Plan(x,y,z,height,Style.AUTUMN,List.copyOf(crown),List.copyOf(wood),List.of());
    }

    private Plan makeAlpine(boolean copper,boolean snowy,int x,int y,int z,long h,double upper){
        var crown=new ArrayList<Shape>();
        var wood=new ArrayList<Shape>();
        Style style=snowy?Style.WINTER:Style.CONIFER;
        BlockState leaf=copper?WoodlandBlocks.larchNeedles():style.leaf,log=style.log;
        double turn=HighlandTerrain.signed(h,1)*Math.PI;
        int height=20+(int)Math.floorMod(h>>>29,22)-(int)(upper*10);
        double lean=1.5+Math.abs(HighlandTerrain.signed(h,2))*2.2;
        double tx=x+Math.cos(turn)*lean,tz=z+Math.sin(turn)*lean;
        double width=5.1+height*.094+(copper?.6:0);
        wood.add(new Limb(x,y-2,z,tx,y+height-2,tz,1.35+height*.019,.65,log));
        int tiers=copper?6:7;
        for(int i=0;i<tiers;i++){
            double t=i/(double)tiers,cy=y+height*(.26+.68*t),reach=width*(1-.79*t);
            double cx=x+(tx-x)*(.26+.68*t),cz=z+(tz-z)*(.26+.68*t);
            crown.add(new Lobe(cx,cy,cz,Math.max(1.1,reach*.52),1.7,Math.max(1.1,reach*.48),leaf,snowy));
            int branches=i<4?4:3;
            for(int j=0;j<branches;j++){
                double a=turn+i*1.9+j*(Math.PI*2/branches)+HighlandTerrain.signed(h,47+i*4+j)*.31;
                double dx=Math.cos(a),dz=Math.sin(a);
                double l=reach*(.61+.28*(.5+.5*HighlandTerrain.signed(h,83+i*4+j)));
                double rx=cx+dx*l,rz=cz+dz*l,ry=cy-.65+HighlandTerrain.signed(h,109+i*4+j)*1.25;
                crown.add(new Lobe(rx,ry,rz,1.2+reach*.31,1.15+reach*.085,1.1+reach*.27,leaf,snowy));
                if(i<5)wood.add(new Limb(cx,cy+.65,cz,rx,ry,rz,.82,.52,axis(log,dx,dz)));
            }
        }
        crown.add(new Lobe(tx,y+height-2,tz,1.55,2.4,1.5,leaf,snowy));
        return new Plan(x,y,z,height,style,List.copyOf(crown),List.copyOf(wood),List.of());
    }

    private Plan make(Style s,int x,int y,int z,long h) {
        var crown=new ArrayList<Shape>();
        var wood=new ArrayList<Shape>();
        var details=new ArrayList<Shape>();
        int height=s.min+(int)Math.floorMod(h>>>18,s.max-s.min+1);
        double turn=HighlandTerrain.signed(h,1)*Math.PI;
        double lean=s==Style.EASTERN?6:s==Style.ANCIENT?4.6:s.cone?1.8:3.4;
        double mx=x+Math.cos(turn)*lean*.52,mz=z+Math.sin(turn)*lean*.52;
        double tx=x+Math.cos(turn)*lean,tz=z+Math.sin(turn)*lean;
        double bend=s==Style.EASTERN?-.23:.14;
        double bx=mx+(tz-z)*bend,bz=mz-(tx-x)*bend;
        double radius=s==Style.ANCIENT?3.5:s==Style.TROPICAL?2.45:s==Style.WINTER?1.8:2.1;
        int trunkTop=y+height-(s.cone?2:6);
        wood.add(new Limb(x,y-1,z,bx,y+height*.31,bz,radius,radius*.73,s.log));
        wood.add(new Limb(bx,y+height*.30,bz,mx,y+height*.60,mz,radius*.77,radius*.51,s.log));
        wood.add(new Limb(mx,y+height*.58,mz,tx,trunkTop,tz,radius*.56,.76,s.log));
        if(s.cone) {
            for(int i=0;i<5;i++){
                double cy=y+height*(.34+.13*i), reach=s.radius*(1-.16*i);
                double jitter=1+HighlandTerrain.signed(h,20+i)*.15;
                crown.add(new Lobe(mx+Math.cos(turn+i)*.7,cy,mz+Math.sin(turn+i)*.7,reach*jitter,2.4-i*.2,reach*.88,s.leaf,s==Style.WINTER));
                double a=turn+i*2.15, v=reach*.87;
                double lx=mx+Math.cos(a)*v,lz=mz+Math.sin(a)*v;
                wood.add(new Limb(mx,cy+.65,mz,lx,cy-.5,lz,1.0-i*.085,.61,axis(s.log,Math.cos(a),Math.sin(a))));
                crown.add(new Lobe(lx,cy-.50,lz,2.1,1.35,2.1,s.leaf,s==Style.WINTER));
            }
            crown.add(new Lobe(tx,y+height-2.7,tz,2.1,2.7,2.0,s.leaf,s==Style.WINTER));
        } else {
            double topSpread=s==Style.ANCIENT?6.7:s==Style.EASTERN?4.8:s==Style.TROPICAL?5.8:5.2;
            crown.add(new Lobe(tx,y+height-4,tz,topSpread,4,topSpread*.9,s.leaf,false));
            int limbs=s==Style.ANCIENT?7:s==Style.EASTERN?5:6;
            for(int n=0;n<limbs;n++){
                double a=turn+n*2*Math.PI/limbs+HighlandTerrain.signed(h,12+n)*.24;
                double dx=Math.cos(a),dz=Math.sin(a);
                double extension=s.radius*.64+HighlandTerrain.signed(h,20+n)*2.1;
                double yy=y+height*(.49+.048*n)+HighlandTerrain.signed(h,40+n)*2;
                double branchY=Math.min(y+height-6,yy+(s==Style.TROPICAL?7:4)+HighlandTerrain.signed(h,27+n)*2);
                double ex=mx+dx*extension,ez=mz+dz*extension;
                double jx=mx+dx*extension*.57-dz*1.1,jz=mz+dz*extension*.57+dx*1.1;
                double rad=s==Style.ANCIENT?1.6:1.04;
                wood.add(new Limb(mx,yy,mz,jx,yy+(s==Style.EASTERN?.9:2.5),jz,rad,rad*.81,axis(s.log,dx,dz)));
                wood.add(new Limb(jx,yy+1,jz,ex,branchY,ez,rad*.86,.64,axis(s.log,dx,dz)));
                crown.add(new Lobe(ex,branchY+1.15,ez,topSpread*.84,s==Style.TROPICAL?2.6:3.05,topSpread*.70,s.leaf,false));
                crown.add(new Lobe(ex+dx*2.3,branchY-.75,ez+dz*2.3,topSpread*.55,2.38,topSpread*.52,s.leaf,false));
                if(n%2==0&&(s==Style.TROPICAL||s==Style.ANCIENT)){
                    int vx=(int)Math.round(ex+dx),vz=(int)Math.round(ez+dz),vy=(int)Math.floor(branchY)-1;
                    details.add(new Fixed(vx,vz,vy-(5+n%3),vy,Blocks.VINE.defaultBlockState().setValue(VineBlock.UP,true)));
                }
            }
        }
        int roots=s==Style.ANCIENT?7:s==Style.TROPICAL?6:5;
        for(int i=0;i<roots;i++){
            double a=turn+i*2*Math.PI/roots+HighlandTerrain.signed(h,52+i)*.28;
            double dx=Math.cos(a),dz=Math.sin(a);
            double reach=radius*2.7+HighlandTerrain.signed(h,60+i)*1.5;
            double rx=x+dx*reach,rz=z+dz*reach;
            var tip=summits.sample((int)Math.round(rx),(int)Math.round(rz));
            int foot=Math.clamp(tip.ground(),y-5,y+5);
            if(tip.water()>tip.ground())foot=Math.min(foot,y-3);
            int rise=s==Style.TROPICAL?5+i%2:s==Style.ANCIENT?4:2;
            BlockState log=axis(s.log,dx,dz);
            double jx=x+dx*reach*.52+dz*.7,jz=z+dz*reach*.52-dx*.7;
            wood.add(new Limb(x,y+rise,z,jx,(y+foot)*.5+1,jz,radius*.65,1.1,log));
            wood.add(new Limb(jx,(y+foot)*.5+1,jz,rx,foot,rz,1.18,.66,log));
            if(s==Style.ANCIENT||s==Style.TROPICAL||s==Style.CONIFER) {
                int fx=(int)Math.round(rx),fz=(int)Math.round(rz);
                if(tip.water()<=tip.ground())details.add(new Fixed(fx,fz,tip.ground()+1,tip.ground()+1,
                        i%3==0&&s==Style.ANCIENT?Blocks.BROWN_MUSHROOM.defaultBlockState():MOSS));
            }
        }
        if(s==Style.ANCIENT||s==Style.CONIFER) {
            for(Direction d:Direction.Plane.HORIZONTAL){
                if((h&(1L<<d.get2DDataValue()))==0)continue;
                int lx=x+d.getStepX()*(int)Math.ceil(radius),lz=z+d.getStepZ()*(int)Math.ceil(radius);
                var lichen=Blocks.GLOW_LICHEN.defaultBlockState()
                        .setValue(MultifaceBlock.getFaceProperty(d.getOpposite()),true);
                details.add(new Fixed(lx,lz,y+2,y+3,lichen));
            }
        }
        return new Plan(x,y,z,height,s,List.copyOf(crown),List.copyOf(wood),List.copyOf(details));
    }

    private static BlockState axis(BlockState s,double dx,double dz){
        return s.setValue(RotatedPillarBlock.AXIS,Math.abs(dx)>Math.abs(dz)?Direction.Axis.X:Direction.Axis.Z);
    }

    private enum Style {
        CONIFER("conifer",23,37,8,true,Blocks.SPRUCE_LOG.defaultBlockState(),Blocks.SPRUCE_LEAVES.defaultBlockState()),
        AUTUMN("autumn",21,34,11,false,Blocks.OAK_LOG.defaultBlockState(),Blocks.OAK_LEAVES.defaultBlockState()),
        EASTERN("eastern",20,30,11,false,Blocks.CHERRY_LOG.defaultBlockState(),Blocks.CHERRY_LEAVES.defaultBlockState()),
        TROPICAL("tropical",29,40,13,false,Blocks.JUNGLE_LOG.defaultBlockState(),Blocks.JUNGLE_LEAVES.defaultBlockState()),
        WINTER("winter",21,35,7,true,Blocks.SPRUCE_LOG.defaultBlockState(),Blocks.SPRUCE_LEAVES.defaultBlockState()),
        ANCIENT("ancient",35,40,15,false,Blocks.DARK_OAK_LOG.defaultBlockState(),Blocks.DARK_OAK_LEAVES.defaultBlockState());
        final String id;
        final int min,max,radius;
        final boolean cone;
        final BlockState log,leaf;
        Style(String id,int min,int max,int radius,boolean cone,BlockState log,BlockState leaf){
            this.id=id;this.min=min;this.max=max;this.radius=radius;this.cone=cone;this.log=log;
            this.leaf=leaf.setValue(LeavesBlock.PERSISTENT,true);
        }
    }

    private record Entry(long key,Plan tree){}
    private record Plan(int x,int y,int z,int height,Style style,List<Shape> crown,List<Shape> wood,List<Shape> details){}

    @FunctionalInterface
    interface TreeGround {
        FlankFlora.Samples around(int x, int z, int radius);
    }

    private boolean supported(Plan tree, int reach, int roots, FlankFlora.Samples composed) {
        if (treeGround == null) return true;
        var samples = composed == null ? treeGround.around(tree.x, tree.z, reach) : composed;
        var base = samples.at(tree.x, tree.z);
        if (!base.floor(tree.y) || !base.clear(tree.y + 1, tree.y + tree.height + 2)
                || !layeredWalls && base.sheltered(tree.y + tree.height)) return false;
        if (layeredWalls) {
            if (!TreeSupport.platform(samples, tree.x, tree.z, tree.y, roots)) return false;
        } else {
            for (int dz = -roots; dz <= roots; dz += roots) for (int dx = -roots; dx <= roots; dx += roots) {
                if (dx == 0 && dz == 0) continue;
                var root = samples.at(tree.x + dx, tree.z + dz);
                if (!root.solid(tree.y - 2) || !root.solid(tree.y - 3) || !root.open(tree.y + 3)) return false;
            }
        }
        for (var shape : tree.wood) if (!shape.fits(samples, tree.y)) return false;
        for (var shape : tree.crown) if (!shape.fits(samples, tree.y)) return false;
        return true;
    }

    private interface Shape {
        void emit(int x, int z, int ground, long h, List<HighlandFeatures.Span> out);
        default boolean fits(FlankFlora.Samples samples, int ground) { return true; }
    }
    private record Fixed(int x,int z,int low,int high,BlockState state) implements Shape {
        public void emit(int x,int z,int ground,long h,List<HighlandFeatures.Span> out){
            if(x==this.x&&z==this.z&&high>ground)out.add(new HighlandFeatures.Span(Math.max(ground+1,low),high,state));
        }
    }
    private record Lobe(double x,double y,double z,double rx,double ry,double rz,BlockState state,boolean snow) implements Shape {
        @Override public boolean fits(FlankFlora.Samples samples, int ground) {
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                double breadth = dx != 0 && dz != 0 ? .43 : .65;
                var column = samples.at((int) Math.round(x + dx * rx * breadth), (int) Math.round(z + dz * rz * breadth));
                double span = dx == 0 && dz == 0 ? ry : ry * .72;
                if (!column.clear(Math.max(ground + 1, (int) Math.ceil(y - span)), (int) Math.floor(y + span))) return false;
            }
            return true;
        }

        public void emit(int x,int z,int ground,long h,List<HighlandFeatures.Span> out){
            double dx=(x-this.x)/rx,dz=(z-this.z)/rz;
            double f=1-dx*dx-dz*dz+.14*HighlandTerrain.signed(h,(int)y);
            if(f<=0)return;
            double d=ry*Math.sqrt(f);
            int lo=Math.max(ground+1,(int)Math.ceil(y-d)),hi=(int)Math.floor(y+d);
            if(lo>hi)return;
            out.add(new HighlandFeatures.Span(lo,hi,state));
            if(snow&&((h>>>11)&3)!=0)out.add(new HighlandFeatures.Span(hi+1,hi+1,SNOW));
        }
    }
    private record Limb(double ax,double ay,double az,double bx,double by,double bz,double r1,double r2,BlockState state) implements Shape {
        @Override public boolean fits(FlankFlora.Samples samples, int ground) {
            for (int part = 0; part <= 4; part++) {
                double t = part * .25;
                double y = ay + t * (by - ay);
                if (y <= ground + 2) continue;
                var column = samples.at((int) Math.round(ax + t * (bx - ax)), (int) Math.round(az + t * (bz - az)));
                double radius = r1 + t * (r2 - r1);
                if (!column.clear(Math.max(ground + 1, (int) Math.ceil(y - radius)), (int) Math.floor(y + radius))) return false;
            }
            return true;
        }

        public void emit(int x,int z,int g,long h,List<HighlandFeatures.Span> out){
            double rmax=Math.max(r1,r2);
            if(x<Math.min(ax,bx)-rmax||x>Math.max(ax,bx)+rmax||z<Math.min(az,bz)-rmax||z>Math.max(az,bz)+rmax)return;
            double dx=bx-ax,dy=by-ay,dz=bz-az,len=dx*dx+dy*dy+dz*dz;
            int lo=Math.max(g,(int)Math.floor(Math.min(ay,by)-rmax)),hi=(int)Math.ceil(Math.max(ay,by)+rmax),first=-1;
            for(int y=lo;y<=hi;y++){
                double t=Math.clamp(((x-ax)*dx+(y-ay)*dy+(z-az)*dz)/len,0,1);
                double px=ax+t*dx-x,py=ay+t*dy-y,pz=az+t*dz-z,r=r1+(r2-r1)*t;
                if(px*px+py*py+pz*pz<=r*r){
                    if(first<0)first=y;
                }else if(first>=0){
                    out.add(new HighlandFeatures.Span(first,y-1,state));first=-1;
                }
            }
            if(first>=0)out.add(new HighlandFeatures.Span(first,hi,state));
        }
    }
}
