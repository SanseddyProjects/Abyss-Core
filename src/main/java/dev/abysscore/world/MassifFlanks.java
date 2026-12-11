package dev.abysscore.world;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Seeded rock bodies and open cuts distributed along the walls of the shaped massifs. */
final class MassifFlanks {
    private final HighlandTerrain land;
    private final VanillaSummits summits;
    private final Lattice[] lattices = {new Lattice(Scale.MASSIF), new Lattice(Scale.FACE), new Lattice(Scale.NICHE)};

    MassifFlanks(HighlandTerrain land, VanillaSummits summits) {
        this.land = land;
        this.summits = summits;
    }

    FlankGeology.Plan plan(int x0, int z0, int x1, int z1, int step) {
        var volumes = new ArrayList<FlankGeology.Volume>();
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (var lattice : lattices) {
            var scale = lattice.scale;
            if (step > scale.lodLimit()) continue;
            int cell = scale.cell, reach = scale.reach;
            for (int cz = Math.floorDiv(z0 - reach, cell); cz <= Math.floorDiv(z1 + reach, cell); cz++) {
                for (int cx = Math.floorDiv(x0 - reach, cell); cx <= Math.floorDiv(x1 + reach, cell); cx++) {
                    var volume = anchor(lattice, cx, cz);
                    if (volume == null || !volume.resolves(step) || !volume.intersects(x0, z0, x1, z1)) continue;
                    volumes.add(volume);
                    low = Math.min(low, volume.low());
                    high = Math.max(high, volume.high());
                }
            }
        }
        return volumes.isEmpty() ? FlankGeology.Plan.EMPTY
                : new FlankGeology.Plan(volumes.toArray(FlankGeology.Volume[]::new), low, high);
    }

    private Formation anchor(Lattice lattice, int cx, int cz) {
        long key = ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
        int slot = (int) MassifTerrain.mix(key) & (lattice.entries.length() - 1);
        Entry hit = lattice.entries.get(slot);
        if (hit != null && hit.key == key) return hit.formation;
        Formation formation = find(lattice.scale, cx, cz);
        lattice.entries.set(slot, new Entry(key, formation));
        return formation;
    }

    private Formation find(Scale scale, int cx, int cz) {
        long seed = land.hash(cx, cz, scale.salt);
        Kind kind = scale.kind(seed);
        int cell = scale.cell, probe = scale.probe;
        for (int attempt = 0; attempt < scale.attempts; attempt++) {
            long bits = MassifTerrain.mix(seed + attempt * 0x9E3779B97F4A7C15L);
            int x = cx * cell + (int) (unit(bits, 0) * (cell - 1));
            int z = cz * cell + (int) (unit(bits, 1) * (cell - 1));
            int y = land.baseRelief(x, z);
            if (y < MassifTerrain.FLOOR + kind.height || land.noise(x, z, 960, scale.salt) < scale.smoothZone) continue;
            int dx = land.baseRelief(x - probe, z) - land.baseRelief(x + probe, z);
            int dz = land.baseRelief(x, z - probe) - land.baseRelief(x, z + probe);
            double slope = Math.hypot(dx, dz) / (2 * probe);
            if (slope < scale.grade) continue;
            double bearing = Math.atan2(dz, dx) + range(bits, 2, -.42, .42);
            var frame = new Frame(x, z, Math.cos(bearing), Math.sin(bearing), bits);
            var origin = sample(frame, 0, 0);
            if (wet(origin)) continue;
            int ground = origin.ground();
            int root = sample(frame, -probe, 0).ground();
            int foot = sample(frame, 2 * probe, 0).ground();
            if (root < ground - 4 || ground - foot < 1.4 * probe * scale.grade) continue;

            var formation = kind.cut ? cut(frame, scale, kind, ground, root, bits)
                    : body(frame, kind, ground, root, foot, bits);
            if (formation != null) return formation;
        }
        return null;
    }

    private Formation body(Frame frame, Kind kind, int ground, int root, int foot, long bits) {
        double depth = range(bits, 4, kind.depth * .70, kind.depth);
        double width = range(bits, 5, kind.width * .62, kind.width);
        double height = range(bits, 6, kind.height * .64, kind.height);
        // The cap meets rising rock at its back and has daylight at its nose.
        double top = Math.min(root - 5, ground + range(bits, 7, -.20, .09) * height);
        double pitch = range(bits, 8, -.045, .15);
        var nose = sample(frame, .65 * depth, 0);
        if (wet(nose) || top - .65 * depth * pitch < Math.max(foot + 12, nose.ground() + height * .21)) return null;
        var shape = new Body(kind, depth, width, height, top, pitch, range(bits, 9, -.20, .20),
                range(bits, 10, -.35, .35), range(bits, 11, -.9, .9), range(bits, 12, .29, .72));
        return new Formation(frame, shape, -depth * .56 - 16, depth + 18, width + .39 * depth + 18,
                top - height - Math.abs(pitch) * depth - .20 * (width + .39 * depth) - 48,
                top + Math.abs(pitch) * depth + .20 * (width + .39 * depth) + 32,
                resolvedSize(width, depth * 1.4, height));
    }

