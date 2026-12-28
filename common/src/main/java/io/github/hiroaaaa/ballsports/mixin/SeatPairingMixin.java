package io.github.hiroaaaa.ballsports.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerEntity.class)
public abstract class SeatPairingMixin {
    @Shadow @Final private Entity entity;

    // Both sides send the passenger list when tracked. If the rider spawns first,
    // let the seat's spawn bundle provide it once the client knows both IDs.
    @ModifyExpressionValue(method = "sendPairingData",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;isPassenger()Z"))
    private boolean ballsports$seatKnownToPlayer(boolean passenger, @Local(argsOnly = true) ServerPlayer player) {
        if (!passenger) return false;
        Entity vehicle = entity.getVehicle();
        return !SeatSafetyHelper.isModSeatEntity(vehicle)
            || BallSportsServices.PLATFORM.trackingPlayers(vehicle).contains(player);
    }
}
