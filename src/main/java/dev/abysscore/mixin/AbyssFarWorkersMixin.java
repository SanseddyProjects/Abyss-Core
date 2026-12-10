package dev.abysscore.mixin;

import dev.abysscore.world.AbyssFarWakeDispatcher;
import dev.abysscore.world.AbyssFarWorkerWake;
import io.github.pirut.chunks3.far.FarWorkers;
import java.util.concurrent.atomic.AtomicBoolean;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = FarWorkers.class, remap = false)
abstract class AbyssFarWorkersMixin implements AbyssFarWorkerWake {
    @Shadow @Final private Object gate;
    @Shadow private volatile boolean held;
    @Shadow private volatile int taken;
    @Unique private final AtomicBoolean abyssCore$wakeQueued = new AtomicBoolean();

    @Override public void abyssCore$holdWithoutWaiting(boolean next) {
        if (held == next) return;
        held = next;
        if (!next) abyssCore$wakeLater();
    }

    @Override public void abyssCore$giveWayWithoutWaiting(int next) {
        int before = taken;
        taken = Math.max(0, next);
        if (taken < before) abyssCore$wakeLater();
    }

    @Unique private void abyssCore$wakeLater() {
        if (abyssCore$wakeQueued.compareAndSet(false, true)) {
            AbyssFarWakeDispatcher.enqueue(() -> {
                synchronized (gate) {
                    // Clear under the lock before waking: a concurrent state update can enqueue
                    // another wake without getting lost behind workers checking the new limits.
                    abyssCore$wakeQueued.set(false);
                    gate.notifyAll();
                }
            });
        }
    }
}