    private Formation cut(Frame frame, Scale scale, Kind kind, int ground, int root, long bits) {
        double width = range(bits, 5, kind.width * .58, kind.width);
        double depth = range(bits, 4, kind.depth * .64, kind.depth);
        double height = range(bits, 6, kind.height * .52, kind.height);
        double floor = ground - height * range(bits, 7, .82, 1.28);
        double middle = floor + height * .46;
        double edge = Double.NaN;
        // Trace the real wall at the opening's altitude, starting on its open side.
        int stride = Math.max(4, scale.probe / 5);
        for (int out = 2 * scale.probe; out >= -scale.probe; out -= stride) {
            var wall = sample(frame, out, 0);
            if (wet(wall)) return null;
            if (wall.ground() >= middle) {
                if (out != 2 * scale.probe) edge = out + stride * .5;
                break;
            }
        }
        if (!Double.isFinite(edge)) return null;
        double front = Math.max(stride + 3, depth * .37);
        if (sample(frame, edge + front, 0).ground() >= middle || root < floor + 5) return null;
        var shape = new Cut(kind, edge, depth, width, height, floor, front, range(bits, 8, -.24, .24),
                range(bits, 9, -.15, .15));
        double margin = .18 * width + .11 * (depth + front) + 22;
        return new Formation(frame, shape, edge - depth - 12, edge + front + 4,
                1.16 * width + .24 * (depth + front) + 12,
                floor - margin, floor + height + margin, resolvedSize(width, depth, height));
    }

    private VanillaSummits.Profile sample(Frame frame, double out, double side) {
        return summits.sample(frame.x + (int) Math.round(frame.nx * out - frame.nz * side),
                frame.z + (int) Math.round(frame.nz * out + frame.nx * side));
    }

    private static boolean wet(VanillaSummits.Profile p) {
        return p.riverBank() || p.water() > p.ground();
    }

    private enum Scale {
        MASSIF(576, 720, 104, 7, .46, -.24, 0x4C8AD70L, Kind.BUTTRESS, Kind.RIDGE, Kind.TERRACE, Kind.ESCARPMENT),
        FACE(208, 345, 43, 5, .61, -.49, 0x836E49DL, Kind.OVERHANG, Kind.COLUMN, Kind.LEDGE, Kind.NOTCH),
        NICHE(91, 135, 23, 4, .76, -.59, 0x137D2EAL, Kind.POCKET, Kind.ALCOVE);

        final int cell, reach, probe, attempts;
        final double grade, smoothZone;
        final long salt;
        final Kind[] kinds;
        final double lodLimit;

        Scale(int cell, int reach, int probe, int attempts, double grade, double smoothZone, long salt, Kind... kinds) {
            this.cell = cell;
            this.reach = reach;
            this.probe = probe;
            this.attempts = attempts;
            this.grade = grade;
            this.smoothZone = smoothZone;
            this.salt = salt;
            this.kinds = kinds;
            double limit = 0;
            for (var kind : kinds)
                limit = Math.max(limit, resolvedSize(kind.width, kind.depth * (kind.cut ? 1 : 1.4), kind.height));
            lodLimit = limit;
        }

        double lodLimit() { return lodLimit; }
        Kind kind(long seed) { return kinds[(int) Long.remainderUnsigned(seed, kinds.length)]; }
    }

    private enum Kind {
        BUTTRESS(475, 230, 330, false), RIDGE(375, 120, 330, false),
        TERRACE(360, 238, 164, false), ESCARPMENT(172, 183, 198, true),
        OVERHANG(182, 91, 106, false), COLUMN(120, 51, 218, false),
        LEDGE(133, 112, 52, false), NOTCH(78, 64, 86, true),
        POCKET(26, 19, 13, true), ALCOVE(43, 29, 26, true);

        final int depth, width, height;
        final boolean cut;

        Kind(int depth, int width, int height, boolean cut) {
            this.depth = depth;
            this.width = width;
            this.height = height;
            this.cut = cut;
        }
    }

    private static final class Lattice {
        final Scale scale;
        final AtomicReferenceArray<Entry> entries = new AtomicReferenceArray<>(2048);

        Lattice(Scale scale) { this.scale = scale; }
    }

    private record Entry(long key, Formation formation) {}

    private record Frame(int x, int z, double nx, double nz, long seed) {}

    private interface Shape {
        FlankGeology.Profile slice(double out, double side, double warp, double heave);
    }

