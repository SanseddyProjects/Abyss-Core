package dev.abysscore.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Plans rooted spans and ruined gateways on the same relief used by the cubic generator. */
final class MassifLandmarks {
    private static final int CELL = CoastTerrain.CELL;
    // Maximum cell-to-stack offset, including the branch width.
    private static final int REACH = 8400;
    private static final int ROOT_STEP = 3;
    private static final double ROOT_MARGIN = 40;
    private static final BlockState BARK = Blocks.MANGROVE_WOOD.defaultBlockState();
    private static final BlockState RED = Blocks.STRIPPED_MANGROVE_WOOD.defaultBlockState();
    private static final BlockState SHADE = Blocks.CRIMSON_HYPHAE.defaultBlockState();
    private static final BlockState[] MASONRY = {
            Blocks.TUFF_BRICKS.defaultBlockState(), Blocks.STONE_BRICKS.defaultBlockState(),
            Blocks.MOSSY_STONE_BRICKS.defaultBlockState(), Blocks.CRACKED_STONE_BRICKS.defaultBlockState()
    };

    private final HighlandTerrain land;
    private final VanillaSummits summits;
    private final AtomicReferenceArray<Region> regions = new AtomicReferenceArray<>(256);

    MassifLandmarks(HighlandTerrain land, VanillaSummits summits) {
        this.land = land;
        this.summits = summits;
    }

    Plan intersecting(int minX, int minZ, int width) {
        int maxX = minX + width - 1, maxZ = minZ + width - 1;
        List<Root> roots = new ArrayList<>();
        List<Gate> gates = new ArrayList<>();
        for (int rz = -Math.floorDiv(REACH - minZ, CELL); rz <= Math.floorDiv(maxZ + REACH, CELL); rz++) {
            for (int rx = -Math.floorDiv(REACH - minX, CELL); rx <= Math.floorDiv(maxX + REACH, CELL); rx++) {
                var plan = region(rx, rz);
                for (var root : plan.roots()) {
                    if (Math.max(root.x(), root.endX()) + ROOT_MARGIN >= minX
                            && Math.min(root.x(), root.endX()) - ROOT_MARGIN <= maxX
                            && Math.max(root.z(), root.endZ()) + ROOT_MARGIN >= minZ
                            && Math.min(root.z(), root.endZ()) - ROOT_MARGIN <= maxZ) roots.add(root);
                }
                for (var gate : plan.gates()) {
                    if (gate.x() + gate.width() >= minX && gate.x() - gate.width() <= maxX
                            && gate.z() + gate.width() >= minZ && gate.z() - gate.width() <= maxZ) gates.add(gate);
                }
            }
        }
        return roots.isEmpty() && gates.isEmpty() ? Plan.EMPTY : new Plan(List.copyOf(roots), List.copyOf(gates));
    }

    private Plan region(int rx, int rz) {
        long key = ((long) rx << 32) | (rz & 0xFFFFFFFFL);
        int slot = (int) MassifTerrain.mix(key) & (regions.length() - 1);
        Region cached = regions.get(slot);
        if (cached != null && cached.key() == key) return cached.plan();
        var coast = land.coast;
        var main = coast.centre(rx, rz);
        List<Root> roots = new ArrayList<>();
        List<Gate> gates = new ArrayList<>();
        if (main != null) {
            var islands = coast.stackCenters(rx, rz);
            long bits = land.hash(rx, rz, 0xA6B90CL);
            var crown = gateway(main, bits, true);
            if (crown != null) gates.add(crown);
            for (int i = 0; i < islands.size(); i++) {
                var island = islands.get(i);
                long branch = MassifTerrain.mix(bits + i * 0x9E3779B97F4A7C15L);
                addRoots(roots, island, main, branch);
                if (i > 0) addRoots(roots, island, islands.get(i - 1), ~branch);
                if ((branch & 3) == 0) {
                    var gate = gateway(island, branch, false);
                    if (gate != null) gates.add(gate);
                }
            }
        }
        var plan = new Plan(List.copyOf(roots), List.copyOf(gates));
        regions.set(slot, new Region(key, plan));
        return plan;
    }

