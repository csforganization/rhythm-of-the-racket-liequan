package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.ValueOutput;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ensures any player serialization (pause menu save, autosave, save-all, logout, crash recovery)
 * never persists RootVehicle or seated coordinates for tabletop/mahjong/xiangqi seats.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerEntityMixin {

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void ballsports$saveStandingPosition(ValueOutput output, CallbackInfo ci) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        Vec3 safePos = SeatSafetyHelper.resolveSafePosForSerializedSeatedPlayer(self);
        if (safePos != null) {
            output.discard("RootVehicle");
            output.store(Entity.TAG_POS, Vec3.CODEC, safePos);
            output.store(Entity.TAG_MOTION, Vec3.CODEC, Vec3.ZERO);
            output.putDouble(Entity.TAG_FALL_DISTANCE, 0.0D);
        }
    }

    @Inject(method = "closeContainer", at = @At("TAIL"))
    private void ballsports$validateInventory(CallbackInfo ci) {
        ScoreboardMatchRegistry.reclaimAllInvalidPlayerMatchBalls((ServerPlayer) (Object) this);
    }
}
