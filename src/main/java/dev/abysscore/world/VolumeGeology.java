package dev.abysscore.world;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Independent horizontal sections of the rooted massifs. The inherited surface supplies the joins. */
final class VolumeGeology {
    private static final double TURN = 2 * Math.PI;
    private static final int RAYS = 192;
    private static final int[] HEIGHT_BELOW_CROWN = {2410, 1330, 765, 375, 0};
    private static final double[] KNOTS = {0, .13, .30, .44, .57, .70, .83, .91, 1};
    private static final double[] STEPPED_KNOTS = {0, .13, .30, .40, .48, .54, .60, .66, .72, .80, .88, .94, 1};
    private static final Kind[] ROCK = {Kind.SCARP, Kind.BUTTRESS, Kind.OVERHANG, Kind.BROKEN, Kind.RIBS, Kind.TERRACES};
    private static final Kind[] WEATHERED_ROCK = {Kind.CLIFF, Kind.SLAB, Kind.CAPROCK, Kind.FAULT,
            Kind.COLUMNS, Kind.BENCHES, Kind.SLAB, Kind.CAPROCK, Kind.OVERHANG};

    private final HighlandTerrain land;
    private final boolean weathered;
    private final boolean naturalized;
    private final boolean structured;
    private final AtomicReferenceArray<RayEntry> rays = new AtomicReferenceArray<>(8192);

    VolumeGeology(HighlandTerrain land, boolean weathered, boolean naturalized, boolean structured) {
        this.land = land;
        this.weathered = weathered;
        this.naturalized = naturalized;
        this.structured = structured;
    }

    WallGeology.Column column(int x, int z, VanillaSummits.Profile surface) {
        var frame = frame(x, z, surface);
        return frame == null ? null : column(frame, surface.ground());
    }

    private WallGeology.Column column(Frame frame, int ground) {
        var changes = new IntArrayList(12);
        double rim = strength(frame);
        if (rim <= 0) return null;
        double lastY = frame.height(0);
        double lastDensity = ground + .5 - lastY;
        for (int band = 0; band < HEIGHT_BELOW_CROWN.length - 1; band++) {
            double y0 = frame.height(band), y1 = frame.height(band + 1);
            double r0 = frame.radius(band), r1 = frame.radius(band + 1);
            Kind a = kind(frame.owner, frame.left, band), b = kind(frame.owner, frame.right, band);
            double amplitude = amplitude(frame, band);
            for (int k = 1; k < frame.knots.length; k++) {
                double y = frame.knotY(y0, y1, band, k);
                double inherited = ground + .5 - y;
                double density = mix(density(frame, a, r0, r1, amplitude, inherited, band, k, y),
                        density(frame, b, r0, r1, amplitude, inherited, band, k, y), frame.blend);
                density = mix(inherited, density, rim);
                if (band == HEIGHT_BELOW_CROWN.length - 2 && k == frame.knots.length - 1) density = inherited;
                int low = Math.max(MassifTerrain.FLOOR + 1, (int) Math.ceil(lastY));
                int high = Math.min(MassifTerrain.CEILING, (int) Math.ceil(y) - 1);
                WallGeology.addChanges(changes, ground, low, high, lastY, ground + .5 - lastDensity,
                        y, ground + .5 - density);
                lastY = y;
                lastDensity = density;
            }
        }
        return changes.isEmpty() ? null : new WallGeology.Column(changes.toIntArray());
    }

