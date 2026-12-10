package dev.abysscore.world;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.block.Blocks;

/** Windswept tree with broad, individually supported fans of white flowers. */
record IslandCrown(int x, int z, int reach, List<Volume> timber, List<Volume> flowers) {
    static IslandCrown create(int x, int y, int z, int size, long seed) {
        var wood = new ArrayList<Volume>();
        var bloom = new ArrayList<Volume>();
        double wind = HighlandTerrain.signed(seed, 1) * Math.PI;
        double wx = Math.cos(wind), wz = Math.sin(wind);
        for (int h = 0; h <= size; h++) {
            double lean = .21 * h * h / size;
            double stem = 1.1 + size * .12 * (1 - .7 * h / size);
            wood.add(new Volume(x + wx * lean, y + h, z + wz * lean, stem, stem));
        }
        int branches = size >= 12 ? 6 : 4;
        for (int i = 0; i < branches; i++) {
            double direction = wind + 2 * Math.PI * i / branches + .50 * HighlandTerrain.signed(seed, 13 + i);
            double dx = Math.cos(direction), dz = Math.sin(direction);
            double length = size * (.61 + .31 * (1 + HighlandTerrain.signed(seed, 4 + i)));
            double start = y + size * (.42 + .08 * (i % 3));
            double branchX = x + wx * size * .07, branchZ = z + wz * size * .07;
            double end = y + size * (.90 + .30 * HighlandTerrain.signed(seed, 19 + i));
            int steps = (int) Math.ceil(length + Math.abs(end - start));
            for (int n = 0; n <= steps; n++) {
                double t = (double) n / steps;
                double lift = t * (end - start) - 3.8 * t * (1 - t);
                double bend = 2.4 * Math.sin(Math.PI * t);
                double stem = .8 + size * .085 * (1 - t);
                wood.add(new Volume(branchX + dx * length * t - dz * bend, start + lift,
                        branchZ + dz * length * t + dx * bend, stem, stem));
            }
            double tx = branchX + dx * length, tz = branchZ + dz * length;
            double radius = size * (.29 + .09 * (1 + HighlandTerrain.signed(seed, 30 + i)));
            bloom.add(new Volume(tx, end + 1, tz, radius, 2 + size * .12));
            bloom.add(new Volume(tx - dz * radius * .85, end + 1.9, tz + dx * radius * .85,
                    radius * .72, 1.8 + size * .08));
            bloom.add(new Volume(tx - dx * radius * .8, end + 3, tz - dz * radius * .8,
                    radius * .76, 1.7 + size * .12));
        }
        bloom.add(new Volume(x + wx * size * .23, y + size + 2, z + wz * size * .23,
                size * .46, size * .21));
        return new IslandCrown(x, z, size * 2 + 5, List.copyOf(wood), List.copyOf(bloom));
    }

    void spans(int wx, int wz, int surface, int scale, List<HighlandFeatures.Span> out) {
        if (Math.abs(wx - x) > reach || Math.abs(wz - z) > reach) return;
        for (var tuft : flowers) {
            int low = Math.max(surface + 1, tuft.lower(wx, wz));
            int high = tuft.upper(wx, wz);
            if (low <= high) out.add(new HighlandFeatures.Span(low, high, WoodlandBlocks.ivoryBlossoms()));
        }
        if (scale > 4) return;
        int bottom = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
        for (var limb : timber) {
            int low = limb.lower(wx, wz), high = limb.upper(wx, wz);
            if (low <= high) {
                bottom = Math.min(bottom, low);
                top = Math.max(top, high);
            }
        }
        bottom = Math.max(surface + 1, bottom);
        if (bottom <= top) {
            out.add(new HighlandFeatures.Span(bottom, top, Blocks.DARK_OAK_WOOD.defaultBlockState()));
        }
    }

    private record Volume(double x, double y, double z, double radius, double height) {
        private double half(int wx, int wz) {
            double dx = wx - x, dz = wz - z;
            double fill = 1 - (dx * dx + dz * dz) / (radius * radius);
            return fill > 0 ? height * Math.sqrt(fill) : -1;
        }

        int lower(int wx, int wz) {
            double h = half(wx, wz);
            return h < 0 ? Integer.MAX_VALUE : (int) Math.ceil(y - h);
        }

        int upper(int wx, int wz) {
            double h = half(wx, wz);
            return h < 0 ? Integer.MIN_VALUE : (int) Math.floor(y + h);
        }
    }
}
