package dev.abysscore.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.IntBinaryOperator;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Plans rooted spans and ruined gateways on the same relief used by the cubic generator. */
final class MassifLandmarks {
    private static final int CELL = CoastTerrain.CELL;
    private static final int OUTCROP_REACH = 8400;
    private static final int HANGING_REACH = 6100;
    private static final int BRANCH_REACH = 6550;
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
    private final boolean hanging;
    private final boolean branching;
    private final IntBinaryOperator rockSurface;
    private final AtomicReferenceArray<Region> regions = new AtomicReferenceArray<>(256);

    MassifLandmarks(HighlandTerrain land, VanillaSummits summits, boolean hanging, boolean branching) {
        this(land, summits, hanging, branching, null);
    }

    MassifLandmarks(HighlandTerrain land, VanillaSummits summits, boolean hanging, boolean branching,
                    IntBinaryOperator rockSurface) {
        this.land = land;
        this.summits = summits;
        this.hanging = hanging;
        this.branching = branching;
        this.rockSurface = rockSurface;
    }

    Plan intersecting(int minX, int minZ, int width) {
        int maxX = minX + width - 1, maxZ = minZ + width - 1;
        int reach = hanging ? hangingReach() : OUTCROP_REACH;
        List<Root> roots = new ArrayList<>();
        List<Gate> gates = new ArrayList<>();
        List<HangingIsland> islands = new ArrayList<>();
        for (int rz = -Math.floorDiv(reach - minZ, CELL); rz <= Math.floorDiv(maxZ + reach, CELL); rz++) {
            for (int rx = -Math.floorDiv(reach - minX, CELL); rx <= Math.floorDiv(maxX + reach, CELL); rx++) {
                var plan = region(rx, rz);
                for (var root : plan.roots()) {
                    double margin = root.margin();
                    if (Math.max(root.x(), root.endX()) + margin >= minX
                            && Math.min(root.x(), root.endX()) - margin <= maxX
                            && Math.max(root.z(), root.endZ()) + margin >= minZ
                            && Math.min(root.z(), root.endZ()) - margin <= maxZ) roots.add(root);
                }
                for (var gate : plan.gates()) {
                    if (gate.x() + gate.width() >= minX && gate.x() - gate.width() <= maxX
                            && gate.z() + gate.width() >= minZ && gate.z() - gate.width() <= maxZ) gates.add(gate);
                }
                for (var island : plan.islands()) {
                    if (island.x() + island.reach() >= minX && island.x() - island.reach() <= maxX
                            && island.z() + island.reach() >= minZ && island.z() - island.reach() <= maxZ)
                        islands.add(island);
                }
            }
        }
        return roots.isEmpty() && gates.isEmpty() && islands.isEmpty() ? Plan.EMPTY
                : new Plan(List.copyOf(roots), List.copyOf(gates), List.copyOf(islands));
    }

    int islandSurface(int x, int z, int mainland) {
        int surface = mainland;
        int reach = hangingReach();
        for (int rz = -Math.floorDiv(reach - z, CELL); rz <= Math.floorDiv(z + reach, CELL); rz++) {
            for (int rx = -Math.floorDiv(reach - x, CELL); rx <= Math.floorDiv(x + reach, CELL); rx++) {
                surface = Math.max(surface, region(rx, rz).islandSurface(x, z, mainland));
            }
        }
        return surface;
    }

    private int hangingReach() { return branching ? BRANCH_REACH : HANGING_REACH; }

    private Plan region(int rx, int rz) {
        long key = ((long) rx << 32) | (rz & 0xFFFFFFFFL);
        int slot = (int) MassifTerrain.mix(key) & (regions.length() - 1);
        Region cached = regions.get(slot);
        if (cached != null && cached.key() == key) return cached.plan();
        var coast = land.coast;
        var main = coast.centre(rx, rz);
        List<Root> roots = new ArrayList<>();
        List<Gate> gates = new ArrayList<>();
        List<HangingIsland> hangingIslands = new ArrayList<>();
        if (main != null) {
            long bits = land.hash(rx, rz, 0xA6B90CL);
            var crown = gateway(main, bits, true);
            if (crown != null) gates.add(crown);
            if (hanging) {
                if (main.peak() >= 1300 && (rx == 0 && rz == 0 || (bits & 3) != 0))
                    hangIslands(main, bits, hangingIslands, roots);
                if (branching) growBranches(hangingIslands, roots, gates);
            } else {
                addOutcrops(coast.stackCenters(rx, rz), main, bits, roots, gates);
            }
        }
        var plan = new Plan(List.copyOf(roots), List.copyOf(gates), List.copyOf(hangingIslands));
        regions.set(slot, new Region(key, plan));
        return plan;
    }