    private double density(Frame frame, Kind type, double r0, double r1, double amplitude, double inherited,
                                  int band, int k, double y) {
        if (type == Kind.SLOPE) return inherited;
        double t = frame.knots[k];
        double naturalAmplitude = frame.naturalized ? amplitude * .78 : amplitude;
        double foundation = frame.naturalized
                ? naturalAmplitude * .16 * Math.exp(-2.8 * Math.pow(Math.abs(t - .58), 2))
                : 0;
        double macroDetail = frame.naturalized
                ? 22 * frame.macro * t * (1 - t) + 8 * frame.mid * t * (1 - t)
                : 0;
        double fineDetail = frame.naturalized ? 2.2 * frame.fine * t * (1 - t) : 0;
        if (frame.naturalized) foundation += 10 * frame.mid * t * (1 - t);
        double structure = structuredDetail(frame, y, t, band);
        if (frame.knots == STEPPED_KNOTS && type.inset.length == KNOTS.length) {
            // An occasional smooth wedge uses the original profile within the new rock bands.
            int j = 1;
            while (t > KNOTS[j]) j++;
            double f = (t - KNOTS[j - 1]) / (KNOTS[j] - KNOTS[j - 1]);
            double ledge = mix(type.ledge[j - 1], type.ledge[j], f);
            if (frame.naturalized) ledge = Math.clamp(ledge, -.28, .62);
            double radius = mix(r0, r1, mix(type.inset[j - 1], type.inset[j], f))
                    + naturalAmplitude * ledge + foundation + macroDetail + fineDetail + structure;
            return radius - frame.owner.distance;
        }
        double fracture = frame.faceBreak * t * (1 - t) * (band % 2 == 0 ? 4 : -4);
        if (frame.knots == STEPPED_KNOTS) {
            double bandFade = t * (1 - t) * 4;
            double joint = (band % 2 == 0 ? frame.jointA : frame.jointB);
            double erosion = k >= 3 && k <= 6 ? frame.undercut * (1 - .22 * Math.abs(k - 5)) : 0;
            double ledge = frame.naturalized ? Math.clamp(type.ledge[k], -.28, .62) : type.ledge[k];
            return mix(r0, r1, type.inset[k]) + naturalAmplitude * ledge
                    + foundation + macroDetail + fineDetail + structure
                    + bandFade * (fracture * .45 + joint * (type == Kind.COLUMNS ? 1.65 : 1) + erosion)
                    - frame.owner.distance;
        }
        double ledge = frame.naturalized ? Math.clamp(type.ledge[k], -.28, .62) : type.ledge[k];
        double radius = mix(r0, r1, type.inset[k]) + naturalAmplitude * ledge
                + foundation + macroDetail + fineDetail + structure + fracture;
        return radius - frame.owner.distance;
    }

    private double amplitude(Frame frame, int band) {
        var body = frame.owner.body;
        double variation = land.noise(body.x() + Math.cos(frame.owner.angle) * body.radius(),
                body.z() + Math.sin(frame.owner.angle) * body.radius(), 245, frame.owner.seed + 23 * band);
        return Math.clamp(body.radius() * (.083 + .018 * variation), 132, 294);
    }

    private double structuredDetail(Frame frame, double y, double t, int band) {
        if (!frame.structured) return 0;
        double angle = frame.owner.angle;
        double tangent = -Math.sin(angle) * frame.x + Math.cos(angle) * frame.z;
        double warpA = 37 * land.noise(tangent + y * .21, y - tangent * .11, 104, frame.owner.seed ^ 0x71C9A1L);
        double warpedTangent = tangent + warpA;

        double columns = 1 - Math.abs(land.noise(warpedTangent + y * .08, y * 1.6 - band * 19, 76,
                frame.owner.seed ^ 0xC0A17L));
        double columnMask = smooth((columns - .46) / .24);

        double faults = land.noise(warpedTangent * .92 + y * .16, y * .74 - band * 31, 27,
                frame.owner.seed ^ 0xFA17L);
        double faultMask = smooth((1 - Math.abs(faults + .18) * 3.1));

        double ledges = land.noise(warpedTangent * .74 - y * .09, y * .41 + band * 47, 18,
                frame.owner.seed ^ 0x4B17EL);
        double slabs = land.noise(warpedTangent + y * .31, y * .16, 6.2,
                frame.owner.seed ^ 0x62D9L);
        double rind = land.noise(warpedTangent * 1.7, y * 2.1, 1.8,
                frame.owner.seed ^ 0xA31L);

        double vertical = 26 * columnMask * (0.48 + 0.52 * smooth(t * 1.4));
        double fracture = -20 * faultMask * (1 - .32 * Math.abs(t - .5));
        double localSlabs = 9 * ledges * t * (1 - t) - 5 * Math.abs(slabs) * t * (1 - t);
        double fine = 1.8 * rind * t * (1 - t);
        return vertical + fracture + localSlabs + fine;
    }

