package io.github.hiroaaaa.ballsports.mixin;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;

import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingClient;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClient;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 拦截左键：手里拿着球拍时，把「左键按下」转成一次蓄力开始并取消原版攻击动作。
 *
 * 手持球拍时直接 {@code cancel}：
 * <ul>
 *   <li>不再播放原版挥手动画（动作全部由骨骼姿态系统接管）；</li>
 *   <li>不再对实体/方块产生攻击判定；</li>
 *   <li>不改变玩家视角朝向；</li>
 *   <li>蓄力照常触发：{@code onAttackPressed()} 在 cancel 之前调用，
 *       出球逻辑（{@code BallSportsClient.handleSwing}）仅读取按键状态。</li>
 * </ul>
 */
@Mixin(Minecraft.class)
public class MinecraftClientMixin {
	@Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
	private void ballsports$volleyOutline(net.minecraft.world.entity.Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (entity instanceof io.github.hiroaaaa.ballsports.sport.volleyball.VolleyballEntity)
			cir.setReturnValue(io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.volleyballGlow());
	}


	@Inject(method = "handleKeybinds", at = @At("HEAD"))
	private void ballsports$handleBadmintonTierHotkeys(CallbackInfo ci) {
		Minecraft client = (Minecraft) (Object) this;
		BallSportsClient.processTierHotkeys(client);
	}

	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void ballsports$onAttack(CallbackInfoReturnable<Boolean> cir) {
		Minecraft client = (Minecraft) (Object) this;
		if (client.player == null || client.gui.screen() != null) {
			return;
		}
		ItemStack stack = client.player.getMainHandItem();
		if (io.github.hiroaaaa.ballsports.card.client.AirClient.attack(client) || VolleyClient.attack() || BattingClient.attack(client) || BilliardsAimController.tryConsumeLeftClick(client)) {
			cir.setReturnValue(false);
			cir.cancel();
			return;
		}
		boolean holdingPingPong = stack.getItem() instanceof io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
		boolean holdingBadminton = stack.getItem() instanceof io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
		if (!holdingPingPong && !holdingBadminton) {
			return;
		}
		BallSportsClient.onRacketClick(client, false);
		// 取消原版攻击：不做攻击判定、不播原版挥手动画。返回 false 表示"这一下没有攻击"。
		cir.setReturnValue(false);
		cir.cancel();
	}

	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void ballsports$onMahjongItemUse(CallbackInfo ci) {
		Minecraft client = (Minecraft) (Object) this;
		BallSportsClient.checkRacketSelection(client);
		if (BallSportsClient.waitingForRelease(true) || io.github.hiroaaaa.ballsports.card.client.AirClient.menu(client) || VolleyClient.use(client) || BattingClient.use(client) || BilliardsAimController.tryConsumeRightClick(client)
				|| io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.tryConsumeRightClick(client)
				|| io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.tryConsumeRightClick(client)) {
			ci.cancel();
		}
	}

	// Only a use that passed both hands reaches the tail. Containers and tosses return earlier.
	@Inject(method = "startUseItem", at = @At("TAIL"))
	private void ballsports$onUnusedClick(CallbackInfo ci) {
		BallSportsClient.onRacketClick((Minecraft) (Object) this, true);
	}

	@Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true)
	private void ballsports$onOpenGameMenu(boolean pauseOnly, CallbackInfo ci) {
		Minecraft client = (Minecraft) (Object) this;
		if (client.gui.screen() == null && client.player != null
				&& io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem.isHoldingCue(client.player)
				&& BilliardsAimController.tryConsumeEscape(client)) {
			ci.cancel();
		}
	}

	// Block mining while charging, but let vanilla clean up mining on release.
	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void ballsports$blockBreaking(boolean breaking, CallbackInfo ci) {
		if (breaking && (BallSportsClient.waitingForRelease(false) || io.github.hiroaaaa.ballsports.card.client.AirClient.seated((Minecraft)(Object)this)!=null || VolleyClient.active() || BattingClient.active())) {
			ci.cancel();
			return;
		}
		if (!breaking) {
			return;
		}
		Minecraft client = (Minecraft) (Object) this;
		if (client.player == null || client.gameMode == null) {
			return;
		}
		if (!io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem.isHoldingAnyPaddle(client.player)
				&& !io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem.isAnyRacket(client.player.getMainHandItem())
				&& !BilliardsCueItem.isHoldingCue(client.player)) {
			return;
		}
		// 清掉可能残留的挖掘进度（cancelBlockBreaking 只在真在挖时发包，不会每 tick 刷包）
		client.gameMode.stopDestroyBlock();
		ci.cancel();
	}
}
