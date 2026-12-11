package dev.abysscore.world;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Opt-in inspection of the same volume and far packets used by world generation. */
public final class GeologyDiagnostics {
    private static final SimpleCommandExceptionType WORLD = new SimpleCommandExceptionType(
            Component.literal("This command needs an Abyss Core cubic world."));
    private static final SimpleCommandExceptionType SIZE = new SimpleCommandExceptionType(
            Component.literal("Keep endpoints within world height; max 1024 samples per axis and 16384 cells for a horizontal slice."));

    private GeologyDiagnostics() {}

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("abyssgeology").requires(source -> source.hasPermission(2))
                .then(Commands.literal("probe").then(Commands.argument("at", BlockPosArgument.blockPos())
                        .then(Commands.argument("level", IntegerArgumentType.integer(0, 8))
                                .executes(ctx -> probe(ctx.getSource(), BlockPosArgument.getBlockPos(ctx, "at"),
                                        IntegerArgumentType.getInteger(ctx, "level"))))))
                .then(Commands.literal("section").then(Commands.argument("from", BlockPosArgument.blockPos())
                        .then(Commands.argument("to", BlockPosArgument.blockPos())
                                .then(Commands.argument("step", IntegerArgumentType.integer(1, 128))
                                        .executes(ctx -> section(ctx.getSource(), BlockPosArgument.getBlockPos(ctx, "from"),
                                                BlockPosArgument.getBlockPos(ctx, "to"), IntegerArgumentType.getInteger(ctx, "step"))))))));
    }

    private static int probe(CommandSourceStack source, BlockPos pos, int level) throws CommandSyntaxException {
        var generator = generator(source);
        String output = generator.geologyProbe(pos.getX(), pos.getY(), pos.getZ(), level);
        source.sendSuccess(() -> Component.literal(output), false);
        return 1;
    }

    private static int section(CommandSourceStack source, BlockPos from, BlockPos to, int step) throws CommandSyntaxException {
        var generator = generator(source);
        int width = length(from, to, step);
        int height = Math.abs(to.getY() - from.getY()) / step + 1;
        if (width > 1024 || height > 1024 || Math.min(from.getY(), to.getY()) < MassifTerrain.FLOOR
                || Math.max(from.getY(), to.getY()) > MassifTerrain.CEILING
                || from.getY() == to.getY() && (long) samples(from.getX(), to.getX(), step)
                        * samples(from.getZ(), to.getZ(), step) > 16384) throw SIZE.create();
        try {
            var directory = source.getServer().getWorldPath(LevelResource.ROOT).resolve("abyss-geology");
            Files.createDirectories(directory);
            var file = Files.createTempFile(directory, "section-", ".svg");
            var result = writeSection(generator, from, to, step, file);
            source.sendSuccess(() -> Component.literal(result + " | " + file), false);
            return 1;
        } catch (IOException e) {
            throw new SimpleCommandExceptionType(Component.literal("Section export failed: " + e.getMessage())).create();
        }
    }

    static int length(BlockPos from, BlockPos to, int step) {
        return Math.max(1, (int) Math.ceil(Math.hypot((double) to.getX() - from.getX(), (double) to.getZ() - from.getZ()) / step) + 1);
    }

    public static String writeSection(MassifGenerator generator, BlockPos from, BlockPos to, int step, Path file)
            throws IOException {
        if (from.getY() == to.getY()) return writeHorizontal(generator, from, to, step, file);
        int width = length(from, to, step);
        int top = Math.max(from.getY(), to.getY()), low = Math.min(from.getY(), to.getY());
        int height = (top - low) / step + 1;
        int offset = width + 10, left = 5, header = 23;
        var before = new StringBuilder();
        var after = new StringBuilder();
        var added = new StringBuilder();
        var removed = new StringBuilder();
        var water = new StringBuilder();
        int[] beforeEdge = new int[height], afterEdge = new int[height];
        Arrays.fill(beforeEdge, -1);
        Arrays.fill(afterEdge, -1);
        int adds = 0, cuts = 0, maxAddedHeight = 0, maxCutHeight = 0;
        for (int col = 0; col < width; col++) {
            double t = width == 1 ? 0 : col / (double) (width - 1);
            int x = (int) Math.round(from.getX() + t * (to.getX() - from.getX()));
            int z = (int) Math.round(from.getZ() + t * (to.getZ() - from.getZ()));
            var rock = generator.geologyColumn(x, z);
            int first = Math.clamp(Math.ceilDiv(top - rock.ground(), step), 0, height);
            span(before, left + col, header + first, height - first);
            int wet = rock.water() > rock.ground() ? Math.clamp(Math.ceilDiv(top - rock.water(), step), 0, height) : first;
            if (wet < first) {
                span(water, left + col, header + wet, first - wet);
            }
            int state = -1, start = 0;
            for (int row = 0; row <= height; row++) {
                int next = -1;
                if (row < height) {
                    int y = top - step * row;
                    boolean base = y <= rock.ground(), finalRock = rock.solid(y);
                    if (base) beforeEdge[row] = col;
                    if (finalRock) afterEdge[row] = col;
                    next = rock.wet(y) && !finalRock ? 4 : finalRock ? base ? 1 : 2 : base ? 3 : 0;
                    if (next == 2) {
                        adds++;
                        maxAddedHeight = Math.max(maxAddedHeight, y - rock.ground());
                    } else if (next == 3) {
                        cuts++;
                        maxCutHeight = Math.max(maxCutHeight, rock.ground() - y);
                    }
                }
                if (next == state) continue;
                var path = switch (state) {
                    case 1 -> after; case 2 -> added; case 3 -> removed; case 4 -> water; default -> null;
                };
                if (path != null) span(path, left + offset + col, header + start, row - start);
                start = row;
                state = next;
            }
        }
        int advance = 0, retreat = 0;
        for (int row = 0; row < height; row++) {
            if (beforeEdge[row] < 0 || beforeEdge[row] == width - 1 || afterEdge[row] < 0 || afterEdge[row] == width - 1) continue;
            advance = Math.max(advance, afterEdge[row] - beforeEdge[row]);
            retreat = Math.max(retreat, beforeEdge[row] - afterEdge[row]);
        }
        double along = width <= 1 ? 0 : Math.hypot((double) to.getX() - from.getX(), (double) to.getZ() - from.getZ()) / (width - 1);
        String shift = String.format(java.util.Locale.ROOT,
                "Visible outer edge along the section: +%.0f / -%.0f blocks", advance * along, retreat * along);
        String stats = String.format(java.util.Locale.ROOT,
                "Added %d / cut %d samples | maximum departure above ground %d, below ground %d blocks",
                adds, cuts, maxAddedHeight, maxCutHeight);
        int total = 2 * width + 20;
        int canvas = Math.max(total, 470);
        var svg = new StringBuilder("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ")
                .append(canvas).append(' ').append(height + 78).append("\" width=\"").append(Math.min(1800, canvas * 2))
                .append("\">\n<rect width=\"100%\" height=\"100%\" fill=\"#f0f3f5\"/>\n");
        rect(svg, left, header, width, height);
        rect(svg, left + offset, header, width, height);
        path(svg, before, "#4b5360");
        path(svg, after, "#4b5360");
        path(svg, removed, "#c8dce4");
        path(svg, added, "#af542c");
        path(svg, water, "#71afda");
        label(svg, left, 16, "Before");
        label(svg, left + offset, 16, "After");
        label(svg, left, height + 40, String.format(java.util.Locale.ROOT,
                "XZ (%d, %d) to (%d, %d) / Y %d..%d / step %d",
                from.getX(), from.getZ(), to.getX(), to.getZ(), low, top, step));
        label(svg, left, height + 55, stats);
        label(svg, left, height + 70, shift);
        Files.writeString(file, svg.append("</svg>\n").toString(), StandardCharsets.UTF_8);
        return stats + " | " + shift;
    }

    private static int samples(int a, int b, int step) {
        return (int) Math.min(Integer.MAX_VALUE, Math.abs((long) a - b) / step + 1);
    }

    private static String writeHorizontal(MassifGenerator generator, BlockPos from, BlockPos to, int step, Path file)
            throws IOException {
        int width = samples(from.getX(), to.getX(), step), depth = samples(from.getZ(), to.getZ(), step);
        int x0 = Math.min(from.getX(), to.getX()), z0 = Math.min(from.getZ(), to.getZ()), y = from.getY();
        int header = 23, left = 5, right = left + width + 10;
        int canvas = Math.max(2 * width + 20, 350);
        var before = new StringBuilder();
        var after = new StringBuilder();
        var water = new StringBuilder();
        for (int z = 0; z < depth; z++) for (int x = 0; x < width; x++) {
            var column = generator.geologyColumn(x0 + x * step, z0 + z * step);
            if (y <= column.ground()) span(before, left + x, header + z, 1);
            if (column.solid(y)) span(after, right + x, header + z, 1);
            else if (column.wet(y)) span(water, right + x, header + z, 1);
        }
        String title = "Y=" + y + ", XZ origin=(" + x0 + ", " + z0 + "), step=" + step
                + ", sample grid=" + width + "x" + depth;
        var svg = new StringBuilder("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ")
                .append(canvas).append(' ').append(depth + 46).append("\" width=\"")
                .append(Math.min(1800, canvas * 2)).append("\">\n<rect width=\"100%\" height=\"100%\" fill=\"#f0f3f5\"/>\n");
        rect(svg, left, header, width, depth);
        rect(svg, right, header, width, depth);
        path(svg, before, "#4b5360");
        path(svg, after, "#4b5360");
        path(svg, water, "#71afda");
        label(svg, left, 16, "Before");
        label(svg, Math.max(right, 68), 16, "After");
        label(svg, left, header + depth + 16, title);
        Files.writeString(file, svg.append("</svg>\n").toString(), StandardCharsets.UTF_8);
        return title;
    }

    private static MassifGenerator generator(CommandSourceStack source) throws CommandSyntaxException {
        if (CubicLevel.of(source.getLevel()) instanceof ServerCubeWorld level
                && level.generator() instanceof MassifGenerator generator) return generator;
        throw WORLD.create();
    }

    private static void span(StringBuilder path, int x, int y, int length) {
        if (length > 0) path.append('M').append(x + .5).append(' ').append(y).append('v').append(length);
    }

    private static void path(StringBuilder svg, StringBuilder data, String color) {
        svg.append("<path fill=\"none\" stroke=\"").append(color).append("\" d=\"").append(data).append("\"/>\n");
    }

    private static void rect(StringBuilder svg, int x, int y, int width, int height) {
        svg.append("<rect fill=\"#e1e9ed\" x=\"").append(x).append("\" y=\"").append(y)
                .append("\" width=\"").append(width).append("\" height=\"").append(height).append("\"/>\n");
    }

    private static void label(StringBuilder svg, int x, int y, String text) {
        svg.append("<text font-family=\"sans-serif\" font-size=\"10\" fill=\"#212a32\" x=\"")
                .append(x).append("\" y=\"").append(y).append("\">").append(text).append("</text>\n");
    }
}
