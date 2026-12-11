package dev.abysscore.world;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import it.unimi.dsi.fastutil.ints.IntArrayList;

/** Generation 34: a common footprint for the crown, rock wall and its roots. */
final class CoherentGeology {
    private static final int FLOOR = MassifTerrain.FLOOR, CEILING = MassifTerrain.CEILING;
    private static final int CELL = CoastTerrain.CELL;
    private static final int ROOT_LIMIT = 370, INSET_LIMIT = 101;
    private static final long NONE = Long.MIN_VALUE;
    private final long seed;
    private final AtomicReferenceArray<Region> regions = new AtomicReferenceArray<>(512);
    private final AtomicReferenceArray<Site> sites = new AtomicReferenceArray<>(32768);

    CoherentGeology(long seed) { this.seed = seed; }

    int height(int x, int z) {
        var site = site(x, z);
        return site.margin >= 0 ? site.crown : site.basin;
    }

    int crown(int x, int z) { return site(x, z).crown; }

    boolean nearCrown(int x, int z) { return site(x, z).margin > -115; }

    boolean exposedWall(int x, int z) {
        double margin = site(x, z).margin;
        return margin > -225 && margin < 42;
    }

    CoastTerrain.Centre centre(int x, int z) { return centre(nucleus(x, z)); }

    List<CoastTerrain.Centre> neighbours(int x, int z) {
        var region = region(x, z);
        return region.satellite == null ? List.of() : List.of(centre(region.satellite));
    }

    private static CoastTerrain.Centre centre(Lobe lobe) {
        return lobe == null ? null : new CoastTerrain.Centre(lobe.x, lobe.z, lobe.peak);
    }

