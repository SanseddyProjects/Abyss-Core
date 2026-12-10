package dev.abysscore.world;

import java.util.function.IntBinaryOperator;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Cliffs by Thwonn, adapted from a top-layer feature to cubic surface columns. */
final class StonyCliffs {
    static final int DEPTH = 5;
    private static final int[] DX = {1, 0, -1, 0};
    private static final int[] DZ = {0, 1, 0, -1};

    private StonyCliffs() {}

    /**
     * The upstream air test samples one block below the soil cap. At coarser LODs,
     * scale the height difference so an ordinary slope does not turn into a cliff.
     */
    static boolean exposed(int x, int z, int y, int step, IntBinaryOperator solidY, IntBinaryOperator dryY) {
        int below = y - step;
        for (int i = 0; i < DX.length; i++) {
            int sx = x + DX[i] * step, sz = z + DZ[i] * step;
            int height = solidY.applyAsInt(sx, sz);
            if (height < below) return true;
            if (height < y || (long) height > (long) y + 3L * step || dryY.applyAsInt(sx, sz) != height) continue;
            if (solidY.applyAsInt(sx - DZ[i] * step, sz + DX[i] * step) < below
                    || solidY.applyAsInt(sx + DZ[i] * step, sz - DX[i] * step) < below) return true;
        }
        return false;
    }

    static BlockState replace(BlockState state, int depth, boolean soilCap) {
        if (depth >= 0 && depth < DEPTH && state.is(BlockTags.DIRT)) return Blocks.STONE.defaultBlockState();
        if (soilCap && (depth == -1 && cover(state) || depth == -2 && state.getBlock() instanceof DoublePlantBlock))
            return Blocks.AIR.defaultBlockState();
        return state;
    }

    private static boolean cover(BlockState state) {
        return state.is(BlockTags.FLOWERS) || state.getBlock() instanceof DoublePlantBlock
                || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.DEAD_BUSH);
    }
}
