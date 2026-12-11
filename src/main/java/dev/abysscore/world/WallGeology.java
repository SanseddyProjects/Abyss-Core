package dev.abysscore.world;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Reconstructs the solid flank from successive, laterally continuous rock sections. */
final class WallGeology {
    private static final int BED = 256, FACIES = 440, MAX_OFFSET = 206;
    private static final int NICHE_CELL = 91, NICHE_REACH = 132;
    private static final double[] LEVELS = {0, .13, .27, .44, .60, .74, .82, .91, 1};
    private static final Section[] SECTIONS = Section.values();
    private static final FlankGeology.Plan WALL = new FlankGeology.Plan(new FlankGeology.Volume[0],
            Integer.MAX_VALUE, Integer.MIN_VALUE);

    private final HighlandTerrain land;
    private final VanillaSummits summits;
    private final VolumeGeology volume;
    private final boolean weathered;
    private final boolean naturalized;
    private final boolean structured;
    private final AtomicReferenceArray<ColumnEntry> columns = new AtomicReferenceArray<>(32768);
    private final AtomicReferenceArray<NicheEntry> niches = new AtomicReferenceArray<>(2048);

    WallGeology(HighlandTerrain land, VanillaSummits summits, boolean independent, boolean weathered,
                boolean naturalized, boolean structured) {
        this.land = land;
        this.summits = summits;
        this.weathered = weathered;
        this.naturalized = naturalized;
        this.structured = structured;
        volume = independent ? new VolumeGeology(land, weathered, naturalized, structured) : null;
    }