    private void addOutcrops(List<CoastTerrain.Centre> islands, CoastTerrain.Centre main, long bits,
                             List<Root> roots, List<Gate> gates) {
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

    private void hangIslands(CoastTerrain.Centre main, long seed, List<HangingIsland> islands, List<Root> roots) {
        double phase = HighlandTerrain.signed(seed, 11) * Math.PI;
        int anchorY = Math.clamp((int) main.peak() - 115, 1260, 1440);
        nextDirection:
        for (int i = 0; i < 7 && islands.size() < 5; i++) {
            long bits = MassifTerrain.mix(seed + i * 0xD1B54A32D192ED03L);
            double angle = phase + 2 * Math.PI * i / 7 + .28 * HighlandTerrain.signed(bits, 9);
            double dx = Math.cos(angle), dz = Math.sin(angle);
            int radius = 35 + (int) (bits & 31);
            int depth = (branching ? 68 : 46) + (int) (bits >>> 9 & 31);
            int top = Math.max(1235, anchorY - 100 + (int) (bits >>> 17 & 127));
            for (int d = 350; d < 3800; d += 24) {
                double sx = main.x() + dx * d, sz = main.z() + dz * d;
                int height = relief(sx, sz);
                if (height < anchorY + 13 || height > anchorY + 65) continue;
                for (int span = 116 + radius; span <= 340; span += 36) {
                    int x = (int) Math.round(sx + span * dx), z = (int) Math.round(sz + span * dz);
                    if (!clearBelow(x, z, radius, top - depth - 50, islands)) continue;
                    double length = Math.hypot(x - sx, z - sz);
                    int endY = top - depth / 2;
                    if (!clearSpan(sx, sz, x, z, anchorY, endY)) continue;
                    if (branching) {
                        boolean shrine = shrine(radius, bits, islands.size());
                        islands.add(HangingIsland.crag(x, z, top, radius, depth, bits, shrine));
                        roots.add(wovenRoot(sx, sz, x, z, anchorY, endY, 1.53, bits));
                    } else {
                        islands.add(HangingIsland.create(x, z, top, radius, depth, bits));
                        roots.add(new Root(sx, sz, (x - sx) / length, (z - sz) / length, length, anchorY, endY, bits));
                    }
                    continue nextDirection;
                }
            }
        }
    }

    private void growBranches(List<HangingIsland> islands, List<Root> roots, List<Gate> gates) {
        int primary = islands.size();
        for (int i = 0; i < primary; i++) {
            var island = islands.get(i);
            var root = roots.get(i);
            long bits = island.seed();
            int turn = (bits & 1) == 0 ? 1 : -1;
            var joint = root.joint(.53);
            int sideX = (int) Math.round(island.x() - root.dz() * island.radius() * .47 * turn);
            int sideZ = (int) Math.round(island.z() + root.dx() * island.radius() * .47 * turn);
            var rock = island.rock(sideX, sideZ);
            int sideY = rock.bottom() + (rock.top() - rock.bottom()) / 3;
            roots.add(wovenRoot(joint.x(), joint.z(), sideX, sideZ, joint.y(), sideY, .78, ~bits));
            double outward = Math.atan2(root.dz(), root.dx());
            addSatellite(island, root.joint(.66), outward + .96 * turn, 25 + (int) (bits >>> 6 & 15),
                    island.y() - 69, bits ^ 0xFB46L, islands, roots);
            addSatellite(island, root.joint(.80), outward - .91 * turn, 14 + (int) (bits >>> 13 & 15),
                    island.y() - 125, bits ^ 0xA13L, islands, roots);
            if (shrine(island.radius(), bits, i)) {
                int gx = island.x() + island.radius() / 4, gz = island.z() + island.radius() / 5;
                var cap = island.rock(gx, gz);
                gates.add(new Gate(gx, cap.top() + 1, gz, 6, (bits & 4) == 0, bits, true));
            }
        }
    }

    private void addSatellite(HangingIsland parent, Joint joint, double angle, int radius, int top, long bits,
                              List<HangingIsland> islands, List<Root> roots) {
        int depth = 25 + (int) Math.round(radius * .79);
        int height = Math.max(1232, top);
        for (double bend : new double[]{0, .28, -.28, .52, -.52, .78, -.78}) {
            double dx = Math.cos(angle + bend), dz = Math.sin(angle + bend);
            for (int distance = parent.radius() + radius + 52; distance <= 282; distance += 32) {
                int x = parent.x() + (int) Math.round(distance * dx);
                int z = parent.z() + (int) Math.round(distance * dz);
                if (!clearBelow(x, z, radius, height - depth - 35, islands)) continue;
                var route = wovenRoot(joint.x(), joint.z(), x, z, joint.y(), height - depth / 2, .70, bits);
                int clear = 0;
                for (int i = 4; i <= 9; i++) {
                    var site = route.joint(i / 10.0);
                    if (relief(site.x(), site.z()) < site.y() - 13) clear++;
                }
                if (clear < 4) continue;
                islands.add(HangingIsland.crag(x, z, height, radius, depth, bits, false));
                roots.add(route);
                return;
            }
        }
    }

    private static boolean shrine(int radius, long bits, int index) {
        return index == 0 && radius >= 38 || radius >= 46 && (bits >>> 23 & 3) == 1;
    }

    private static Root wovenRoot(double x, double z, int endX, int endZ, int y, int endY, double weight, long bits) {
        double dx = endX - x, dz = endZ - z, length = Math.hypot(dx, dz);
        double sweep = Math.min(42, length * .19) * (HighlandTerrain.signed(bits, 15) > 0 ? 1 : -1);
        return new Root(x, z, dx / length, dz / length, length, y, endY, bits, sweep, weight);
    }

    private boolean clearBelow(int x, int z, int radius, int maxGround, List<HangingIsland> islands) {
        for (var neighbor : islands) {
            if (Math.hypot(x - neighbor.x(), z - neighbor.z()) < radius + neighbor.reach() + 42) return false;
        }
        int step = (radius + radius / 4 + 2) / 2;
        for (int oz = -2 * step; oz <= 2 * step; oz += step) {
            for (int ox = -2 * step; ox <= 2 * step; ox += step) {
                if (relief(x + ox, z + oz) > maxGround) return false;
            }
        }
        return true;
    }

    private boolean clearSpan(double x, double z, int endX, int endZ, int startY, int endY) {
        int clear = 0;
        for (int i = 4; i <= 9; i++) {
            double t = i / 10.0;
            double y = startY + (endY - startY) * t;
            if (relief(x + (endX - x) * t, z + (endZ - z) * t) < y - 59) clear++;
        }
        return clear >= 5;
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
        int wx = (int) Math.round(x), wz = (int) Math.round(z);
        return rockSurface == null ? land.relief(wx, wz) : rockSurface.applyAsInt(wx, wz);
    }

    private int ground(double x, double z) {
        int wx = (int) Math.round(x), wz = (int) Math.round(z);
        return rockSurface == null ? summits.height(wx, wz) : rockSurface.applyAsInt(wx, wz);
    }

    record Plan(List<Root> roots, List<Gate> gates, List<HangingIsland> islands) {
        static final Plan EMPTY = new Plan(List.of(), List.of(), List.of());

        List<HighlandFeatures.Span> spans(int x, int z, int ground, int scale, boolean trail, boolean wet, boolean stony) {
            if (this == EMPTY) return List.of();
            List<HighlandFeatures.Span> spans = new ArrayList<>();
            int rootFloor = trail ? ground + VanillaSummits.EXTRA : ground;
            if (scale <= 16) for (var root : roots) root.at(x, z, rootFloor, scale, spans);
            for (var island : islands) island.spans(x, z, ground, scale, stony, spans);
            if (scale <= 8) for (var gate : gates) {
                if (gate.island()) gate.at(x, z, islandSurface(x, z, ground), spans);
                else if (!trail && !wet) gate.at(x, z, ground, spans);
            }
            return spans;
        }

        int islandSurface(int x, int z, int mainland) {
            int height = mainland;
            for (var island : islands) {
                var rock = island.rock(x, z);
                if (rock != null && rock.bottom() > mainland + 12) height = Math.max(height, rock.top());
            }
            return height;
        }
    }

    record Joint(double x, int y, double z) {}

    record Root(double x, double z, double dx, double dz, double length, int y, int endY, long bits,
                double sweep, double weight) {
        Root(double x, double z, double dx, double dz, double length, int y, long bits) {
            this(x, z, dx, dz, length, y, y, bits);
        }

        Root(double x, double z, double dx, double dz, double length, int y, int endY, long bits) {
            this(x, z, dx, dz, length, y, endY, bits, 0, 1);
        }

        double endX() { return x + dx * length; }
        double endZ() { return z + dz * length; }
        double margin() { return ROOT_MARGIN + 1.25 * Math.abs(sweep); }

        Joint joint(double t) {
            double across = bend(t);
            return new Joint(x + dx * t * length - dz * across, elevation(t, 28, 0), z + dz * t * length + dx * across);
        }

        private double bend(double t) {
            double phase = (bits & 255) * (Math.PI / 128);
            double swell = 4 * t * (1 - t);
            return (Math.sin(t * 9 + phase) * 9 + Math.sin(t * 20 + phase) * 3) * swell
                    + Math.sin(17 * t + phase) * 2
                    + sweep * Math.sin(Math.PI * t) * (Math.sin(2 * Math.PI * t) + .27);
        }

        void at(int wx, int wz, int ground, int scale, List<HighlandFeatures.Span> out) {
            double rx = wx - x, rz = wz - z;
            double along = rx * dx + rz * dz, across = -rx * dz + rz * dx;
            if (Math.abs(across) > margin() || along < -ROOT_MARGIN || along > length + ROOT_MARGIN
                    || ground > Math.max(y, endY) + 18) return;
            int first = out.size();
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
            if (sweep != 0 && scale <= 2 && out.size() > first) {
                growMoss(wx, wz, ground, first, out);
            }
        }

        private void growMoss(int x, int z, int ground, int first, List<HighlandFeatures.Span> out) {
            long fleck = MassifTerrain.mix(bits ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xD1B54A32D192ED03L));
            int patchX = Math.floorDiv(x, 7), patchZ = Math.floorDiv(z, 7);
            long patch = MassifTerrain.mix(bits ^ (patchX * 0x9E3779B97F4A7C15L) ^ (patchZ * 0xD1B54A32D192ED03L));
            if ((patch & 15) > 2 || (fleck & 7) == 0) return;
            int high = Integer.MIN_VALUE, low = Integer.MAX_VALUE;
            for (int i = first; i < out.size(); i++) {
                high = Math.max(high, out.get(i).high());
                low = Math.min(low, out.get(i).low());
            }
            if (high - low < 2) return;
            out.add(new HighlandFeatures.Span(high + 1, high + 1, Blocks.MOSS_CARPET.defaultBlockState()));
            if (low > ground + 12 && (fleck >>> 12 & 7) < 3) {
                int tip = low - 3 - (int) (fleck >>> 16 & 7);
                out.add(new HighlandFeatures.Span(tip + 1, low - 1, Blocks.CAVE_VINES_PLANT.defaultBlockState()));
                out.add(new HighlandFeatures.Span(tip, tip, Blocks.CAVE_VINES.defaultBlockState()));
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
            double radius = Math.max(thickness * weight + 2.5, coarseRadius);
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            for (int n = Math.max(0, (int) Math.ceil((along - radius - start) / step));
                 n <= Math.min(count, (int) Math.floor((along + radius - start) / step)); n++) {
                double d = start + n * step, t = d / length, u = (double) n / count;
                double arch = 4 * t * (1 - t);
                double taper = Math.sin(Math.PI * u);
                double bend = bend(t) + bow * taper * weight;
                double tip = tipDrop < 0 ? 1 - u : u;
                double r = tipDrop == 0 ? thickness * weight * (.48 + .52 * taper) + 2.2 * (1 - arch)
                        : 1 + thickness * weight * (1 - tip);
                int cy = elevation(t, 28 + (dip - 28) * taper, Math.abs(tipDrop) * tip * tip);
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

        private int elevation(double t, double dip, double fray) {
            double phase = (bits & 255) * (Math.PI / 128);
            double swell = 4 * t * (1 - t);
            return (int) Math.round(y + (endY - y) * t - dip * swell
                    + Math.cos(t * 15 + phase) * 12 * swell - fray);
        }
    }

    record Gate(int x, int y, int z, int width, boolean turned, long bits, boolean island) {
        Gate(int x, int y, int z, int width, boolean turned, long bits) { this(x, y, z, width, turned, bits, false); }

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
