package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.core.util.ArmPose;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.core.util.StrokeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.util.Mth;

/**
 * 乒乓球与羽毛球的玩家骨骼姿态与关节弯曲。
 *
 * <p>同时负责计算：
 * <ul>
 *   <li>持拍臂与辅助臂的肩部旋转 + 肘部平滑弯曲（弯矩 + 弯曲轴向角）；</li>
 *   <li>躯干腰部平滑弯曲与转体（头部与双臂随腰部一起弯）；</li>
 *   <li>双膝微屈与身体重心微沉（让发力动作更有乒乓球架势）；</li>
 *   <li>帧率无关的指数缓动（按真实帧间隔折算，30fps 与 240fps 收敛速度一致）。</li>
 * </ul>
 */
public final class BallSportsModelPose {

	/** 每个玩家实例各自持有的一份平滑姿态状态。 */
	public static final class PoseState {
		float armPitch;
		float armYaw;
		float armRoll;
		float elbowBend;
		float elbowAxis;

		float offArmPitch;
		float offArmYaw;
		float offArmRoll;
		float offElbowBend;

		float bodyPitch;
		float bodyYaw;
		float waistBend;
		float waistAxis;
		float legBend;
		float headYaw;
		float bodyOffsetY;

		float curArmPitch;
		float curArmYaw;
		float curArmRoll;
		float curElbowBend;
		float curElbowAxis;

		float curOffArmPitch;
		float curOffArmYaw;
		float curOffArmRoll;
		float curOffElbowBend;

		float curBodyPitch;
		float curBodyYaw;
		float curWaistBend;
		float curWaistAxis;
		float curLegBend;
		float curHeadYaw;
		float curBodyOffsetY;

		boolean active;
		boolean paddleLeftHand;
		long lastFrameNanos;

		public boolean holdsPaddleInLeftHand() { return paddleLeftHand; }

		public PoseState snapshot() {
			PoseState copy = new PoseState();
			copy.curArmPitch = curArmPitch;
			copy.curArmYaw = curArmYaw;
			copy.curArmRoll = curArmRoll;
			copy.curElbowBend = curElbowBend;
			copy.curElbowAxis = curElbowAxis;
			copy.curOffArmPitch = curOffArmPitch;
			copy.curOffArmYaw = curOffArmYaw;
			copy.curOffArmRoll = curOffArmRoll;
			copy.curOffElbowBend = curOffElbowBend;
			copy.curBodyPitch = curBodyPitch;
			copy.curBodyYaw = curBodyYaw;
			copy.curWaistBend = curWaistBend;
			copy.curWaistAxis = curWaistAxis;
			copy.curLegBend = curLegBend;
			copy.curHeadYaw = curHeadYaw;
			copy.curBodyOffsetY = curBodyOffsetY;
			copy.active = active;
			copy.paddleLeftHand = paddleLeftHand;
			return copy;
		}

		public boolean isRest() {
			return !active
					&& Math.abs(curArmPitch) < 0.05F && Math.abs(curArmYaw) < 0.05F
					&& Math.abs(curArmRoll) < 0.05F && Math.abs(curElbowBend) < 0.05F
					&& Math.abs(curOffArmPitch) < 0.05F && Math.abs(curOffElbowBend) < 0.05F
					&& Math.abs(curBodyPitch) < 0.05F && Math.abs(curBodyYaw) < 0.05F
					&& Math.abs(curWaistBend) < 0.05F && Math.abs(curLegBend) < 0.05F
					&& Math.abs(curHeadYaw) < 0.05F && Math.abs(curBodyOffsetY) < 0.001F;
		}

