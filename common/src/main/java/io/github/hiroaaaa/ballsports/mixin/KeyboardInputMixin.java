package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingClient;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts WASD while in billiards bridge stance so A/D orbits aim around the cue ball
 * without drifting away from the table.
 */
@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {

	@Inject(method = "tick", at = @At("TAIL"))
	private void ballsports$onKeyboardInputTick(CallbackInfo ci) {
		this.keyPresses = io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient.keyboard(this.keyPresses);
		this.keyPresses = BattingClient.keyboard(this.keyPresses);
		this.keyPresses = BilliardsAimController.onKeyboardInput(this.keyPresses);
		this.keyPresses = io.github.hiroaaaa.ballsports.card.client.AirClient.keyboard(this.keyPresses);
		if (!keyPresses.forward() && !keyPresses.backward() && !keyPresses.left() && !keyPresses.right()) {
			this.moveVector = net.minecraft.world.phys.Vec2.ZERO;
		}
	}
}
