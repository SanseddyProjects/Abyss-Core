package dev.abysscore.world;

import java.util.Arrays;

/** Connected rooting ground and free space measured on the composed rock. */
final class TreeSupport {
    private static final int MISSING = Integer.MIN_VALUE;

    private TreeSupport() {}

    static int floorNear(FlankFlora.Sample column, int y, int tolerance) {
        if (column.volume() != null) {
            int best = MISSING;
            long distance = tolerance + 1L;
            for (var run : column.volume().runs()) {
                int floor = run.end() - 1;
                long offset = Math.abs((long) floor - y);
                if (offset > tolerance || offset > distance || offset == distance && floor < best
                        || !column.floor(floor)) continue;
                best = floor;
                distance = offset;
            }
            return best;
        }
        if (column.field() == null && column.hall() == null) {
            int height = column.ground();
            return Math.abs(height - y) <= tolerance && column.floor(height) ? height : MISSING;
        }
        for (int d = 0; d <= tolerance; d++) {
            if (column.floor(y + d)) return y + d;
            if (d != 0 && column.floor(y - d)) return y - d;
        }
        return MISSING;
    }

    static boolean platform(FlankFlora.Samples samples, int x, int z, int y, int roots) {
        if (!samples.at(x, z).floor(y)) return false;
        int reach = roots + 1, width = 2 * reach + 1, center = reach * (width + 1);
        int[] ground = new int[width * width];
        Arrays.fill(ground, MISSING);
        for (int dz = -reach; dz <= reach; dz++) for (int dx = -reach; dx <= reach; dx++) {
            int distance = dx * dx + dz * dz;
            if (distance > reach * reach) continue;
            var sample = samples.at(x + dx, z + dz);
            int floor = floorNear(sample, y, roots);
            if (floor != MISSING && sample.solid(floor - 2)) ground[center + dz * width + dx] = floor;
            else if (distance <= roots * roots) return false;
        }
        // A rooted disk must be reachable over adjacent soil surfaces, including on gentle slopes.
        int[] frontier = new int[ground.length];
        boolean[] seen = new boolean[ground.length];
        frontier[0] = center;
        seen[center] = true;
        int size = 1, bottom = y, top = y;
        for (int k = 0; k < size; k++) {
            int i = frontier[k], row = i / width, col = i % width;
            if (col > 0) size = connect(ground, seen, frontier, size, i, i - 1);
            if (col < width - 1) size = connect(ground, seen, frontier, size, i, i + 1);
            if (row > 0) size = connect(ground, seen, frontier, size, i, i - width);
            if (row < width - 1) size = connect(ground, seen, frontier, size, i, i + width);
            bottom = Math.min(bottom, ground[i]);
            top = Math.max(top, ground[i]);
        }
        if (top - bottom > roots + 1) return false;
        int skirt = 0, connected = 0;
        for (int dz = -reach; dz <= reach; dz++) for (int dx = -reach; dx <= reach; dx++) {
            int distance = dx * dx + dz * dz;
            if (distance > reach * reach) continue;
            boolean joined = seen[center + dz * width + dx];
            if (distance <= roots * roots && !joined) return false;
            if (distance > roots * roots) {
                skirt++;
                if (joined) connected++;
            }
        }
        return connected * 4 >= skirt * 3;
    }

    private static int connect(int[] ground, boolean[] seen, int[] frontier, int size, int from, int to) {
        if (seen[to] || ground[to] == MISSING || Math.abs(ground[from] - ground[to]) > 1) return size;
        seen[to] = true;
        frontier[size] = to;
        return size + 1;
    }

    static boolean crown(FlankFlora.Samples samples, int x, int z, int y, int height, int spread) {
        if (!samples.at(x, z).clear(y + 1, y + height)) return false;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            if (dx == 0 && dz == 0) continue;
            int distance = dx == 0 || dz == 0 ? spread : Math.max(1, spread * 2 / 3);
            if (!samples.at(x + dx * distance, z + dz * distance).clear(y + height / 3, y + height)) return false;
        }
        return true;
    }
}