    private Frame frame(int x, int z, VanillaSummits.Profile surface) {
        if (surface.riverBank() || surface.water() > surface.ground() || weathered && surface.riverMargin() <= 14) return null;
        var owner = owner(x, z);
        if (owner == null || land.coast.outcrop(x, z) >= surface.ground() && surface.ground() > 900) return null;
        int sectors = sectors(owner.body);
        double turn = owner.angle / TURN;
        double phase = unit(owner.seed, 0);
        double sector = turn * sectors + phase - .5;
        int left = (int) Math.floor(sector);
        double blend = smooth((sector - left - .38) / .24);
        if (kind(owner, left, 1) == Kind.SLOPE && kind(owner, left + 1, 1) == Kind.SLOPE
                || blend == 0 && kind(owner, left, 1) == Kind.SLOPE
                || blend == 1 && kind(owner, left + 1, 1) == Kind.SLOPE) return null;
        double ray = turn * RAYS;
        int base = (int) Math.floor(ray);
        var a = ray(owner, base);
        var b = ray(owner, base + 1);
        double tilt = land.noise(x, z, 355, owner.seed ^ 0x112A9FL) * 55;
        double fold = land.noise(x, z, 255, owner.seed ^ 0x8B031L);
        double faceBreak = land.noise(x, z, 190, owner.seed ^ 0xE7225L) * 36
                + land.noise(x, z, 75, owner.seed ^ 0x55721L) * 11;
        double jointA = 0, jointB = 0, undercut = 0;
        if (weathered) {
            double u = x * owner.body.cos() + z * owner.body.sin();
            double v = z * owner.body.cos() - x * owner.body.sin();
            jointA = joint(u, v, owner.seed ^ 0x7BAEA1L);
            jointB = joint(v, u, owner.seed ^ 0xB0F181L);
            undercut = -25 * smooth((land.noise(x, z, 63, owner.seed ^ 0xB8E5L) + .21) / .64);
        }
        double macro = naturalized
                ? land.noise(x, z, 64, owner.seed ^ 0x5A17C0DEL) : 0;
        double mid = naturalized
                ? land.noise(x, z, 18, owner.seed ^ 0x1D4E7A31L) : 0;
        double fine = naturalized
                ? land.noise(x, z, 5, owner.seed ^ 0xB10C77L) : 0;
        double banks = weathered ? smooth((surface.riverMargin() - 14) / 42) : 1;
        return new Frame(owner, x, z, a, b, ray - base, left, left + 1, blend, tilt, fold, faceBreak,
                weathered ? STEPPED_KNOTS : KNOTS, jointA, jointB, undercut, banks,
                naturalized, structured, macro, mid, fine);
    }

    private double joint(double u, double v, long seed) {
        double bend = 19 * land.noise(u, v, 124, seed);
        double fissure = land.noise((u + bend) * 1.8, v * .55, 74, seed + 61);
        double ribs = land.noise(u * 1.2, v * .8, 118, seed + 99);
        return 17 * ribs - 21 * (1 - smooth(Math.abs(fissure) / .26));
    }

    private static double strength(Frame frame) {
        return frame.banks * smooth((frame.owner.distance - frame.radius(HEIGHT_BELOW_CROWN.length - 1) + 77) / 118);
    }

