package io.github.hiroaaaa.ballsports.mixin;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;

import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingClient;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientState;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 运动器材只接收带修饰键的滚轮，桌游视角独立处理缩放。
 */
@Mixin(MouseHandler.class)
public class MouseMixin {

	@Shadow
	private double accumulatedDX;

	@Shadow
	private double accumulatedDY;

	@Shadow
	private boolean mouseGrabbed;

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void ballsports$tableButton(long window, net.minecraft.client.input.MouseButtonInfo event, int action, CallbackInfo ci) {
        int button = event.button();
        Minecraft mc = Minecraft.getInstance();
        if (button==GLFW.GLFW_MOUSE_BUTTON_RIGHT && window==mc.getWindow().handle()
                && TableTopDownCamera.boardButton(mc,action)) { ci.cancel(); return; }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || window != mc.getWindow().handle()) return;
        if (action == GLFW.GLFW_RELEASE && mc.gui.screen() == null) TableTopDownCamera.releaseDrag();
        if (action == GLFW.GLFW_PRESS && TableTopDownCamera.beginWorldDrag(mc)) ci.cancel();
    }

	@Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
	private void ballsports$onUpdateMouse(double timeDelta, CallbackInfo ci) {
		Minecraft client = Minecraft.getInstance();
		if (!this.mouseGrabbed || client.gui.screen() != null) {
			return;
		}
		boolean orbit = TableTopDownCamera.drag(client, accumulatedDX, accumulatedDY);
		if (orbit || TableTopDownCamera.isOverheadAimActive(client)) {
			double dx = this.accumulatedDX;
			double dy = this.accumulatedDY;
			this.accumulatedDX = 0.0;
			this.accumulatedDY = 0.0;
			if (!orbit) TableTopDownCamera.onOverheadMouseDelta(client, dx, dy);
			ci.cancel();
			return;
		}
		if (!BilliardsAimController.isInStance()) {
			return;
		}
		double dx = this.accumulatedDX;
		double dy = this.accumulatedDY;
		this.accumulatedDX = 0.0;
		this.accumulatedDY = 0.0;
		BilliardsAimController.onMouseDelta(client, dx, dy);
		ci.cancel();
	}

	@Inject(method = "turnPlayer", at = @At("RETURN"))
	private void ballsports$limitBattingLook(double timeDelta, CallbackInfo ci) {
		BattingClient.clampLook();
	}

	@Inject(method = "onScroll", at = @At("RETURN"))
	private void ballsports$afterScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
		io.github.hiroaaaa.ballsports.core.client.BallSportsClient.checkRacketSelection(Minecraft.getInstance());
	}

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void ballsports$onMouseScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.gui.screen() != null || client.gui.overlay() != null
				|| client.player.isSpectator() || window != client.getWindow().handle()
				|| vertical == 0.0 || !Double.isFinite(vertical)) return;
		boolean paddle = io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem.isHoldingPaddle(client.player);
		boolean badminton = client.player.getMainHandItem().is(ModItems.BADMINTON_RACKET);
		boolean cue = io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem.isHoldingCue(client.player);
		if (TableTopDownCamera.onWorldMouseScroll(client, vertical, paddle || badminton || cue || VolleyClient.active())) {
			ci.cancel();
			return;
		}
		if (client.player.isPassenger()) return;
		boolean alt = client.hasAltDown();
		if (paddle && (alt || client.hasControlDown())) {
			BallSportsClientState.onScroll(vertical, !alt);
		} else if (alt && badminton) {
			io.github.hiroaaaa.ballsports.core.client.BallSportsClient.onBadmintonScroll(vertical);
		} else if (!alt || !(cue && BilliardsAimController.onMouseScroll(client, window, vertical)
				|| VolleyClient.scroll(vertical))) {
			return;
		}
		ci.cancel();
	}
}