		void resetTargets() {
			armPitch = 0.0F;
			armYaw = 0.0F;
			armRoll = 0.0F;
			elbowBend = 0.0F;
			elbowAxis = 0.0F;

			offArmPitch = 0.0F;
			offArmYaw = 0.0F;
			offArmRoll = 0.0F;
			offElbowBend = 0.0F;

			bodyPitch = 0.0F;
			bodyYaw = 0.0F;
			waistBend = 0.0F;
			waistAxis = 0.0F;
			legBend = 0.0F;
			headYaw = 0.0F;
			bodyOffsetY = 0.0F;
		}
	}

	private static final float EASE_WINDUP = 0.22F;
	private static final float EASE_FORWARD = 0.48F;
	private static final float EASE_FOLLOW = 0.20F;
	private static final float EASE_IDLE = 0.16F;

	/** 供诊断与脚本校验的基础弯曲量（度） */
	private static final float BEND_BASE = 46.0F;
	private static final float BEND_WINDUP = -6.0F;
	private static final float BEND_FORWARD = 30.0F;

	/** 调试弯矩覆盖（度）；< 0 表示关闭覆盖，跟随动作。 */
	private static float bendOverride = -1.0F;

	private static long diagMixinHits;
	private static long diagHoldingFrames;
	private static float diagLastElbowBend;
	private static float diagLastWaistBend;
	private static float diagLastArmPitch;
	private static float diagLastArmYaw;

	/** 每个玩家一份姿态状态（按 UUID 隔离，联机时各算各的）。 */
	private static final java.util.Map<java.util.UUID, PoseState> STATES =
			new java.util.concurrent.ConcurrentHashMap<>();
	private static long diagBendCalls;

	private BallSportsModelPose() {
	}

	/** 取得/创建某玩家的姿态状态。 */
	public static PoseState stateFor(java.util.UUID uuid) {
		return STATES.computeIfAbsent(uuid, key -> new PoseState());
	}

	public static PoseState lookup(java.util.UUID uuid) {
		return uuid == null ? null : STATES.get(uuid);
	}

	public static void forget(java.util.UUID uuid) {
		if (uuid != null) {
			STATES.remove(uuid);
		}
	}

	public static void setBendOverride(float degrees) {
		bendOverride = degrees;
	}

	public static float bendOverride() {
		return bendOverride;
	}

	public static void clear() {
		diagBendCalls = diagMixinHits = 0;
		diagHoldingFrames = 0;
		diagLastElbowBend = 0.0F;
		diagLastWaistBend = 0.0F;
		diagLastArmPitch = 0.0F;
		diagLastArmYaw = 0.0F;
		STATES.clear();
	}

	public static void noteMixinHit() {
		diagMixinHits++;
	}

	public static String diagnostics() {
		return "Mixin 注入命中: " + diagMixinHits + " 次（其中持拍渲染 " + diagHoldingFrames + " 帧）\n"
				+ "原生关节弯曲: " + diagBendCalls + " 次\n"
				+ "最近肘部弯矩: " + String.format("%.1f", diagLastElbowBend)
				+ "° / 腰部弯矩: " + String.format("%.1f", diagLastWaistBend)
				+ "° / 大臂俯仰: " + String.format("%.1f", diagLastArmPitch)
				+ "° / 横向偏转: " + String.format("%.1f", diagLastArmYaw) + "°";
	}

