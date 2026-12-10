package dev.abysscore.world;

import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Seeded, absolute-coordinate geology. A single heightfield keeps all rock rooted; caves and
 * overhangs can later be carved from a separate 3D density pass without changing this footprint.
 */
public final class MassifTerrain {
    public static final int FLOOR = -8192;
    public static final int CEILING = 1807;
    private static final int CELL = 2304;
    private static final int CACHE_SIZE = 1024;
    private final long seed;
    private final AtomicReferenceArray<Massif> cells = new AtomicReferenceArray<>(CACHE_SIZE);

    public MassifTerrain(long seed) { this.seed = seed; }

    public int height(int x, int z) {
        double wx = x + fractal(x / 385.0, z / 385.0, 0x10361L) * 112;
        double wz = z + fractal(x / 385.0, z / 385.0, 0x8AA39L) * 112;
        int gx = (int) Math.floor((wx + CELL / 2.0) / CELL);
        int gz = (int) Math.floor((wz + CELL / 2.0) / CELL);
        double ground = FLOOR + 14 + 28 * (noise(x / 470.0,z / 470.0,0x390A7L) + 1);
        double detail = fractal(x / 85.0, z / 85.0, 0x74A29L);
        double highest = ground;
        for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
            Massif m = massif(gx + i, gz + j);
            double dx = wx - m.x(), dz = wz - m.z();
            if (Math.abs(dx) > m.radius() || Math.abs(dz) > m.radius()) continue;
            double a = (dx * m.cos() + dz * m.sin()) / m.radius();
            double b = (dz * m.cos() - dx * m.sin()) / (m.radius() * m.aspect());
            double distance = Math.sqrt(a * a + b * b);
            if (distance >= 1) continue;

            // Wide footing eases into the basin; the steep middle is the exposed rock wall.
            double base = smooth((1 - distance) / .48);
            double wall = smooth((m.shoulder() - distance) / m.wallWidth());
            double summit = m.summit() + detail * m.roughness()
                    + noise(x / 400.0,z / 400.0,0x06B01L) * m.roughness();
            highest = Math.max(highest, ground + (1300 * base + (summit - ground - 1300) * wall));
        }
        return Math.min(CEILING, (int) Math.floor(highest));
    }

    private Massif massif(int cx, int cz) {
        long key = ((long) cx << 32) | (cz & 0xFFFFFFFFL);
        int index = (int) mix(key) & (CACHE_SIZE - 1);
        Massif known = cells.get(index);
        if (known != null && known.key() == key) return known;
        long h = mix(seed ^ key ^ 0x67950D6DE7483DF1L);
        boolean home = cx == 0 && cz == 0;
        double kind = unit(h);
        double x = cx * (double) CELL + (home ? 0 : (unit(mix(h + 1)) - .5) * 1500);
        double z = cz * (double) CELL + (home ? 0 : (unit(mix(h + 2)) - .5) * 1500);
        double u = unit(mix(h + 3));
        double radius = home ? 1510 : kind < .30 ? 210 + u * 230 : kind < .74 ? 470 + u * 460 : 970 + u * 610;
        double aspect = home ? .82 : .48 + unit(mix(h + 4)) * .50;
        double turn = unit(mix(h + 5)) * (2 * Math.PI);
        double shoulder = home ? .77 : .58 + u * .25;
        double wallWidth = home ? .061 : .045 + unit(mix(h + 6)) * .13;
        double summit = home ? 1580 : (kind < .3 ? 150 : 640) + unit(mix(h + 7)) * 1020;
        double roughness = home ? 76 : 50 + unit(mix(h + 8)) * 105;
        Massif made = new Massif(key, x, z, radius, aspect, Math.cos(turn), Math.sin(turn), shoulder, wallWidth, summit, roughness);
        cells.set(index, made);
        return made;
    }

    private double fractal(double x, double z, long salt) {
        return .72 * noise(x,z,salt) + .28 * noise(x * 2.03,z * 2.03,salt + 1);
    }

    private double noise(double x, double z, long salt) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double t = smooth(x - ix), s = smooth(z - iz);
        return lerp(lerp(value(ix,iz,salt), value(ix+1,iz,salt), t),
                    lerp(value(ix,iz+1,salt), value(ix+1,iz+1,salt), t), s);
    }

    private double value(int x, int z, long salt) {
        return 2 * unit(mix(seed ^ salt ^ x * 0x9E3779B97F4A7C15L ^ z * 0xD1B54A32D192ED03L)) - 1;
    }

    static long mix(long v) {
        v = (v ^ (v >>> 30)) * 0xBF58476D1CE4E5B9L;
        v = (v ^ (v >>> 27)) * 0x94D049BB133111EBL;
        return v ^ (v >>> 31);
    }

    private static double unit(long h) { return (h >>> 11) * 0x1.0p-53; }
    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }
    private static double smooth(double t) { t = Math.clamp(t, 0, 1); return t * t * (3 - 2 * t); }

    private record Massif(long key, double x, double z, double radius, double aspect, double cos,
                         double sin, double shoulder, double wallWidth, double summit, double roughness) {}
}