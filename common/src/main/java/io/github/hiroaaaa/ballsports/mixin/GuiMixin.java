package io.github.hiroaaaa.ballsports.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import io.github.hiroaaaa.ballsports.core.client.BallSportsHud;
import io.github.hiroaaaa.ballsports.core.client.GameHudFocus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public class GuiMixin {
	@Inject(method = "setScreen", at = @At("HEAD"))
	private void ballsports$discardMachineRequest(net.minecraft.client.gui.screens.Screen screen, CallbackInfo ci) {
		if (screen != null) io.github.hiroaaaa.ballsports.sport.baseball.client.PitchingScreen.cancelRequest();
	}

	// Both Fabric HUD elements and direct Hud injections live inside this call. Limit the
	// replacement to one extraction, leaving screen input, timers and the player's F1 flag intact.
	@WrapWithCondition(method = "extractRenderState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/Hud;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"))
	private boolean ballsports$focus(Hud hud, GuiGraphicsExtractor graphics, DeltaTracker ticks,
			@Share("focus") LocalBooleanRef focused) {
		Minecraft mc = Minecraft.getInstance();
		if (!GameHudFocus.active(mc)) return true;
		focused.set(true);
		mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden = hud.isHidden();
		if (hud.isHidden()) return false;

		HudAccessor vanilla = (HudAccessor) hud;
		float partial = ticks.getGameTimeDeltaPartialTick(false);
		if (mc.gui.screen() == null) {
			vanilla.ballsports$camera(graphics, ticks);
			vanilla.ballsports$crosshair(graphics, ticks);
			graphics.nextStratum();
			BallSportsHud.render(graphics, partial, true);
			GameHudFocus.renderAction(mc, graphics, vanilla.ballsports$message(), vanilla.ballsports$messageTime());
		} else if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen
				&& mc.player.getVehicle() instanceof io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity) {
			io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiHudOverlay.render(graphics, partial);
		}
		GameHudFocus.renderChat(mc, graphics, () -> vanilla.ballsports$chat(graphics, ticks));
		return false;
	}

	@WrapWithCondition(method = "extractRenderState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/components/toasts/ToastManager;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
	private boolean ballsports$showToasts(ToastManager toasts, GuiGraphicsExtractor graphics,
			@Share("focus") LocalBooleanRef focused) {
		return !focused.get();
	}

	@WrapWithCondition(method = "extractRenderState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/Hud;extractSavingIndicator(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"))
	private boolean ballsports$showSaveIndicator(Hud hud, GuiGraphicsExtractor graphics, DeltaTracker ticks,
			@Share("focus") LocalBooleanRef focused) {
		return !focused.get();
	}
}
