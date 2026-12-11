package dev.abysscore.world;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Vegetation on the exposed faces of the composed rock field. */
final class FlankFlora {
    static final int TREE_CELL = 16;
    static final int HEIGHT_MARGIN = 9;
    static final int LONG_CLIMB_LIMIT = 26;
    static final int WEATHERED_CLIMB_LIMIT = 42;
    private static final int[] DX = {1, -1, 0, 0}, DZ = {0, 0, 1, -1};
    private static final Direction[] WALLS = {Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH};
    private static final BlockState MOSS = Blocks.MOSS_BLOCK.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState LOG = Blocks.SPRUCE_LOG.defaultBlockState();
    private static final BlockState LEAVES = Blocks.SPRUCE_LEAVES.defaultBlockState()
            .setValue(LeavesBlock.PERSISTENT, true);
    private static final BlockState[] FLOWERS = {
            Blocks.AZURE_BLUET.defaultBlockState(), Blocks.OXEYE_DAISY.defaultBlockState(),
            Blocks.CORNFLOWER.defaultBlockState(), Blocks.DANDELION.defaultBlockState()
    };
    private final HighlandTerrain land;
    private final boolean fractured;
    private final boolean macroFlanks;
    private final boolean layeredWalls;
    private final boolean weathered;
    private final boolean naturalized;
    private final boolean structured;
    private final ClimbLane climbLane;

    @FunctionalInterface
    interface ClimbLane { boolean contains(int x, int z, int y); }

    FlankFlora(HighlandTerrain land, boolean fractured, boolean macroFlanks, boolean layeredWalls,
               boolean weathered, boolean naturalized, boolean structured, ClimbLane climbLane) {
        this.land = land;
        this.fractured = fractured;
        this.macroFlanks = macroFlanks;
        this.layeredWalls = layeredWalls;
        this.weathered = weathered;
        this.naturalized = naturalized;
        this.structured = structured;
        this.climbLane = climbLane;
    }

    @FunctionalInterface
    interface Samples { Sample at(int x, int z); }

    record Sample(int ground, int water, FlankGeology.Field field,
                  List<CavernTerrain.Cut> cuts, CavernLinks.Hall hall, boolean climb, boolean fractured,
                  RockColumn volume) {
        Sample(int ground, int water, FlankGeology.Field field, List<CavernTerrain.Cut> cuts,
               CavernLinks.Hall hall, boolean climb, boolean fractured) {
            this(ground, water, field, cuts, hall, climb, fractured, null);
        }
        boolean gallery(int y) { return hall != null && y >= hall.floor() - 2 && y <= hall.roof(); }

        boolean preserved(int y) { return gallery(y) || fractured && y <= ground && cavern(y) != null; }

        private BlockState cavern(int y) {
            for (var cut : cuts) if (y >= cut.low() && y <= cut.high()) return cut.at(y);
            return null;
        }

        boolean solid(int y) {
            if (volume != null) return volume.at(y).isSolid();
            if (gallery(y)) return y <= hall.floor();
            boolean rock = field == null ? y <= ground : field.solid(y);
            if (y > ground || !fractured && !rock) return rock;
            var state = cavern(y);
            return state == null ? rock : state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        }

        boolean open(int y) {
            if (volume != null) return volume.at(y).isAir();
            if (y <= water) return false;
            if (gallery(y)) return y > hall.floor();
            boolean rock = field == null ? y <= ground : field.solid(y);
            if (y > ground || !fractured && !rock) return !rock;
            var state = cavern(y);
            return state == null ? !rock : state.isAir();
        }

        boolean floor(int y) { return solid(y) && solid(y - 1) && open(y + 1) && open(y + 2); }

        boolean clear(int low, int high) {
            if (volume != null) return volume.all(low, high, BlockState::isAir);
            for (int y = low; y <= high; y++) if (!open(y)) return false;
            return true;
        }

        boolean sheltered(int y) {
            for (int dy = 3; dy <= 23; dy++) if (solid(y + dy)) return true;
            return false;
        }
    }

