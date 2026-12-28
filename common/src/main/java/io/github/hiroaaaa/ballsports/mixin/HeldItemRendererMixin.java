package io.github.hiroaaaa.ballsports.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.hiroaaaa.ballsports.client.HeldItemPose;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingRenderer;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** First-person controls. Other views use the extracted avatar or maid state. */
@Mixin(ItemInHandRenderer.class)
public class HeldItemRendererMixin {
	@Unique private static final boolean ballsports$holdMyItems = BallSportsServices.PLATFORM.isModLoaded("hmi_animations");
	@Unique private PoseStack ballsports$handPoses;
	@Unique private SubmitNodeCollector ballsports$handCollector;
	@Unique private float ballsports$partial;

	// Hold My Items can replace submitArmWithItem. Track the actual hand pass, including
	// its frame time, without reinterpreting a world, preview or another player's item.
	@WrapMethod(method = "submitHandsWithItems")
	private void ballsports$handPass(float partial, PoseStack poses, SubmitNodeCollector collector,
									LocalPlayer player, int light, Operation<Void> original) {
		this.ballsports$handPoses = poses;
		this.ballsports$handCollector = collector;
		this.ballsports$partial = partial;
		try {
			original.call(partial, poses, collector, player, light);
		} finally {
			this.ballsports$handPoses = null;
			this.ballsports$handCollector = null;
		}
	}

	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void ballsports$carryBat(AbstractClientPlayer player, float partial, float pitch,
									InteractionHand hand, float swing, ItemStack item, float equip,
									PoseStack poses, SubmitNodeCollector collector, int light, CallbackInfo ci) {
		if (BattingRenderer.first(player, hand, partial, poses, collector, light)) ci.cancel();
	}

	@Inject(method = "swingArm", at = @At("HEAD"), cancellable = true)
	private void ballsports$suppressVanillaSwing(float swing, PoseStack poses, int sign, HumanoidArm arm, CallbackInfo ci) {
		if (poses != this.ballsports$handPoses) return;
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) return;
		ItemStack item = arm == player.getMainArm() ? player.getMainHandItem() : player.getOffhandItem();
		if (ModItems.isPingPongPaddle(item) || item.getItem() instanceof BadmintonRacketItem
				|| ToyHammerItem.isToyHammer(item) || (item.getItem() instanceof BilliardsCueItem
				&& (BilliardsAimController.isInStance() || BilliardsAimController.isStrokeAnimating()))) ci.cancel();
	}

	@WrapMethod(method = "renderItem")
	private void ballsports$renderItem(LivingEntity entity, ItemStack item, ItemDisplayContext mode,
									 PoseStack poses, SubmitNodeCollector collector, int light, Operation<Void> original) {
		if (!HeldItemPose.handles(item)) {
			original.call(entity, item, mode, poses, collector, light);
			return;
		}
		boolean inHand = poses == this.ballsports$handPoses && collector == this.ballsports$handCollector
				&& entity instanceof LocalPlayer;
		boolean animatedGrip = ballsports$holdMyItems && inHand && (mode == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
				|| mode == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
		float partial = inHand ? this.ballsports$partial : Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		poses.pushPose();
		try {
			if (!HeldItemPose.applyHeld(entity, item, mode, poses, partial, animatedGrip)) {
				original.call(entity, item, mode, poses, collector, light);
			}
		} finally {
			poses.popPose();
		}
	}
}
