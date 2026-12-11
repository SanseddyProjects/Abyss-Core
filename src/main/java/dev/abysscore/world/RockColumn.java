package dev.abysscore.world;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Gapless world-Y runs. An end is exclusive; producers paint inclusive intervals. */
record RockColumn(List<Run> runs) {
    private static final int FLOOR = MassifTerrain.FLOOR, END = MassifTerrain.CEILING + 1;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState ROCK = Blocks.STONE.defaultBlockState();

    record Run(int end, BlockState state) {}

    BlockState at(int y) {
        return y < FLOOR || y >= END ? AIR : runs.get(index(y)).state;
    }

    private int index(int y) {
        int first = 0, last = runs.size() - 1;
        while (first < last) {
            int mid = (first + last) >>> 1;
            if (runs.get(mid).end <= y) first = mid + 1;
            else last = mid;
        }
        return first;
    }

    boolean all(int low, int high, Predicate<BlockState> matches) {
        if (high < low) return true;
        if (high < FLOOR || low >= END) return matches.test(AIR);
        if ((low < FLOOR || high >= END) && !matches.test(AIR)) return false;
        for (int i = index(Math.max(FLOOR, low)); i < runs.size(); i++) {
            var run = runs.get(i);
            if (!matches.test(run.state)) return false;
            if (run.end > high) break;
        }
        return true;
    }

    int top(Predicate<BlockState> matches) {
        for (int i = runs.size() - 1; i >= 0; i--) {
            var run = runs.get(i);
            if (matches.test(run.state)) return run.end - 1;
        }
        return FLOOR;
    }

    int lowestFace() {
        // Skip the buried beginning of the rock/bedrock foundation. The first
        // exposed interval is the start of the first air or water run.
        int start = FLOOR;
        for (var run : runs) {
            if (run.state.isAir() || !run.state.getFluidState().isEmpty()) return start - 1;
            start = run.end;
        }
        return END - 1;
    }

    boolean buried(int low, int high) {
        if (low <= FLOOR || high >= END) return false;
        var run = runs.get(index(low));
        return run.state == ROCK && run.end > high;
    }

    int foundationRockTop() {
        return runs.getFirst().end == FLOOR + 1 && runs.size() > 1 && runs.get(1).state == ROCK
                ? runs.get(1).end - 1 : FLOOR;
    }

    static final class Builder {
        private List<Run> runs;

        Builder() { this(new RockColumn(List.of(new Run(END, AIR)))); }

        Builder(RockColumn column) { runs = column.runs; }

        BlockState at(int y) { return new RockColumn(runs).at(y); }

        void paint(int low, int high, BlockState state) {
            paint(low, high, state, ignored -> true);
        }

        void paint(int low, int high, BlockState state, Predicate<BlockState> replace) {
            int from = Math.max(FLOOR, low);
            int to = Math.min(END - 1, high) + 1;
            if (from >= to) return;
            var next = new ArrayList<Run>(runs.size() + 2);
            int start = FLOOR;
            for (var run : runs) {
                if (start >= to || run.end <= from || run.state == state || !replace.test(run.state)) {
                    append(next, run.end, run.state);
                } else {
                    if (start < from) append(next, from, run.state);
                    append(next, Math.min(run.end, to), state);
                    if (run.end > to) append(next, run.end, run.state);
                }
                start = run.end;
            }
            runs = next;
        }

        RockColumn build() { return new RockColumn(List.copyOf(runs)); }

        private static void append(List<Run> to, int end, BlockState state) {
            if (!to.isEmpty() && to.getLast().state == state) to.removeLast();
            to.add(new Run(end, state));
        }
    }
}
