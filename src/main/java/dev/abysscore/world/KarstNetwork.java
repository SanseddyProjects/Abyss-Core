package dev.abysscore.world;

import dev.abysscore.world.CavernTerrain.Cut;
import dev.abysscore.world.CavernTerrain.Style;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.world.level.block.Blocks;

/** Connected networks of vaulted chambers, branching passages and cliff entrances. */
final class KarstNetwork {
    private static final int CELL = CoastTerrain.CELL;
    private static final int REACH = 5600;
    private static final int BIN = 128;
    private final HighlandTerrain land;
    private final AtomicReferenceArray<Region> regions = new AtomicReferenceArray<>(128);

    KarstNetwork(HighlandTerrain land) { this.land = land; }

    List<Cut> column(int x, int z, int ground) {
        int cap = ground > 1090 ? ground - 25 : land.track(x, z, ground) ? ground - 9 : ground;
        long bin = key(Math.floorDiv(x, BIN), Math.floorDiv(z, BIN));
        ArrayList<Cut> cuts = null;
        double roughness = 0;
        for (int rz = -Math.floorDiv(REACH - z, CELL); rz <= Math.floorDiv(z + REACH, CELL); rz++) {
            for (int rx = -Math.floorDiv(REACH - x, CELL); rx <= Math.floorDiv(x + REACH, CELL); rx++) {
                var forms = region(rx, rz).forms().get(bin);
                if (forms == null) continue;
                for (var form : forms) {
                    if (form.y() - form.below() - 8 > cap) continue;
                    double cross = form.crossSection(x, z);
                    if (cross <= 0) continue;
                    if (cuts == null) {
                        cuts = new ArrayList<>(4);
                        roughness = land.noise(x, z, 27, 0x7C08L) * 5 + land.noise(x, z, 9, 0xD292L) * 2;
                    }
                    double shift = roughness * cross;
                    int lo = Math.max(CavernTerrain.LOW,
                            (int) Math.ceil(form.y() - form.below() * Math.sqrt(cross) + shift));
                    int hi = Math.min(Math.min(CavernTerrain.HIGH, cap),
                            (int) Math.floor(form.y() + form.above() * Math.sqrt(cross) + shift));
                    if (hi - lo >= 2) cuts.add(new Cut(lo, hi, 0, 0, form.style(), Blocks.STONE.defaultBlockState(), false));
                }
            }
        }
        return cuts == null ? List.of() : cuts;
    }

    private Region region(int rx, int rz) {
        long key = key(rx, rz);
        int slot = (int) MassifTerrain.mix(key) & (regions.length() - 1);
        var cached = regions.get(slot);
        if (cached != null && cached.key() == key) return cached;

        var main = land.coast.centre(rx, rz);
        Map<Long, List<Form>> bins = new HashMap<>();
        if (main != null && main.peak() >= 900) {
            long bits = land.hash(rx, rz, 0x163DA8L);
            double angle = HighlandTerrain.signed(bits, 1) * Math.PI;
            double scale = .85 + .21 * HighlandTerrain.signed(bits, 2);
            Point upper = point(main, angle, scale, -570, 790, -210);
            Point nave = point(main, angle, scale, 10, 735, 180);
            Point gallery = point(main, angle, scale, 770, 585, -285);
            Point moss = point(main, angle, scale, 200, 125, 790);
            Point crypt = point(main, angle, scale, -720, -370, 125);
            Point deep = point(main, angle, scale, 720, -755, 120);
            Point vault = point(main, angle, scale, -260, -1260, -750);
            chamber(bins, upper, 84, 55, 62, 16, angle, Style.KARST);
            chamber(bins, nave, 126, 86, 93, 26, angle + .42, Style.KARST);
            chamber(bins, gallery, 69, 51, 49, 18, angle - .60, Style.STONE);
            chamber(bins, moss, 109, 73, 60, 19, angle + .67, Style.MOSS);
            chamber(bins, crypt, 118, 79, 81, 27, angle, Style.STONE);
            chamber(bins, deep, 97, 81, 63, 23, angle - .41, Style.ICE);
            chamber(bins, vault, 77, 61, 58, 21, angle, Style.KARST);
            passage(bins, upper, nave, 20, 72, Style.KARST);
            passage(bins, nave, gallery, 16, -100, Style.STONE);
            passage(bins, nave, moss, 17, -100, Style.MOSS);
            passage(bins, moss, gallery, 12, 118, Style.MOSS);
            passage(bins, moss, crypt, 18, -70, Style.STONE);
            passage(bins, crypt, deep, 16, -160, Style.ICE);
            passage(bins, deep, vault, 14, 110, Style.KARST);
            mouth(bins, main, upper, angle + Math.PI + .22, Style.KARST);
            mouth(bins, main, gallery, angle - .25, Style.STONE);
        }
        bins.replaceAll((bin, forms) -> List.copyOf(forms));
        var made = new Region(key, Map.copyOf(bins));
        regions.set(slot, made);
        return made;
    }

