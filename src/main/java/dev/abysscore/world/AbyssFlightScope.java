package dev.abysscore.world;

import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import net.minecraft.server.level.ServerPlayer;

/** Scopes only ordinary integrated-server flight physics, packet movement and per-tick reconciliation. */
public final class AbyssFlightScope {
    private static final boolean BLOCKING = Boolean.getBoolean("abyss.keepBlockingFlightChunkLoad");
    private static final ThreadLocal<ServerPlayer> PLAYER = new ThreadLocal<>();
    private AbyssFlightScope() {}

    public static boolean activeFor(Object entity) {
        return PLAYER.get() == entity;
    }

    public static void withFlight(ServerPlayer player, Runnable move) {
        if (BLOCKING || player.server.isDedicatedServer() || player.isChangingDimension() || player.isPassenger()
                || !(player.isSpectator() || player.getAbilities().flying || player.isFallFlying())
                || !(CubicLevel.of(player.level()) instanceof ServerCubeWorld cubes)
                || !(cubes.generator() instanceof MassifGenerator)) {
            move.run();
            return;
        }
        var previous = PLAYER.get();
        PLAYER.set(player);
        try {
            move.run();
        } finally {
            if (previous == null) PLAYER.remove();
            else PLAYER.set(previous);
        }
    }
}
