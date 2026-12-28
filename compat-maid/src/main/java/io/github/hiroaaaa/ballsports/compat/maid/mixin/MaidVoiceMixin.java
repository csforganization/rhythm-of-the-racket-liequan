package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.card.CardVoice;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongCompat;
import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.core.match.MaidSpeech;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoice;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = EntityMaid.class, remap = false)
public abstract class MaidVoiceMixin {
	// TLM also sends task voices directly, without asking for an ambient sound.
	@Inject(method = "playSound", at = @At("HEAD"), cancellable = true, require = 1)
	private void ballsports$guardVoice(SoundEvent sound, float volume, float pitch, CallbackInfo ci) {
		Entity maid = (Entity) (Object) this;
		if (!(maid.level() instanceof ServerLevel)) {
			return;
		}
		if (!MaidPingPongCompat.isMaidEligibleForModVoice(maid)) {
			return;
		}
		if (MaidPingPongCompat.isMaidInActiveCardRound(maid)) {
			if (sound == null || sound.location() == null
					|| (!CardVoice.isWhitelistedSound(sound.location())
					&& !MaidNewVoice.isWhitelistedSound(sound.location()))) {
				ci.cancel();
			}
			return;
		}
		if (MaidPingPongCompat.isMaidInActiveXiangqiRound(maid)) {
			if (sound == null || sound.location() == null || !XiangqiVoice.isWhitelistedSound(sound.location())) {
				ci.cancel();
			}
			return;
		}
		if (sound != null && sound.location() != null && sound.location().getPath().startsWith("maid")) {
			if (!MaidSpeech.allowNative((ServerLevel) maid.level(), maid.getUUID())) {
				ci.cancel();
			}
		}
	}
}
