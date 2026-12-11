package dev.abysscore.world;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import io.github.pirut.chunks3.gen.SurfaceGenerator.Tree;

public interface SummitDonor {
    void abyssCore$setSummitShape(Shape shape);
    boolean abyssCore$allowsTree(int x, int y, int z, Tree kind);
    interface Shape {
        void ground(int x,int z,int[] out);
        Holder<Biome> biome(int x,int z);
        io.github.pirut.chunks3.gen.SurfaceGenerator.Surface cover(io.github.pirut.chunks3.gen.SurfaceGenerator.Surface surface,int x,int z,int slope);
        boolean treeFits(int x, int y, int z, Tree kind);
    }
}
