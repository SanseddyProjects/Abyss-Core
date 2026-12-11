package dev.abysscore.world;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.IntBinaryOperator;

/** Resolves the final spill point of an alluvial catchment against the assembled rock contours. */
final class RiverOutlets {
    private static final int REACH = 92, POOL_RIM = 4;
    private static final int BEARINGS = 24;
    private static final int[][] SIDES = {{1,0}, {0,1}, {-1,0}, {0,-1}};
    private final VanillaSummits summits;
    private final HighlandTerrain land;
    private final IntBinaryOperator surface;
    private final boolean coherent;
    private final AtomicReferenceArray<Route> routes = new AtomicReferenceArray<>(256);

    RiverOutlets(VanillaSummits summits, HighlandTerrain land, IntBinaryOperator surface) {
        this(summits, land, surface, false);
    }

    RiverOutlets(VanillaSummits summits, HighlandTerrain land, IntBinaryOperator surface, boolean coherent) {
        this.summits = summits;
        this.land = land;
        this.surface = surface;
        this.coherent = coherent;
    }

    Spill at(int x, int z, VanillaSummits.Profile profile) {
        // The channel is seeded by the plateau river, including in columns below its rim.
        if ((!coherent && profile.ground() < 700) || profile.water() > profile.ground()) return null;
        var spill = from(summits.outlet(x, z), x, z);
        if (spill != null) return spill;
        int dx = Watersheds.outletAcrossBoundary(x), dz = Watersheds.outletAcrossBoundary(z);
        if (dx != 0) spill = from(summits.outlet(x + dx, z), x, z);
        if (spill == null && dz != 0) spill = from(summits.outlet(x, z + dz), x, z);
        if (spill == null && dx != 0 && dz != 0) spill = from(summits.outlet(x + dx, z + dz), x, z);
        return spill;
    }

    private Spill from(Watersheds.Outlet terminal, int x, int z) {
        if (terminal == null || Math.abs(terminal.x() - x) > REACH + 1 || Math.abs(terminal.z() - z) > REACH + 1)
            return null;
        int slot = (int) land.hash(terminal.x(), terminal.z(), 0xD4EE7L) & (routes.length() - 1);
        var route = routes.get(slot);
        if (route == null || !route.terminal().equals(terminal)) {
            route = new Route(terminal, find(terminal));
            routes.set(slot, route);
        }
        for (var spill : route.spills())
            if (spill.x() == x && spill.z() == z) return spill;
        return null;
    }

    private List<Spill> find(Watersheds.Outlet terminal) {
        var pool = summits.sample(terminal.x(), terminal.z());
        if (pool.water() <= pool.ground()) return List.of();
        List<Spill> best = List.of();
        double downstream = Math.atan2(terminal.dz(), terminal.dx());
        for (int i = 0; i < BEARINGS; i++) {
            double angle = downstream + (i % 2 == 0 ? i : -i - 1) * Math.PI / (BEARINGS - 1);
            var candidate = trace(terminal, Math.cos(angle), Math.sin(angle), pool.water());
            if (!candidate.isEmpty() && (best.isEmpty() || candidate.size() < best.size())) best = candidate;
        }
        return best;
    }

    private List<Spill> trace(Watersheds.Outlet terminal, double dx, double dz, int level) {
        var channel = new ArrayList<Spill>();
        int x = terminal.x(), z = terminal.z(), ux = 0, uz = 0;
        for (int i = 1; i <= REACH; i++) {
            // Advance on one axis at a time so diagonal outlets share faces all the way to the lip.
            if ((ux + .5) * Math.abs(dz) <= (uz + .5) * Math.abs(dx)) {
                x += dx >= 0 ? 1 : -1;
                ux++;
            } else {
                z += dz >= 0 ? 1 : -1;
                uz++;
            }
            var p = summits.sample(x, z);
            if (land.track(x, z, p.ground())) break;
            if (p.water() > p.ground()) {
                if (!channel.isEmpty() || Math.abs(p.water() - level) > 1) break;
                level = p.water();
                continue;
            }
            int rim = surface.applyAsInt(x, z);
            if (rim <= level - 5) {
                // Require a genuine open edge ahead of the channel and lead the fall down to rock.
                int nextX = x + (Math.abs(dx) >= .5 ? (dx >= 0 ? 1 : -1) : 0);
                int nextZ = z + (Math.abs(dz) >= .5 ? (dz >= 0 ? 1 : -1) : 0);
                if ((!coherent && p.ground() < 700) || surface.applyAsInt(nextX, nextZ) > level - 4) break;
                channel.add(fall(x, z, rim, level));
                return withBanks(channel);
            }
            if (rim > level + POOL_RIM || rim < level - 4) break;
            int water = Math.min(level, rim + 1);
            channel.add(new Spill(x, z, water - 1, water, rim, Kind.CHANNEL));
            level = water;
        }
        return List.of();
    }

    private List<Spill> withBanks(List<Spill> channel) {
        var plan = new LinkedHashMap<Long, Spill>();
        for (var c : channel) plan.put(key(c.x(), c.z()), c);
        for (int i = 0; i < channel.size(); i++) {
            var c = channel.get(i);
            if (c.falling()) continue;
            for (var side : SIDES) {
                int x = c.x() + side[0], z = c.z() + side[1];
                long key = key(x, z);
                var existing = plan.get(key);
                if (existing != null && (!existing.bank() || existing.high() >= c.high())) continue;
                var p = summits.sample(x, z);
                if (p.water() > p.ground()) continue;
                int bank = surface.applyAsInt(x, z);
                if (bank >= c.high()) continue;
                if (land.track(x, z, p.ground())) return List.of();
                if (bank < c.high() - 3) {
                    if (i < channel.size() - 3 || (!coherent && p.ground() < 700)) return List.of();
                    plan.put(key, fall(x, z, bank, c.high()));
                    continue;
                }
                plan.put(key, new Spill(x, z, bank + 1, c.high(), c.high(), Kind.BANK));
            }
        }
        return List.copyOf(plan.values());
    }

    private Spill fall(int x, int z, int rim, int level) {
        int bottom = coherent ? Math.max(rim + 1, level - 640) : rim + 1;
        return new Spill(x, z, bottom, level, level, Kind.FALL);
    }

    private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xFFFFFFFFL); }

    private enum Kind { CHANNEL, FALL, BANK }
    record Spill(int x, int z, int low, int high, int trim, Kind kind) {
        boolean falling() { return kind == Kind.FALL; }
        boolean bank() { return kind == Kind.BANK; }
    }
    private record Route(Watersheds.Outlet terminal, List<Spill> spills) {}
}