	/** 更新目标姿态并按本帧耗时做平滑插值。 */
	public static void updateAndStep(PoseState st, AbstractClientPlayer player, float tickDelta) {
		boolean holdingPingPong = io.github.hiroaaaa.ballsports.core.registry.ModItems
				.isPingPongPaddle(player.getMainHandItem());
		boolean holdingBadminton = player.getMainHandItem().is(io.github.hiroaaaa.ballsports.core.registry.ModItems.BADMINTON_RACKET);
		boolean holding = holdingPingPong || holdingBadminton;
		boolean leftMain = player.getMainArm() == HumanoidArm.LEFT;
		st.paddleLeftHand = leftMain;

		float swing = 0.0F;
		if (!holding) {
			st.active = false;
			st.resetTargets();
		} else if (holdingBadminton) {
			st.active = true;
			diagHoldingFrames++;

			boolean local = player == Minecraft.getInstance().player;
			double sideMirror = leftMain ? -1.0 : 1.0;

			BallSportsAnimations.ResolvedBadmintonPose resolved =
					BallSportsAnimations.resolveBadmintonPose(player, local, tickDelta);
			BallSportsClientState.BadmintonMotionType motion = resolved.motion;
			BallSportsAnimations.BadmintonPhases bPhases = resolved.phases;

			float w = bPhases.windup;
			float s = bPhases.strike;
			swing = bPhases.swinging ? s : (bPhases.charging ? w : 0.0F);

			float pitch = -28.0F;
			float yaw = 0.0F;
			float roll = 0.0F;
			double targetBend = 32.0;
			double targetAxis = 0.0;
			float bodyPitch = 2.0F;
			float bodyYaw = 0.0F;

			if (w > 1.0e-4F || s > 1.0e-4F) {
				if (motion == BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_BACKHAND) {
					// 第三人称反手发球：大臂内旋横收胸前、拍横于胸腹前方，松手干脆向前偏外短促推出
					pitch = -26.0F * w - 58.0F * s;
					yaw = -14.0F * w + 16.0F * s;
					roll = -14.0F * w + 8.0F * s;
					targetBend = 48.0 * w + 18.0 * s;
					bodyPitch = 6.0F * w;
				} else if (motion == BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_FOREHAND) {
					// 第三人称正手发球：右大臂大幅向右后下方后摆引拍，随转体送肩从右后下往前上方高高挥起
					pitch = 42.0F * w - 108.0F * s;
					yaw = -26.0F * w + 20.0F * s;
					roll = 24.0F * w - 8.0F * s;
					targetBend = 18.0 * w + 28.0 * s;
					bodyPitch = 8.0F * w - 6.0F * s;
					bodyYaw = -24.0F * w + 22.0F * s;
				} else if (motion == BallSportsClientState.BadmintonMotionType.UNDERHAND_SCOOP) {
					// 右键低手兜捞：保持拍面正朝前（yaw=0, roll=0），大臂前下深压低探后由下往上大力挑起
					pitch = -14.0F + 38.0F * w - 108.0F * s;
					targetBend = 18.0 - 10.0 * w + 46.0 * s;
					bodyPitch = 18.0F * w - 8.0F * s;
				} else if (motion == BallSportsClientState.BadmintonMotionType.JUMP_SMASH) {
					// 空中跳杀：沿正前方高举过顶 -> 猛烈向前下劈砍
					pitch = -28.0F - 134.0F * w + 10.0F * s;
					targetBend = 40.0 + 44.0 * w - 24.0 * s;
					bodyPitch = -10.0F * w + 20.0F * s;
				} else {
					// 左键高远 / 平抽：沿正前方高位举拍蓄势 -> 快速前下鞭打
					pitch = -28.0F - 118.0F * w - 8.0F * s;
					targetBend = 36.0 + 38.0 * w - 16.0 * s;
					bodyPitch = -8.0F * w + 12.0F * s;
				}
			}
			if (bendOverride >= 0.0F) {
				targetBend = bendOverride;
			}

			st.armPitch = pitch;
			st.armYaw = (float) (yaw * sideMirror);
			st.armRoll = (float) (roll * sideMirror);
			st.elbowBend = (float) Mth.clamp(targetBend, 0.0, 125.0);
			st.elbowAxis = (float) (targetAxis * sideMirror);

			// 副臂：反手发球胸前托球、正手发球侧伸向右方水平放球，其余拍型保持平衡张开
			if (motion == BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_BACKHAND && (w > 1.0e-4F || s > 1.0e-4F)) {
				float offHold = Mth.clamp(w * 1.25F + s * 0.25F, 0.0F, 1.0F);
				st.offArmPitch = -32.0F * offHold;
				st.offArmYaw = (float) (28.0F * offHold * sideMirror);
				st.offArmRoll = (float) (8.0F * offHold * sideMirror);
				st.offElbowBend = 42.0F * offHold;
			} else if (motion == BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_FOREHAND && (w > 1.0e-4F || s > 1.0e-4F)) {
				float offHold = Mth.clamp(w * 1.25F + s * 0.25F, 0.0F, 1.0F);
				st.offArmPitch = -58.0F * offHold + 12.0F * s;
				st.offArmYaw = (float) (-34.0F * offHold * sideMirror);
				st.offArmRoll = 0.0F;
				st.offElbowBend = 34.0F * offHold;
			} else {
				st.offArmPitch = -24.0F - 24.0F * w + 10.0F * s;
				st.offArmYaw = (float) ((14.0F * w - 12.0F * s) * sideMirror);
				st.offArmRoll = (float) ((-14.0F - 14.0F * w - 8.0F * s) * sideMirror);
				st.offElbowBend = 34.0F + 24.0F * w + 10.0F * s;
			}

			st.bodyPitch = bodyPitch;
			st.bodyYaw = (float) (bodyYaw * sideMirror);
			st.waistBend = (float) Mth.clamp(12.0F + 14.0F * Math.max(w, s), 0.0F, 32.0F);
			st.waistAxis = (float) ((-18.0F * w + 22.0F * s) * sideMirror);
			st.legBend = (float) Mth.clamp(14.0F + 12.0F * Math.max(w, s), 0.0F, 36.0F);
			st.headYaw = (float) (-bodyYaw * 0.55F * sideMirror);
			st.bodyOffsetY = -(st.legBend / 36.0F) * 0.045F;
		} else {
			st.active = true;
			diagHoldingFrames++;

			boolean local = player == Minecraft.getInstance().player;
			PaddlePoseCache.Pose cached = PaddlePoseCache.get(player.getUUID());
			PlayerHand hand = local ? BallSportsClientState.hand() : cached.hand;
			swing = local ? BallSportsClientState.swingProgress(tickDelta) : PaddlePoseCache.swingProgressOf(cached, tickDelta);
			StrokeType stroke = local ? BallSportsClientState.lastStroke() : cached.preview();
			boolean isSwinging = local ? BallSportsClientState.isSwinging() : cached.swingTicks > 0;
			boolean isCharging = local ? BallSportsClientState.isCharging() : cached.charging();
			double chargeRatio = local ? BallSportsClientState.chargeRatio(tickDelta) : cached.chargeRatio(tickDelta);
			float startWindup = local ? BallSportsClientState.swingStartWindup() : cached.swingStartWindup;

			if (local) {
				StrokeType preview = BallSportsClient.previewStroke(Minecraft.getInstance());
				if (preview != null) {
					stroke = preview;
				}
			}

			BallSportsAnimations.Phases phases = BallSportsAnimations.computePhases(
					isSwinging, swing, isCharging, chargeRatio, startWindup);
			double windup = phases.windup;
			double forward = phases.forward;
			double follow = phases.follow;

			StrokeType s = stroke == null ? StrokeType.DRIVE_FOREHAND : stroke;
			boolean forehand = hand == PlayerHand.FOREHAND;
			double handed = forehand ? 1.0 : -1.0;
			// 模型镜像符号：右手持拍时 +1，左手持拍时水平方向整体镜像
			double sideMirror = leftMain ? -1.0 : 1.0;

			ArmPose.Angles angles = ArmPose.anglesFor(s, forehand, windup, forward, follow);

			float pitch = (float) angles.pitch;
			if (s == StrokeType.CHOP_FOREHAND) {
				// 正手削球：举手如举斧（肩前上方高位），随后大臂与小臂同时下砸至腰胯低位
				pitch += (float) (56.0 * windup + 44.0 * forward + 36.0 * follow);
			} else if (s == StrokeType.CHOP_BACKHAND) {
				// 反手削球：身前高位引拍，下砸收底位置明显比原先更低
				pitch += (float) (80.0 * windup + 40.0 * forward + 34.0 * follow);
			}
			float yaw = (float) (angles.yaw * sideMirror);
			float roll = (float) (angles.roll * sideMirror);

			// ---- 肘部平滑弯曲与朝向轴 ----
			double targetBend;
			double targetAxis;
			if (s == StrokeType.PUSH_FOREHAND || s == StrokeType.PUSH_BACKHAND) {
				targetBend = forehand
						? (46.0 + 12.0 * windup - 22.0 * forward - 10.0 * follow)
						: (62.0 + 4.0 * windup - 18.0 * forward - 8.0 * follow);
				targetAxis = forehand ? (12.0 * forward) : 0.0;
			} else if (s == StrokeType.CHOP_FOREHAND || s == StrokeType.CHOP_BACKHAND) {
				// 削球：高举起手后伸肘往下砸至腰胯前更低位
				targetBend = forehand
						? (62.0 + 12.0 * windup - 42.0 * forward - 30.0 * follow)
						: (68.0 + 4.0 * windup - 42.0 * forward - 32.0 * follow);
				targetAxis = forehand ? (-6.0 * windup + 6.0 * forward) : 0.0;
			} else if (s == StrokeType.LOOP_FOREHAND) {
				// 正手拉弧圈：待机 0° 居中，向上鞭打迎前时屈肘收至额前
				targetBend = 44.0 - 12.0 * windup + 42.0 * forward + 24.0 * follow;
				targetAxis = 18.0 * forward + 14.0 * follow;
			} else if (!forehand) {
				// 反手待机/攻球/拉球：elbowAxis = 0° 锁定小臂与拍子，靠肩部 armYaw=-48° 横收于身体正前方；
				// 反手拉球蓄力时舒展肘部使小臂随蓄力明显下压至膝前，挥出时再往上抽起
				targetBend = s.isLoop()
						? (72.0 - 26.0 * windup - 18.0 * forward - 10.0 * follow)
						: (72.0 + 4.0 * windup - 22.0 * forward - 10.0 * follow);
				targetAxis = 0.0;
			} else {
				// 正手攻球 / 待机：待机时 axis=0° 消除手持劈叉，仅前挥轻微随动
				targetBend = BEND_BASE + BEND_WINDUP * windup + BEND_FORWARD * forward + 18.0 * follow;
				targetAxis = 16.0 * forward + 12.0 * follow;
			}
			if (bendOverride >= 0.0F) {
				targetBend = bendOverride;
			}

			st.armPitch = pitch;
			st.armYaw = yaw;
			st.armRoll = roll;
			st.elbowBend = (float) Mth.clamp(targetBend, 0.0, 125.0);
			st.elbowAxis = (float) (targetAxis * sideMirror);

			// ---- 辅助臂平衡姿态（也带肘弯，不再僵硬下垂） ----
			st.offArmPitch = (float) (-18.0 - 16.0 * windup - 10.0 * forward);
			st.offArmYaw = (float) ((10.0 * windup - 8.0 * forward) * sideMirror);
			st.offArmRoll = (float) ((-10.0 - 6.0 * windup) * sideMirror);
			st.offElbowBend = (float) (34.0 + 20.0 * windup + 8.0 * forward);

			// ---- 躯干转体 + 腰部平滑弯曲 + 膝盖微屈 ----
			st.bodyPitch = (float) (angles.bodyPitch * 0.45);
			st.bodyYaw = (float) (angles.bodyYaw * 0.90 * sideMirror);
			double baseWaist = (s == StrokeType.CHOP_FOREHAND || s == StrokeType.CHOP_BACKHAND)
					? (6.0 + 2.0 * windup + 18.0 * forward + 10.0 * follow)
					: (10.0 + 12.0 * windup + 12.0 * forward + 6.0 * follow);
			st.waistBend = (float) Mth.clamp(baseWaist, 0.0, 32.0);
			st.waistAxis = (float) ((-16.0 * windup + 20.0 * forward) * handed * sideMirror);
			st.legBend = (float) Mth.clamp(15.0 + 12.0 * windup + 10.0 * forward, 0.0, 36.0);
			st.headYaw = (float) (-angles.bodyYaw * 0.48 * sideMirror);
			st.bodyOffsetY = -(st.legBend / 36.0F) * 0.045F;

			// ---- 乒乓遮挡发球准备动作：侧身转体 + 副手收胸掩护抛球 ----
			if (cached.hiddenServeTicks > 0) {
				float hiddenBlend = Mth.clamp(cached.hiddenServeTicks / 4.0F, 0.0F, 1.0F);
				st.bodyYaw += (float) (34.0 * sideMirror * hiddenBlend);
				st.headYaw -= (float) (28.0 * sideMirror * hiddenBlend);
				st.offArmPitch = Mth.lerp(hiddenBlend, st.offArmPitch, -78.0F);
				st.offArmYaw = Mth.lerp(hiddenBlend, st.offArmYaw, (float) (42.0F * sideMirror));
				st.offArmRoll = Mth.lerp(hiddenBlend, st.offArmRoll, (float) (18.0F * sideMirror));
				st.offElbowBend = Mth.lerp(hiddenBlend, st.offElbowBend, 68.0F);
				st.armPitch += 14.0F * hiddenBlend;
			}
		}

		float k = easeForFrame(st, easeFor(st.active, swing));
		st.curArmPitch = ease(st.curArmPitch, st.armPitch, k);
		st.curArmYaw = ease(st.curArmYaw, st.armYaw, k);
		st.curArmRoll = ease(st.curArmRoll, st.armRoll, k);
		st.curElbowBend = ease(st.curElbowBend, st.elbowBend, k);
		st.curElbowAxis = ease(st.curElbowAxis, st.elbowAxis, k);

		st.curOffArmPitch = ease(st.curOffArmPitch, st.offArmPitch, k);
		st.curOffArmYaw = ease(st.curOffArmYaw, st.offArmYaw, k);
		st.curOffArmRoll = ease(st.curOffArmRoll, st.offArmRoll, k);
		st.curOffElbowBend = ease(st.curOffElbowBend, st.offElbowBend, k);

		st.curBodyPitch = ease(st.curBodyPitch, st.bodyPitch, k);
		st.curBodyYaw = ease(st.curBodyYaw, st.bodyYaw, k);
		st.curWaistBend = ease(st.curWaistBend, st.waistBend, k);
		st.curWaistAxis = ease(st.curWaistAxis, st.waistAxis, k);
		st.curLegBend = ease(st.curLegBend, st.legBend, k);
		st.curHeadYaw = ease(st.curHeadYaw, st.headYaw, k);
		st.curBodyOffsetY = ease(st.curBodyOffsetY, st.bodyOffsetY, k);

		if (st.active) {
			diagLastElbowBend = st.curElbowBend;
			diagLastWaistBend = st.curWaistBend;
			diagLastArmPitch = st.curArmPitch;
			diagLastArmYaw = st.curArmYaw;
		}
	}

