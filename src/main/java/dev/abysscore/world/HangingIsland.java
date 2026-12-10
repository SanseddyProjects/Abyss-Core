package dev.abysscore.world;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A finite rock volume suspended beside the mainland. */
record HangingIsland(int x, int z, int y, int radius, int depth, double aspect, double angle, long seed,
                     List<Tree> trees, List<IslandCrown> crowns, boolean escarpment) {
    private static final BlockState LEAVES = Blocks.AZALEA_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
    private static final BlockState FLOWERS = Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
    static HangingIsland create(int x, int z, int y, int radius, int depth, long seed) {
        double aspect = .73 + .17 * unit(seed, 1);
        double angle = unit(seed, 2) * Math.PI;
        var shape = new HangingIsland(x, z, y, radius, depth, aspect, angle, seed, List.of(), List.of(), false);
        var trees = new ArrayList<Tree>();
        int count = 1 + (int) (unit(seed, 8) * 3);
        for (int i = 0; i < count; i++) {
            double a = i * (2 * Math.PI / count) + unit(seed, 3) * Math.PI;
            double d = radius * (.26 + .20 * unit(seed, 10 + i));
            int tx = x + (int) Math.round(Math.cos(a) * d);
            int tz = z + (int) Math.round(Math.sin(a) * d);
            trees.add(new Tree(tx, tz, shape.rock(tx, tz).top(), 6 + (int) (unit(seed, 15 + i) * 6), i == 0));
        }
        return new HangingIsland(x, z, y, radius, depth, aspect, angle, seed, List.copyOf(trees), List.of(), false);
    }

    static HangingIsland crag(int x, int z, int y, int radius, int depth, long seed, boolean shrine) {
        double aspect = .66 + .28 * unit(seed, 1);
        double angle = unit(seed, 2) * Math.PI;
        var body = new HangingIsland(x, z, y, radius, depth, aspect, angle, seed, List.of(), List.of(), true);
        var crowns = new ArrayList<IslandCrown>(2);
        int sign = shrine ? -1 : 1;
        int tx = x + (int) Math.round(sign * radius * .28), tz = z - (int) Math.round(radius * .11);
        int size = Math.clamp((int) Math.round(radius * .36), 7, 18);
        crowns.add(IslandCrown.create(tx, body.rock(tx, tz).top(), tz, size, seed));
        if (radius > 48 && !shrine && unit(seed, 9) > .44) {
            tx = x - (int) Math.round(radius * .31);
            tz = z + (int) Math.round(radius * .20);
            crowns.add(IslandCrown.create(tx, body.rock(tx, tz).top(), tz, size - 5, ~seed));
        }
        return new HangingIsland(x, z, y, radius, depth, aspect, angle, seed, List.of(), List.copyOf(crowns), true);
    }

    int reach() { return radius + radius / 4 + 2; }

    Rock rock(int wx, int wz) {
        double dx = wx - x, dz = wz - z;
        if (Math.abs(dx) > reach() || Math.abs(dz) > reach()) return null;
        double cos = Math.cos(angle), sin = Math.sin(angle);
        double u = (dx * cos + dz * sin) / radius, v = (dz * cos - dx * sin) / (radius * aspect);
        double a = Math.atan2(v, u);
        double phase = unit(seed, 7) * Math.PI;
        double r = Math.hypot(u, v) * (1 + .10 * Math.sin(3 * a + phase) + .065 * Math.cos(5 * a - phase)
                + .026 * Math.sin(11 * a + phase));
        if (r >= 1) return null;
        if (escarpment) return escarpment(dx, dz, a, r, phase);
        double rim = Math.clamp((r - .59) / .41, 0, 1);
        int top = y + (int) Math.round(3 * Math.sin(dx * .11 + phase) + 2 * Math.cos(dz * .19 + phase)
                - 23 * rim * rim);
        int thickness = 6 + (int) Math.round(depth * Math.pow(1 - r, .77));
        return new Rock(top - thickness, top, r < .92);
    }

    private Rock escarpment(double dx, double dz, double angle, double r, double phase) {
        double rib = .55 * Math.cos(16 * angle + phase) + .45 * Math.sin(25 * angle - phase);
        double lip = smooth((r - .83 + rib * .027) / .16);
        int top = y + (int) Math.round(2.4 * Math.sin(dx * .085 + phase) + 1.9 * Math.cos(dz * .12 - phase)
                - 9 * lip + 2.5 * rib * lip);
        double spur = smooth((1 - r + rib * .046) / .19);
        double core = Math.pow(1 - r, 1.33);
        int thickness = 7 + (int) Math.round(depth * (.32 * spur + .68 * core));
        return new Rock(top - thickness, top, r < .88 + rib * .025);
    }

    void spans(int wx, int wz, int mainland, int scale, boolean stony, List<HighlandFeatures.Span> out) {
        var rock = rock(wx, wz);
        if (rock == null || rock.bottom() <= mainland + 12) return;
        int top = rock.top(), bottom = rock.bottom();
        boolean exposedSoil = stony && rock.grassy()
                && StonyCliffs.exposed(wx, wz, top, 1, this::stoneHeight, this::stoneHeight);
        int shoulder = Math.min(top - 3, bottom + Math.max(2, (top - bottom) / 4));
        long bits = MassifTerrain.mix(seed ^ (wx * 0x9E3779B97F4A7C15L) ^ (wz * 0xD1B54A32D192ED03L));
        out.add(new HighlandFeatures.Span(bottom, shoulder,
                (escarpment ? Blocks.COBBLED_DEEPSLATE : Blocks.TUFF).defaultBlockState()));
        var face = escarpment && (bits & 7) < 3 ? Blocks.TUFF : Blocks.ANDESITE;
        out.add(new HighlandFeatures.Span(shoulder + 1, top - 3, face.defaultBlockState()));
        out.add(new HighlandFeatures.Span(top - 2, top - 1,
                (rock.grassy() && !exposedSoil ? Blocks.DIRT : Blocks.STONE).defaultBlockState()));
        out.add(new HighlandFeatures.Span(top, top,
                (rock.grassy() && !exposedSoil ? Blocks.MOSS_BLOCK : Blocks.STONE).defaultBlockState()));
        if (escarpment && scale <= 2 && !rock.grassy() && (bits & 31) < 5
                && bottom > mainland + 29) {
            int tail = bottom - 4 - (int) (bits >>> 9 & 7);
            out.add(new HighlandFeatures.Span(tail + 1, bottom - 1, Blocks.CAVE_VINES_PLANT.defaultBlockState()));
            out.add(new HighlandFeatures.Span(tail, tail, Blocks.CAVE_VINES.defaultBlockState()));
        }
        if (scale == 1 && rock.grassy() && !exposedSoil) {
            int pick = (int) (bits & 63);
            if (pick < 8) {
                var plant = pick < 5 ? Blocks.MOSS_CARPET : pick < 7 ? Blocks.SHORT_GRASS : Blocks.AZURE_BLUET;
                out.add(new HighlandFeatures.Span(top + 1, top + 1, plant.defaultBlockState()));
            }
        }
        if (scale <= 8) for (var tree : trees) tree.spans(wx, wz, top, out);
        if (scale <= 8) for (var crown : crowns) crown.spans(wx, wz, top, scale, out);
    }

    private int stoneHeight(int wx, int wz) {
        var rock = rock(wx, wz);
        return rock == null ? Integer.MIN_VALUE : rock.top();
    }

    private static double smooth(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double unit(long bits, int channel) {
        return (MassifTerrain.mix(bits + channel * 0x9E3779B97F4A7C15L) >>> 11) * 0x1.0p-53;
    }

    record Rock(int bottom, int top, boolean grassy) {}

    record Tree(int x, int z, int ground, int height, boolean flowering) {
        void spans(int wx, int wz, int surface, List<HighlandFeatures.Span> out) {
            int dx = wx - x, dz = wz - z, d2 = dx * dx + dz * dz;
            int radius = 4 + height / 3;
            if (d2 > radius * radius) return;
            int crown = ground + height;
            int taper = (int) Math.round(3 * d2 / (double) (radius * radius));
            int low = Math.max(surface + 1, crown - 2 + taper / 2);
            int high = crown + 3 - taper;
            if (low <= high) out.add(new HighlandFeatures.Span(low, high, flowering ? FLOWERS : LEAVES));
            if (d2 == 0) out.add(new HighlandFeatures.Span(surface + 1, crown, Blocks.OAK_LOG.defaultBlockState()));
        }
    }
}