    FlankGeology.Plan plan(int x0, int z0, int x1, int z1, int step) {
        if (step > Niche.MAX_STEP) return WALL;
        var cuts = new ArrayList<FlankGeology.Volume>();
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int cz = Math.floorDiv(z0 - NICHE_REACH, NICHE_CELL); cz <= Math.floorDiv(z1 + NICHE_REACH, NICHE_CELL); cz++) {
            for (int cx = Math.floorDiv(x0 - NICHE_REACH, NICHE_CELL); cx <= Math.floorDiv(x1 + NICHE_REACH, NICHE_CELL); cx++) {
                var niche = niche(cx, cz);
                if (niche == null || step > niche.resolution() || !niche.intersects(x0, z0, x1, z1)) continue;
                cuts.add(niche);
                low = Math.min(low, niche.low());
                high = Math.max(high, niche.high());
            }
        }
        return cuts.isEmpty() ? WALL : new FlankGeology.Plan(cuts.toArray(FlankGeology.Volume[]::new), low, high);
    }

    Column column(int x, int z, VanillaSummits.Profile surface) {
        int ground = surface.ground();
        if ((volume == null && ground <= MassifTerrain.FLOOR + MAX_OFFSET)
                || surface.riverBank() || surface.water() > ground) return null;
        long key = key(x, z);
        int slot = slot(key, columns.length());
        var hit = columns.get(slot);
        if (hit != null && hit.key == key) return hit.column;
        Column wall = volume == null ? reconstruct(x, z, ground) : volume.column(x, z, surface);
        columns.set(slot, new ColumnEntry(key, wall));
        return wall;
    }

    private Column reconstruct(int x, int z, int ground) {
        double region = land.noise(x, z, 740, 0xE62D172L) + .23 * land.noise(x, z, 320, 0xEA11L);
        if (region < -.28) return null;
        int west = land.baseRelief(x - 64, z), east = land.baseRelief(x + 64, z);
        int north = land.baseRelief(x, z - 64), south = land.baseRelief(x, z + 64);
        double dx = west - east, dz = north - south;
        double fall = Math.hypot(dx, dz);
        double grade = fall / 128;
        int outside = Math.min(Math.min(west, east), Math.min(north, south));
        double strength = smooth((region + .28) / .32) * smooth((grade - .17) / .27)
                * smooth((ground - outside - 14) / 36.0);
        if (strength < .025) return null;
        int foot = land.baseRelief(x + (int) Math.round(dx * 218 / fall), z + (int) Math.round(dz * 218 / fall));
        strength *= smooth((ground - foot - 50) / 100.0);
        if (strength < .025) return null;

        int first = Math.max(MassifTerrain.FLOOR + 1, ground - MAX_OFFSET);
        int last = Math.min(MassifTerrain.CEILING, ground + MAX_OFFSET);
        double warp = 62 * land.noise(x, z, 920, 0x411CBL) + 32 * land.noise(x, z, 280, 0x272D6L)
                + 11 * land.noise(x, z, 110, 0xBF19L);
        double shape = 24 * land.noise(x, z, 175, 0x83B0L) + 7 * land.noise(x, z, 43, 0x48B5L);
        double rx = x + 120 * land.noise(x, z, 450, 0xD6B2L);
        double rz = z + 120 * land.noise(x, z, 450, 0xED13L);
        int cx = (int) Math.floor(rx / FACIES), cz = (int) Math.floor(rz / FACIES);
        double u = smooth((rx / FACIES - cx - .18) / .64), v = smooth((rz / FACIES - cz - .18) / .64);

        var spans = new IntArrayList(12);
        int bed = Math.floorDiv(first, BED) - 1;
        double bottom = boundary(bed, x, z, warp);
        while (bottom <= last) {
            double top = boundary(bed + 1, x, z, warp);
            if (top > first) {
                double height = top - bottom;
                double power = Math.min(strength, grade * 235 / (height * .56 + Math.abs(shape)));
                double fracture = 28 * land.noise(x, z, 220, land.hash(bed, 0, 0xD972L));
                var a = section(cx, cz, bed);
                var b = section(cx + 1, cz, bed);
                var c = section(cx, cz + 1, bed);
                var d = section(cx + 1, cz + 1, bed);
                double py = bottom, threshold = bottom;
                for (int i = 1; i < LEVELS.length; i++) {
                    double t = LEVELS[i];
                    double offset = mix(mix(a.contour[i], b.contour[i], u), mix(c.contour[i], d.contour[i], u), v) - t;
                    double y = bottom + height * t;
                    // The face twists along the wall. The joins between rock beds share a boundary.
                    double actual = y + power * (height * offset + (shape + fracture * (2 * t - 1)) * t * (1 - t) * 3);
                    addChanges(spans, ground, Math.max(first, (int) Math.ceil(py)),
                            Math.min(last, (int) Math.ceil(y) - 1), py, threshold, y, actual);
                    py = y;
                    threshold = actual;
                }
            }
            bottom = top;
            bed++;
        }
        return spans.isEmpty() ? null : new Column(spans.toIntArray());
    }

    private double boundary(int bed, int x, int z, double warp) {
        long seed = land.hash(bed, 0, 0xAB7207L);
        return bed * (double) BED + warp + 35 * HighlandTerrain.signed(seed, 0)
                + 24 * land.noise(x, z, 660, seed);
    }

    private Section section(int x, int z, int bed) {
        long h = land.hash(x, z, 0xB43087L + bed * 0x9E3779B97F4A7C15L);
        return SECTIONS[(int) Long.remainderUnsigned(h, SECTIONS.length)];
    }

    static void addChanges(IntArrayList spans, int ground, int low, int high,
                                   double y0, double threshold0, double y1, double threshold1) {
        if (low > high || !Double.isFinite(y0) || !Double.isFinite(y1)
                || !Double.isFinite(threshold0) || !Double.isFinite(threshold1)
                || y1 <= y0) return;
        double slope = (threshold1 - threshold0) / (y1 - y0);
        boolean lowRock = threshold0 + (low - y0) * slope <= ground + .5;
        boolean highRock = threshold0 + (high - y0) * slope <= ground + .5;
        if (lowRock == highRock) {
            addChange(spans, ground, low, high, lowRock);
            return;
        }
        int lo = low + 1, hi = high;
        while (lo < hi) {
            int mid = (lo + hi) >> 1;
            boolean rock = threshold0 + (mid - y0) * slope <= ground + .5;
            if (rock == lowRock) lo = mid + 1;
            else hi = mid;
        }
        addChange(spans, ground, low, lo - 1, lowRock);
        addChange(spans, ground, lo, high, highRock);
    }

    private static void addChange(IntArrayList spans, int ground, int low, int high, boolean rock) {
        if (rock) low = Math.max(low, ground + 1);
        else high = Math.min(high, ground);
        if (low > high) return;
        int n = spans.size();
        if (n > 0 && spans.getInt(n - 1) + 1 == low) spans.set(n - 1, high);
        else {
            spans.add(low);
            spans.add(high);
        }
    }

    record Column(int[] changes) {
        int low() { return changes[0]; }
        int high() { return changes[changes.length - 1]; }

        boolean solid(int y, int ground) {
            for (int i = 0; i < changes.length && y >= changes[i]; i += 2)
                if (y <= changes[i + 1]) return y > ground;
            return y <= ground;
        }

        Coverage coverage(int y, int scale, int ground) {
            int end = y + scale - 1, added = 0, cut = 0, highest = Integer.MIN_VALUE;
            int naturalTop = Math.min(end, ground);
            for (int i = 0; i < changes.length && changes[i] <= end; i += 2) {
                int first = Math.max(y, changes[i]), last = Math.min(end, changes[i + 1]);
                if (first > last) continue;
                added += Math.max(0, last - Math.max(first, ground + 1) + 1);
                cut += Math.max(0, Math.min(last, ground) - first + 1);
                if (last > ground) highest = Math.max(highest, last);
                if (first <= naturalTop && last >= naturalTop) naturalTop = first - 1;
            }
            return new Coverage(added, cut, highest, naturalTop);
        }
    }

    record Coverage(int added, int cut, int cap, int naturalTop) {}

    private Niche niche(int cx, int cz) {
        long key = key(cx, cz);
        int slot = slot(key, niches.length());
        var hit = niches.get(slot);
        if (hit != null && hit.key == key) return hit.niche;
        var niche = findNiche(cx, cz);
        niches.set(slot, new NicheEntry(key, niche));
        return niche;
    }

    private Niche findNiche(int cx, int cz) {
        long seed = land.hash(cx, cz, 0x208AC09L);
        for (int attempt = 0; attempt < 4; attempt++) {
            long bits = MassifTerrain.mix(seed + attempt * 0x9E3779B97F4A7C15L);
            int x = cx * NICHE_CELL + (int) (unit(bits, 0) * (NICHE_CELL - 1));
            int z = cz * NICHE_CELL + (int) (unit(bits, 1) * (NICHE_CELL - 1));
            var surface = summits.sample(x, z);
            var wall = column(x, z, surface);
            if (wall == null) continue;
            double dx = land.baseRelief(x - 40, z) - land.baseRelief(x + 40, z);
            double dz = land.baseRelief(x, z - 40) - land.baseRelief(x, z + 40);
            double slopeAngle = Math.atan2(dz, dx);
            double angle = (volume == null ? slopeAngle : volume.outwardAngle(x, z, slopeAngle))
                    + .31 * HighlandTerrain.signed(bits, 2);
            double nx = Math.cos(angle), nz = Math.sin(angle);
            double height = 4 + 14 * unit(bits, 3), width = 3 + 14.5 * unit(bits, 4), depth = 3 + 17 * unit(bits, 5);
            int middle = surface.ground();
            if (volume != null) {
                var intervals = wall.changes();
                int interval = 0;
                if (unit(bits, 8) < .64) interval = intervals.length - 2;
                else interval = 2 * (int) Long.remainderUnsigned(bits >>> 11, intervals.length / 2);
                middle = (int) mix(intervals[interval], intervals[interval + 1], .23 + .60 * unit(bits, 9));
            }
            int y = Math.clamp(middle + (int) (64 * HighlandTerrain.signed(bits, 6)),
                    MassifTerrain.FLOOR + 30, MassifTerrain.CEILING - 26);
            if (structured) {
                double wallWarp = land.noise(cx * NICHE_CELL + 37, cz * NICHE_CELL - 29, 38,
                        land.hash(cx, cz, 0x55C1A5EL));
                height = Math.clamp(height * (.78 + .32 * (wallWarp + 1) * .5), 4, 21);
                width = Math.clamp(width * (.72 + .36 * smooth(wallWarp + .2)), 3, 42);
                depth = Math.clamp(depth * (.68 + .44 * smooth(-wallWarp + .31)), 3, 28);
            }
            for (int out = 76; out > -72; out -= 8) {
                if (rockAt(x, z, nx, nz, out, y)) continue;
                if (!rockAt(x, z, nx, nz, out - 8, y)) continue;
                double mouth = out - 4;
                if (!rockAt(x, z, nx, nz, mouth - depth, y + (int) (height * .42))) break;
                double floor = y - height * .47;
                if (weathered && (!rockAt(x, z, nx, nz, mouth - depth * .62, (int) Math.floor(floor) - 2)
                        || !rockAt(x, z, nx, nz, mouth - depth * .62, (int) Math.ceil(floor + height) + 2))) break;
                return new Niche(x + nx * mouth, z + nz * mouth, nx, nz, depth, width, height, floor,
                        .18 * HighlandTerrain.signed(bits, 7), structured, bits);
            }
        }
        return null;
    }

    boolean climbLane(int x, int z, int y) { return volume != null && volume.climbLane(x, z, y); }

    String describe(int x, int y, int z, VanillaSummits.Profile surface) {
        return volume == null ? "heightfield wall profile" : volume.describe(x, y, z, surface);
    }

    private boolean rockAt(int x, int z, double nx, double nz, double out, int y) {
        int xx = x + (int) Math.round(nx * out), zz = z + (int) Math.round(nz * out);
        var surface = summits.sample(xx, zz);
        if (surface.riverBank() || surface.water() > surface.ground() || weathered && surface.riverMargin() < 24)
            return false;
        var wall = column(xx, zz, surface);
        return wall == null ? y <= surface.ground() : wall.solid(y, surface.ground());
    }

    private record Niche(double x, double z, double nx, double nz, double depth, double width, double height,
                         double floor, double drift, boolean structured, long seed) implements FlankGeology.Volume {
        private static final double MAX_STEP = 22;
        private static final double FRONT = 29;

        double resolution() { return Math.min(height, Math.min(depth, width * 2)) * 1.22; }
        @Override public int low() {
            return Math.clamp((int) Math.floor(floor - 9), MassifTerrain.FLOOR + 1, MassifTerrain.CEILING);
        }
        @Override public int high() {
            return Math.clamp((int) Math.ceil(floor + height + 9), MassifTerrain.FLOOR + 1, MassifTerrain.CEILING);
        }
        @Override public boolean intersects(int x0, int z0, int x1, int z1) {
            double reach = Math.hypot(FRONT, width + 10);
            return x + reach >= x0 && x - reach <= x1 && z + reach >= z0 && z - reach <= z1;
        }
        @Override public FlankGeology.Profile profile(HighlandTerrain land, int wx, int wz) {
            double dx = wx - x, dz = wz - z;
            double out = dx * nx + dz * nz;
            double along = dz * nx - dx * nz - drift * out;
            if (out < -depth - 3 || out >= FRONT || Math.abs(along) > width + 4) return null;
            double radius = width * (.55 + .45 * smooth((out + depth) / depth));
            double floorWarp = structured
                    ? 1.8 * land.noise(wx + out * .27, wz - along * .19, 8.3, seed ^ 0x8D13L)
                    : 0;
            double rise = floor - .055 * out + land.noise(wx, wz, 13, seed) * 1.8 + floorWarp;
            double arch = Math.min(1, Math.abs(along) / radius);
            double roofWarp = structured
                    ? 2.8 * land.noise(wx + along * .38, wz - out * .21, 19, seed ^ 0x39A17L)
                    : 0;
            double broken = structured
                    ? 2.1 * land.noise(wx - out * .13, wz + along * .22, 6.3, seed ^ 0xA91L)
                    : 0;
            double roof = rise + height * (1 - .5 * arch * arch) + roofWarp + broken;
            return new Opening(rise, roof, radius - Math.abs(along), out + depth - .16 * Math.abs(along), FRONT - out);
        }
    }

    private record Opening(double floor, double roof, double side, double back, double front) implements FlankGeology.Profile {
        @Override public int low() { return (int) Math.floor(floor - 3); }
        @Override public int high() { return (int) Math.ceil(roof + 3); }
        @Override public double rock(int y, double rough) { return -1; }
        @Override public double recess(int y, double rough) {
            return Math.min(Math.min(front, Math.min(side + rough * .20, back + rough * .19)),
                    Math.min(y - floor, roof - y + rough * .22));
        }
    }

    private enum Section {
        SCARP(0, .28, .50, .51, .52, .53, .58, .92, 1),
        BUTTRESS(0, .16, .53, .58, .34, .21, .29, .94, 1),
        OVERHANG(0, .25, .60, .65, .42, .22, .29, .89, 1),
        BROKEN(0, .10, .46, .40, .70, .52, .69, .76, 1),
        TERRACES(0, .32, .32, .56, .57, .72, .71, .91, 1),
        RIBS(0, .22, .58, .46, .30, .49, .49, .96, 1),
        SLOPE(0, .13, .27, .44, .60, .74, .82, .91, 1);

        final double[] contour;
        Section(double... contour) { this.contour = contour; }
    }

    private record ColumnEntry(long key, Column column) {}
    private record NicheEntry(long key, Niche niche) {}
    private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xFFFFFFFFL); }
    private static int slot(long key, int length) { return (int) MassifTerrain.mix(key) & (length - 1); }
    private static double unit(long bits, int part) { return .5 + .5 * HighlandTerrain.signed(bits, part); }
    private static double mix(double a, double b, double t) { return a + (b - a) * t; }
    private static double smooth(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