	private static float ease(float currentValue, float target, float k) {
		return currentValue + (target - currentValue) * k;
	}

	/** PlayerModel.setupAnim resets the shared model before each layer and each player's draw. */
	public static void applyToModel(PoseState st, PlayerModel model) {
		boolean left = st.paddleLeftHand;
		ModelPart paddleArm = left ? model.leftArm : model.rightArm;
		ModelPart otherArm = left ? model.rightArm : model.leftArm;
		paddleArm.xRot += toRadians(st.curArmPitch);
		paddleArm.yRot += toRadians(st.curArmYaw);
		paddleArm.zRot += toRadians(st.curArmRoll);
		otherArm.xRot += toRadians(st.curOffArmPitch);
		otherArm.yRot += toRadians(st.curOffArmYaw);
		otherArm.zRot += toRadians(st.curOffArmRoll);

		JointBend.bind(model.root(), JointBend.ROOT);
		JointBend.bindArm(paddleArm, left ? model.leftSleeve : model.rightSleeve, -st.curElbowBend, st.curElbowAxis);
		JointBend.bindArm(otherArm, left ? model.rightSleeve : model.leftSleeve, -st.curOffElbowBend, 0);

		// Each knee folds around the midpoint, leaving the ankle directly below the hip at rest.
		float knee = toRadians(st.curLegBend) * 0.5F;
		float down = Math.min(-16 * st.curBodyOffsetY, 12 * (1 - (float) Math.cos(knee)));
		JointBend leg = new JointBend(0, 6, st.curLegBend, 0, false);
		model.rightLeg.xRot -= knee;
		model.leftLeg.xRot -= knee;
		model.rightLeg.y += down;
		model.leftLeg.y += down;
		bind(model.rightLeg, model.rightPants, leg);
		bind(model.leftLeg, model.leftPants, leg);

		// Keep the hips anchored. Move both shoulder sockets and the neck with the upper torso.
		ModelPart body = model.body;
		JointBend waist = new JointBend(0, 6, Math.min(st.curWaistBend, 30), st.curWaistAxis, true);
		bind(body, model.jacket, waist);
		float pitch = toRadians(st.curBodyPitch), yaw = toRadians(st.curBodyYaw);
		Quaternionf torso = new Quaternionf().rotationYXZ(yaw, pitch, 0);
		Vector3f origin = torso.transform(new Vector3f(0, -12, 0)).add(body.x, body.y + 12 + down, body.z);
		carry(model.head, body, waist, torso, origin);
		carry(paddleArm, body, waist, torso, origin);
		carry(otherArm, body, waist, torso, origin);
		body.setPos(origin.x, origin.y, origin.z);
		body.xRot += pitch;
		body.yRot += yaw;
		model.head.yRot += toRadians(st.curHeadYaw - st.curBodyYaw * 0.5F);
		diagBendCalls++;
	}