    void decorate(List<HighlandFeatures.Span> out, Samples samples, Sample site,
                  int x, int z, int low, int high, int scale) {
        if (scale > 4 || site.water > site.ground) return;
        var field = site.field;
        if (field != null && high >= field.low - 1 && low <= field.high + 1) {
            double moisture = land.noise(x, z, 63, 0x645F61L) + .43 * land.noise(x, z, 17, 0x71D8L);
            int bottom = Math.max(field.low - 1, low - 1);
            int top = Math.min(field.high, high + (scale <= 2 ? 7 : 0));
            boolean below = site.solid(bottom - 1), filled = site.solid(bottom);
            for (int y = bottom; y <= top; y++) {
                boolean above = site.solid(y + 1);
                long bits = land.hash(x, z, y * 0x9E3779B97F4A7C15L);
                if (filled && !above && below && (fractured || y != site.ground) && y <= high && !site.preserved(y)
                        && field.solid(y) && !field.solid(y + 1) && site.open(y + 1) && site.open(y + 2)
                        && gentle(samples, x, z, y, 1, 2) && (y != site.ground || site.sheltered(y))) {
                    boolean shaded = site.sheltered(y);
                    double depth = depth(y);
                    double damp = moisture + (shaded ? .28 + .15 * depth : 0);
                    if (damp > -.11 + .16 * HighlandTerrain.signed(bits, 0)) {
                    if (y >= low && (!fractured || scale < 4
                            || field.solidInCell(Math.floorDiv(y, scale) * scale, scale))) {
                        boolean suitable = y == site.ground || suitableGround(samples, x, z, y);
                        if (structured && y != site.ground && !suitable)
                            add(out, y, y, MOSS);
                        else
                            add(out, y, y, suitable && damp <= .31 && !shaded ? GRASS : MOSS);
                    }
                        if (scale <= 2 && y + 1 >= low && y + 1 <= high && (bits >>> 4 & 63) < 19
                                && (y == site.ground || suitableGround(samples, x, z, y) || shaded))
                            add(out, y + 1, y + 1, plant(bits, damp, shaded, depth));
                    }
                }
                if (scale <= 2 && !filled && above && moisture > -.2 && (bits & 63) < 7 && !site.preserved(y)
                        && !field.solid(y) && field.solid(y + 1)
                        && site.open(y) && site.open(y - 1) && site.open(y - 2) && site.open(y - 3)) {
                    int length = moisture > .31 - .18 * depth(y) ? 2 + (int) (bits >>> 7 & 3) : 1;
                    while (length > 1 && (!site.open(y - length - 1) || !site.open(y - length))) length--;
                    int tip = y - length + 1;
                    if (length == 1) add(out, Math.max(low, y), Math.min(high, y), Blocks.HANGING_ROOTS.defaultBlockState());
                    else {
                        add(out, Math.max(low, tip + 1), Math.min(high, y), Blocks.CAVE_VINES_PLANT.defaultBlockState());
                        add(out, Math.max(low, tip), Math.min(high, tip), Blocks.CAVE_VINES.defaultBlockState()
                                .setValue(CaveVines.BERRIES, (bits >>> 13 & 3) == 0));
                    }
                }
                if (macroFlanks && scale <= 2 && y >= low && y <= high && !filled && moisture > .04
                        && (bits >>> 32 & 31) < 3 && site.open(y) && site.open(y - 1) && site.sheltered(y - 1)) {
                    for (int side = 0; side < WALLS.length; side++) {
                        int dir = (side + (int) (bits >>> 38 & 3)) & 3;
                        var wall = samples.at(x + DX[dir], z + DZ[dir]);
                        if (!wall.solid(y) || !wall.solid(y + 1)) continue;
                        addVines(out, WALLS[dir], y, y);
                        break;
                    }
                }
                below = filled;
                filled = above;
            }
        }
        trees(out, samples, site, x, z, low, high);
        if (scale <= 2 && site.climb) {
            if (fractured) rockVines(out, samples, site, x, z, low, high);
            else climbingVines(out, samples, site, x, z, low, high);
        }
    }

    private void rockVines(List<HighlandFeatures.Span> out, Samples samples, Sample site,
                           int x, int z, int low, int high) {
        var field = site.field;
        int reach = weathered ? WEATHERED_CLIMB_LIMIT : macroFlanks ? LONG_CLIMB_LIMIT : EscarpmentPaths.CLIMB_HEIGHT;
        for (int floor = Math.max(field.low - 1, low - reach);
             floor <= Math.min(field.high, high - 1); floor++) {
            if (site.preserved(floor) || !site.floor(floor)) continue;
            for (Direction side : WALLS) {
                var wall = samples.at(x + side.getStepX(), z + side.getStepZ());
                if (!wall.solid(floor + 4)) continue;
                int y = floor + 1;
                int limit = floor + reach + 1;
                while (y < limit && wall.solid(y) && site.open(y)) y++;
                if (y < floor + 5 || !wall.floor(y - 1) || !site.open(y) || !site.open(y + 1)) continue;
                if (macroFlanks && !land.escarpments.nearTrack(x, z, 74)) {
                    if (climbLane == null) return;
                    if (!climbLane.contains(x, z, floor)) continue;
                }
                addVines(out, side, Math.max(low, floor + 1), Math.min(high, y - 1));
                break;
            }
        }
    }

    private void climbingVines(List<HighlandFeatures.Span> out, Samples samples, Sample site,
                               int x, int z, int low, int high) {
        int foot = site.ground + 1;
        if (high < foot || low >= foot + EscarpmentPaths.CLIMB_HEIGHT || !site.floor(site.ground)) return;
        for (Direction side : WALLS) {
            int sx = x + side.getStepX(), sz = z + side.getStepZ();
            var wall = samples.at(sx, sz);
            int rise = wall.ground - site.ground;
            if (rise < 4 || rise > EscarpmentPaths.CLIMB_HEIGHT || !land.track(sx, sz, wall.ground)
                    || !wall.floor(wall.ground) || !site.open(wall.ground + 1) || !site.open(wall.ground + 2)) continue;
            int y = foot;
            while (y <= wall.ground && wall.solid(y) && site.open(y)) y++;
            if (y <= wall.ground) continue;
            addVines(out, side, Math.max(low, foot), Math.min(high, wall.ground));
            return;
        }
    }

