package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.players.PlayerList;
import net.minecraft.server.players.NameAndId;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * Strips empty or legacy mod-seat RootVehicle entries from loaded player NBT before
 * PlayerManager.onPlayerConnect attempts entity reattachment.
 */
@Mixin(PlayerList.class)
public abstract class PlayerManagerMixin {

    // Login sends the vanilla permission level before play channels are ready. The join event
    // handles that first sync. Subsequent permission changes apply to the current player only.
    @Inject(method = "sendPlayerPermissionLevel(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("RETURN"))
    private void ballsports$permissionsChanged(ServerPlayer player, CallbackInfo ci) {
        if (((PlayerList) (Object) this).getPlayer(player.getUUID()) == player) {
            ModNetworking.syncConfigAccess(player);
        }
    }

    @Inject(method = "loadPlayerData", at = @At("RETURN"))
    private void ballsports$stripLegacySeatRootVehicle(NameAndId player,
                                                       CallbackInfoReturnable<Optional<CompoundTag>> cir) {
        Optional<CompoundTag> data = cir.getReturnValue();
        if (data != null && data.isPresent()) {
            SeatSafetyHelper.stripLegacySeatRootVehicle(data.get());
        }
    }
}
