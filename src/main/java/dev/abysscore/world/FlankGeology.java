package dev.abysscore.world;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** The composed rock volume shared by cubic generation and Chunks3 far terrain. */
final class FlankGeology {
    private static final double JOIN = 4.5;
    private final HighlandTerrain land;
    private final boolean fractured;
    private final boolean weathered;
    private final boolean naturalized;
    private final boolean structured;
    private final MassifFlanks massifs;
    private final WallGeology walls;
    private final int cell, reach, noiseOffset;
    private final AtomicReferenceArray<Anchor> anchors = new AtomicReferenceArray<>(2048);

    FlankGeology(HighlandTerrain land, boolean fractured, VanillaSummits summits, boolean macroFlanks,
                 boolean layeredWalls, boolean independent, boolean weathered, boolean naturalized, boolean structured) {
        this.land = land;
        this.fractured = fractured;
        this.weathered = weathered;
        this.naturalized = naturalized;
        this.structured = structured;
        massifs = macroFlanks && !layeredWalls ? new MassifFlanks(land, summits) : null;
        walls = layeredWalls ? new WallGeology(land, summits, independent, weathered, naturalized, structured) : null;
        cell = fractured ? RockyFlanks.CELL : 336;
        reach = fractured ? RockyFlanks.REACH : 480;
        noiseOffset = fractured ? (int) (land.hash(0, 0, 0xC3145BL) & 0xFFFFF) : 0;
    }

    Plan plan(int x0, int z0, int x1, int z1) {
        return plan(x0, z0, x1, z1, 1);
    }

    WallGeology.Column wallColumn(int x, int z, VanillaSummits.Profile column) {
        return walls.column(x, z, column);
    }

    boolean climbLane(int x, int z, int y) { return walls != null && walls.climbLane(x, z, y); }

    String describe(int x, int y, int z, VanillaSummits.Profile column) {
        return walls == null ? "legacy geometry" : walls.describe(x, y, z, column);
    }