    private void mouth(Map<Long, List<Form>> bins, CoastTerrain.Centre main, Point interior, double angle, Style style) {
        double dx = Math.cos(angle), dz = Math.sin(angle);
        int preferred = (int) interior.y() + 100;
        Point opening = null;
        int best = Integer.MAX_VALUE;
        for (int d = 760; d <= 3360; d += 32) {
            double x = main.x() + d * dx, z = main.z() + d * dz;
            int height = land.relief((int) Math.round(x), (int) Math.round(z));
            if (height < 350 || height > 1010 || land.track((int) Math.round(x), (int) Math.round(z), height)) continue;
            if (land.relief((int) Math.round(x + dx * 23), (int) Math.round(z + dz * 23)) > height - 23) continue;
            int score = Math.abs(height - preferred);
            if (score < best) {
                opening = new Point(x, height - 3, z);
                best = score;
            }
        }
        if (opening != null) {
            chamber(bins, opening, 11, 11, 15, 5, angle, style);
            passage(bins, interior, opening, 10, 69, style);
        }
    }

    private static Point point(CoastTerrain.Centre main, double angle, double scale, int u, int y, int v) {
        double c = Math.cos(angle), s = Math.sin(angle);
        return new Point(main.x() + scale * (u * c - v * s), y, main.z() + scale * (v * c + u * s));
    }

    private static void passage(Map<Long, List<Form>> bins, Point a, Point b, int width, int bend, Style style) {
        double dx = b.x() - a.x(), dz = b.z() - a.z(), dy = b.y() - a.y();
        double length = Math.hypot(dx, dz);
        int steps = (int) Math.ceil((Math.hypot(length, dy) + Math.abs(bend) * 3.2) / (width * .71));
        double angle = Math.atan2(dz, dx);
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double curve = bend * Math.sin(t * Math.PI);
            double size = width * (.92 + .16 * Math.sin(t * 3 * Math.PI));
            var p = new Point(a.x() + dx * t - dz / length * curve,
                    a.y() + dy * t + 5 * Math.sin(t * Math.PI * 4),
                    a.z() + dz * t + dx / length * curve);
            chamber(bins, p, size * 1.18, size, size * .82, Math.max(4, size * .34), angle, style);
        }
    }

    private static void chamber(Map<Long, List<Form>> bins, Point p, double u, double v,
                                double above, double below, double angle, Style style) {
        var form = new Form(p.x(), p.y(), p.z(), u, v, above, below, Math.cos(angle), Math.sin(angle), style);
        double r = Math.max(u, v);
        for (int bz = (int) Math.floor((p.z() - r) / BIN); bz <= Math.floor((p.z() + r) / BIN); bz++) {
            for (int bx = (int) Math.floor((p.x() - r) / BIN); bx <= Math.floor((p.x() + r) / BIN); bx++) {
                bins.computeIfAbsent(key(bx, bz), ignored -> new ArrayList<>()).add(form);
            }
        }
    }

    private static long key(int x, int z) { return ((long) x << 32) | (z & 0xFFFFFFFFL); }

    private record Point(double x, double y, double z) {}
    private record Region(long key, Map<Long, List<Form>> forms) {}
    private record Form(double x, double y, double z, double u, double v, double above, double below,
                        double cos, double sin, Style style) {
        double crossSection(int wx, int wz) {
            double dx = wx - x, dz = wz - z;
            double a = (dx * cos + dz * sin) / u, b = (dz * cos - dx * sin) / v;
            return 1 - a * a - b * b;
        }
    }
}
