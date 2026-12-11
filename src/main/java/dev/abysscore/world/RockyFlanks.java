package dev.abysscore.world;

/** Fractured buttresses and daylight cuts for generation 24. Coordinates are local to each flank. */
final class RockyFlanks implements FlankGeology.Volume {
    static final int CELL = 256;
    static final int REACH = 560;
    static final int CROWN = 1460;
    static final int MAX_LOD_STEP = 128;
    private static final double OUT_LIMIT = 415, IN_LIMIT = 201, SIDE_LIMIT = 260;

    private final Frame frame;
    private final Buttress rock;
    private final Recess pocket, fracture;
    private final int low, high, minX, maxX, minZ, maxZ;

    private RockyFlanks(HighlandTerrain land, Frame frame, int y, long seed) {
        this.frame = frame;
        double width = range(seed, 5, 68, 153);
        rock = new Buttress(Math.min(y + range(seed, 3, 10, 34), CROWN - 68),
                range(seed, 4, 176, 304), width, range(seed, 6, 105, 212),
                range(seed, 7, .025, .115), range(seed, 8, -.10, .10), range(seed, 9, -.31, .31),
                range(seed, 10, .31, .53), range(seed, 11, 33, 75),
                range(seed, 12, 8, 14), range(seed, 13, -.64, .64));

        double side = width * range(seed, 14, .30, .65) * (unit(seed, 15) < .5 ? 1 : -1);
        double floor = rock.top - rock.thickness * range(seed, 16, .64, .93);
        pocket = recess(land, side, floor, range(seed, 17, 15, 41), range(seed, 18, 30, 75),
                range(seed, 19, 9, 25), range(seed, 20, -.17, .17));
        fracture = unit(seed, 21) < .76 ? recess(land, -side * .78, rock.top - rock.thickness
                        - range(seed, 22, 16, 59), range(seed, 23, 32, 63), range(seed, 24, 49, 99),
                range(seed, 25, 30, 58), range(seed, 26, -.12, .12)) : null;

        low = (int) Math.floor(Math.min(rock.top - rock.thickness - 115,
                Math.min(pocket.low(), fracture == null ? pocket.low() : fracture.low())));
        high = (int) Math.ceil(rock.top + 67);
        // Project the whole local footprint, including the mouths that extend beyond the rock.
        double west = Math.min(-frame.nx * IN_LIMIT, frame.nx * OUT_LIMIT) - Math.abs(frame.nz) * SIDE_LIMIT;
        double east = Math.max(-frame.nx * IN_LIMIT, frame.nx * OUT_LIMIT) + Math.abs(frame.nz) * SIDE_LIMIT;
        double north = Math.min(-frame.nz * IN_LIMIT, frame.nz * OUT_LIMIT) - Math.abs(frame.nx) * SIDE_LIMIT;
        double south = Math.max(-frame.nz * IN_LIMIT, frame.nz * OUT_LIMIT) + Math.abs(frame.nx) * SIDE_LIMIT;
        minX = frame.x + (int) Math.floor(west);
        maxX = frame.x + (int) Math.ceil(east);
        minZ = frame.z + (int) Math.floor(north);
        maxZ = frame.z + (int) Math.ceil(south);
    }

    static RockyFlanks anchor(HighlandTerrain land, int cx, int cz) {
        long seed = land.hash(cx, cz, 0x9E9B2260L);
        double best = Double.NEGATIVE_INFINITY;
        Frame frame = null;
        int height = 0;
        long shape = 0;
        for (int attempt = 0; attempt < 9; attempt++) {
            long bits = MassifTerrain.mix(seed + attempt * 0x9E3779B97F4A7C15L);
            int x = cx * CELL + (int) range(bits, 0, 0, CELL);
            int z = cz * CELL + (int) range(bits, 1, 0, CELL);
            int y = land.baseRelief(x, z);
            if (y < 520 || y > 1415) continue;
            double dx = land.baseRelief(x - 43, z) - land.baseRelief(x + 43, z);
            double dz = land.baseRelief(x, z - 43) - land.baseRelief(x, z + 43);
            if (dx * dx + dz * dz < 52 * 52) continue;
            double angle = Math.atan2(dz, dx) + range(bits, 2, -.37, .37);
            var candidate = new Frame(x, z, Math.cos(angle), Math.sin(angle), bits);
            int foot = candidate.ground(land, 164, 0);
            if (foot > y - 100 || candidate.ground(land, -64, 0) < y - 2) continue;
            double score = unit(bits, 27) + .25 * Math.min(1, (y - foot - 100) / 180.0);
            if (land.escarpments.nearTrack(x, z, 63)) score += .34;
            if (score <= best) continue;
            best = score;
            frame = candidate;
            height = y;
            shape = bits;
        }
        return frame == null ? null : new RockyFlanks(land, frame, height, shape);
    }

    private Recess recess(HighlandTerrain land, double side, double floor, double width, double depth,
                          double height, double drift) {
        // Follow a real cross-section inward from daylight at this height before cutting its back wall.
        double edge = -52;
        for (double out = 366; out >= -52; out -= 6) {
            double cap = rock.cap(out, side, frame.heave(land, out, side));
            int middle = (int) Math.round(floor + .45 * height);
            if (frame.ground(land, out, side) < middle - 2 && rock.density(out, side, cap, middle, 0) < -3) continue;
            edge = out;
            break;
        }
        return new Recess(edge, side, floor, width, depth, height, drift);
    }

    @Override public int low() { return low; }
    @Override public int high() { return high; }

