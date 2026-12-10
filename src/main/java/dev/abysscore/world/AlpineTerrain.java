package dev.abysscore.world;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A regional glacial landscape, evaluated in world coordinates by both cube and far generators. */
final class AlpineTerrain {
    private static final BlockState GRASS=Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState SNOWY=GRASS.setValue(SnowyDirtBlock.SNOWY,true);
    private static final BlockState DIRT=Blocks.DIRT.defaultBlockState();
    private static final BlockState STONE=Blocks.STONE.defaultBlockState();
    private static final BlockState TUFF=Blocks.TUFF.defaultBlockState();
    private static final BlockState ANDESITE=Blocks.ANDESITE.defaultBlockState();
    private static final BlockState TALUS=Blocks.GRAVEL.defaultBlockState();
    private static final BlockState[] SNOW=new BlockState[5];
    static {
        for(int i=1;i<SNOW.length;i++) SNOW[i]=Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS,i);
    }
    private final HighlandTerrain land;

    AlpineTerrain(HighlandTerrain land){this.land=land;}

    private double region(int x,int z){return land.noise(x,z,1460,0x68DE81L)+.35*land.noise(x,z,481,0xAB13L);}

    boolean contains(int x,int z,int ground){
        if(ground<1210)return false;
        // The small plateaus get forest even where they extend beyond the mainland's alpine band.
        return ground>1690 || region(x,z)>(ground>=1375?-.24:.06) || land.coast.outcrop(x,z)>=ground-4;
    }

    int erode(int x,int z,int base,int original){
        if(base<1260 || original<1280)return original;
        double amount=smooth((base-1260)/220.0)*smooth((region(x,z)+.43)/.48);
        if(amount<.01)return original;
        // A broad glacial spine with broken, much narrower cross-ridges. Warp both
        // axes to avoid straight grooves or identical conical peaks on the horizon.
        double u=x+.64*z+104*land.noise(x,z,296,0xA731L);
        double v=z-.52*x+83*land.noise(x,z,217,0xB924L);
        double crest=Math.max(0,1-Math.abs(land.noise(u,v,198,0xC936L)));
        double spur=Math.max(0,1-Math.abs(land.noise(v,u,86,0xD735L)));
        double teeth=land.noise(x,z,39,0xFAE2L)*19+land.noise(x,z,13,0xEF21L)*7;
        double ridge=crest*crest*(.52+.48*spur)*164+spur*spur*33;
        double trough=smooth((Math.abs(land.noise(u,v,248,0xE312L))-.23)/.48);
        double jagged=(ridge - 46 - trough*51 + teeth*(.35+.65*crest))*amount;
        return Math.min(MassifTerrain.CEILING-42,(int)Math.round(original+jagged));
    }

    int snowLine(int x,int z){
        return 1570+(int)Math.round(76*land.noise(x,z,680,0x9812L)+30*land.noise(x,z,68,0x1C82L));
    }

    boolean snowInCrown(int x,int z,int y){
        return y>=snowLine(x,z)-42 && land.noise(x,z,105,0xF0175L)>-.72;
    }

    Cap cap(int x,int z,int y,int grade){
        double pockets=land.noise(x,z,22,0x7723L)+.25*land.noise(x,z,7,0x9921L);
        double frost=(y-snowLine(x,z))/42.0+pockets*.83;
        // Snow settles on ledges and meadows, not on the steep exposed cliff.
        boolean soil=grade<=4 && (frost<.9 || grade<=2 && pockets>.06);
        int snow=grade<=5 && frost>0 ? 1+Math.min(3,(int)(frost*1.35)) : 0;
        BlockState rock=rock(x,y,z,pockets);
        return new Cap(soil?(snow==0?GRASS:SNOWY):rock,soil?DIRT:rock,SNOW[snow]);
    }

    private BlockState rock(int x,int y,int z,double pockets){
        double strata=Math.sin((y+land.noise(x,z,87,0x4AF8L)*18)/8.5);
        if(pockets>.46 && strata<-.1)return TALUS;
        if(strata+.54*pockets>.40)return ANDESITE;
        if(strata+.54*pockets<-.44)return TUFF;
        return STONE;
    }

    private static double smooth(double t){t=Math.clamp(t,0,1);return t*t*(3-2*t);}
    record Cap(BlockState top,BlockState under,BlockState snow){}
}
