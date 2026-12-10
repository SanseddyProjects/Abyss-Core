package dev.abysscore.world;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

public interface SummitDonor {
    void abyssCore$setSummitShape(Shape shape);
    interface Shape {
        void ground(int x,int z,int[] out);
        Holder<Biome> biome(int x,int z);
        io.github.pirut.chunks3.gen.SurfaceGenerator.Surface cover(io.github.pirut.chunks3.gen.SurfaceGenerator.Surface surface,int x,int z,int slope);
    }
}
