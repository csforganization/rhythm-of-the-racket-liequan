package io.github.hiroaaaa.ballsports.client;

import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import io.github.hiroaaaa.ballsports.core.client.BallSportsAnimations;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClient;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientState;
import io.github.hiroaaaa.ballsports.core.client.BallSportsModelPose;
import io.github.hiroaaaa.ballsports.core.client.PaddlePoseCache;

import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.core.util.StrokeType;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsClientAnimator;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemDisplayContext;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Wrist, racket and off-hand serve transforms in the current hand's local space. */
public final class HeldItemPose {
	private HeldItemPose() {
	}

	public static boolean handles(ItemStack item) {
		return !item.isEmpty() && (ModItems.isPingPongPaddle(item) || item.getItem() instanceof BadmintonRacketItem
				|| item.getItem() instanceof BilliardsCueItem || ToyHammerItem.isToyHammer(item)
				|| item.is(ModItems.PINGPONG_BALL) || item.is(ModItems.SHUTTLECOCK));
	}

	/** @return true if the item is already drawn elsewhere. */
	public static boolean apply(LivingEntity entity, ItemStack item, ItemDisplayContext mode,
								PoseStack matrices, float tickDelta) {
		return applyHeld(entity, item, mode, matrices, tickDelta, false);
	}

