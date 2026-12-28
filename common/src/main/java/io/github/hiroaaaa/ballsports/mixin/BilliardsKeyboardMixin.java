package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClient;
import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingClient;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public class BilliardsKeyboardMixin {
	@Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
	private void ballsports$consumePlacementArrow(long window, int action, net.minecraft.client.input.KeyEvent event,
												 CallbackInfo ci) {
		int key = event.key();
		Minecraft client = Minecraft.getInstance();
		if (action == GLFW.GLFW_PRESS && window == client.getWindow().handle() && client.player != null
				&& client.gui.screen() == null && client.gui.overlay() == null) {
			if (BallSportsClient.handleCombo(client, event)) {
				ci.cancel();
				return;
			}
			KeyMapping binding = BallSportsClient.focusedKey(client, event);
			if (binding != null) {
				// Deliver a single click to the game, not to every mod sharing the same physical key.
				KeyMappingAccessor target = (KeyMappingAccessor) binding;
				target.ballsports$clickCount(target.ballsports$clickCount() + 1);
				ci.cancel();
				return;
			}
		}
		if (window==client.getWindow().handle() && action!=GLFW.GLFW_RELEASE
				&& io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera.boardKey(client,key,action)) {
			ci.cancel();
			return;
		}
		if (key == GLFW.GLFW_KEY_ESCAPE) {
			if (action == GLFW.GLFW_PRESS && window == client.getWindow().handle()
					&& client.gui.screen() == null && BattingClient.active()) BattingClient.leaveForMenu(client);
			return;
		}
		if (action != GLFW.GLFW_RELEASE && window == client.getWindow().handle()
				&& (BilliardsAimController.onMissDecisionKey(client, key)
					|| BilliardsAimController.onPowerKey(client, key)
					|| BilliardsAimController.onPlacementArrow(client, key, action == GLFW.GLFW_PRESS))) {
			KeyMapping.set(InputConstants.getKey(event), false);
			ci.cancel();
		}
	}
}
