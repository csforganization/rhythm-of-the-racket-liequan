package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.sound.data.MaidSoundInstance;
import io.github.hiroaaaa.ballsports.card.CardVoice;
import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoice;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MaidSoundInstance.class, remap = false)
public abstract class MaidSoundInstanceMixin {
	@Inject(method = "isTestSound", at = @At("HEAD"), cancellable = true, require = 1)
	private void ballsports$bypassFreqForCardVoices(CallbackInfoReturnable<Boolean> cir) {
		SoundInstance instance = (SoundInstance) (Object) this;
		if (instance.getIdentifier() != null && (CardVoice.isWhitelistedSound(instance.getIdentifier())
				|| XiangqiVoice.isWhitelistedSound(instance.getIdentifier())
				|| MaidNewVoice.isWhitelistedSound(instance.getIdentifier()))) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "canPlaySound", at = @At("HEAD"), cancellable = true, require = 1)
	private void ballsports$allowSpiritRiichiVoiceWhenIdleMuted(CallbackInfoReturnable<Boolean> cir) {
		MaidSoundInstance self = (MaidSoundInstance) (Object) this;
		net.minecraft.resources.Identifier soundId = ((SoundInstance) (Object) this).getIdentifier();
		if (soundId == null || !MaidNewVoice.isWhitelistedSound(soundId)
				|| !soundId.getPath().startsWith("spirit.")) {
			return;
		}
		Entity maid = self.getMaid();
		if (maid != null && !maid.isRemoved() && maid.getVehicle() instanceof MahjongSeatEntity) {
			cir.setReturnValue(true);
		}
	}
}