    private void addRoots(List<Root> roots, CoastTerrain.Centre island, CoastTerrain.Centre other, long bits) {
        double dx = other.x() - island.x(), dz = other.z() - island.z();
        double distance = Math.hypot(dx, dz);
        if (distance < 220 || distance > 4600) return;
        dx /= distance;
        dz /= distance;
        for (int y = Math.min(1390, (int) island.peak() - 32); y >= 1110; y -= 42) {
            int lastRock = 0, exit = -1;
            for (int d = 0; d <= distance; d += 8) {
                int height = relief(island.x() + dx * d, island.z() + dz * d);
                if (height >= y + 14) {
                    if (exit >= 0) {
                        int gap = d - exit;
                        if (gap >= 56 && gap <= 620) {
                            double x = island.x() + dx * (exit - 22);
                            double z = island.z() + dz * (exit - 22);
                            double length = gap + 44;
                            if (open(x, z, dx, dz, length, y)) {
                                roots.add(new Root(x, z, dx, dz, length, y, bits));
                                return;
                            }
                        }
                        exit = -1;
                    }
                    lastRock = d;
                } else if (exit < 0 && lastRock == d - 8 && d >= 32) {
                    exit = lastRock;
                }
                // Skip disconnected low ground before trying another contour.
                if (exit >= 0 && d - exit > 620) break;
            }
        }
    }

    private boolean open(double x, double z, double dx, double dz, double length, int y) {
        if (ground(x, z) < y + 14 || ground(x + dx * length, z + dz * length) < y + 14) return false;
        int clear = 0;
        for (int i = 2; i < 10; i++) {
            double t = i / 12.0;
            if (relief(x + dx * length * t, z + dz * length * t) < y - 64) clear++;
        }
        return clear >= 5;
    }

    private Gate gateway(CoastTerrain.Centre center, long bits, boolean crown) {
        int width = crown ? 11 : 7;
        int[] offsets = {-width, 0, width};
        Gate best = null;
        int bestScore = Integer.MIN_VALUE;
        for (int attempt = 0; attempt < (crown ? 90 : 22); attempt++) {
            long sample = MassifTerrain.mix(bits + attempt * 0xD1B54A32D192ED03L);
            int distance = crown ? 590 : 96;
            int x = (int) Math.round(center.x() + HighlandTerrain.signed(sample, 1) * distance);
            int z = (int) Math.round(center.z() + HighlandTerrain.signed(sample, 2) * distance);
            int y = ground(x, z);
            if (y < (crown ? 1450 : 1210) || y + 38 > MassifTerrain.CEILING) continue;
            int hi = y, lo = y;
            boolean dry = true;
            for (int oz : offsets) for (int ox : offsets) {
                var p = summits.sample(x + ox, z + oz);
                hi = Math.max(hi, p.ground());
                lo = Math.min(lo, p.ground());
                dry &= p.water() <= p.ground() && !land.track(x + ox, z + oz, p.ground());
            }
            int score = hi - 5 * (hi - lo);
            if (dry && hi - lo <= 12 && score > bestScore) {
                bestScore = score;
                best = new Gate(x, hi + 1, z, width, (sample & 1) != 0, sample);
            }
        }
        return best;
    }

    private int relief(double x, double z) {
        return land.relief((int) Math.round(x), (int) Math.round(z));
    }

    private int ground(double x, double z) {
        return summits.height((int) Math.round(x), (int) Math.round(z));
    }

    record Plan(List<Root> roots, List<Gate> gates) {
        static final Plan EMPTY = new Plan(List.of(), List.of());

        List<HighlandFeatures.Span> spans(int x, int z, int ground, int scale) {
            if (this == EMPTY) return List.of();
            List<HighlandFeatures.Span> spans = new ArrayList<>();
            for (var root : roots) root.at(x, z, ground, scale, spans);
            if (scale <= 8) for (var gate : gates) gate.at(x, z, ground, spans);
            return spans;
        }
    }

    record Root(double x, double z, double dx, double dz, double length, int y, long bits) {
        double endX() { return x + dx * length; }
        double endZ() { return z + dz * length; }

        void at(int wx, int wz, int ground, int scale, List<HighlandFeatures.Span> out) {
            double rx = wx - x, rz = wz - z;
            double along = rx * dx + rz * dz, across = -rx * dz + rz * dx;
            if (Math.abs(across) > ROOT_MARGIN || along < -ROOT_MARGIN || along > length + ROOT_MARGIN
                    || ground > y + 18) return;
            // Each strand is a swept chain of overlapping volumes. Its ends are buried in the cliffs.
            strand(along, across, ground, scale, out, 0, 1, 0, 28, 8.3, 0, BARK);
            strand(along, across, ground, scale, out, .04, .94, 10, 48, 4.7, 0, SHADE);
            strand(along, across, ground, scale, out, .08, .98, -9, 15, 4.5, 0, RED);
            if (scale <= 4) {
                double branch = .32 + (bits >>> 24 & 7) * .023;
                strand(along, across, ground, scale, out, .15, branch, -17, 58, 3.8, 77, SHADE);
                strand(along, across, ground, scale, out, branch, branch + .09, 14, 19, 2.6, -57, RED);
                strand(along, across, ground, scale, out, .68, .93, 18, 63, 3.4, -88, BARK);
                strand(along, across, ground, scale, out, .77, .87, -12, 29, 2.4, 66, SHADE);
            }
        }

