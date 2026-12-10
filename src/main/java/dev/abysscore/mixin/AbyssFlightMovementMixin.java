package dev.abysscore.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.abysscore.world.AbyssFlightScope;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class AbyssFlightMovementMixin {
    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"))
    private void abyssCore$moveWithoutColumnWait(ServerPlayer player, MoverType type, Vec3 delta,
                                                Operation<Void> original) {
        AbyssFlightScope.withFlight(player, () -> original.call(player, type, delta));
    }

    // tick's move restores the last accepted position after normal server-side player physics.
    // It is not a teleport; keep the actual teleport and dimension-transfer methods untouched.
    @WrapOperation(method = {"handleMovePlayer", "tick"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;absMoveTo(DDDFF)V"), require = 2)
    private void abyssCore$acceptFlightWithoutColumnWait(ServerPlayer player, double x, double y, double z,
                                                         float yaw, float pitch, Operation<Void> original) {
        AbyssFlightScope.withFlight(player, () -> original.call(player, x, y, z, yaw, pitch));
    }
}
