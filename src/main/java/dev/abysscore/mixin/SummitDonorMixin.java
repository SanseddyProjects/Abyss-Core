package dev.abysscore.mixin;

import dev.abysscore.world.SummitDonor;
import io.github.pirut.chunks3.gen.OverworldGenerator;
import io.github.pirut.chunks3.gen.SurfaceGenerator.Surface;
import io.github.pirut.chunks3.gen.SurfaceGenerator.Tree;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only the dedicated summon-top donor gets replaced height. Ordinary Chunks3 stays stock. */
@Mixin(value=OverworldGenerator.class, remap=false)
abstract class SummitDonorMixin implements SummitDonor {
    @Unique private Shape abyssCore$shape;
    @Override public void abyssCore$setSummitShape(Shape shape){abyssCore$shape=shape;}
    @Override public boolean abyssCore$allowsTree(int x, int y, int z, Tree kind) {
        return abyssCore$shape == null || abyssCore$shape.treeFits(x, y, z, kind);
    }

    @Inject(method="ground(II[I)V",at=@At("HEAD"),cancellable=true)
    private void abyssCore$ground(int x,int z,int[] out,CallbackInfo c){
        if(abyssCore$shape==null)return;
        abyssCore$shape.ground(x,z,out);c.cancel();
    }
    @Inject(method={"farGround(III[I)V","previewGround(III[I)V"},at=@At("HEAD"),cancellable=true)
    private void abyssCore$far(int level,int x,int z,int[] out,CallbackInfo c){
        abyssCore$ground(x,z,out,c);
    }
    @Inject(method="land",at=@At("RETURN"),cancellable=true)
    private void abyssCore$cover(Holder<Biome> biome,int x,int z,int y,int slope,boolean dominant,CallbackInfoReturnable<Surface> c){
        if(abyssCore$shape==null)return;
        Surface previous=c.getReturnValue();
        Surface cover=abyssCore$shape.cover(previous,x,z,slope);
        if(cover!=previous)c.setReturnValue(cover);
    }

    @Inject(method={"biome(IIII)Lnet/minecraft/core/Holder;","farBiome(IIII)Lnet/minecraft/core/Holder;"},at=@At("HEAD"),cancellable=true)
    private void abyssCore$climate(int x,int z,int ground,int water,CallbackInfoReturnable<Holder<Biome>> c){
        if(abyssCore$shape!=null)c.setReturnValue(abyssCore$shape.biome(x,z));
    }
}