        private void strand(double along, double across, int ground, int scale, List<HighlandFeatures.Span> out,
                            double from, double to, double bow, double dip, double thickness, double tipDrop,
                            BlockState material) {
            double start = length * from, end = length * to;
            if (along < start - 12 || along > end + 12) return;
            int count = (int) Math.ceil((end - start) / ROOT_STEP + Math.abs(tipDrop) * 1.6);
            double step = (end - start) / count;
            double coarseRadius = scale * (tipDrop == 0 ? .53 : .88);
            double radius = Math.max(thickness + 2.5, coarseRadius);
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            double phase = (bits & 255) * (Math.PI / 128);
            for (int n = Math.max(0, (int) Math.ceil((along - radius - start) / step));
                 n <= Math.min(count, (int) Math.floor((along + radius - start) / step)); n++) {
                double d = start + n * step, t = d / length, u = (double) n / count;
                double arch = 4 * t * (1 - t);
                double wave = (Math.sin(t * 9 + phase) * 9 + Math.sin(t * 20 + phase) * 3) * arch;
                double bend = wave + bow * Math.sin(u * Math.PI) + Math.sin(17 * t + phase) * 2;
                double taper = Math.sin(Math.PI * u);
                double tip = tipDrop < 0 ? 1 - u : u;
                double r = tipDrop == 0 ? thickness * (.48 + .52 * taper) + 2.2 * (1 - arch)
                        : 1 + thickness * (1 - tip);
                int cy = (int) Math.round(y - (28 + (dip - 28) * taper) * arch
                        + Math.cos(t * 15 + phase) * 12 * arch - Math.abs(tipDrop) * tip * tip);
                double horizontal = Math.max(r, coarseRadius);
                double side = across - bend;
                double d2 = ((along - d) * (along - d) + side * side) / (horizontal * horizontal);
                if (d2 > 1) continue;
                double vertical = Math.max(r * 1.16, coarseRadius) * Math.sqrt(1 - d2);
                low = Math.min(low, (int) Math.ceil(cy - vertical));
                high = Math.max(high, (int) Math.floor(cy + vertical));
            }
            low = Math.max(ground + 1, low);
            if (low <= high) out.add(new HighlandFeatures.Span(low, high, material));
        }
    }

    record Gate(int x, int y, int z, int width, boolean turned, long bits) {
        void at(int wx, int wz, int ground, List<HighlandFeatures.Span> out) {
            int u = turned ? wz - z : wx - x, v = turned ? wx - x : wz - z;
            if (Math.abs(u) > width || Math.abs(v) > width || ground > y + 2 || ground < y - 16) return;
            int a = Math.abs(u), b = Math.abs(v);
            long wear = MassifTerrain.mix(bits ^ (wx * 0x9E3779B97F4A7C15L) ^ (wz * 0xD1B54A32D192ED03L));
            int pier = width - 3;
            if (a <= pier + 1 && b <= 3) {
                add(out, Math.max(ground + 1, y + 1), y + 2 * pier + 3, Blocks.AIR.defaultBlockState());
            }
            if (a <= pier + 1 && b <= 3 && (a < pier || b < 3 || (wear & 3) != 0)) {
                int base = u == 0 && b > 1 ? y - 1 : y;
                add(out, ground + 1, base, MASONRY[(int) (wear & 3)]);
            }
            if (a == 0 && b == 0) add(out, ground + 1, y + 1, MASONRY[1]);
            if (a >= pier - 1 && a <= pier + 1 && b <= 1) {
                add(out, y + 1, y + pier + 1, MASONRY[(int) (wear >>> 2 & 3)]);
            }
            if (a <= pier + 1 && b <= 1) {
                int inner = arcHeight(pier - 1, a);
                int outer = arcHeight(pier + (b == 0 ? 2 : 1), a);
                add(out, y + pier + inner, y + pier + outer, MASONRY[(int) (wear >>> 4 & 3)]);
            }
            // Short, broken returns flank the gate. The open nave stays clear.
            if (a >= pier && b >= 3 && b <= width - 1 && (wear & 3) != 0) {
                int top = y + 1 + (int) (wear >>> 6 & (v > 0 ? 3 : 1));
                add(out, ground + 1, top, MASONRY[(int) (wear >>> 8 & 3)]);
            }
        }

        private static int arcHeight(int radius, int x) {
            return (int) Math.round(Math.sqrt(Math.max(0, radius * radius - x * x)));
        }

        private static void add(List<HighlandFeatures.Span> out, int low, int high, BlockState material) {
            if (low <= high) out.add(new HighlandFeatures.Span(low, high, material));
        }
    }

    private record Region(long key, Plan plan) {}
}
