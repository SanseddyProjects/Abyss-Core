package dev.abysscore;

import io.github.pirut.chunks3.Cubic;
import net.minecraft.network.Connection;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Native surface biomes cannot double as the client's world-preset marker. */
@EventBusSubscriber(modid=AbyssCore.ID)
public final class AbyssPresetSync {
    private static volatile Hello latest;
    private AbyssPresetSync() {}

    public static boolean vanillaSummits(Connection applicable) {
        Hello seen=latest;
        return applicable!=null && seen!=null && seen.connection()==applicable && seen.summits();
    }

    private static void send(ServerPlayer player) {
        var world=player.serverLevel();
        var biomes=world.getChunkSource().getGenerator().getBiomeSource().possibleBiomes();
        boolean marker=world.dimension().equals(Level.OVERWORLD)
                && world.dimensionTypeRegistration().is(Cubic.CUBIC_TYPE) && biomes.size()==1
                && AbyssCore.hasSummitBiomes(biomes.iterator().next());
        PacketDistributor.sendToPlayer(player,new Mode(marker));
    }

    @SubscribeEvent public static void join(PlayerEvent.PlayerLoggedInEvent e) {
        if(e.getEntity() instanceof ServerPlayer player)send(player);
    }
    @SubscribeEvent public static void change(PlayerEvent.PlayerChangedDimensionEvent e) {
        if(e.getEntity() instanceof ServerPlayer player)send(player);
    }

    @EventBusSubscriber(modid=AbyssCore.ID,bus=EventBusSubscriber.Bus.MOD)
    public static final class Wiring {
        @SubscribeEvent public static void register(RegisterPayloadHandlersEvent e) {
            e.registrar("1").playToClient(Mode.TYPE,StreamCodec.composite(ByteBufCodecs.BOOL,Mode::summits,Mode::new),
                    (value,ctx)->latest=new Hello(ctx.connection(),value.summits()));
        }
    }

    private record Hello(Connection connection,boolean summits) {}
    private record Mode(boolean summits) implements CustomPacketPayload {
        static final Type<Mode> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(AbyssCore.ID,"summits"));
        @Override public Type<Mode> type(){return TYPE;}
    }
}