    private Owner owner(int x, int z) {
        int centerX = Math.floorDiv(x + CoastTerrain.CELL / 2, CoastTerrain.CELL);
        int centerZ = Math.floorDiv(z + CoastTerrain.CELL / 2, CoastTerrain.CELL);
        double best = 1.24;
        CoastTerrain.Body chosen = null;
        int bx = 0, bz = 0;
        double distance = 0, angle = 0;
        for (int cz = centerZ - 1; cz <= centerZ + 1; cz++) for (int cx = centerX - 1; cx <= centerX + 1; cx++) {
            var body = land.coast.mainBody(cx, cz);
            if (body == null) continue;
            double dx = x - body.x(), dz = z - body.z(), r = body.radius();
            if (Math.abs(dx) >= 1.25 * r || Math.abs(dz) >= 1.25 * r) continue;
            double a = dx * body.cos() + dz * body.sin();
            double b = (dz * body.cos() - dx * body.sin()) / body.aspect();
            double ratio = Math.hypot(a, b) / r;
            if (ratio >= best) continue;
            best = ratio;
            chosen = body;
            bx = cx;
            bz = cz;
            distance = Math.hypot(dx, dz);
            angle = Math.atan2(dz, dx);
        }
        if (chosen == null || best < .26) return null;
        return new Owner(chosen, bx, bz, distance, angle, land.hash(bx, bz, 0x417ACCE9L));
    }

    private Ray ray(Owner owner, int index) {
        int wrapped = Math.floorMod(index, RAYS);
        long key = ((owner.x & 0xFFFFFL) << 28) | ((owner.z & 0xFFFFFL) << 8) | wrapped;
        int slot = (int) MassifTerrain.mix(key) & (rays.length() - 1);
        var hit = rays.get(slot);
        if (hit != null && hit.key == key) return hit.ray;
        Ray ray = trace(owner.body, owner.seed, wrapped);
        rays.set(slot, new RayEntry(key, ray));
        return ray;
    }

    private Ray trace(CoastTerrain.Body body, long seed, int index) {
        double angle = index * TURN / RAYS, nx = Math.cos(angle), nz = Math.sin(angle);
        double a = nx * body.cos() + nz * body.sin(), b = (nz * body.cos() - nx * body.sin()) / body.aspect();
        double footprint = body.radius() / Math.hypot(a, b);
        double sampleX = body.x() + .41 * footprint * nx, sampleZ = body.z() + .41 * footprint * nz;
        double crownNoise = land.noise(sampleX, sampleZ, 360, seed);
        int inner = Math.max(ground(body, nx, nz, footprint * .25), ground(body, nx, nz, footprint * .37));
        int crown = (int) Math.floor(Math.min(body.peak() + 38 * crownNoise, inner) - 48);
        int[] heights = new int[HEIGHT_BELOW_CROWN.length];
        double[] radii = new double[heights.length];
        for (int i = 0; i < heights.length; i++) {
            double offset = i == heights.length - 1 ? 0 : land.noise(sampleX, sampleZ, 510, seed + 149 * i) * 114;
            int height = crown - HEIGHT_BELOW_CROWN[i] + (int) offset;
            heights[i] = height;
            // These guide radii join the independently shaped bands to the original summit and root.
            radii[i] = traceRadius(body, nx, nz, footprint, height);
        }
        return new Ray(heights, radii);
    }

    private double traceRadius(CoastTerrain.Body body, double nx, double nz, double footprint, int y) {
        double lo = footprint * .18, hi = footprint * 1.30;
        for (int pass = 0; pass < 9; pass++) {
            double middle = (lo + hi) / 2;
            if (ground(body, nx, nz, middle) >= y) lo = middle;
            else hi = middle;
        }
        return (lo + hi) * .5;
    }

    private int ground(CoastTerrain.Body body, double nx, double nz, double radius) {
        return land.baseRelief((int) Math.round(body.x() + nx * radius), (int) Math.round(body.z() + nz * radius));
    }

    private static int sectors(CoastTerrain.Body body) {
        return Math.clamp((int) Math.round(body.radius() * TURN / 695), 16, 36);
    }

