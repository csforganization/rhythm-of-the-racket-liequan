package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidBegTask;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidPickupEntitiesTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = {MaidBegTask.class, MaidPickupEntitiesTask.class}, remap = false)
public abstract class MaidDistractionMixin {
	@Inject(method = "checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;)Z",
			at = @At("RETURN"), cancellable = true)
	private void ballsports$pauseDistraction(ServerLevel level, EntityMaid maid, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ() && MaidSportsMovement.controlsMovement(maid)) cir.setReturnValue(false);
	}
}