	public static boolean applyHeld(LivingEntity entity, ItemStack item, ItemDisplayContext mode,
								PoseStack matrices, float tickDelta, boolean animatedGrip) {
		boolean leftHanded = mode.leftHand();
		boolean isPingPong = ModItems.isPingPongPaddle(item);
		boolean isBadminton = item.getItem() instanceof BadmintonRacketItem;
		boolean isCue = item.getItem() instanceof BilliardsCueItem;
		if (ToyHammerItem.isToyHammer(item) && entity instanceof AbstractClientPlayer
				&& (mode.firstPerson() || animatedGrip)) {
			io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClientAnimator.applyFirstPersonHammer(
					matrices, (AbstractClientPlayer) entity, leftHanded);
			return false;
		}
		if (isCue) {
			if (BilliardsClientAnimator.shouldHideHeldCue(entity, mode)) {
				return true;
			}
			BilliardsClientAnimator.applyCueItemTransform(entity, item, mode, leftHanded, matrices);
			return false;
		}
		if ((mode == ItemDisplayContext.THIRD_PERSON_LEFT_HAND || mode == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND)
				&& entity instanceof AbstractClientPlayer) {
			boolean ball = item.is(ModItems.PINGPONG_BALL) && ModItems.isPingPongPaddle(entity.getMainHandItem());
			boolean shuttle = item.is(ModItems.SHUTTLECOCK) && entity.getMainHandItem().is(ModItems.BADMINTON_RACKET);
			if (ball || shuttle) {
				float scale = ball ? 0.31F : 0.52F;
				matrices.scale(scale, scale, scale);
				return false;
			}
		}
		Minecraft mc = Minecraft.getInstance();
		AbstractClientPlayer localPlayer = mc.player;
		boolean servePressedOffhand = localPlayer == entity && BallSportsClientState.isBadmintonServePressed();
		boolean serveSwingingOffhand = localPlayer == entity && BallSportsClientState.isBadmintonSwinging()
				&& (BallSportsClientState.badmintonMotionType() == BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_BACKHAND
				|| BallSportsClientState.badmintonMotionType() == BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_FOREHAND);
		boolean serveReadyStance = item.is(ModItems.SHUTTLECOCK) && localPlayer == entity && !servePressedOffhand && !serveSwingingOffhand
				&& entity.getMainHandItem().getItem() instanceof BadmintonRacketItem
				&& entity.getOffhandItem().is(ModItems.SHUTTLECOCK)
				&& mc.level != null
				&& !io.github.hiroaaaa.ballsports.sport.badminton.item.ShuttlecockItem.hasLiveRallyShuttleNear(mc.level, entity.position());
		boolean isOffhandShuttle = item.is(ModItems.SHUTTLECOCK)
				&& (mode == ItemDisplayContext.FIRST_PERSON_LEFT_HAND || mode == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND)
				&& (servePressedOffhand || serveSwingingOffhand || serveReadyStance);
		if (!isPingPong && !isBadminton && !isOffhandShuttle) {
			return false;
		}
		if (isOffhandShuttle) {
			BallSportsClientState.BadmintonMotionType sm = serveSwingingOffhand
					? BallSportsClientState.badmintonMotionType()
					: (BallSportsClientState.badmintonServeStyle() == BallSportsClientState.BadmintonServeStyle.BACKHAND
					? BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_BACKHAND
					: BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_FOREHAND);
			BallSportsAnimations.BadmintonPhases bp = BallSportsAnimations.computeBadmintonPhases(
					serveSwingingOffhand, BallSportsClientState.badmintonSwingProgress(),
					servePressedOffhand,
					servePressedOffhand ? BallSportsClientState.badmintonServeVisualChargeRatio() : 0.0F,
					serveSwingingOffhand ? BallSportsClientState.badmintonSwingStartWindup() : 0.0F,
					sm);
			float sign = leftHanded ? 1.0F : -1.0F;
			if (sm == BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_BACKHAND) {
				// 反手发球副手：在胸前横向拍面正前方轻捏羽毛球羽尖，蓄力稳住，松手瞬间微微前松下让
				float readyW = serveReadyStance ? 0.62F : Math.max(0.62F * (1.0F - bp.strike), bp.windup);
				matrices.translate(0.26F * sign * readyW, -0.01F * readyW - 0.08F * bp.strike,
						-0.25F * Math.max(readyW, 0.22F * bp.strike));
			} else {
				// 正手发球副手：伸向持拍手一侧（屏幕偏右）水平持球，松手瞬间向右下明显放球下落
				float readyW = serveReadyStance ? 0.50F : Math.max(0.50F * (1.0F - bp.strike), bp.windup);
				matrices.translate(0.44F * sign * readyW + 0.08F * sign * bp.strike,
						-0.06F * readyW - 0.20F * bp.strike,
						-0.24F * Math.max(readyW, 0.30F * bp.strike));
			}
			return false;
		}
		// 胜利庆祝期间纯客户端跳过女仆手持羽毛球拍渲染（同时覆盖 Bedrock 与 GeckoLib 手持渲染层，不改动服务端物品栏）
		if (entity != null && !(entity instanceof AbstractClientPlayer) && isBadminton
				&& io.github.hiroaaaa.ballsports.core.client.EntityAnimCache.isCelebrating(entity.getId())) {
			return true;
		}

		boolean firstPerson = mode == ItemDisplayContext.FIRST_PERSON_LEFT_HAND
				|| mode == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
		boolean thirdPerson = mode == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
				|| mode == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
		if (!firstPerson && !thirdPerson) {
			return false;
		}

		LocalPlayer self = mc.player;
		boolean isSelf = entity == self;

		if (thirdPerson && !(entity instanceof AbstractClientPlayer)) {
			BallSportsAnimations.applyMaidThirdPersonRacket(
					matrices, entity.getId(), isBadminton, entity.getAttackAnim(tickDelta), leftHanded);
			return false;
		}

		if (isBadminton) {
			BallSportsAnimations.ResolvedBadmintonPose resolved =
					BallSportsAnimations.resolveBadmintonPose(entity, isSelf, tickDelta);
			if (firstPerson) {
				BallSportsAnimations.applyBadmintonFirstPerson(
						matrices, resolved.phases, resolved.motion, resolved.airborne, leftHanded);
			} else {
				// HMI uses the item's third-person display transform but poses the arm itself.
				BallSportsModelPose.PoseState pose = !animatedGrip && entity instanceof AbstractClientPlayer
						? BallSportsModelPose.lookup(entity.getUUID())
						: null;
				BallSportsAnimations.applyBadmintonThirdPerson(
						matrices, resolved.phases, resolved.motion, pose, leftHanded);
			}
			return false;
		}

		double tilt;
		double sideTilt;
		PlayerHand hand;
		StrokeType stroke;
		BallSportsAnimations.Phases phases;

		if (isSelf) {
			tilt = BallSportsClientState.tilt();
			sideTilt = BallSportsClientState.sideTilt();
			hand = BallSportsClientState.hand();
			StrokeType preview = BallSportsClient.previewStroke(mc);
			stroke = preview != null ? preview : BallSportsClientState.lastStroke();
			phases = BallSportsAnimations.computePhases(
					BallSportsClientState.isSwinging(),
					BallSportsClientState.swingProgress(tickDelta),
					BallSportsClientState.isCharging(),
					BallSportsClientState.chargeRatio(tickDelta),
					BallSportsClientState.swingStartWindup());
		} else {
			PaddlePoseCache.Pose pose = PaddlePoseCache.get(entity.getUUID());
			tilt = pose.tilt;
			sideTilt = pose.sideTilt;
			hand = pose.hand;
			stroke = pose.preview();
			phases = BallSportsAnimations.computePhases(
					pose.swingTicks > 0,
					PaddlePoseCache.swingProgressOf(pose, tickDelta),
					pose.charging(), pose.chargeRatio(tickDelta), pose.swingStartWindup);
		}

		if (firstPerson) {
			TableGeometry.SpatialContext context = isSelf ? BallSportsClientState.latestContext() : null;
			boolean inTable = context != null && context.tableSpec != null
					&& context.tableSpec.withinReach(context.playerPos);
			float handBlend = isSelf
					? BallSportsClientState.handBlend(tickDelta)
					: (hand == PlayerHand.BACKHAND ? 1.0F : 0.0F);
			PaddlePoseCache.Pose cachedHidden = entity != null ? PaddlePoseCache.get(entity.getUUID()) : null;
			boolean inHiddenPose = cachedHidden != null && cachedHidden.hiddenServeTicks > 0
					&& (isSelf ? (!BallSportsClientState.isCharging() && !BallSportsClientState.isSwinging()) : cachedHidden.swingTicks <= 0);
			if (inHiddenPose) {
				float hiddenBlend = Math.min(1.0F, cachedHidden.hiddenServeTicks / 4.0F);
				float handMirror = leftHanded ? -1.0F : 1.0F;
				matrices.translate(0.08F * handMirror * hiddenBlend, -0.05F * hiddenBlend, -0.05F * hiddenBlend);
				matrices.mulPose(com.mojang.math.Axis.YP.rotationDegrees(18.0F * handMirror * hiddenBlend));
			}
			BallSportsAnimations.applyFirstPerson(matrices, tilt, sideTilt, phases, hand, handBlend, stroke, inTable, leftHanded);
		} else {
			float progress = isSelf
					? (BallSportsClientState.isSwinging() ? BallSportsClientState.swingProgress(tickDelta) : 0.0F)
					: PaddlePoseCache.swingProgressOf(PaddlePoseCache.get(entity.getUUID()), tickDelta);
			BallSportsModelPose.PoseState pose = !animatedGrip && entity instanceof AbstractClientPlayer
					? BallSportsModelPose.lookup(entity.getUUID())
					: null;
			BallSportsAnimations.applyThirdPersonWrist(
					matrices, tilt, sideTilt, progress, hand, stroke, phases, pose, leftHanded);
		}
		return false;
	}
}
