package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.MaidTeleportManager;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MaidTeleportManager.class, remap = false)
public abstract class MaidTeleportMixin {
	@Shadow @Final private EntityMaid maid;

	// Chunk unload can call the automatic return directly, outside the follow task.
	@Inject(method = "teleportToOwner", at = @At("HEAD"), cancellable = true)
	private void ballsports$pauseTeleport(LivingEntity owner, CallbackInfoReturnable<Boolean> cir) {
		if (MaidSportsMovement.pauseReturn(maid)) cir.setReturnValue(false);
	}
}