    Plan plan(int x0, int z0, int x1, int z1, int step) {
        if (walls != null) return walls.plan(x0, z0, x1, z1, step);
        if (massifs != null) return massifs.plan(x0, z0, x1, z1, step);
        var volumes = new ArrayList<Volume>();
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int cz = Math.floorDiv(z0 - reach, cell); cz <= Math.floorDiv(z1 + reach, cell); cz++) {
            for (int cx = Math.floorDiv(x0 - reach, cell); cx <= Math.floorDiv(x1 + reach, cell); cx++) {
                Volume v = anchor(cx, cz);
                if (v == null || !v.intersects(x0, z0, x1, z1)) continue;
                volumes.add(v);
                low = Math.min(low, v.low());
                high = Math.max(high, v.high());
            }
        }
        return volumes.isEmpty() ? Plan.EMPTY : new Plan(volumes.toArray(Volume[]::new), low, high);
    }

    private Volume anchor(int cx, int cz) {
        long key = ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
        int slot = (int) MassifTerrain.mix(key) & (anchors.length() - 1);
        Anchor hit = anchors.get(slot);
        if (hit != null && hit.key == key) return hit.volume;

        Volume volume = fractured ? RockyFlanks.anchor(land, cx, cz) : legacyAnchor(cx, cz);
        anchors.set(slot, new Anchor(key, volume));
        return volume;
    }

    private Volume legacyAnchor(int cx, int cz) {
        long seed = land.hash(cx, cz, 0x3945F194CA77L);
        for (int attempt = 0; attempt < 5; attempt++) {
            long bits = MassifTerrain.mix(seed + attempt * 0x9E3779B97F4A7C15L);
            int x = cx * cell + (int) (unit(bits, 0) * cell);
            int z = cz * cell + (int) (unit(bits, 1) * cell);
            int y = land.baseRelief(x, z);
            if (y < 520 || y > 1480) continue;
            double dx = land.baseRelief(x - 44, z) - land.baseRelief(x + 44, z);
            double dz = land.baseRelief(x, z - 44) - land.baseRelief(x, z + 44);
            double gradient = Math.hypot(dx, dz) / 88;
            if (gradient < .42) continue;
            double angle = Math.atan2(dz, dx) + .36 * HighlandTerrain.signed(bits, 2);
            double nx = Math.cos(angle), nz = Math.sin(angle);
            int root = land.baseRelief((int) Math.round(x - 44 * nx), (int) Math.round(z - 44 * nz));
            int drop = land.baseRelief((int) Math.round(x + 80 * nx), (int) Math.round(z + 80 * nz));
            if (root < y - 9 || drop > y - 33) continue;
            return new LegacyVolume(land, x, y, z, nx, nz, bits);
        }
        return null;
    }

    interface Volume {
        int low();
        int high();
        boolean intersects(int x0, int z0, int x1, int z1);
        Profile profile(HighlandTerrain land, int x, int z);
    }

    interface Profile {
        int low();
        int high();
        default boolean additionOnly() { return false; }
        double rock(int y, double rough);
        double recess(int y, double rough);
    }

    record Plan(Volume[] volumes, int low, int high) {
        static final Plan EMPTY = new Plan(new Volume[0], Integer.MAX_VALUE, Integer.MIN_VALUE);
    }

    Field field(Plan plan, int x, int z, VanillaSummits.Profile column) {
        int ground = column.ground();
        if (plan == Plan.EMPTY || column.water() > ground || fractured && column.riverBank()
                || fractured && massifs == null && walls == null && ground >= RockyFlanks.CROWN) return null;
        ArrayList<Profile> profiles = null;
        var wall = walls == null ? null : walls.column(x, z, column);
        int low = wall == null ? Integer.MAX_VALUE : wall.low();
        int high = wall == null ? Integer.MIN_VALUE : wall.high();
        for (Volume volume : plan.volumes) {
            if (weathered && column.riverMargin() < 24) break;
            if (!volume.intersects(x, z, x, z)) continue;
            Profile profile = volume.profile(land, x, z);
            if (profile == null) continue;
            int profileLow = Math.clamp(profile.low(), MassifTerrain.FLOOR + 1, MassifTerrain.CEILING);
            int profileHigh = Math.clamp(profile.high(), MassifTerrain.FLOOR + 1, MassifTerrain.CEILING);
            int bottom = profile.additionOnly() ? Math.max(profileLow, ground + 1) : profileLow;
            if (bottom > profileHigh) continue;
            if (profiles == null) profiles = new ArrayList<>(2);
            profiles.add(profile);
            low = Math.min(low, bottom);
            high = Math.max(high, profileHigh);
        }
        if (profiles == null && wall == null) return null;
        boolean macro = massifs != null || walls != null;
        if (macro) {
            low = Math.max(low, MassifTerrain.FLOOR + 1);
            high = Math.min(high, MassifTerrain.CEILING);
            if (walls == null && column.onSummit() && high >= ground - 38 && plateauInterior(x, z, ground))
                high = Math.min(high, ground - 39);
            if (low > high) return null;
        }
        int headroom = 0;
        if (!fractured && ground + EscarpmentPaths.CLIMB_HEIGHT + 2 >= low && ground - EscarpmentPaths.CLIMB_HEIGHT <= high
                && land.track(x, z, ground))
            headroom = land.escarpments.climbFace(x, z, ground) ? EscarpmentPaths.CLIMB_HEIGHT + 2 : 3;
        return new Field(x, z, ground, headroom, low, high,
                profiles == null ? Field.NO_DETAILS : profiles.toArray(Profile[]::new), fractured, macro, noiseOffset, wall, naturalized);
    }

    private boolean plateauInterior(int x, int z, int ground) {
        // A wide, continuous crown needs a cover of soil and rock. The rim may still fracture.
        int west = land.relief(x - 44, z), east = land.relief(x + 44, z);
        int north = land.relief(x, z - 44), south = land.relief(x, z + 44);
        int low = Math.min(Math.min(west, east), Math.min(north, south));
        int high = Math.max(Math.max(west, east), Math.max(north, south));
        return low >= ground - 29 && high - low <= 39;
    }

    static final class Field {
        private static final Profile[] NO_DETAILS = new Profile[0];
        final int ground, low, high;
        private final int x, z;
        private final int headroom;
        private final Profile[] profiles;
        private final boolean fractured;
        private final boolean macro;
        private final int noiseOffset;
        private final WallGeology.Column wall;
        private final boolean naturalized;

        Field(int x, int z, int ground, int headroom, int low, int high, Profile[] profiles,
              boolean fractured, boolean macro, int noiseOffset, WallGeology.Column wall, boolean naturalized) {
            this.x = x;
            this.z = z;
            this.ground = ground;
            this.headroom = headroom;
            this.low = low;
            this.high = high;
            this.profiles = profiles;
            this.fractured = fractured;
            this.macro = macro;
            this.noiseOffset = noiseOffset;
            this.wall = wall;
            this.naturalized = naturalized;
        }

        boolean solid(int y) {
            if (y < low || y > high) return y <= ground;
            if (fractured) return fracturedRock(y);
            // Clearance follows the existing rock steps, including the vertical climbing faces.
            int footing = headroom > 3 ? EscarpmentPaths.CLIMB_HEIGHT : 1;
            if (headroom > 0 && y >= ground - footing && y <= ground + headroom) return y <= ground;
            double base = (ground + .5 - y) * .68;
            double addition = -JOIN, recess = -JOIN;
            // Both envelopes are maxima, so the result is independent of the query region and cache order.
            double rough = noise(x, y, z, 31) * 6 + noise(x, y, z, 11) * 2.5;
            if (naturalized) {
                rough += noise(x, y, z, 64) * 12
                        + noise(x, y, z, 18) * 5
                        + noise(x, y, z, 5) * 1.2;
            }
            for (Profile p : profiles) {
                if (y < p.low() || y > p.high()) continue;
                addition = Math.max(addition, p.rock(y, rough));
                recess = Math.max(recess, p.recess(y, rough));
            }
            double rock = join(base, addition, JOIN);
            return -join(-rock, Math.min(recess, 38 - rock), 2.5) > 0;
        }

        private boolean fracturedRock(int y) {
            boolean solid = wall == null ? y <= ground : wall.solid(y, ground);
            if (macro) {
                for (Profile profile : profiles) {
                    if (y < profile.low() || y > profile.high()) continue;
                    return evaluateFractures(y, solid);
                }
                return solid;
            }
            return evaluateFractures(y, solid);
        }

        private boolean evaluateFractures(int y, boolean solid) {
            double rough = noise(x + noiseOffset, y, z - noiseOffset, 43) * 6
                    + noise(x + noiseOffset, y, z - noiseOffset, 13) * 2.5;
            if (naturalized) {
                rough += noise(x + noiseOffset, y, z - noiseOffset, 64) * 12
                        + noise(x + noiseOffset, y, z - noiseOffset, 18) * 5
                        + noise(x + noiseOffset, y, z - noiseOffset, 5) * 1.2;
            }
            for (Profile p : profiles) {
                if (y < p.low() || y > p.high()) continue;
                if (p.recess(y, rough) > 0) return false;
                if (!solid && p.rock(y, rough) > 0) solid = true;
            }
            return solid;
        }

        int change(int y) {
            return solid(y) ? (y > ground ? 1 : 0) : (y <= ground ? -1 : 0);
        }

        WallGeology.Coverage wallCoverage(int y, int scale) {
            return wall == null ? null : wall.coverage(y, scale, ground);
        }

        WallGeology.Coverage coverage(int y, int scale) {
            for (var profile : profiles) {
                if (y + scale <= profile.low() || y > profile.high()) continue;
                int added = 0, cut = 0, cap = Integer.MIN_VALUE, naturalTop = Math.min(ground, y + scale - 1);
                for (int h = y + scale - 1; h >= y; h--) {
                    if (h > ground && solid(h)) {
                        added++;
                        cap = Math.max(cap, h);
                    } else if (h <= ground && !solid(h)) {
                        cut++;
                        if (h == naturalTop) naturalTop--;
                    }
                }
                return new WallGeology.Coverage(added, cut, cap, naturalTop);
            }
            return wallCoverage(y, scale);
        }

        void markCubes(BitSet cubes, int floor, int margin) {
            if (wall != null) {
                int[] changes = wall.changes();
                for (int i = 0; i < changes.length; i += 2)
                    mark(cubes, floor, changes[i], changes[i + 1], margin);
            }
            for (var profile : profiles) mark(cubes, floor, profile.low(), profile.high(), margin);
        }

        private static void mark(BitSet cubes, int floor, int first, int last, int margin) {
            // Adjacent cubes can still contain the floor, shaded vegetation or the foot of a climb.
            int low = Math.max(0, (first - margin - floor) >> 4);
            int high = ((last + margin - floor) >> 4) + 1;
            if (high > low) cubes.set(low, high);
        }

        int surface(int baseSurface) {
            return surface(baseSurface, 1);
        }

        int surface(int baseSurface, int step) {
            if (fractured && step >= 4) return coarseSurface(baseSurface, step);
            if (baseSurface > high) return baseSurface;
            int bottom = Math.floorDiv(low, step) * step;
            for (int y = Math.floorDiv(high, step) * step; y >= bottom; y -= step) {
                if (!surfaceRock(y, baseSurface)) continue;
                int cap = Math.min(high, y + step - 1);
                while (cap > y && !surfaceRock(cap, baseSurface)) cap--;
                return cap;
            }
            return Math.min(baseSurface, bottom - 1);
        }

        private boolean surfaceRock(int y, int baseSurface) {
            return (y > ground || y <= baseSurface) && solid(y);
        }

        boolean solidInCell(int y, int scale) {
            int middle = y + scale / 2;
            boolean center = solid(middle);
            return solid(y + scale / 4) == center || solid(y + scale * 3 / 4) == center ? center : !center;
        }

        private int coarseSurface(int baseSurface, int scale) {
            int first = Math.floorDiv(low, scale) * scale;
            for (int y = Math.floorDiv(Math.max(baseSurface, high), scale) * scale; y >= first; y -= scale) {
                boolean rock = solidInCell(y, scale);
                boolean baseRock = y + scale / 2 <= ground;
                if (rock == baseRock ? y > baseSurface : !rock) continue;
                int cap = y + scale - 1;
                while (cap > y && !surfaceRock(cap, baseSurface)) cap--;
                return cap;
            }
            return Math.min(baseSurface, first - 1);
        }
    }

    private static final class LegacyVolume implements Volume {
        final int x, z, low, high;
        final double nx, nz, extent, elevation, reach, width, thickness, pitch, tilt, skew;
        final double notchSide, notchWidth, notchDepth, notchHeight, drop, mouth, front;
        final double shear, seam, rib, capStep, bearing;
        final boolean openFlank;
        final long bits;

        LegacyVolume(HighlandTerrain land, int x, int y, int z, double nx, double nz, long bits) {
            this.x = x;
            this.z = z;
            this.nx = nx;
            this.nz = nz;
            this.bits = bits;
            elevation = y + 3 + 12 * unit(bits, 3);
            reach = 95 + 108 * unit(bits, 4);
            width = 63 + 95 * unit(bits, 5);
            thickness = 55 + 110 * unit(bits, 6);
            pitch = .07 + .115 * unit(bits, 7);
            tilt = .13 * HighlandTerrain.signed(bits, 8);
            skew = .32 * HighlandTerrain.signed(bits, 9);
            shear = .15 + .12 * unit(bits, 17);
            seam = thickness * (.24 + .22 * unit(bits, 18));
            rib = thickness * (.16 + .14 * unit(bits, 19));
            capStep = 3 + 7 * unit(bits, 20);
            bearing = .48 + .31 * HighlandTerrain.signed(bits, 21);
            notchSide = width * (.47 + .18 * unit(bits, 16)) * (unit(bits, 10) < .5 ? -1 : 1);
            notchWidth = 14 + 31 * unit(bits, 11);
            notchDepth = 23 + 31 * unit(bits, 12);
            notchHeight = 7 + 12 * unit(bits, 13);
            drop = thickness * (.33 + .23 * unit(bits, 14)) + 17;
            front = 1.18 * reach + 26;
            // Locate the downslope daylight at the actual elevation of the recess. The
            // same radial offset would miss the wall entirely on a near-vertical flank.
            double edge = -32;
            while (edge < front && wallHeight(land, edge, notchSide) > elevation - drop) edge += 8;
            mouth = Math.clamp(edge + notchDepth * (.30 + .54 * unit(bits, 15)), -26, .79 * reach);
            openFlank = wallHeight(land, front, notchSide + .15 * (front - mouth))
                    < elevation - drop - .19 * (front - mouth) - 5;
            // Encloses the skewed rock, the open side of the recess, and their blend margins.
            double outer = front + 26;
            double lateral = Math.max(width + 38, Math.abs(notchSide) + .15 * (outer + 26) + 1.23 * notchWidth + 13);
            extent = Math.hypot(outer, lateral + Math.abs(skew) * outer);
            double relief = pitch * outer + Math.abs(tilt) * lateral + 34 + capStep;
            double cutLow = elevation - drop - .19 * (outer - mouth) - Math.abs(tilt) * .55 * lateral - 25;
            low = (int) Math.floor(Math.min(elevation - thickness - relief, cutLow));
            high = (int) Math.ceil(Math.max(elevation + relief, elevation - drop + notchHeight + relief));
        }

        @Override public int low() { return low; }
        @Override public int high() { return high; }
        @Override public boolean intersects(int x0, int z0, int x1, int z1) {
            return x + extent >= x0 && x - extent <= x1 && z + extent >= z0 && z - extent <= z1;
        }

        private int wallHeight(HighlandTerrain land, double out, double side) {
            double along = side + skew * out;
            return land.baseRelief((int) Math.round(x + nx * out - nz * along),
                    (int) Math.round(z + nz * out + nx * along));
        }

        @Override public Profile profile(HighlandTerrain land, int x, int z) {
            double out = (x - this.x) * nx + (z - this.z) * nz;
            double along = (z - this.z) * nx - (x - this.x) * nz - skew * out;
            boolean rock = out > -.97 * reach - 38 && out < 1.09 * reach + 38 && Math.abs(along) < width + 38;
            double acrossNotch = along - notchSide - .15 * (out - mouth);
            boolean notch = openFlank && out >= mouth - notchDepth - 13 && out < front + 26
                    && Math.abs(acrossNotch) < notchWidth * 1.23 + 13;
            if (!rock && !notch) return null;

            double heave = land.noise(x, z, 92, bits) * 8 + land.noise(x, z, 23, bits ^ 0x531F) * 3;
            double dislocation = out + bearing * along + heave * 2.4 - .19 * reach;
            double cap = elevation - pitch * out + tilt * along + heave - capStep * smooth(dislocation / 2.4);
            double floor = elevation - drop - .19 * (out - mouth) + tilt * .55 * acrossNotch + heave * .38;
            double opening = notchHeight * (.69 + .31 * smooth((out - mouth + notchDepth) / notchDepth));
            int bottom = (int) Math.floor(Math.min(rock ? cap - thickness : floor, notch ? floor : cap) - 18);
            int top = (int) Math.ceil(Math.max(rock ? cap : floor, notch ? floor + opening : cap) + 18);
            return new LegacyProfile(this, out, along, acrossNotch, cap, floor, opening, bottom, top, rock, notch);
        }
    }

    private record LegacyProfile(LegacyVolume v, double out, double along, double acrossNotch, double cap,
                                 double floor, double opening, int low, int high,
                                 boolean rock, boolean notch) implements Profile {
        @Override public double rock(int y, double rough) {
            if (!rock) return Double.NEGATIVE_INFINITY;
            double depth = cap - y;
            double taper = Math.clamp(depth / v.thickness, 0, 1);
            // Inclined fracture surfaces offset the outboard face over a few vertical samples.
            double plane = depth - v.seam + along * v.bearing * .29 - out * .13 + rough;
            double scarp = smooth(plane / 3.2);
            double spur = smooth((plane - v.rib * .52) / 2.7) - smooth((plane - v.rib) / 3.6);
            double edge = smooth((out / v.reach + .54) / .77);
            double center = v.reach * (.16 - .34 * taper - v.shear * scarp * edge + .17 * spur * edge);
            double radial = (out - center + rough) / (v.reach * (.88 - .34 * taper - .08 * scarp * edge));
            double lateral = (along + v.width * .19 * taper - rough) / (v.width * (1 - .42 * taper));
            double side = (1 - Math.sqrt(radial * radial + lateral * lateral)) * Math.min(v.reach, v.width);
            return Math.min(Math.min(depth + rough * .45, v.thickness - depth), side + rough * .45);
        }

        @Override public double recess(int y, double rough) {
            if (!notch) return Double.NEGATIVE_INFINITY;
            double width = v.notchWidth * (.72 + .51 * smooth((out - v.mouth + v.notchDepth) / v.notchDepth));
            double side = width - Math.abs(acrossNotch + rough * .65);
            double back = out - v.mouth + v.notchDepth - rough * .55;
            double arc = Math.min(1, Math.abs(acrossNotch) / width);
            double roof = floor + opening * (1 - .40 * arc * arc);
            // The broadening mouth runs out into open air along the downslope axis.
            double front = (v.front - out) * .70;
            return Math.min(Math.min(Math.min(side, back), front), Math.min(y - floor, roof - y + rough * .55));
        }
    }

    private record Anchor(long key, Volume volume) {}

    private static double unit(long bits, int part) { return .5 + .5 * HighlandTerrain.signed(bits, part); }

    private static double smooth(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double join(double a, double b, double radius) {
        double blend = Math.max(0, radius - Math.abs(a - b)) / radius;
        return Math.max(a, b) + blend * blend * (radius * .25);
    }

    private static double noise(int x, int y, int z, int size) {
        int ix = Math.floorDiv(x, size), iy = Math.floorDiv(y, size), iz = Math.floorDiv(z, size);
        double tx = smooth((x - ix * size) / (double) size);
        double ty = smooth((y - iy * size) / (double) size);
        double tz = smooth((z - iz * size) / (double) size);
        return lerp(layer(ix, iy, iz, size, tx, tz), layer(ix, iy + 1, iz, size, tx, tz), ty);
    }

    private static double layer(int ix, int iy, int iz, int salt, double x, double z) {
        long level = iy * 0x165667B19E3779F9L ^ salt;
        long west = ix * 0x9E3779B97F4A7C15L ^ level, east = (ix + 1) * 0x9E3779B97F4A7C15L ^ level;
        long north = iz * 0xC2B2AE3D27D4EB4FL, south = (iz + 1) * 0xC2B2AE3D27D4EB4FL;
        return lerp(lerp(HighlandTerrain.signed(west ^ north, 0), HighlandTerrain.signed(east ^ north, 0), x),
                lerp(HighlandTerrain.signed(west ^ south, 0), HighlandTerrain.signed(east ^ south, 0), x), z);
    }

    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }
}