    private Kind kind(Owner owner, int sector, int band) {
        int index = Math.floorMod(sector, sectors(owner.body));
        long section = MassifTerrain.mix(owner.seed ^ index * 0x9E3779B97F4A7C15L);
        if (unit(section, 0) < .25) return Kind.SLOPE;
        long choice = MassifTerrain.mix(section + band * 0xD6E8FEB86659FD93L);
        var choices = weathered ? WEATHERED_ROCK : ROCK;
        return choices[(int) Long.remainderUnsigned(choice, choices.length)];
    }

    boolean climbLane(int x, int z, int y) {
        var owner = owner(x, z);
        if (owner == null) return false;
        int sectors = sectors(owner.body);
        double t = owner.angle / TURN * sectors + unit(owner.seed, 0);
        double curve = .5 + .12 * Math.sin(y / 224.0 + unit(owner.seed, 8) * TURN);
        return Math.abs(t - Math.floor(t) - curve) <= (weathered ? .115 : .075);
    }

    double outwardAngle(int x, int z, double fallback) {
        var owner = owner(x, z);
        return owner == null ? fallback : owner.angle;
    }

    String describe(int x, int y, int z, VanillaSummits.Profile surface) {
        if (surface.water() > surface.ground()) return "submerged column";
        if (surface.riverBank() || weathered && surface.riverMargin() <= 14) return "protected river bank";
        var owner = owner(x, z);
        if (owner == null) return "outside the massif flank mask";
        if (land.coast.outcrop(x, z) >= surface.ground() && surface.ground() > 900) return "protected rooted stack";
        var frame = frame(x, z, surface);
        if (frame == null) return "inherited smooth slope sector";
        int n = HEIGHT_BELOW_CROWN.length - 1;
        if (owner.distance <= frame.radius(n) - 77) return "protected interior of the upper plateau";
        if (y < frame.height(0) || y >= frame.height(n))
            return "outside shaped heights " + Math.round(frame.height(0)) + ".." + Math.round(frame.height(n));
        int band = 0;
        while (y >= frame.height(band + 1)) band++;
        double y0 = frame.height(band), y1 = frame.height(band + 1);
        int k = 1;
        while (y > frame.knotY(y0, y1, band, k)) k++;
        Kind a = kind(owner, frame.left, band), b = kind(owner, frame.right, band);
        int intervalLow = (int) Math.round(y0), intervalHigh = (int) Math.round(y1);
        double r0 = frame.radius(band), r1 = frame.radius(band + 1), amplitude = amplitude(frame, band);
        double first = frame.knotY(y0, y1, band, k - 1), last = frame.knotY(y0, y1, band, k);
        double fraction = (y - first) / (last - first);
        double original = surface.ground() + .5 - y;
        double left = mix(density(frame, a, r0, r1, amplitude, original, band, k - 1, y),
                density(frame, a, r0, r1, amplitude, original, band, k, y), fraction);
        double right = mix(density(frame, b, r0, r1, amplitude, original, band, k - 1, y),
                density(frame, b, r0, r1, amplitude, original, band, k, y), fraction);
        double shaped = mix(original, mix(left, right, frame.blend), strength(frame));
        double guide = mix(r0, r1, (y - y0) / (y1 - y0));
        return String.format(java.util.Locale.ROOT,
                "profile=%s/%s blend=%.2f center=(%.0f,%.0f) angles=%.1f..%.1f band Y=%d..%d guide radii=%.1f..%.1f contour radius=%.1f radial offset from guide=%+.1f",
                a, b, frame.blend, owner.body.x(), owner.body.z(),
                360 * (frame.left + .5 - unit(owner.seed, 0)) / sectors(owner.body),
                360 * (frame.right + .5 - unit(owner.seed, 0)) / sectors(owner.body),
                intervalLow, intervalHigh, r0, r1, owner.distance + shaped, owner.distance + shaped - guide);
    }