    @Override public boolean intersects(int x0, int z0, int x1, int z1) {
        return minX <= x1 && maxX >= x0 && minZ <= z1 && maxZ >= z0;
    }

    @Override public FlankGeology.Profile profile(HighlandTerrain land, int x, int z) {
        double out = (x - frame.x) * frame.nx + (z - frame.z) * frame.nz;
        double side = (z - frame.z) * frame.nx - (x - frame.x) * frame.nz;
        double lateralReach = rock.width + Math.abs(rock.skew * out) + 10;
        boolean buttress = out > -IN_LIMIT && out < rock.reach + 38 && Math.abs(side) < lateralReach;
        var hollow = pocket.covers(out, side) ? pocket : null;
        var split = fracture != null && fracture.covers(out, side) ? fracture : null;
        if (!buttress && hollow == null && split == null) return null;
        double heave = frame.heave(land, x, z);
        double cap = rock.cap(out, side, heave);
        var pocketSlice = hollow == null ? null : hollow.slice(out, side, heave);
        var fractureSlice = split == null ? null : split.slice(out, side, heave);
        double bottom = buttress ? cap - rock.thickness - 12 : Double.POSITIVE_INFINITY;
        double top = buttress ? cap + 10 : Double.NEGATIVE_INFINITY;
        if (pocketSlice != null) {
            bottom = Math.min(bottom, pocketSlice.floor - 5);
            top = Math.max(top, pocketSlice.roof + 6);
        }
        if (fractureSlice != null) {
            bottom = Math.min(bottom, fractureSlice.floor - 5);
            top = Math.max(top, fractureSlice.roof + 6);
        }
        return new Slice(buttress ? rock : null, out, side, cap, pocketSlice, fractureSlice,
                (int) Math.floor(bottom), (int) Math.ceil(top));
    }

    private record Frame(int x, int z, double nx, double nz, long seed) {
        private int x(double out, double side) { return x + (int) Math.round(nx * out - nz * side); }
        private int z(double out, double side) { return z + (int) Math.round(nz * out + nx * side); }

        int ground(HighlandTerrain land, double out, double side) {
            return land.baseRelief(x(out, side), z(out, side));
        }

        double heave(HighlandTerrain land, double out, double side) {
            return heave(land, x(out, side), z(out, side));
        }

        double heave(HighlandTerrain land, int wx, int wz) {
            return 9 * land.noise(wx, wz, 94, seed) + 2.8 * land.noise(wx, wz, 24, seed ^ 0x769F);
        }
    }

    private record Buttress(double top, double reach, double width, double thickness, double pitch, double tilt,
                            double skew, double fractureAt, double setback, double step, double bearing) {
        double cap(double out, double side, double heave) {
            double split = out + bearing * side + 1.7 * heave - reach * .41;
            return top - pitch * out + tilt * side + heave - step * ramp(split / 2.2);
        }

        double density(double out, double side, double cap, int y, double rough) {
            double depth = cap - y + .42 * rough;
            if (depth <= 0 || depth >= thickness) return -1;
            double taper = depth / thickness;
            double fault = depth - thickness * fractureAt + .24 * side * bearing + .88 * rough;
            double front = reach - setback * ramp(fault / 3.2) - reach * .46 * ramp((taper - .57) / .43);
            double lateral = side - skew * out + width * .31 * taper + rough;
            double sideWall = width * (1 - .34 * taper) - Math.abs(lateral);
            double frontWall = front - out - .31 * Math.abs(lateral) + rough;
            double root = 172 + out - .47 * Math.abs(lateral);
            return Math.min(Math.min(sideWall, Math.min(frontWall, root)), Math.min(depth, thickness - depth));
        }
    }

    private record Recess(double edge, double side, double floor, double width, double depth, double height, double drift) {
        double low() { return floor - 25; }

        boolean covers(double out, double along) {
            return out > edge - depth - 14 && out < edge + 49
                    && Math.abs(along - side - drift * (out - edge)) < 1.16 * width + 10;
        }

        Opening slice(double out, double along, double heave) {
            double distance = out - edge;
            double progress = ramp((distance + depth) / depth);
            double across = Math.abs(along - side - drift * distance);
            double halfWidth = width * (.55 + .60 * progress);
            double arch = Math.min(1, across / halfWidth);
            double shelf = floor - .072 * distance + .35 * heave;
            double roof = shelf + height * (.72 + .28 * progress) * (1 - .43 * arch * arch);
            double back = distance + depth - .29 * across + .60 * heave;
            return new Opening(shelf, roof, halfWidth - across, back, 44 - distance);
        }
    }

    private record Opening(double floor, double roof, double side, double back, double front) {
        double density(int y, double rough) {
            return Math.min(Math.min(side + rough * .45, Math.min(back + rough * .52, front)),
                    Math.min(y - floor + rough * .20, roof - y + rough * .53));
        }
    }

    private record Slice(Buttress body, double out, double side, double cap, Opening pocket, Opening fracture,
                         int low, int high) implements FlankGeology.Profile {
        @Override public double rock(int y, double rough) {
            return body == null ? -1 : body.density(out, side, cap, y, rough);
        }

        @Override public double recess(int y, double rough) {
            return Math.max(pocket == null ? -1 : pocket.density(y, rough),
                    fracture == null ? -1 : fracture.density(y, rough));
        }
    }

    private static double ramp(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double range(long seed, int part, double min, double max) {
        return min + (max - min) * unit(seed, part);
    }

    private static double unit(long seed, int part) {
        return .5 + .5 * HighlandTerrain.signed(seed, part);
    }
}