    private Site site(int x, int z) {
        long key = key(x, z);
        int slot = slot(key, sites.length());
        var hit = sites.get(slot);
        if (hit != null && hit.key == key) return hit;
        double wx = x + noise(x, z, 1780, 0xDDE72) * 295 + noise(x, z, 420, 0xAD829) * 63;
        double wz = z + noise(x, z, 1780, 0xF5BAC2) * 295 + noise(x, z, 420, 0xBA303) * 63;
        int cx = Math.floorDiv(x + CELL / 2, CELL), cz = Math.floorDiv(z + CELL / 2, CELL);
        int basin = FLOOR + 30 + (int) (18 * noise(x, z, 1040, 0xB49ED));
        double margin = -ROOT_LIMIT - 1, weighted = 0, weights = 0;
        long source = NONE;
        // The furthest lobe/link, including domain warp and deep root drift, ends
        // before 9600 blocks from its plan centre (the first omitted macrocell).
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            var region = region(cx + dx, cz + dz);
            for (var lobe : region.lobes) {
                double field = lobe.margin(wx, wz);
                if (field > margin) {
                    margin = field;
                    source = region.key;
                }
                double weight = smooth((field + 200) / 610);
                weighted += weight * lobe.peak;
                weights += weight;
            }
        }
        int crown = (int) Math.round((weights > 0 ? weighted / weights : 1440)
                + 72 * noise(x, z, 990, 0x598A) + 35 * noise(x, z, 250, 0x5ACB)
                + 6 * noise(x, z, 59, 0xD3062));
        var made = new Site(key, margin, basin, Math.min(CEILING - 62, crown), source);
        sites.set(slot, made);
        return made;
    }

    Rock rock(int x, int z, int crown, HighlandTerrain terrain) {
        var site = site(x, z);
        int roof = Math.clamp(crown, site.basin, CEILING);
        double margin = site.margin;
        if (margin >= INSET_LIMIT) return new Rock(new int[]{FLOOR, roof}, margin, site.source);
        if (margin < -ROOT_LIMIT) return new Rock(new int[]{FLOOR, site.basin}, margin, site.source);
        int crest = terrain.unclippedCrown(x, z);
        // These offsets deform the SAME footprint, not an inherited height cut.
        // Facies tilt and vary along the wall; only the outer skin can retreat.
        double upland = noise(x, z, 560, 0x31C22);
        int shoulder = 1080 + (int) (upland * 64);
        int bench = 785 + (int) (154 * noise(x, z, 370, 0x613B) + 46 * noise(x, z, 107, 0x613C));
        double benchReach = 176 * smooth((noise(x, z, 460, 0x789F) + .38) / 1.1);
        int ledge = 407 + (int) (168 * noise(x, z, 390, 0xE2B1) + 34 * noise(x, z, 74, 0xE2B2));
        double ledgeReach = 108 * smooth((noise(x, z, 290, 0xC101) + .24) / 1.0);
        int alcove = bench + 29 + (int) (noise(x, z, 117, 0xAC0E) * 18);
        double recess = 32 * smooth((noise(x, z, 69, 0xF10D) - .08) / .62);
        int highBench = crest - 184 + (int) (89 * noise(x, z, 287, 0x6C32));
        double highReach = 138 * smooth((noise(x, z, 290, 0x54B3) + .29) / 1.12);
        double rootReach = 173 + 103 * noise(x, z, 780, 0x53D4);
        var face = new Face(x, z, margin, crest, rootReach, ledge, ledgeReach, bench, benchReach,
                alcove, recess, highBench, highReach);
        int limit = margin >= 0 ? Math.min(roof, crest) : crest;
        var spans = new IntArrayList(12);
        add(spans, FLOOR, site.basin);
        if (limit <= site.basin) return new Rock(spans.toIntArray(), margin, site.source);

        var knots = new IntArrayList(new int[]{-6870, -5210, -3830, -2620, -1740, -1080, -580, -230, -75,
                ledge - 140, ledge - 79, ledge - 20, ledge, ledge + 29,
                bench - 170, bench - 108, bench - 41, bench - 14, bench, bench + 26,
                alcove - 13, alcove - 1, alcove + 9, alcove + 24,
                shoulder - 30, shoulder, shoulder + 48, highBench - 164, highBench - 93,
                highBench - 35, highBench, highBench + 26, crest - 31, crest - 14, limit});
        for (int y = crest - 405; y < crest - 12; y += 14) knots.add(y);
        knots.sort(null);
        int previous = site.basin;
        double prior = density(face, previous);
        for (int i = 0; i < knots.size(); i++) {
            int next = knots.getInt(i);
            if (next <= previous || next > limit) continue;
            double value = density(face, next);
            segment(spans, previous, prior, next, value);
            previous = next;
            prior = value;
        }
        if (margin >= 0 && roof > crest) add(spans, crest + 1, roof);
        return new Rock(spans.toIntArray(), margin, site.source);
    }

    private double density(Face face, int y) {
        int x = face.x, z = face.z;
        double depth = smooth((180.0 - y) / 3700.0);
        double stretch = depth * face.rootReach;
        if (y <= -750 || y >= face.crest) return face.margin + stretch;
        double facies = 34 * noise(x + y * .64, z - y * .28, 166, 0xBD1E)
                + 17 * noise(x - y * .64, z + y * .46, 61, 0xACC1)
                + 6.8 * noise(x + y * .82, z - y * .76, 19, 0x5A17)
                + 2.2 * noise(x - y * .8, z + y * .57, 6, 0x5A18);
        double shelves = face.ledgeReach * bench(y, face.ledge, 132, 25)
                + face.benchReach * bench(y, face.bench, 164, 24)
                + face.highReach * bench(y, face.highBench, 164, 26);
        double niche = face.recess * bench(y, face.alcove + 9, 20, 15);
        double atWall = smooth((face.crest - y) / 22.0);
        return face.margin + stretch + (facies * fade((y + 750) / 720.0) + shelves - niche) * atWall;
    }

    private static double bench(int y, int top, int base, int lip) {
        if (y <= top) return fade(1 + (y - top) / (double) base);
        return fade(1 - (y - top) / (double) lip);
    }

    /** Project one linear density segment; the lower sample was already emitted. */
    private static void segment(IntArrayList spans, int y0, double a, int y1, double b) {
        if (a < 0 && b < 0) return;
        if (a >= 0 && b >= 0) {
            add(spans, y0 + 1, y1);
            return;
        }
        double cross = y0 + (y1 - y0) * a / (a - b);
        int lo = a >= 0 ? y0 + 1 : (int) Math.ceil(cross);
        int hi = b >= 0 ? y1 : (int) Math.floor(cross);
        add(spans, Math.max(y0 + 1, lo), Math.min(y1, hi));
    }

    private static void add(IntArrayList spans, int lo, int hi) {
        if (lo > hi) return;
        if (!spans.isEmpty() && spans.getInt(spans.size() - 1) + 1 >= lo)
            spans.set(spans.size() - 1, hi);
        else {
            spans.add(lo);
            spans.add(hi);
        }
    }

    private Region region(int cx, int cz) {
        long key = key(cx, cz);
        int slot = slot(key, regions.length());
        var hit = regions.get(slot);
        if (hit != null && hit.key == key) return hit;
        long bits = hash(cx, cz, 0x45A1B5);
        var body = nucleus(cx, cz);
        var lobes = new ArrayList<Lobe>(6);
        Lobe satellite = null;
        if (body != null) {
            lobes.add(body);
            double side = body.heading + (unit(bits, 9) < .5 ? 1 : -1) * (1.1 + unit(bits, 10));
            double d = body.radius * (.72 + .35 * unit(bits, 13));
            lobes.add(new Lobe(body.x + Math.cos(side) * d, body.z + Math.sin(side) * d, side,
                    body.radius * .49, body.radius * .33, body.peak - 55));
            if (unit(bits, 14) < .72)
                lobes.add(new Lobe(body.x - body.cos * body.length, body.z - body.sin * body.length, side + 1.1,
                        body.radius * .59, body.radius * .55, body.peak + 23));
            // A rooted smaller massif, not a narrow heightfield spike.
            if ((cx == 0 && cz == 0) || unit(bits, 17) < .36) {
                double angle = body.heading - Math.PI / 2 - .4 + .8 * unit(bits, 18);
                double offset = body.radius + 930 + 180 * unit(bits, 19);
                satellite = new Lobe(body.x + Math.cos(angle) * offset, body.z + Math.sin(angle) * offset,
                        angle + 1.3, 480 + 160 * unit(bits, 20), 210 + 150 * unit(bits, 21), body.peak - 100);
                lobes.add(satellite);
            }
            if (unit(bits, 24) < .27) link(lobes, body, nucleus(cx + 1, cz), bits);
            if (unit(bits, 27) < .27) link(lobes, body, nucleus(cx, cz + 1), bits ^ 0x5281);
        }
        var made = new Region(key, lobes.toArray(Lobe[]::new), satellite);
        regions.set(slot, made);
        return made;
    }

    private Lobe nucleus(int cx, int cz) {
        long bits = hash(cx, cz, 0x813B7);
        boolean home = cx == 0 && cz == 0;
        if (!home && unit(bits, 0) < .12) return null;
        double size = unit(bits, 1);
        return new Lobe(cx * (double) CELL + (home ? -180 : 2400 * (unit(bits, 2) - .5)),
                cz * (double) CELL + (home ? 430 : 2400 * (unit(bits, 3) - .5)),
                home ? .33 : Math.PI * unit(bits, 4), home ? 1780 : 930 + 1100 * size,
                home ? 1280 : 450 + 1070 * unit(bits, 5), home ? 1515 : 1380 + (int) (155 * unit(bits, 6)));
    }

    private static void link(List<Lobe> lobes, Lobe a, Lobe b, long bits) {
        if (b == null) return;
        double dx = b.x - a.x, dz = b.z - a.z, d = Math.hypot(dx, dz);
        if (d > 7100 || d < 3900) return;
        lobes.add(new Lobe((a.x + b.x) * .5, (a.z + b.z) * .5, Math.atan2(dz, dx),
                365 + 295 * unit(bits, 31), d * .48, Math.min(a.peak, b.peak) - 109));
    }

    private double noise(double x, double z, int scale, long salt) {
        double u = x / scale, v = z / scale;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double tx = smooth(u - i), tz = smooth(v - j);
        return 2 * lerp(lerp(unit(hash(i, j, salt), 0), unit(hash(i + 1, j, salt), 0), tx),
                lerp(unit(hash(i, j + 1, salt), 0), unit(hash(i + 1, j + 1, salt), 0), tx), tz) - 1;
    }

    private long hash(int x, int z, long salt) {
        return MassifTerrain.mix(seed ^ salt ^ x * 0x9E3779B97F4A7C15L ^ z * 0xD1B54A32D192ED03L);
    }

    private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xFFFFFFFFL); }
    private static int slot(long key, int length) { return (int) MassifTerrain.mix(key) & (length - 1); }
    private static double unit(long h, int index) { return (MassifTerrain.mix(h + index) >>> 11) * 0x1.0p-53; }
    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }
    private static double fade(double t) { return Math.clamp(t, 0, 1); }
    private static double smooth(double t) { t = fade(t); return t * t * (3 - 2 * t); }

    record Rock(int[] bounds, double margin, long source) {
        int top() { return bounds[bounds.length - 1]; }

        String describe() {
            return "footprint margin=" + Math.round(margin) + " strongest plan="
                    + (source == NONE ? "none" : (int) (source >> 32) + "," + (int) source)
                    + " primary rock=" + Arrays.toString(bounds);
        }
    }

    private record Site(long key, double margin, int basin, int crown, long source) {}
    private record Face(int x, int z, double margin, int crest, double rootReach, int ledge, double ledgeReach, int bench,
                        double benchReach, int alcove, double recess, int highBench, double highReach) {}
    private record Region(long key, Lobe[] lobes, Lobe satellite) {}
    private record Lobe(double x, double z, double heading, double radius, double length,
                        int peak, double cos, double sin) {
        Lobe(double x, double z, double heading, double radius, double length, int peak) {
            this(x, z, heading, radius, length, peak, Math.cos(heading), Math.sin(heading));
        }

        double margin(double wx, double wz) {
            double dx = wx - x, dz = wz - z;
            if (Math.max(Math.abs(dx), Math.abs(dz)) > radius + length + ROOT_LIMIT) return -ROOT_LIMIT - 1;
            double along = Math.abs(dx * cos + dz * sin), across = dz * cos - dx * sin;
            return radius - Math.hypot(Math.max(0, along - length), across);
        }
    }
}