    private enum Kind {
        SCARP(new double[]{0,.26,.56,.56,.56,.56,.57,.60,1}, new double[]{0,0,.03,.07,.07,.07,.07,.02,0}),
        BUTTRESS(new double[]{0,.24,.63,.61,.54,.42,.42,.85,1}, new double[]{0,-.20,-.41,-.26,.24,.83,.97,.33,0}),
        OVERHANG(new double[]{0,.33,.68,.71,.64,.43,.27,.80,1}, new double[]{0,-.15,-.49,-.40,.11,.73,1,.43,0}),
        BROKEN(new double[]{0,.18,.44,.44,.73,.60,.59,.74,1}, new double[]{0,.08,.51,.56,-.39,.23,.70,.38,0}),
        RIBS(new double[]{0,.24,.43,.49,.51,.51,.53,.73,1}, new double[]{0,-.15,.45,.36,.19,.52,.62,.31,0}),
        TERRACES(new double[]{0,.29,.29,.52,.52,.73,.73,.92,1}, new double[]{0,.09,.19,.05,.22,.07,.22,.06,0}),
        CLIFF(new double[]{0,.29,.59,.65,.65,.65,.65,.66,.66,.66,.67,.91,1},
                new double[]{0,-.04,.02,.08,.08,.12,.15,.15,.15,.14,.12,.02,0}),
        SLAB(new double[]{0,.27,.68,.71,.64,.65,.51,.36,.36,.36,.38,.86,1},
                new double[]{0,-.16,-.42,-.45,-.03,-.12,.34,.94,1.04,1.04,1,.20,0}),
        CAPROCK(new double[]{0,.22,.62,.61,.68,.62,.43,.30,.30,.30,.31,.81,1},
                new double[]{0,-.11,-.39,-.06,-.48,-.43,.67,1.08,1.08,1.09,1.04,.31,0}),
        FAULT(new double[]{0,.23,.49,.49,.50,.61,.61,.49,.49,.49,.51,.82,1},
                new double[]{0,-.18,.43,.46,.39,-.33,-.28,.73,.78,.70,.46,.26,0}),
        COLUMNS(new double[]{0,.25,.49,.49,.49,.53,.53,.49,.49,.49,.53,.89,1},
                new double[]{0,-.13,.37,.38,.36,-.10,.14,.49,.55,.55,.42,.09,0}),
        BENCHES(new double[]{0,.24,.33,.33,.54,.54,.54,.71,.71,.71,.73,.92,1},
                new double[]{0,-.04,.31,.34,-.03,.32,.32,-.02,.37,.39,.39,.05,0}),
        SLOPE(null, null);

        final double[] inset, ledge;
        Kind(double[] inset, double[] ledge) { this.inset = inset; this.ledge = ledge; }
    }

    private record Owner(CoastTerrain.Body body, int x, int z, double distance, double angle, long seed) {}
    private record Ray(int[] heights, double[] radii) {}
    private record RayEntry(long key, Ray ray) {}
    private record Frame(Owner owner, int x, int z, Ray a, Ray b, double angleBlend, int left, int right, double blend,
                         double tilt, double fold, double faceBreak, double[] knots, double jointA,
                         double jointB, double undercut, double banks, boolean naturalized,
                         boolean structured, double macro, double mid, double fine) {
        double height(int i) {
            double shift = i == 0 || i == HEIGHT_BELOW_CROWN.length - 1 ? 0 : tilt;
            return mix(a.heights[i], b.heights[i], angleBlend) + shift;
        }
        double radius(int i) { return mix(a.radii[i], b.radii[i], angleBlend); }
        double knotY(double low, double high, int band, int k) {
            double t = knots[k], sign = band % 2 == 0 ? 1 : -1;
            return mix(low, high, t + sign * .49 * fold * t * (1 - t));
        }
    }
    private static double unit(long bits, int part) { return .5 + .5 * HighlandTerrain.signed(bits, part); }
    private static double mix(double a, double b, double t) { return a + (b - a) * t; }
    private static double smooth(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
