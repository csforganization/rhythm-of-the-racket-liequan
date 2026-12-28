package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.SchedulePos;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SchedulePos.class, remap = false)
public abstract class MaidSchedulePosMixin {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void ballsports$pauseReturnHome(EntityMaid maid, CallbackInfo ci) {
		if (maid.tickCount % 40 == 0 && MaidSportsMovement.pauseReturn(maid)) {
			ci.cancel();
		}
	}

	@Inject(method = "walkHome", at = @At("HEAD"), cancellable = true)
	private void ballsports$pauseScheduledWalk(EntityMaid maid, CallbackInfo ci) {
		if (MaidSportsMovement.pauseReturn(maid)) ci.cancel();
	}
}
