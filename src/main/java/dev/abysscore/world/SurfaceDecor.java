package dev.abysscore.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.IntBinaryOperator;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Each cube paints only its owned slice of a seed-stable surface plan. */
final class SurfaceDecor {
    private static final BlockState SHORT = Blocks.SHORT_GRASS.defaultBlockState();
    private static final BlockState LOW = Blocks.TALL_GRASS.defaultBlockState();
    private static final BlockState HIGH = LOW.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER);
    private static final BlockState FERN = Blocks.FERN.defaultBlockState();
    private static final BlockState[] FLOWERS = {
        Blocks.AZURE_BLUET.defaultBlockState(), Blocks.OXEYE_DAISY.defaultBlockState(),
        Blocks.CORNFLOWER.defaultBlockState(), Blocks.DANDELION.defaultBlockState()
    };
    private static final BlockState[] BRICKS = {
        Blocks.STONE_BRICKS.defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState(),
        Blocks.MOSSY_STONE_BRICKS.defaultBlockState(), Blocks.CRACKED_STONE_BRICKS.defaultBlockState(),
        Blocks.ANDESITE.defaultBlockState()
    };
    private static final int GRID = 960;
    private static final int REGION_CACHE = 128;
    private final long seed;
    private final IntBinaryOperator height;
    private final AtomicReferenceArray<Region> regions = new AtomicReferenceArray<>(REGION_CACHE);

    SurfaceDecor(long seed, IntBinaryOperator height) {
        this.seed = seed;
        this.height = height;
    }

    List<Piece> column(int cx, int cz, int[] tops, boolean[] grass, int highest) {
        if (highest < 0) return List.of();
        int x0 = cx << 4, z0 = cz << 4;
        List<Piece> out = new ArrayList<>();
        // GRID is divisible by 16 and each footprint sits strictly inside its region.
        Ruin ruin = ruinAt(x0, z0);
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int wx = x0 + x, wz = z0 + z, i = (z << 4) + x, y = tops[i];
            if (ruin != null && ruin.contains(wx, wz)) {
                for (int wy = y; wy <= ruin.base() + 8; wy++) {
                    BlockState state = ruinBlock(ruin, wx, wy, wz, y);
                    if (state != null) out.add(new Piece(x, wy, z, state));
                }
                continue;
            }
            if (!grass[i] || y < 300 || y >= MassifTerrain.CEILING - 1) continue;
            double meadow = meadow(wx, wz);
            long h = hash(wx, wz, 0xC100L);
            if ((h & 255) >= 12 + 158 * meadow * meadow) continue;
            long which = (h >>> 8) & 63;
            if (which < 7 && meadow > 0.48) {
                out.add(new Piece(x, y + 1, z, LOW));
                out.add(new Piece(x, y + 2, z, HIGH));
            } else {
                BlockState state = which >= 57 && meadow > 0.52
                        ? FLOWERS[(int) (hash(Math.floorDiv(wx, 26), Math.floorDiv(wz, 26), 0xF111L) & 3)]
                        : which < 13 ? FERN : SHORT;
                out.add(new Piece(x, y + 1, z, state));
            }
        }
        return out.isEmpty() ? List.of() : List.copyOf(out);
    }

    // Broad meadow patches interspersed with bare grass-block turf.
    private double meadow(int x, int z) {
        int cx = Math.floorDiv(x, 42), cz = Math.floorDiv(z, 42);
        double u = smooth(Math.floorMod(x, 42) / 42.0), v = smooth(Math.floorMod(z, 42) / 42.0);
        return (1-v) * ((1-u)*noise(cx,cz) + u*noise(cx+1,cz))
                + v * ((1-u)*noise(cx,cz+1) + u*noise(cx+1,cz+1));
    }
    private static double smooth(double t) { return t*t*(3-2*t); }
    private double noise(int x, int z) { return (hash(x,z,0xF27BL) >>> 40) * 0x1.0p-24; }
    private long hash(int x, int z, long salt) {
        return MassifTerrain.mix(seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL) ^ salt);
    }

    Ruin ruinAt(int x, int z) {
        int rx = Math.floorDiv(x, GRID), rz = Math.floorDiv(z, GRID);
        long key = ((long) rx << 32) | (rz & 0xFFFFFFFFL);
        int slot = (int) MassifTerrain.mix(key) & (REGION_CACHE - 1);
        Region cached = regions.get(slot);
        if (cached != null && cached.key() == key) return cached.ruin();
        long h = hash(rx, rz, 0xB34C9L);
        Ruin found = null;
        if ((h & 3) != 0) {
            for (int attempt = 0; attempt < 8; attempt++) {
                long k = MassifTerrain.mix(h + attempt * 0x9E3779B97F4A7C15L);
                int ax = rx * GRID + 48 + (int) Long.remainderUnsigned(k, GRID - 96);
                int az = rz * GRID + 48 + (int) Long.remainderUnsigned(k >>> 22, GRID - 96);
                int lo = height.applyAsInt(ax, az), hi = lo;
                if (lo < 1040 || lo + 12 > MassifTerrain.CEILING) continue;
                for (int dz = -5; dz <= 5 && hi - lo <= 3; dz++) for (int dx = -5; dx <= 5; dx++) {
                    int y = height.applyAsInt(ax + dx, az + dz);
                    lo = Math.min(lo, y);
                    hi = Math.max(hi, y);
                    if (hi - lo > 3) break;
                }
                if (hi - lo > 3) continue;
                found = new Ruin(ax, hi + 1, az, (int) (k >>> 60 & 3), (k >>> 59 & 1) == 0);
                break;
            }
        }
        regions.set(slot, new Region(key, found));
        return found;
    }

    BlockState ruinBlock(Ruin r, int x, int y, int z, int terrainY) {
        int dx = x - r.x(), dz = z - r.z(), dy = y - r.base();
        int u = switch (r.turn()) { case 0 -> dx; case 1 -> dz; case 2 -> -dx; default -> -dz; };
        int v = switch (r.turn()) { case 0 -> dz; case 1 -> -dx; case 2 -> -dz; default -> dx; };
        int radius = Math.max(Math.abs(u), Math.abs(v));
        long wear = hash(x,z, (dy + 40L) * 0x9835L);
        if (radius > 5 || y < terrainY) return null;
        if (dy <= 0) {
            if (radius <= 4 && (radius < 4 || (hash(x,z,0x561L) & 7) != 0))
                return dy == 0 ? BRICKS[(int)(wear & 3)] : BRICKS[1];
            if (dy == 0 && radius == 5 && (wear & 15) == 0)
                return Blocks.COBBLESTONE_SLAB.defaultBlockState();
            return null;
        }
        int limit = 0;
        if (r.watchtower()) {
            if (u == -3 && Math.abs(v) <= 3) limit = v <= 0 ? 7 : 3;
            if (v == -3 && Math.abs(u) <= 3) limit = Math.max(limit, u < 1 ? 6 : 3);
            if (u == 3 && Math.abs(v) <= 3) limit = Math.max(limit, v < -1 ? 4 : 2);
            if (v == 3 && Math.abs(u) <= 3 && Math.abs(u) > 1) limit = Math.max(limit, 3);
            if (dy >= 3 && dy <= 4 && ((u == -3 && v == 0) || (v == -3 && u == 0))) return null;
        } else {
            // Collapsed gate: two piers, a broken lintel, and shorter rear remnants.
            if (Math.abs(u) >= 2 && Math.abs(u) <= 3 && Math.abs(v) <= 1) limit = u < 0 ? 6 : 5;
            if (v == 0 && Math.abs(u) <= 1 && dy == 5 && u != 1) return BRICKS[3];
            if (v == -3 && (u == -3 || u == -2 || u == 3)) limit = 2 + (u < 0 ? 2 : 0);
        }
        if (dy > limit || (dy == limit && dy > 2 && (wear & 7) == 0)) return null;
        return BRICKS[(int)(wear & 3)];
    }

    record Piece(int x, int y, int z, BlockState state) {}
    record Ruin(int x, int base, int z, int turn, boolean watchtower) {
        boolean contains(int x, int z) { return Math.abs(x - this.x) <= 5 && Math.abs(z - this.z) <= 5; }
    }
    private record Region(long key, Ruin ruin) {}
}
