package dev.abysscore.world;

/** Implemented by the Chunks3 beta.12 FarWorkers compatibility mixin. */
public interface AbyssFarWorkerWake {
    void abyssCore$holdWithoutWaiting(boolean held);
    void abyssCore$giveWayWithoutWaiting(int taken);
}