	private static void carry(ModelPart part, ModelPart body, JointBend waist, Quaternionf torso, Vector3f origin) {
		Vector3f offset = waist.rotate(part.x - body.x, part.y - body.y, part.z - body.z, new Vector3f());
		torso.transform(offset).add(origin);
		part.setPos(offset.x, offset.y, offset.z);
	}

	private static void bind(ModelPart base, ModelPart clothing, JointBend joint) {
		JointBend.bind(base, joint);
		JointBend.bind(clothing, joint);
	}

	public static float toRadians(float degrees) {
		return degrees * 0.017453292F;
	}

	private static double smoothstep(double t) {
		double x = Mth.clamp(t, 0.0, 1.0);
		return x * x * (3.0 - 2.0 * x);
	}

	private static float easeForFrame(PoseState st, float perTickRatio) {
		float ratio = Mth.clamp(perTickRatio, 0.01F, 1.0F);
		long now = System.nanoTime();
		long last = st.lastFrameNanos;
		st.lastFrameNanos = now;
		if (last == 0L) {
			return ratio;
		}
		float frameSeconds = Mth.clamp((now - last) / 1.0e9F, 0.002F, 0.1F);
		return (float) (1.0 - Math.pow(1.0 - ratio, frameSeconds * 20.0));
	}

	private static float easeFor(boolean active, float swingProgress) {
		if (!active) {
			return EASE_IDLE;
		}
		if (swingProgress <= 0.0F) {
			return EASE_WINDUP;
		}
		if (swingProgress < 0.72F) {
			return EASE_FORWARD;
		}
		return EASE_FOLLOW;
	}
}
