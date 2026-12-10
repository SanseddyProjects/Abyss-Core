package dev.abysscore.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.abysscore.world.AbyssFlightScope;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ServerPlayer.class)
abstract class AbyssFlightTravelMixin {
    @WrapMethod(method = "travel")
    private void abyssCore$travelWithCubeRouting(Vec3 movement, Operation<Void> original) {
        AbyssFlightScope.withFlight((ServerPlayer) (Object) this, () -> original.call(movement));
    }
}