    private record Formation(Frame frame, Shape shape, double back, double front, double width,
                             int low, int high, double resolution, double x0, double z0, double x1, double z1)
            implements FlankGeology.Volume {
        Formation(Frame frame, Shape shape, double back, double front, double width, double low, double high,
                  double resolution) {
            this(frame, shape, back, front, width, Math.max(MassifTerrain.FLOOR + 1, (int) Math.floor(low)),
                    Math.min(MassifTerrain.CEILING, (int) Math.ceil(high)), resolution,
                    frame.x + Math.min(frame.nx * back, frame.nx * front) - Math.abs(frame.nz) * width,
                    frame.z + Math.min(frame.nz * back, frame.nz * front) - Math.abs(frame.nx) * width,
                    frame.x + Math.max(frame.nx * back, frame.nx * front) + Math.abs(frame.nz) * width,
                    frame.z + Math.max(frame.nz * back, frame.nz * front) + Math.abs(frame.nx) * width);
        }

        boolean resolves(int step) { return step <= resolution; }

        @Override public boolean intersects(int x0, int z0, int x1, int z1) {
            return this.x0 <= x1 && this.z0 <= z1 && this.x1 >= x0 && this.z1 >= z0;
        }

        @Override public FlankGeology.Profile profile(HighlandTerrain land, int x, int z) {
            double dx = x - frame.x, dz = z - frame.z;
            double out = dx * frame.nx + dz * frame.nz, side = dz * frame.nx - dx * frame.nz;
            if (out < back || out > front || Math.abs(side) > width) return null;
            double warp = land.noise(x, z, 134, frame.seed) * 13;
            double heave = .55 * warp + land.noise(x, z, 38, frame.seed ^ 0xA472) * 4;
            return shape.slice(out, side, warp, heave);
        }
    }

    private record Body(Kind kind, double depth, double width, double height, double top,
                        double pitch, double tilt, double skew, double bearing, double seam) implements Shape {
        @Override public FlankGeology.Profile slice(double out, double side, double warp, double heave) {
            double along = side - skew * out + warp;
            if (Math.abs(along) > width + 15 || out < -.52 * depth - 12 || out > depth + 12) return null;
            double split = out + bearing * along + 2.2 * heave - .36 * depth;
            double crown = top - pitch * out + tilt * side + heave
                    - Math.min(19, height * .16) * smooth(split / 17);
            return new RockSlice(this, out, along, crown, (int) Math.floor(crown - height - 8), (int) Math.ceil(crown + 8));
        }
    }

    private record RockSlice(Body body, double out, double along, double crown, int low, int high)
            implements FlankGeology.Profile {
        @Override public boolean additionOnly() { return true; }

        @Override public double rock(int y, double rough) {
            double depth = crown - y + .48 * rough;
            if (depth <= 0 || depth >= body.height) return -1;
            double t = depth / body.height;
            double fault = depth - body.height * body.seam + .32 * along * body.bearing + rough;
            double shift = smooth(fault / (5 + .042 * body.height));
            double front = switch (body.kind) {
                case COLUMN -> body.depth * (.78 + .13 * Math.sin(t * Math.PI) - .08 * shift);
                case RIDGE -> body.depth * (1 - .22 * t - .17 * shift);
                case TERRACE, LEDGE -> body.depth * (1 - .13 * t - .37 * shift);
                default -> body.depth * (1 - .37 * shift - .33 * smooth((t - .52) / .48));
            };
            double side = Math.abs(along + body.width * .20 * t + rough);
            double wall = body.width * (1 - (body.kind == Kind.COLUMN ? .14 : .33) * t) - side;
            double back = .52 * body.depth + out - .31 * side;
            double nose = front - out - side * (body.kind == Kind.RIDGE ? .67 : .24) + rough;
            double foot = body.height - depth - Math.max(0, out) * .22;
            return Math.min(Math.min(wall, Math.min(back, nose)), Math.min(depth, foot));
        }

        @Override public double recess(int y, double rough) { return -1; }
    }

    private record Cut(Kind kind, double edge, double depth, double width, double height, double floor,
                       double front, double drift, double tilt) implements Shape {
        @Override public FlankGeology.Profile slice(double out, double side, double warp, double heave) {
            double distance = out - edge;
            double across = Math.abs(side - drift * distance + .35 * warp);
            double progress = smooth((distance + depth) / depth);
            double radius = width * (.52 + .61 * progress);
            double wall = radius - across;
            double back = distance + depth - across * (kind == Kind.ESCARPMENT ? .17 : .38) + .4 * heave;
            if (wall < -6 || back < -6 || distance > front) return null;
            double arc = Math.min(1, across / radius);
            double shelf = floor - .065 * distance + tilt * side + .44 * heave;
            double roof = shelf + height * (.70 + .30 * progress) * (1 - .41 * arc * arc);
            return new CutSlice(shelf, roof, wall, back, front - distance,
                    (int) Math.floor(shelf - 5), (int) Math.ceil(roof + 6));
        }
    }

    private record CutSlice(double floor, double roof, double side, double back, double front, int low, int high)
            implements FlankGeology.Profile {
        @Override public double rock(int y, double rough) { return -1; }

        @Override public double recess(int y, double rough) {
            return Math.min(Math.min(side + rough * .45, Math.min(back + rough * .52, front)),
                    Math.min(y - floor + rough * .23, roof - y + rough * .53));
        }
    }

    private static double resolvedSize(double radius, double depth, double height) {
        return 1.58 * Math.min(2 * radius, Math.min(depth, height));
    }

    private static double smooth(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double range(long seed, int part, double min, double max) {
        return min + (max - min) * unit(seed, part);
    }

    private static double unit(long seed, int part) { return .5 + .5 * HighlandTerrain.signed(seed, part); }
}