    private static void addVines(List<HighlandFeatures.Span> out, Direction side, int low, int high) {
        // Every vine has a solid side attachment and uses vanilla climbing behavior.
        var vine = Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(side), true);
        add(out, low, high, vine);
    }

    private static double depth(int y) {
        return Math.clamp((1190 - y) / 550.0, 0, 1);
    }

    private static BlockState plant(long bits, double moisture, boolean shaded, double depth) {
        int roll = (int) (bits >>> 11 & 15);
        if (roll < 2 && moisture > .27) return Blocks.AZALEA.defaultBlockState();
        if (roll < 5 && shaded) return depth > .36 && (roll & 1) == 0
                ? Blocks.RED_MUSHROOM.defaultBlockState() : Blocks.BROWN_MUSHROOM.defaultBlockState();
        if (roll < 7 && moisture > .12) return Blocks.FERN.defaultBlockState();
        if (roll < 10 && !shaded && roll > 10 * depth) return FLOWERS[roll & 3];
        if (roll < 12 && shaded) return Blocks.MOSS_CARPET.defaultBlockState();
        return Blocks.SHORT_GRASS.defaultBlockState();
    }

    private void trees(List<HighlandFeatures.Span> out, Samples samples, Sample site, int x, int z, int low, int high) {
        int cx = Math.floorDiv(x, TREE_CELL), cz = Math.floorDiv(z, TREE_CELL);
        long seed = land.hash(cx, cz, 0x861D3B4L);
        if ((seed & 7) >= 2) return;
        int tx = cx * TREE_CELL + 5 + (int) (seed >>> 9 & 7);
        int tz = cz * TREE_CELL + 5 + (int) (seed >>> 16 & 7);
        int dx = x - tx, dz = z - tz;
        if (Math.abs(dx) + Math.abs(dz) > 3) return;
        var root = samples.at(tx, tz);
        if (root.field == null) return;
        int height = 5 + (int) (seed >>> 24 & 1);
        int bottom = fractured ? root.field.low - 1 : root.ground + 1;
        for (int y = Math.max(low - HEIGHT_MARGIN, bottom); y < high && y <= root.field.high; y++) {
            if (depth(y) > (seed >>> 28 & 15) / 15.0) continue;
            if (!root.floor(y) || !gentle(samples, tx, tz, y, 3, 1)) continue;
            if (fractured && (root.preserved(y) || y == root.ground && !root.sheltered(y))) continue;
            if (layeredWalls && !TreeSupport.platform(samples, tx, tz, y, 2)) continue;
            boolean clear = true;
            for (int dy = 3; dy <= height + 2; dy++) clear &= root.open(y + dy);
            if (!clear || fractured && !crownFits(samples, tx, tz, y, height)) continue;
            int distance = Math.abs(dx) + Math.abs(dz);
            for (int dy = Math.max(1, low - y); dy <= Math.min(height + 2, high - y); dy++) {
                if (!site.open(y + dy)) continue;
                if (distance == 0 && dy <= height) add(out, y + dy, y + dy, LOG);
                else if (dy >= height - 2 && distance <= height + 2 - dy && distance <= 2 + (dy & 1))
                    add(out, y + dy, y + dy, LEAVES);
            }
        }
    }

    private static boolean crownFits(Samples samples, int x, int z, int y, int height) {
        for (int dz = -3; dz <= 3; dz++) for (int dx = -3; dx <= 3; dx++) {
            int distance = Math.abs(dx) + Math.abs(dz);
            if (distance == 0 || distance > 3) continue;
            var column = samples.at(x + dx, z + dz);
            for (int dy = height - 2; dy <= height + 2 - distance; dy++) {
                if (distance <= 2 + (dy & 1) && !column.open(y + dy)) return false;
            }
        }
        return true;
    }

    private static boolean gentle(Samples samples, int x, int z, int y, int distance, int rise) {
        for (int i = 0; i < DX.length; i++) {
            var adjacent = samples.at(x + DX[i] * distance, z + DZ[i] * distance);
            if (!adjacent.solid(y - rise) || !adjacent.open(y + rise + 1)) return false;
        }
        return true;
    }

    private static boolean suitableGround(Samples samples, int x, int z, int y) {
        if (!gentle(samples, x, z, y, 1, 2)) return false;
        if (!gentle(samples, x, z, y, 4, 4)) return false;
        int connected = 0, checked = 0;
        for (int dz = -8; dz <= 8; dz += 4) for (int dx = -8; dx <= 8; dx += 4) {
            if (dx == 0 && dz == 0) continue;
            checked++;
            var column = samples.at(x + dx, z + dz);
            if (column.floor(y) && column.open(y + 1) && column.open(y + 2)) connected++;
        }
        return checked == 0 || connected * 3 >= checked * 2;
    }

    private static void add(List<HighlandFeatures.Span> out, int low, int high, BlockState block) {
        if (low <= high) out.add(new HighlandFeatures.Span(low, high, block));
    }
}
