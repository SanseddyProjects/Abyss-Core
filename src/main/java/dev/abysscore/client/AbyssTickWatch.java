package dev.abysscore.client;

import com.mojang.logging.LogUtils;
import dev.abysscore.AbyssCore;
import dev.abysscore.world.MassifGenerator;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/** Bounded, local-only evidence for a genuine missed tick while the client is playing. */
@EventBusSubscriber(modid=AbyssCore.ID,value=Dist.CLIENT)
public final class AbyssTickWatch {
    private static final Logger LOG=LogUtils.getLogger();
    private static final long SECOND=1_000_000_000L;
    private static volatile Session active;
    private AbyssTickWatch(){}

    public static boolean isAbyss(MinecraftServer server){
        return server.overworld()!=null && CubicLevel.of(server.overworld()) instanceof ServerCubeWorld cubes
                && cubes.generator() instanceof MassifGenerator;
    }

    @SubscribeEvent public static void start(ServerStartedEvent event){
        if(Boolean.getBoolean("abyss.disableTickWatch") || !(event.getServer() instanceof IntegratedServer)
                || !isAbyss(event.getServer()))return;
        Session state=new Session(event.getServer(),Thread.currentThread());
        active=state;
        Thread.ofPlatform().daemon().name("Abyss server watchdog").start(()->watch(state));
    }

    @SubscribeEvent public static void stop(ServerStoppingEvent event){
        Session state=active;
        if(state!=null&&state.server==event.getServer())active=null;
    }

    @SubscribeEvent public static void serverTick(ServerTickEvent.Post event){
        Session state=active;
        if(state!=null&&state.server==event.getServer())state.lastTick=System.nanoTime();
    }

    @SubscribeEvent public static void clientTick(ClientTickEvent.Post event){
        Session state=active;
        if(state==null)return;
        var mc=Minecraft.getInstance();
        state.playing=mc.getSingleplayerServer()==state.server && mc.player!=null && !mc.isPaused();
    }

    private static void watch(Session state){
        long writtenForTick=Long.MIN_VALUE, nextLog=0;
        int hits=0;
        while(active==state&&state.thread.isAlive()){
            try{Thread.sleep(400);}catch(InterruptedException ignored){Thread.currentThread().interrupt();return;}
            if(active!=state || !state.playing)continue;
            long now=System.nanoTime(), tick=state.lastTick;
            if(now-tick<SECOND*3/2 || tick==0 || now<nextLog)continue;
            if(tick!=writtenForTick){writtenForTick=tick;hits=0;}
            if(hits>=3)continue;
            var trace=state.thread.getStackTrace();
            if(state.lastTick!=tick||!state.playing)continue;
            StringBuilder output=new StringBuilder();
            for(int i=0;i<Math.min(22,trace.length);i++)output.append("\n  at ").append(trace[i]);
            LOG.warn("Abyss server stalled for {} ms while playing; thread state {}:{}",(now-tick)/1_000_000,
                    state.thread.getState(),output);
            hits++;
            nextLog=now+(hits>=3?12:2)*SECOND;
        }
    }

    private static final class Session {
        final MinecraftServer server;
        final Thread thread;
        volatile long lastTick;
        volatile boolean playing;
        Session(MinecraftServer server,Thread thread){this.server=server;this.thread=thread;}
    }
}
