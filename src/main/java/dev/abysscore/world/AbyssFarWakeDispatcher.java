package dev.abysscore.world;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.LockSupport;

/** Wake-ups only. Work, budgets and queue ordering stay on Chunks3's own threads. */
public final class AbyssFarWakeDispatcher {
    private static final ConcurrentLinkedQueue<Runnable> PENDING = new ConcurrentLinkedQueue<>();
    private static final Thread WAKER = Thread.ofPlatform().daemon().name("Abyss LOD wake-up").start(() -> {
        while (true) {
            Runnable task = PENDING.poll();
            if (task == null) LockSupport.park();
            else task.run();
        }
    });
    private AbyssFarWakeDispatcher() {}
    public static void enqueue(Runnable task) {
        PENDING.offer(task);
        LockSupport.unpark(WAKER);
    }
}
