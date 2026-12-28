package io.github.hiroaaaa.ballsports.compat.maid.pingpong;

import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongCompat;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongData;
import io.github.hiroaaaa.ballsports.core.match.MaidSpeech;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDrillMode;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongExtension;
import io.github.hiroaaaa.ballsports.compat.maid.core.MaidDoublesClaim;
import io.github.hiroaaaa.ballsports.compat.maid.core.MaidMotionController;
import io.github.hiroaaaa.ballsports.compat.maid.core.MaidTacticalMemory;
import io.github.hiroaaaa.ballsports.compat.maid.core.MaidTacticsSupport;
import io.github.hiroaaaa.ballsports.compat.maid.core.OppSnapshot;

import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidCheckRateTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.collect.ImmutableMap;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.PingPongTableBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.BladeType;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PaddleProfileResolver;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RubberType;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.core.match.MaidPlayState;
import io.github.hiroaaaa.ballsports.core.match.MatchBallHelper;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PaddlePhysicsProfile;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongContact;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongPhysics;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongSpinPhysics;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.core.util.StrokeType;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 车万女仆乒乓球对战 AI 行为（运行在服务端 20Hz）：
 * - 支持「玩家 vs 女仆」与「女仆 vs 女仆」对战，以及记分牌正式赛；
 * - 平时站在己方端线外地面，接台内短球时会安全前迎贴近台边/边线伸手，但绝不踩上球台；
 * - 背包/副手有乒乓球时按轮次两跳发球（先跳己方半台再过网落对方半台），无球不发球。
 */
public class MaidPingPongBehavior extends MaidCheckRateTask {

	private static final int SERVE_COOLDOWN_DEFAULT = 30;
	private static final double ENDLINE_CLEARANCE_MIN = TableGeometry.TABLE_HALF_ALONG + 0.36;
	private static final double ENDLINE_CLEARANCE_MAX = TableGeometry.TABLE_HALF_ALONG + 5.60;
	private static final double READY_OFFSET_BEHIND_END = TableGeometry.TABLE_HALF_ALONG + 0.85;
	private static final double SIDELINE_CLEARANCE = TableGeometry.TABLE_HALF_ACROSS + 0.42;
	private static final double SWEET_SPOT_REACH = 1.15;
	private static final double PADDLE_HAND_BODY_OFFSET = 0.32;

	private enum ErrorKind {
		NONE,
		NET_FAULT,
		OUT_OF_BOUNDS
	}

	private int maidSideSign = 1;
	private int prevObservedSideSign = 0;
	private int sideSwitchWaitTicks = 0;
	private int reactionDelayTicks;
	private int hiddenServeDelayedMotionRev = -1;
	private int hitCooldownTicks;
	private int serveCooldownTicks = SERVE_COOLDOWN_DEFAULT;
	private UUID lastObservedBallHitter;
	private UUID activeRallyBallUuid;
	private boolean missedThisBall;
	private int freePlayServeToggle;
	private int serveVariantCounter;
	private int lastGodlikeServeStyle = -1;
	private float smashMeter;
	private final MaidPlayState playState = new MaidPlayState();
	private BlockPos observedMatchPos;
	private int observedMatchPhase = -1;
	private int observedMatchGames = -1;
	private int noBallIdleTicks;
	private int yieldCooldownTicks;
	private Vec3 yieldSpot;
	private final MaidMotionController.MotionState motionState = new MaidMotionController.MotionState();
	private final Map<UUID, Vec3> oppPrevPos = new HashMap<UUID, Vec3>();
	private final MaidTacticalMemory godlikeMemory = new MaidTacticalMemory();
	private Vec3 smoothedIntercept;
	private double lastGodlikeTargetU = 1.6;
	private double lastGodlikeTargetW = 0.0;
	private double lastHitRecoveryShade = 0.0;
	private PlayerHand lastHand = PlayerHand.FOREHAND;
	private int drillCornerSide = 1;
	private boolean celebratingActive;
	private int celebrationGroundPauseTicks;
	private int serveSettleTicks;
	private int serveApproachTicks;
	private StrokeType lastWindupSentStroke;
	private long lastWindupSentTick = -100L;
	private UUID claimBallUuid;
	private int claimMotionRevision = -1;
	private MaidDoublesClaim.TeamBallClaim activePingPongClaim = MaidDoublesClaim.TeamBallClaim.MAID_CLAIM;
	private int partnerAwayTicks = 0;

	public MaidPingPongBehavior() {
		super(ImmutableMap.of(), 2400, 2400);
		this.setMaxCheckRate(1);
	}

	@Override
	protected boolean timedOut(long time) {
		return false;
	}

	@Override
	protected boolean checkExtraStartConditions(ServerLevel world, EntityMaid maid) {
		if (MaidSportsMovement.atVolley(maid) || MaidSportsMovement.atWhacAMole(maid)) return false;
		if (!super.checkExtraStartConditions(world, maid)) {
			return false;
		}
		return isValidState(world, maid);
	}

	@Override
	protected boolean canStillUse(ServerLevel world, EntityMaid maid, long time) {
		if (MaidSportsMovement.atVolley(maid) || MaidSportsMovement.atWhacAMole(maid)) return false;
		return isValidState(world, maid);
	}

	@Override
	protected void stop(ServerLevel world, EntityMaid maid, long time) {
		MaidSportsMovement.idle(maid);
		this.smashMeter = 0.0F;
		this.prevObservedSideSign = 0;
		this.sideSwitchWaitTicks = 0;
		this.observedMatchPos = null;
		this.observedMatchPhase = -1;
		this.observedMatchGames = -1;
		this.motionState.reset();
		this.godlikeMemory.reset();
		this.lastHitRecoveryShade = 0.0;
		this.smoothedIntercept = null;
		if (this.celebratingActive) {
			ScoreboardMatchRegistry.clearVictoryCelebrationEntity(world, maid);
			this.celebratingActive = false;
		}
		this.celebrationGroundPauseTicks = 0;
		this.serveSettleTicks = 0;
		this.serveApproachTicks = 0;
		this.lastWindupSentStroke = null;
		this.claimBallUuid = null;
		this.claimMotionRevision = -1;
		this.activePingPongClaim = MaidDoublesClaim.TeamBallClaim.MAID_CLAIM;
		this.partnerAwayTicks = 0;
		MaidPingPongCompat.reclaimInvalidMatchBallsForMaid(maid);
		forceBrakeAndStopNav(maid, true);
		maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
	}

	private static void forceBrakeAndStopNav(EntityMaid maid, boolean dampHoriz) {
		MaidMotionController.forceBrakeAndStopNav(maid, dampHoriz);
	}

	private static TableGeometry.TableSpec findNearestTableSpec(ServerLevel world, EntityMaid maid) {
		TableGeometry.TableSpec table = TableGeometry.findTableSpec(world, maid.position());
		if (table == null || !world.hasChunkAt(table.anchor)) {
			return null;
		}
		if (table.isGiant && !world.getBlockState(table.anchor).is(ModBlocks.GIANT_PINGPONG_CORE)) {
			return null;
		}
		return table;
	}

	private boolean isValidState(ServerLevel world, EntityMaid maid) {
		return !MaidSportsMovement.atCards(maid) && !MaidSportsMovement.atXiangqi(maid)
				&& MaidSportsMovement.hasSportsTask(maid) && maid.canBrainMoving()
				&& PingPongPaddleItem.isPingPongPaddle(maid.getMainHandItem())
				&& BallSportsServerConfig.isItemEnabled(maid.getMainHandItem()) && BallSportsServerConfig.isItemEnabled(ModItems.PINGPONG_BALL)
				&& findNearestTableSpec(world, maid) != null;
	}

	@Override
	protected void tick(ServerLevel world, EntityMaid maid, long time) {
		net.minecraft.world.effect.MobEffectInstance speedInst =
				maid.getEffect(net.minecraft.world.effect.MobEffects.SPEED);
		if (speedInst != null && !speedInst.isVisible() && speedInst.getDuration() <= 25) {
			maid.removeEffect(net.minecraft.world.effect.MobEffects.SPEED);
		}
		if ((maid.tickCount % 10) == 0) {
			MaidPingPongCompat.reclaimInvalidMatchBallsForMaid(maid);
		}
		if (ScoreboardMatchRegistry.consumeMaidSmashReset(maid.getUUID())) {
			this.smashMeter = 0.0F;
		}
		if (this.hitCooldownTicks > 0) {
			this.hitCooldownTicks--;
		}
		if (this.reactionDelayTicks > 0) {
			this.reactionDelayTicks--;
		}
		if (this.yieldCooldownTicks > 0) {
			this.yieldCooldownTicks--;
		}
		if (this.serveCooldownTicks > 0) {
			this.serveCooldownTicks--;
		}

		TableGeometry.TableSpec table = findNearestTableSpec(world, maid);
		if (table == null) {
			return;
		}
		Vec3 celebFace = ScoreboardMatchRegistry.getCelebrationFacePos(world, maid.getUUID());
		if (celebFace != null) {
			MaidSportsMovement.idle(maid);
			this.celebratingActive = true;
			maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			maid.getNavigation().stop();
			if (maid.onGround()) {
				Vec3 vel = maid.getDeltaMovement();
				if (vel.x * vel.x + vel.z * vel.z > 0.002) {
					maid.setDeltaMovement(vel.x * 0.25, vel.y, vel.z * 0.25);
				}
				this.celebrationGroundPauseTicks++;
				if (this.celebrationGroundPauseTicks >= 5) {
					this.celebrationGroundPauseTicks = 0;
					maid.getJumpControl().jump();
					maid.setDeltaMovement(maid.getDeltaMovement().x, 0.42, maid.getDeltaMovement().z);
					maid.hurtMarked = true;
				}
			} else {
				this.celebrationGroundPauseTicks = 0;
			}
			lookAtHorizontally(maid, celebFace);
			return;
		} else if (this.celebratingActive) {
			this.celebratingActive = false;
			this.celebrationGroundPauseTicks = 0;
		}
		BlockPos tablePos = table.anchor;
		boolean alongX = table.alongX;
		boolean isGiantTable = table.isGiant;
		Vec3 tableCenter = table.center;
		double groundY = tableCenter.y - table.topY;
		Vec3 uAxis = alongX ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 0.0, 1.0);
		Vec3 wAxis = uAxis.cross(new Vec3(0.0, 1.0, 0.0)).normalize();

		MaidPingPongData settings = maid.getAttachedOrElse(MaidPingPongExtension.PINGPONG_DATA, MaidPingPongData.DEFAULT);
		MaidPingPongDifficulty diff = settings.business() ? MaidPingPongDifficulty.HARD : settings.difficulty();
		PingPongMaidProfile.TierParams tp = PingPongMaidProfile.of(diff);
		ScoreboardBlockEntity activeMatch = ScoreboardMatchRegistry.findActiveMatchNear(world, tableCenter);
		boolean staminaActive = activeMatch != null && activeMatch.isStaminaEnabled()
				&& activeMatch.isParticipant(maid.getUUID());
		float maidStamina = staminaActive ? ScoreboardMatchRegistry.getStamina(maid.getUUID())
				: io.github.hiroaaaa.ballsports.core.match.MatchStamina.MAX_STAMINA;
		boolean inIntermission = activeMatch != null && activeMatch.isIntermission();
		if (staminaActive) {
			if (inIntermission) {
				maidStamina = io.github.hiroaaaa.ballsports.core.match.MatchStamina.recover(
						maidStamina, io.github.hiroaaaa.ballsports.core.match.MatchStamina.IDLE_RECOVER_PER_TICK * diff.maidStaminaRecoverScale());
			} else {
				float drainMul = ScoreboardMatchRegistry.getStaminaDrainMultiplier(world, maid.getUUID()) * diff.maidStaminaDrainScale();
				double hDelta = Math.hypot(maid.getX() - maid.xo, maid.getZ() - maid.zo);
				double hVel = Math.hypot(maid.getDeltaMovement().x, maid.getDeltaMovement().z);
				double moveMag = Math.max(hDelta, hVel);
				if (moveMag > 0.22D) {
					maidStamina = io.github.hiroaaaa.ballsports.core.match.MatchStamina.drain(
							maidStamina, io.github.hiroaaaa.ballsports.core.match.MatchStamina.SPRINT_DRAIN_PER_TICK * 0.65F * drainMul);
				} else if (maid.onGround() && moveMag > io.github.hiroaaaa.ballsports.core.match.MatchStamina.WALK_MOVE_DEADZONE) {
					maidStamina = io.github.hiroaaaa.ballsports.core.match.MatchStamina.drain(
							maidStamina, io.github.hiroaaaa.ballsports.core.match.MatchStamina.WALK_DRAIN_PER_TICK * 0.75F * drainMul);
				} else {
					maidStamina = io.github.hiroaaaa.ballsports.core.match.MatchStamina.recover(
							maidStamina, io.github.hiroaaaa.ballsports.core.match.MatchStamina.IDLE_RECOVER_PER_TICK * diff.maidStaminaRecoverScale());
				}
			}
			ScoreboardMatchRegistry.setStamina(world, maid.getUUID(), maidStamina);
		}
		float effectiveMoveSpeed = tp.moveSpeed * (isGiantTable ? 2.25F : 1.0F);
		if (staminaActive && maidStamina <= io.github.hiroaaaa.ballsports.core.match.MatchStamina.EXHAUSTED_THRESHOLD
				&& diff != MaidPingPongDifficulty.GODLIKE) {
			effectiveMoveSpeed *= 0.85F;
		}
		boolean isOfficialSingleOrDoubles = activeMatch != null && !activeMatch.isNoRulesMode()
				&& activeMatch.isParticipant(maid.getUUID());
		boolean isNoRulesChaos = (activeMatch != null && activeMatch.isNoRulesMode())
				|| (isGiantTable && !isOfficialSingleOrDoubles);
		if (activeMatch != null) {
			int phaseNow = activeMatch.getPhase();
			int gamesNow = activeMatch.getGamesA() + activeMatch.getGamesB();
			BlockPos posNow = activeMatch.getBlockPos();
			if (!posNow.equals(this.observedMatchPos)
					|| phaseNow != this.observedMatchPhase
					|| (phaseNow == ScoreboardBlockEntity.PHASE_PLAYING && gamesNow != this.observedMatchGames)) {
				this.smashMeter = 0.0F;
				this.observedMatchPos = posNow;
				this.observedMatchPhase = phaseNow;
				this.observedMatchGames = gamesNow;
			}
		} else {
			if (this.observedMatchPhase == ScoreboardBlockEntity.PHASE_PLAYING) {
				this.smashMeter = 0.0F;
			}
			this.observedMatchPos = null;
			this.observedMatchPhase = -1;
			this.observedMatchGames = -1;
		}
		LivingEntity opponent = findOpponent(world, maid, table, uAxis, activeMatch);
		PingPongBallEntity ball = findActiveBall(world, table);
		boolean readyOpponent = opponent != null && PingPongPaddleItem.isPingPongPaddle(opponent.getMainHandItem())
				&& opponent.position().distanceTo(tableCenter) < (table.isGiant ? 48.0 : 10.5);
		if (!playState.update(activeMatch != null, activeMatch != null && activeMatch.isParticipant(maid.getUUID()),
				ball != null && !ball.isMatchBall(), readyOpponent)) {
			if (MaidSportsMovement.idle(maid)) {
				forceBrakeAndStopNav(maid, true);
			}
			return;
		}
		MaidSportsMovement.playing(maid);

		int matchAssignedSide = activeMatch != null ? activeMatch.assignedSideSign(maid.getUUID()) : 0;
		if (matchAssignedSide != 0) {
			this.maidSideSign = matchAssignedSide;
		} else if (opponent != null) {
			double oppU = opponent.position().subtract(tableCenter).dot(uAxis);
			double myU = maid.position().subtract(tableCenter).dot(uAxis);
			if (Math.abs(oppU) > 0.25 && ((myU >= 0.0) != (oppU >= 0.0) || !(opponent instanceof EntityMaid))) {
				this.maidSideSign = oppU >= 0.0 ? -1 : 1;
			} else if (opponent instanceof EntityMaid) {
				// 两只女仆初始同侧时按 UUID 拆开，确保各站一端不会挤在同一侧
				this.maidSideSign = maid.getUUID().compareTo(opponent.getUUID()) < 0 ? -1 : 1;
			} else {
				this.maidSideSign = oppU >= 0.0 ? -1 : 1;
			}
		} else {
			double maidU = maid.position().subtract(tableCenter).dot(uAxis);
			this.maidSideSign = maidU >= 0.0 ? 1 : -1;
		}

		boolean sideSwitchedThisTick = (this.prevObservedSideSign != 0 && this.prevObservedSideSign != this.maidSideSign);
		this.prevObservedSideSign = this.maidSideSign;
		if (sideSwitchedThisTick) {
			this.motionState.reset();
			this.smoothedIntercept = null;
			this.yieldSpot = null;
			this.yieldCooldownTicks = 0;
			this.godlikeMemory.reset();
			this.serveSettleTicks = 0;
			this.serveApproachTicks = 0;
			this.sideSwitchWaitTicks = 0;
		}

		Vec3 maidAxis = uAxis.scale(this.maidSideSign);
		Vec3 oppDir = maidAxis.scale(-1.0);
		Vec3 serverRight = oppDir.cross(new Vec3(0.0, 1.0, 0.0)).normalize();

		boolean isDoublesMatch = activeMatch != null && activeMatch.isDoublesMode() && activeMatch.isParticipant(maid.getUUID());
		LivingEntity teammate = isNoRulesChaos
				? null
				: findSameSideTeammate(world, maid, tableCenter, uAxis, this.maidSideSign, activeMatch);
		boolean hasPartner = !isNoRulesChaos && (isDoublesMatch || teammate != null);
		boolean isRightLane;
		if (isDoublesMatch) {
			UUID srv = activeMatch.getCurrentServerUuid();
			UUID rcv = activeMatch.getDoublesReceiverUuid();
			isRightLane = maid.getUUID().equals(srv) || maid.getUUID().equals(rcv);
		} else if (teammate != null) {
			LivingEntity oppTeammate = findSameSideTeammate(world, null, tableCenter, uAxis, -this.maidSideSign, null);
			if (oppTeammate != null && opponent != null) {
				boolean iAmServer = isFreePlayServeTurn(world, tablePos, this.maidSideSign, maid, teammate);
				int fpTurn = ScoreboardMatchRegistry.freePlayServeTurn(world, tablePos);
				int fpServerSide = (fpTurn == 0 || fpTurn == 2) ? -1 : 1;
				int fpServerSlot = (fpTurn < 2) ? 0 : 1;
				boolean iAmSlot0 = maid.getUUID().compareTo(teammate.getUUID()) < 0;
				boolean iAmReceiver = (this.maidSideSign == -fpServerSide) && ((iAmSlot0 && fpServerSlot == 0) || (!iAmSlot0 && fpServerSlot == 1));
				isRightLane = iAmServer || iAmReceiver;
			} else {
				isRightLane = maid.getUUID().compareTo(teammate.getUUID()) < 0;
			}
		} else {
			isRightLane = true;
		}
		boolean doublesDiagonalServe = isDoublesMatch
				|| (!isNoRulesChaos && teammate != null && findSameSideTeammate(world, null, tableCenter, uAxis, -this.maidSideSign, null) != null);
		double giantLaneWidth = Math.min(3.60, table.halfAcross * 0.42);
		double laneOffset = hasPartner ? (isRightLane ? (isGiantTable ? giantLaneWidth : 0.80) : -(isGiantTable ? giantLaneWidth : 0.80)) : 0.0;
		double partnerDepth = hasPartner ? (isRightLane ? 0.0 : (isGiantTable ? 1.35 : 0.45)) : 0.0;
		Vec3 readySpot;
		int[] noRulesSlot = activeMatch != null ? activeMatch.getNoRulesSlotInfo(maid.getUUID()) : null;
		if (noRulesSlot != null) {
			readySpot = ArenaBallPredictionCache.computeArenaGridSpot(table, this.maidSideSign, noRulesSlot[0], noRulesSlot[1]);
		} else if (isGiantTable && isNoRulesChaos) {
			int hashSlot = Math.abs(maid.getUUID().hashCode()) % 50;
			readySpot = ArenaBallPredictionCache.computeArenaGridSpot(table, this.maidSideSign, hashSlot, 50);
		} else {
			double shadeW = (!isGiantTable && !hasPartner && diff == MaidPingPongDifficulty.GODLIKE)
					? this.lastHitRecoveryShade
					: laneOffset;
			double readyBackOffset = isGiantTable ? 1.15 : 0.85;
			readySpot = groundPoint(tableCenter
					.add(maidAxis.scale((table.halfAlong + readyBackOffset) + partnerDepth))
					.add(serverRight.scale(shadeW)), groundY);
		}
		boolean isDesignatedServer;
		if (activeMatch != null && activeMatch.isParticipant(maid.getUUID())) {
			isDesignatedServer = maid.getUUID().equals(activeMatch.getCurrentServerUuid());
		} else if (!isNoRulesChaos && teammate != null
				&& findSameSideTeammate(world, null, tableCenter, uAxis, -this.maidSideSign, null) != null) {
			isDesignatedServer = isFreePlayServeTurn(world, tablePos, this.maidSideSign, maid, teammate);
		} else {
			isDesignatedServer = !hasPartner || isRightLane;
		}
		double detourPrefSide = (laneOffset >= 0.0 ? 1.0 : -1.0) * serverRight.dot(wAxis);
		if (Math.abs(detourPrefSide) < 0.25) {
			detourPrefSide = isRightLane ? 1.0 : -1.0;
		}

		if (ball == null) {
			this.noBallIdleTicks++;
			// 每一分 / 每一小局结束或新开前清空女仆必杀充能与让位计时
			this.smashMeter = 0.0F;
			this.yieldCooldownTicks = 0;
			this.yieldSpot = null;
			this.lastObservedBallHitter = null;
			this.activeRallyBallUuid = null;
			this.missedThisBall = false;
			this.smoothedIntercept = null;
			this.claimBallUuid = null;
			this.claimMotionRevision = -1;
			this.activePingPongClaim = MaidDoublesClaim.TeamBallClaim.MAID_CLAIM;
			this.partnerAwayTicks = 0;
			this.godlikeMemory.reset();
			boolean isAssignedNoRulesServer = activeMatch != null && activeMatch.isNoRulesMode()
					&& maid.getUUID().equals(activeMatch.getCurrentServerUuid());
			double myReadyW = readySpot.subtract(tableCenter).dot(serverRight);
			double serveW = Mth.clamp(myReadyW, -(table.halfAcross - 1.25), table.halfAcross - 1.25);
			Vec3 idleSpot = isAssignedNoRulesServer
					? groundPoint(tableCenter
					.add(maidAxis.scale(table.halfAlong + (isGiantTable ? 1.15 : 0.85)))
					.add(serverRight.scale(serveW)), groundY)
					: readySpot;

			boolean attemptServe = shouldAttemptServe(world, table, maid, opponent, teammate, activeMatch, maidAxis, wAxis, serverRight, idleSpot, isDoublesMatch, isRightLane, doublesDiagonalServe);
			double serveMaxDist = isGiantTable ? 1.85 : 1.05;
			double maidUNow = maid.position().subtract(tableCenter).dot(maidAxis);
			boolean inServeZone = attemptServe && maidUNow >= table.halfAlong + 0.35
					&& horizDist(maid.position(), idleSpot) <= serveMaxDist;
			if (!inIntermission && isDesignatedServer && !isOnOrOverTable(maid, table, maidAxis, wAxis)
					&& MaidPingPongCompat.hasPingPongBall(maid) && this.serveCooldownTicks <= 0) {
				this.serveApproachTicks++;
			} else {
				this.serveApproachTicks = 0;
			}

			if (inIntermission) {
				this.serveApproachTicks = 0;
				this.serveSettleTicks = 0;
				float switchSpeed = Math.max(effectiveMoveSpeed, isGiantTable ? 1.28F : 0.72F);
				moveForSideSwitchOrRally(maid, table, idleSpot, maidAxis, wAxis, groundY, switchSpeed,
						detourPrefSide, isRightLane, hasPartner, true, false, activeMatch);
				lookAtHorizontally(maid, tableCenter);
				return;
			}
			if (isDesignatedServer && this.motionState.settled
					&& horizDist(maid.position(), idleSpot) > PingPongMaidProfile.SERVE_SPOT_STOP_DIST + 0.15) {
				this.motionState.settled = false;
			}
			if (!inServeZone && isDesignatedServer && this.serveApproachTicks >= 60 && this.serveCooldownTicks <= 0
					&& maidUNow >= table.halfAlong + 0.15 && maid.onGround()
					&& MaidPingPongCompat.hasPingPongBall(maid)) {
				maid.snapTo(idleSpot.x, idleSpot.y, idleSpot.z, maid.getYRot(), maid.getXRot());
				this.motionState.reset();
				forceBrakeAndStopNav(maid, true);
				maidUNow = maid.position().subtract(tableCenter).dot(maidAxis);
				attemptServe = shouldAttemptServe(world, table, maid, opponent, teammate, activeMatch, maidAxis, wAxis, serverRight, idleSpot, isDoublesMatch, isRightLane, doublesDiagonalServe);
				inServeZone = attemptServe && maidUNow >= table.halfAlong + 0.35
						&& horizDist(maid.position(), idleSpot) <= serveMaxDist;
			}
			if (inServeZone) {
				forceBrakeAndStopNav(maid, true);
				this.motionState.settled = true;
				snapFacingToward(maid, tableCenter);
			} else {
				double approachStopOverride = isDesignatedServer ? PingPongMaidProfile.SERVE_SPOT_STOP_DIST : -1.0;
				moveForSideSwitchOrRally(maid, table, idleSpot, maidAxis, wAxis, groundY,
						Math.max(effectiveMoveSpeed, maidUNow < 0.25 ? (isGiantTable ? 1.28F : 0.72F) : effectiveMoveSpeed),
						detourPrefSide, isRightLane, hasPartner, true, false, activeMatch, approachStopOverride);
			}
			lookAtHorizontally(maid, tableCenter);

			double horizSpeedSq = maid.getDeltaMovement().x * maid.getDeltaMovement().x + maid.getDeltaMovement().z * maid.getDeltaMovement().z;
			boolean settledAtServe = inServeZone && maid.onGround() && horizSpeedSq <= 0.025;
			if (settledAtServe) {
				this.serveSettleTicks++;
				snapFacingToward(maid, tableCenter);
			} else {
				this.serveSettleTicks = 0;
			}
			boolean forceServeFallback = attemptServe && maidUNow >= table.halfAlong + 0.25 && maid.onGround()
					&& this.serveApproachTicks >= 35 && this.serveCooldownTicks <= 0;
			if (forceServeFallback) {
				forceBrakeAndStopNav(maid, true);
				snapFacingToward(maid, tableCenter);
			}

			if ((settledAtServe && this.serveSettleTicks >= 7) || forceServeFallback) {
				net.minecraft.world.item.ItemStack consumedBall = this.serveCooldownTicks <= 0
						? MaidPingPongCompat.consumePingPongBallStack(maid)
						: net.minecraft.world.item.ItemStack.EMPTY;
				if (!consumedBall.isEmpty()) {
					this.serveSettleTicks = 0;
					this.serveApproachTicks = 0;
					Vec3 oppFront = doublesDiagonalServe
							? tableCenter.add(maidAxis.scale(-table.halfAlong * 0.60)).add(serverRight.scale(-table.halfAcross * 0.48))
							: tableCenter.add(maidAxis.scale(-table.halfAlong * 0.60));
					snapFacingToward(maid, oppFront);
					double tossSpeed = (isGiantTable ? 0.215 : 0.26) + maid.getRandom().nextDouble() * (isGiantTable ? 0.035 : 0.05);
					PingPongBallEntity tossed = PingPongBallEntity.tossFromMaid(
							world, maid, oppFront.subtract(maid.position()).normalize(), tossSpeed);
					if (tossed != null && MatchBallHelper.isMatchBall(consumedBall)) {
						tossed.setMatchBallInfo(true,
								MatchBallHelper.getBoardPos(consumedBall),
								MatchBallHelper.getSessionUuid(consumedBall));
					}
					io.github.hiroaaaa.ballsports.core.net.ModNetworking.broadcastEntityAnim(
							world, maid, io.github.hiroaaaa.ballsports.core.net.ModNetworking.ENTITY_ANIM_SPORT_PINGPONG,
							PlayerHand.FOREHAND, StrokeType.PUSH_FOREHAND, 0.45F, 10, 0);
					triggerVisibleMaidSwing(maid);
					world.playSound(null, maid.getX(), maid.getY(), maid.getZ(),
							SoundEvents.SNOWBALL_THROW, SoundSource.NEUTRAL, 0.55F, 1.25F);
					if (isGiantTable) {
						BallSportsMod.LOGGER.info("[ballsports] Giant/Arena maid {} tossed serve at ({}, {}, {})",
								maid.getUUID(), String.format("%.1f", maid.getX()), String.format("%.1f", maid.getY()), String.format("%.1f", maid.getZ()));
					}
					this.serveCooldownTicks = isGiantTable ? 12 : ((diff == MaidPingPongDifficulty.EASY) ? 60 : 48);
					this.reactionDelayTicks = 0;
					this.freePlayServeToggle++;
					this.serveVariantCounter++;
				}
			}
			return;
		}
		if (inIntermission) {
			this.serveSettleTicks = 0;
			this.serveApproachTicks = 0;
			float switchSpeed = Math.max(effectiveMoveSpeed, isGiantTable ? 1.28F : 0.72F);
			moveForSideSwitchOrRally(maid, table, readySpot, maidAxis, wAxis, groundY, switchSpeed,
					detourPrefSide, isRightLane, hasPartner, true, false, activeMatch);
			lookAtHorizontally(maid, tableCenter);
			return;
		}
		this.noBallIdleTicks = 0;
		this.serveSettleTicks = 0;
		this.serveApproachTicks = 0;

		this.serveCooldownTicks = Math.min(this.serveCooldownTicks, isGiantTable ? 8 : (diff == MaidPingPongDifficulty.EASY ? 36 : 26));
		if (ball.isReturning() || ball.isPointEnded() || ball.isResolvedDeadBall() || ball.isOutsideTableXZInFlight()) {
			this.smashMeter = 0.0F;
			this.yieldCooldownTicks = 0;
			this.yieldSpot = null;
			this.smoothedIntercept = null;
			this.activeRallyBallUuid = null;
			this.lastObservedBallHitter = null;
			this.claimBallUuid = null;
			this.claimMotionRevision = -1;
			this.activePingPongClaim = MaidDoublesClaim.TeamBallClaim.MAID_CLAIM;
			this.partnerAwayTicks = 0;
			this.godlikeMemory.reset();
			if (!inIntermission && isDesignatedServer && this.motionState.settled
					&& horizDist(maid.position(), readySpot) > PingPongMaidProfile.SERVE_SPOT_STOP_DIST + 0.15) {
				this.motionState.settled = false;
			}
			moveMaidSafelyCore(maid, table, readySpot, maidAxis, wAxis, groundY, effectiveMoveSpeed * 0.95F,
					detourPrefSide, isRightLane, hasPartner, true, false,
					(!inIntermission && isDesignatedServer) ? PingPongMaidProfile.SERVE_SPOT_STOP_DIST : -1.0);
			lookAtHorizontally(maid, tableCenter);
			return;
		}

		if (!ball.getUUID().equals(this.activeRallyBallUuid)) {
			// 新球 / 新一小局开始：强制清空上一小局残留的必杀充能
			this.smashMeter = 0.0F;
			this.yieldCooldownTicks = 0;
			this.yieldSpot = null;
			this.activeRallyBallUuid = ball.getUUID();
			this.missedThisBall = false;
			this.claimBallUuid = ball.getUUID();
			this.claimMotionRevision = -1;
			this.activePingPongClaim = MaidDoublesClaim.TeamBallClaim.MAID_CLAIM;
			this.partnerAwayTicks = 0;
		}

		UUID currentHitter = ball.getLastHitterUuid();
		if (currentHitter != null && !currentHitter.equals(this.lastObservedBallHitter)) {
			this.lastObservedBallHitter = currentHitter;
			this.missedThisBall = false;
			this.hiddenServeDelayedMotionRev = -1;
			if (!maid.getUUID().equals(currentHitter)) {
				this.reactionDelayTicks = tp.reactionTicks;
			}
		}
		if (ball.isHiddenServeStealth() && currentHitter != null && !maid.getUUID().equals(currentHitter)
				&& ball.getMotionRevision() != this.hiddenServeDelayedMotionRev) {
			this.hiddenServeDelayedMotionRev = ball.getMotionRevision();
			this.reactionDelayTicks += 3;
		}

		Vec3 ballPos = ball.getBoundingBox().getCenter();
		Vec3 ballVel = ball.getPhysicsVelocity();
		double uBall = ballPos.subtract(tableCenter).dot(maidAxis);
		double wBall = ballPos.subtract(tableCenter).dot(wAxis);
		double vu = ballVel.dot(maidAxis);
		boolean selfServeToss = ball.isAwaitingServe() && maid.getUUID().equals(currentHitter);
		boolean myTurnToHit;
		if (selfServeToss) {
			myTurnToHit = true;
		} else if (isNoRulesChaos) {
			myTurnToHit = !ball.isTeamHitLocked(this.maidSideSign, world.getGameTime());
		} else if (isDoublesMatch) {
			UUID exp = activeMatch.getDoublesExpectedHitterUuid();
			myTurnToHit = exp == null || maid.getUUID().equals(exp);
		} else if (hasPartner) {
			UUID lastTeamHitter = ball.getLastTeamHitterUuid(this.maidSideSign);
			myTurnToHit = lastTeamHitter == null || !maid.getUUID().equals(lastTeamHitter);
		} else {
			myTurnToHit = true;
		}
		boolean hitByOpponent;
		if (isNoRulesChaos) {
			hitByOpponent = !ball.isAwaitingServe()
					&& currentHitter != null
					&& ball.getLastHitterSide() != this.maidSideSign;
		} else {
			hitByOpponent = !ball.isAwaitingServe()
					&& currentHitter != null
					&& !maid.getUUID().equals(currentHitter)
					&& (teammate == null || !teammate.getUUID().equals(currentHitter));
		}
		double approachMargin = isGiantTable ? -(table.halfAlong * 0.25) : 0.10;
		boolean incomingToMaid = hitByOpponent && myTurnToHit && (vu > 0.012 || uBall > approachMargin);

		if (selfServeToss) {
			this.smoothedIntercept = null;
			double myReadyW = readySpot.subtract(tableCenter).dot(serverRight);
			double serveW = Mth.clamp(myReadyW, -(table.halfAcross - 1.25), table.halfAcross - 1.25);
			Vec3 serveAnchor = isNoRulesChaos
					? groundPoint(tableCenter
					.add(maidAxis.scale(table.halfAlong + (isGiantTable ? 1.15 : 0.85)))
					.add(serverRight.scale(serveW)), groundY)
					: readySpot;
			moveMaidSafely(maid, table, serveAnchor, maidAxis, wAxis, groundY, effectiveMoveSpeed, detourPrefSide, true, false);
			maid.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(ball, false));
			boolean droppedToStrike = ball.tickCount >= 12 && ballVel.y <= -0.035 && ballPos.y <= maid.getEyePosition().y + (isGiantTable ? 0.45 : 0.18);
			boolean fallbackTimeout = ball.tickCount >= (isGiantTable ? 24 : 18) && ballPos.y <= tableCenter.y + (isGiantTable ? 2.40 : 0.95);
			if ((droppedToStrike || fallbackTimeout) && this.hitCooldownTicks <= 0) {
				if (!isGiantTable && !isDoublesMatch
						&& (diff == MaidPingPongDifficulty.HARD || diff == MaidPingPongDifficulty.LUNATIC || diff == MaidPingPongDifficulty.GODLIKE)
						&& maid.getRandom().nextDouble() < 0.18) {
					ball.armHiddenServeForNextHit();
				}
				performHit(world, activeMatch, table, maid, ball, opponent, diff, maidAxis, wAxis, true, doublesDiagonalServe, teammate, ErrorKind.NONE);
			}
			return;
		}

		if (incomingToMaid && (this.reactionDelayTicks <= 0 || (!ball.isHiddenServeStealth() && diff != MaidPingPongDifficulty.EASY))) {
			this.yieldCooldownTicks = 0;
			if (isNoRulesChaos) {
				ArenaBallPredictionCache.Prediction pred = ArenaBallPredictionCache.getOrCompute(
						world, ball, table, this.maidSideSign, activeMatch, maid);
				double backupSq = isGiantTable ? 196.0 : 20.25;
				boolean isPrimary = pred != null && maid.getUUID().equals(pred.primaryAssignee);
				boolean isAssigned = isPrimary || (isGiantTable && pred != null
						&& maid.getUUID().equals(pred.secondaryAssignee)
						&& maid.position().distanceToSqr(pred.interceptPos) < backupSq);
				if (isAssigned && pred.interceptPos != null) {
					Vec3 shifted = pred.interceptPos.subtract(serverRight.scale(PADDLE_HAND_BODY_OFFSET));
					if (this.smoothedIntercept == null || shifted.distanceToSqr(this.smoothedIntercept) > 0.03) {
						this.smoothedIntercept = shifted;
					}
					boolean allowRescue = isGiantTable && isPrimary && pred.allowOnTableRescue;
					moveMaidSafely(maid, table, this.smoothedIntercept, maidAxis, wAxis, groundY, effectiveMoveSpeed, detourPrefSide, false, allowRescue);
				} else {
					if (!isGiantTable) {
						myTurnToHit = false;
					}
					this.smoothedIntercept = null;
					Vec3 dynamicSpot = noRulesSlot != null
							? ArenaBallPredictionCache.computeDynamicSupportSpot(
									world, maid, table, this.maidSideSign, noRulesSlot[0], noRulesSlot[1], ball, activeMatch, groundY)
							: readySpot;
					moveMaidSafely(maid, table, dynamicSpot, maidAxis, wAxis, groundY, effectiveMoveSpeed * 0.94F, detourPrefSide, true, false);
				}
			} else if (hasPartner) {
				// 双打同样基于 ArenaBallPredictionCache 锁定唯一主接球手，非主接球手立即让位，绝不双人同抢一球
				ArenaBallPredictionCache.Prediction pred = ArenaBallPredictionCache.getOrCompute(
						world, ball, table, this.maidSideSign, activeMatch, maid);
				boolean expectedLocked = isDoublesMatch && activeMatch != null && activeMatch.getDoublesExpectedHitterUuid() != null;
				boolean isStriker = expectedLocked ? myTurnToHit : (pred == null || maid.getUUID().equals(pred.primaryAssignee));
				Vec3 interceptPos = ((pred != null && pred.interceptPos != null)
						? pred.interceptPos
						: ArenaBallPredictionCache.predictInterceptForSpec(
								ball.position(), ballVel, ball.getSpin(), table, maidAxis, wAxis, groundY));
				if (ball.isHiddenServeStealth() && ball.getLastBounceSide() != this.maidSideSign) {
					double stealthLat = ((ball.getId() & 1) == 0 ? 1.0 : -1.0) * (isGiantTable ? 0.85 : 0.34);
					interceptPos = interceptPos.add(serverRight.scale(stealthLat)).add(maidAxis.scale(isGiantTable ? 0.35 : 0.16));
				}
				if (teammate instanceof Player) {
					Player matePlayer = (Player) teammate;
					int motionRev = ball.getMotionRevision();
					if (!ball.getUUID().equals(this.claimBallUuid) || motionRev != this.claimMotionRevision) {
						this.claimBallUuid = ball.getUUID();
						this.claimMotionRevision = motionRev;
						this.activePingPongClaim = null;
						this.partnerAwayTicks = 0;
					}
					long nowTick = world.getGameTime();
					double hitU = interceptPos.subtract(tableCenter).dot(maidAxis);
					double hitRight = interceptPos.subtract(tableCenter).dot(serverRight);
					double mateU = matePlayer.position().subtract(tableCenter).dot(maidAxis);
					double mateRight = matePlayer.position().subtract(tableCenter).dot(serverRight);
					double pvx = matePlayer.getX() - matePlayer.xo;
					double pvz = matePlayer.getZ() - matePlayer.zo;
					Vec3 pVelVec = matePlayer.getDeltaMovement();
					if (pVelVec.x * pVelVec.x + pVelVec.z * pVelVec.z > pvx * pvx + pvz * pvz) {
						pvx = pVelVec.x;
						pvz = pVelVec.z;
					}
					double playerHorizSpeed = Math.hypot(pvx, pvz);
					double playerDist = Math.hypot(matePlayer.getX() - interceptPos.x, matePlayer.getZ() - interceptPos.z);
					double maidDist = Math.hypot(maid.getX() - interceptPos.x, maid.getZ() - interceptPos.z);
					double speedToward = MaidDoublesClaim.speedTowardTarget(
							matePlayer.getX(), matePlayer.getZ(), pvx, pvz, interceptPos.x, interceptPos.z);
					Vec3 mateLook = matePlayer.getViewVector(1.0F);
					double facingDot = MaidDoublesClaim.facingDotTarget(
							matePlayer.getX(), matePlayer.getZ(), mateLook.x, mateLook.z, interceptPos.x, interceptPos.z);
					boolean playerMovingToward = MaidDoublesClaim.isPlayerMovingTowardBall(playerDist, speedToward, facingDot);
					PaddlePoseTracker.State mateState = matePlayer instanceof ServerPlayer
							? PaddlePoseTracker.get((ServerPlayer) matePlayer)
							: null;
					boolean playerWhiffed = mateState != null
							&& (nowTick - mateState.lastPingPongWhiffTick) >= 0L
							&& (nowTick - mateState.lastPingPongWhiffTick) <= 10L
							&& !matePlayer.getUUID().equals(ball.getLastHitterUuid());
					boolean ballPastBehind = hitU > mateU + 0.65 && uBall > mateU + 0.35 && playerDist > 1.50;
					int estTicksLeft = Math.min(25, Math.max(0, (int) Math.round(interceptPos.distanceTo(ballPos) / Math.max(0.22, ballVel.length()))));
					double maidLaneSign = isRightLane ? 1.0 : -1.0;

					MaidDoublesClaim.ClaimDecision decision = PingPongDoublesHelper.decideClaim(
							isDoublesMatch, expectedLocked, myTurnToHit,
							playerDist, playerHorizSpeed, speedToward, playerMovingToward,
							this.partnerAwayTicks, playerWhiffed, ballPastBehind,
							maidDist, hitRight, maidLaneSign, estTicksLeft, this.activePingPongClaim);
					this.activePingPongClaim = decision.claim;
					this.partnerAwayTicks = decision.updatedAwayTicks;
					if (decision.claim == MaidDoublesClaim.TeamBallClaim.RESCUE_OVERRIDE) {
						this.reactionDelayTicks = 0;
					}
					isStriker = decision.canMaidChaseAndHit();
				}
				if (isStriker) {
					myTurnToHit = true;
					Vec3 rawIntercept = interceptPos.subtract(serverRight.scale(PADDLE_HAND_BODY_OFFSET));
					if (this.smoothedIntercept == null || rawIntercept.distanceToSqr(this.smoothedIntercept) > 0.03) {
						this.smoothedIntercept = rawIntercept;
					}
					boolean allowRescue = isGiantTable && this.smoothedIntercept.y >= (tableCenter.y - 0.25);
					moveMaidSafely(maid, table, this.smoothedIntercept, maidAxis, wAxis, groundY, effectiveMoveSpeed, detourPrefSide, false, allowRescue);
				} else {
					myTurnToHit = false;
					this.smoothedIntercept = null;
					double ballRight = ballPos.subtract(tableCenter).dot(serverRight);
					Vec3 waitSpot = computePingPongYieldWorldSpot(
							table, teammate, ballRight, isRightLane ? 1.0 : -1.0,
							maidAxis, serverRight, groundY, laneOffset);
					moveMaidSafely(maid, table, waitSpot, maidAxis, wAxis, groundY, Math.max(effectiveMoveSpeed, 0.56F), detourPrefSide, true, false);
				}
			} else {
				Vec3 rawIntercept = ArenaBallPredictionCache.predictInterceptForSpec(
						ball.position(), ballVel, ball.getSpin(), table, maidAxis, wAxis, groundY)
						.subtract(serverRight.scale(PADDLE_HAND_BODY_OFFSET));
				if (ball.isHiddenServeStealth() && ball.getLastBounceSide() != this.maidSideSign) {
					double stealthLat = ((ball.getId() & 1) == 0 ? 1.0 : -1.0) * (isGiantTable ? 0.85 : 0.34);
					rawIntercept = rawIntercept.add(serverRight.scale(stealthLat)).add(maidAxis.scale(isGiantTable ? 0.35 : 0.16));
				}
				// 接球追击阶段紧密追踪每次弹跳与旋转变化（仅过滤 <0.17 格的微抖，绝不滞后于短球/折线球）
				if (this.smoothedIntercept == null || rawIntercept.distanceToSqr(this.smoothedIntercept) > 0.03) {
					this.smoothedIntercept = rawIntercept;
				}
				boolean allowRescue = isGiantTable && this.smoothedIntercept.y >= (tableCenter.y - 0.25);
				moveMaidSafely(maid, table, this.smoothedIntercept, maidAxis, wAxis, groundY, effectiveMoveSpeed, detourPrefSide, false, allowRescue);
			}
		} else {
			this.smoothedIntercept = null;
			Vec3 waitSpot = readySpot;
			float waitSpeed = effectiveMoveSpeed * 0.90F;
			if (isNoRulesChaos && noRulesSlot != null) {
				waitSpot = ArenaBallPredictionCache.computeDynamicSupportSpot(
						world, maid, table, this.maidSideSign, noRulesSlot[0], noRulesSlot[1], ball, activeMatch, groundY);
				waitSpeed = effectiveMoveSpeed * 0.94F;
			}
			if (!myTurnToHit && hasPartner) {
				// 双打让位机制：刚击球后或当前轮到队友击球时，主动退后并向非击球侧让开 >= 1.6 格通道
				double ballRight = ballPos.subtract(tableCenter).dot(serverRight);
				Vec3 humanYield = teammate != null
						? computePingPongYieldWorldSpot(
								table, teammate, ballRight, isRightLane ? 1.0 : -1.0,
								maidAxis, serverRight, groundY, laneOffset)
						: null;
				if (humanYield != null) {
					waitSpot = humanYield;
				} else if (this.yieldCooldownTicks > 0 && this.yieldSpot != null) {
					waitSpot = this.yieldSpot;
				} else {
					double mateRight = laneOffset;
					double clearDir = Math.abs(ballRight) > 0.20 ? (ballRight >= 0.0 ? -1.0 : 1.0) : (mateRight >= 0.0 ? -1.0 : 1.0);
					waitSpot = groundPoint(tableCenter
							.add(maidAxis.scale((table.halfAlong + 0.85) + 1.05))
							.add(serverRight.scale(clearDir * (table.halfAcross + 0.10))), groundY);
				}
				waitSpeed = Math.max(effectiveMoveSpeed, 0.56F);
				if (teammate != null && maid.distanceToSqr(teammate) < (PingPongDoublesHelper.MIN_YIELD_SPACING * PingPongDoublesHelper.MIN_YIELD_SPACING)) {
					Vec3 away = maid.position().subtract(teammate.position());
					double awayHoriz = Math.hypot(away.x, away.z);
					if (awayHoriz > 1.0e-4 && maid.onGround()) {
						maid.push((away.x / awayHoriz) * 0.10, 0.0, (away.z / awayHoriz) * 0.10);
						maid.hurtMarked = true;
					}
				}
			}
			moveMaidSafely(maid, table, waitSpot, maidAxis, wAxis, groundY, waitSpeed, detourPrefSide, true, false);
		}
		if (this.motionState.settled || horizDist(maid.position(), ballPos) < PingPongMaidProfile.MOTION_PROFILE.lookLockDist) {
			lookAtHorizontally(maid, tableCenter.add(oppDir.scale(4.0)));
		} else {
			maid.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(ball, false));
		}

		boolean alreadyHitByMaid = maid.getUUID().equals(currentHitter);
		// #5 严格要求来球必须在己方半台实际弹跳一次后再击球，杜绝未落台提前凌空拦击
		boolean bouncedOnMaidHalf = ball.getLastBounceSide() == this.maidSideSign;
		boolean shortBallOnTable = bouncedOnMaidHalf && uBall < (isGiantTable ? table.halfAlong * 0.72 : 1.85);
		boolean isServeReturnShot = activeMatch != null && activeMatch.getRallyHits() <= 1;

		Vec3 prevBallPos = ballPos.subtract(ballVel);
		Vec3 handPos = paddleHandPos(maid, oppDir, serverRight);
		double curHandDist = handPos.distanceTo(ballPos);
		double segHandDist = distToSegment(handPos, prevBallPos, ballPos);
		double reachDist = Math.min(curHandDist, segHandDist + 0.08);
		double behindBody = ballPos.subtract(maid.position()).dot(maidAxis);
		boolean farBall = uBall > table.halfAlong + (isGiantTable ? 2.50 : 1.05);
		double effectiveReach;
		if (diff == MaidPingPongDifficulty.EASY) {
			effectiveReach = shortBallOnTable ? 1.18 : tp.hitReach;
		} else if (diff == MaidPingPongDifficulty.NORMAL) {
			effectiveReach = shortBallOnTable ? 1.62 : (farBall ? 1.68 : tp.hitReach);
		} else if (diff == MaidPingPongDifficulty.GODLIKE) {
			effectiveReach = shortBallOnTable ? 2.18 : (farBall ? 2.25 : tp.hitReach);
		} else if (diff == MaidPingPongDifficulty.LUNATIC) {
			effectiveReach = shortBallOnTable ? 2.00 : (farBall ? 2.08 : tp.hitReach);
		} else {
			effectiveReach = shortBallOnTable ? 1.84 : (farBall ? 1.90 : tp.hitReach);
		}
		if (isGiantTable) {
			effectiveReach = Math.max(effectiveReach + 2.25, 3.95);
		}
		effectiveReach *= Mth.clamp(PaddleProfileResolver.hitRadiusMultiplier(maid.getMainHandItem()), 0.92, 1.18);
		boolean urgentRescue = isServeReturnShot
				|| shortBallOnTable
				|| (ballPos.y <= tableCenter.y + (isGiantTable ? 0.48 : 0.18) && ballVel.y <= 0.0)
				|| uBall > table.halfAlong + (isGiantTable ? 4.20 : 1.50)
				|| Math.abs(wBall) > table.halfAcross * 0.78
				|| behindBody > 0.10;
		double diveBonus = (diff == MaidPingPongDifficulty.GODLIKE ? 0.50
				: (diff == MaidPingPongDifficulty.LUNATIC ? 0.40 : (diff == MaidPingPongDifficulty.HARD ? 0.25 : 0.10)));
		double hitReachLimit = urgentRescue ? (effectiveReach + diveBonus) : effectiveReach;
		double maxBehind = isGiantTable ? 2.50 : (urgentRescue ? 1.48 : 1.22);

		boolean canHitRally = !alreadyHitByMaid
				&& myTurnToHit
				&& !this.missedThisBall
				&& !ball.isAwaitingServe()
				&& !ball.isResolvedDeadBall()
				&& !ball.isOutsideTableXZInFlight()
				&& bouncedOnMaidHalf
				&& ball.getReceiverTableBounces() == 1
				&& behindBody <= maxBehind
				&& uBall >= (isGiantTable ? 0.50 : 0.25)
				&& uBall <= table.halfAlong + (diff == MaidPingPongDifficulty.EASY ? (isGiantTable ? 6.5 : 1.65) : (isGiantTable ? 19.50 : 5.90))
				&& ballPos.y >= tableCenter.y - 0.92
				&& ballPos.y <= tableCenter.y + (isGiantTable ? 5.80 : 2.15)
				&& reachDist <= hitReachLimit;

		// 来球临近前 6~10 tick 提前进入乒乓球正/反手蓄力引拍姿态，击球瞬间无缝接挥拍
		if (!canHitRally && incomingToMaid && !alreadyHitByMaid && !this.missedThisBall
				&& !ball.isAwaitingServe() && this.hitCooldownTicks <= 0 && !selfServeToss) {
			double speedNow = Math.max(0.18, ballVel.length());
			double ticksToReach = reachDist / speedNow;
			if ((bouncedOnMaidHalf || uBall > -(table.halfAlong * 0.25))
					&& ticksToReach >= 1.0 && ticksToReach <= 10.0
					&& reachDist <= (isGiantTable ? 12.0 : 5.5)) {
				PlayerHand previewHand = TableGeometry.detectAutoHand(world, maid, this.lastHand);
				StrokeType windupStroke = previewHand == PlayerHand.BACKHAND
						? StrokeType.PINGPONG_WINDUP_BACKHAND
						: StrokeType.PINGPONG_WINDUP_FOREHAND;
				long nowTime = world.getGameTime();
				if (this.lastWindupSentStroke != windupStroke || (nowTime - this.lastWindupSentTick) >= 5L) {
					io.github.hiroaaaa.ballsports.core.net.ModNetworking.broadcastEntityAnim(
							world, maid, io.github.hiroaaaa.ballsports.core.net.ModNetworking.ENTITY_ANIM_SPORT_PINGPONG,
							previewHand, windupStroke, 0.72F, 12, 0);
					this.lastWindupSentStroke = windupStroke;
					this.lastWindupSentTick = nowTime;
				}
			}
		}

		if (canHitRally && this.reactionDelayTicks <= 0 && this.hitCooldownTicks <= 0) {
			double sweetSpot = SWEET_SPOT_REACH * (isGiantTable ? 2.45 : 1.0);
			if (!urgentRescue && curHandDist > sweetSpot && shouldWaitForPingPongSweetSpot(
					maid, ball, ballPos, ballVel, table, maidAxis, handPos, curHandDist, hitReachLimit)) {
				PlayerHand previewHand = TableGeometry.detectAutoHand(world, maid, this.lastHand);
				StrokeType windupStroke = previewHand == PlayerHand.BACKHAND
						? StrokeType.PINGPONG_WINDUP_BACKHAND
						: StrokeType.PINGPONG_WINDUP_FOREHAND;
				long nowTime = world.getGameTime();
				if (this.lastWindupSentStroke != windupStroke || (nowTime - this.lastWindupSentTick) >= 5L) {
					io.github.hiroaaaa.ballsports.core.net.ModNetworking.broadcastEntityAnim(
							world, maid, io.github.hiroaaaa.ballsports.core.net.ModNetworking.ENTITY_ANIM_SPORT_PINGPONG,
							previewHand, windupStroke, 0.78F, 12, 0);
					this.lastWindupSentStroke = windupStroke;
					this.lastWindupSentTick = nowTime;
				}
				return;
			}
			// 只要女仆跑进击球范围就一定真实挥拍击中球：正式比赛第 2 拍（接发）严禁高难随机失误；GODLIKE 仅极端边界杀球保留 2.5% 受迫极限失误
			double dynamicMiss = tp.missChance;
			if (Math.abs(wBall) > table.halfAcross * 0.57 && diff != MaidPingPongDifficulty.LUNATIC && diff != MaidPingPongDifficulty.GODLIKE) {
				dynamicMiss = Math.min(0.75, dynamicMiss * 1.45 + (diff == MaidPingPongDifficulty.EASY ? 0.14 : 0.03));
			}
			double inSpeed = ballVel.length() / Math.max(1.0, table.ballSpeedMultiplier() * 0.85);
			if (inSpeed > 0.76 && diff != MaidPingPongDifficulty.GODLIKE) {
				double speedBonus = diff == MaidPingPongDifficulty.EASY ? 0.35
						: (diff == MaidPingPongDifficulty.NORMAL ? 0.26
						: (diff == MaidPingPongDifficulty.HARD ? 0.12 : (inSpeed > 0.90 ? 0.04 : 0.0)));
				dynamicMiss = Math.min(0.90, dynamicMiss + speedBonus);
			} else if (diff == MaidPingPongDifficulty.GODLIKE && !isServeReturnShot
					&& inSpeed > 1.05 && Math.abs(wBall) > table.halfAcross * 0.80) {
				dynamicMiss = 0.025;
			}
			if (isServeReturnShot) {
				if (diff == MaidPingPongDifficulty.GODLIKE || diff == MaidPingPongDifficulty.LUNATIC || diff == MaidPingPongDifficulty.HARD) {
					dynamicMiss = 0.0;
				} else {
					dynamicMiss *= 0.45;
				}
			}
			if (settings.business() && currentHitter != null && world.getEntity(currentHitter) instanceof ServerPlayer) {
				boolean receiving = activeMatch != null ? isServeReturnShot
						: ball.getLastTeamHitterUuid(this.maidSideSign) == null;
				boolean sharpServe = receiving && (inSpeed > 0.57 || ball.getSpin().length() > 4.0 || ball.isHiddenServeStealth());
				boolean keyPoint = activeMatch != null && Math.max(activeMatch.getScoreA(), activeMatch.getScoreB())
						>= activeMatch.getTargetPoints() - 1;
				dynamicMiss = MaidVoiceRules.missChance(ball.hadSmashThisShot(), sharpServe, keyPoint);
				if (maid.getRandom().nextDouble() < (receiving ? 0.24 : 0.075)) {
					java.util.List<UUID> participants = activeMatch != null
							? activeMatch.collectParticipantUuids()
							: java.util.Collections.singletonList(currentHitter);
					MaidSpeech.say(world, activeMatch == null ? BlockPos.containing(tableCenter) : activeMatch.getBlockPos(),
							MaidVoiceRules.Game.PINGPONG, maid, receiving ? MaidVoiceRules.Line.SERVE : MaidVoiceRules.Line.RALLY,
							false, null, participants);
				}
			}
			ErrorKind hitError = ErrorKind.NONE;
			if (dynamicMiss > 0.0 && maid.getRandom().nextDouble() < dynamicMiss) {
				hitError = maid.getRandom().nextBoolean() ? ErrorKind.NET_FAULT : ErrorKind.OUT_OF_BOUNDS;
			}
			performHit(world, activeMatch, table, maid, ball, opponent, diff, maidAxis, wAxis, false, isDoublesMatch, hasPartner ? teammate : null, hitError);
			this.lastWindupSentStroke = null;
		}
		if (Math.abs(wBall) > (isGiantTable ? table.halfAcross + 5.5 : 5.0)) {
			moveMaidSafely(maid, table, readySpot, maidAxis, wAxis, groundY, effectiveMoveSpeed, detourPrefSide, true, false);
		}
	}

	private static boolean isFreePlayServeTurn(ServerLevel world, BlockPos tablePos, int sideSign,
											   EntityMaid maid, LivingEntity teammate) {
		int turn = ScoreboardMatchRegistry.freePlayServeTurn(world, tablePos);
		int serverSide = (turn == 0 || turn == 2) ? -1 : 1;
		int serverSlot = (turn < 2) ? 0 : 1;
		boolean iAmSlot0 = maid.getUUID().compareTo(teammate.getUUID()) < 0;
		return sideSign == serverSide && ((iAmSlot0 && serverSlot == 0) || (!iAmSlot0 && serverSlot == 1));
	}

	private boolean shouldAttemptServe(ServerLevel world, TableGeometry.TableSpec table, EntityMaid maid, LivingEntity opponent,
									   LivingEntity teammate, ScoreboardBlockEntity activeMatch,
									   Vec3 maidAxis, Vec3 wAxis, Vec3 serverRight, Vec3 readySpot,
									   boolean isDoublesMatch, boolean isRightLane, boolean doublesDiagonalServe) {
		Vec3 tableCenter = table.center;
		BlockPos tablePos = table.anchor;
		if (activeMatch != null && activeMatch.isParticipant(maid.getUUID())
				&& !maid.getUUID().equals(activeMatch.getCurrentServerUuid())) {
			return false;
		}
		if (opponent == null || isOnOrOverTable(maid, table, maidAxis, wAxis)) {
			return false;
		}
		if (!MaidPingPongCompat.hasPingPongBall(maid)) {
			return false;
		}
		double myU = maid.position().subtract(tableCenter).dot(maidAxis);
		if (myU < table.halfAlong + 0.25) {
			return false;
		}
		if (doublesDiagonalServe) {
			double myRight = maid.position().subtract(tableCenter).dot(serverRight);
			double minRight = table.isGiant ? 0.50 : 0.22;
			double maxReadyDist = table.isGiant ? 1.85 : 1.15;
			// 双打发球前需位于己方右半区准备点附近；保留合理寻路容差，避免方块中心对齐卡死或 Giant/Std 坐标混淆
			if (myRight < minRight || horizDist(maid.position(), readySpot) >= maxReadyDist) {
				return false;
			}
			if (teammate != null && (isOnOrOverTable(teammate, table, maidAxis, wAxis)
					|| (teammate instanceof EntityMaid
					&& teammate.position().subtract(tableCenter).dot(maidAxis) < 0.0
					&& this.serveApproachTicks < 60))) {
				return false;
			}
			if (opponent instanceof EntityMaid
					&& this.serveApproachTicks < 60
					&& (isOnOrOverTable(opponent, table, maidAxis, wAxis)
					|| opponent.position().subtract(tableCenter).dot(maidAxis) > -0.25)) {
				return false;
			}
		} else if (horizDist(maid.position(), readySpot) >= (table.isGiant ? 2.60 : 1.35)) {
			return false;
		}
		if (activeMatch != null && activeMatch.isParticipant(maid.getUUID())) {
			// 记分赛严格按官方发球轮换：仅轮到自己发球时才抛球
			return true;
		}
		if (!isDoublesMatch && teammate != null) {
			LivingEntity oppTeammate = findSameSideTeammate(world, null, tableCenter,
					table.alongX ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 0.0, 1.0),
					-this.maidSideSign, null);
			if (oppTeammate != null) {
				return isFreePlayServeTurn(world, tablePos, this.maidSideSign, maid, teammate);
			}
		}
		if (!isDoublesMatch && !isRightLane) {
			return false;
		}
		if (opponent instanceof Player) {
			return MaidPingPongCompat.isPlayerHoldingAnyPaddle((Player) opponent)
					&& opponent.position().distanceTo(tableCenter) < (table.isGiant ? 48.0 : 10.5);
		}
		if (opponent instanceof EntityMaid) {
			EntityMaid other = (EntityMaid) opponent;
			if (other.position().distanceTo(tableCenter) >= (table.isGiant ? 48.0 : 9.0)
					|| !PingPongPaddleItem.isPingPongPaddle(other.getMainHandItem())) {
				return false;
			}
			// 对手女仆需先站到对面半场后再发球
			if (other.position().subtract(tableCenter).dot(maidAxis) > -1.0) {
				return false;
			}
			if (!MaidPingPongCompat.hasPingPongBall(other)) {
				return true;
			}
			// 两只女仆都带球时：按 UUID 奇偶轮流发球，避免同时各自抛出一颗球
			boolean iAmFirst = maid.getUUID().compareTo(other.getUUID()) < 0;
			return (this.freePlayServeToggle % 2 == 0) == iAmFirst;
		}
		return false;
	}

	private void performHit(ServerLevel world, ScoreboardBlockEntity activeMatch, TableGeometry.TableSpec table,
							EntityMaid maid, PingPongBallEntity ball,
							LivingEntity opponent, MaidPingPongDifficulty diff,
							Vec3 maidAxis, Vec3 wAxis, boolean isServe,
							boolean doublesMatch, LivingEntity teammate, ErrorKind errorKind) {
		Vec3 tableCenter = table.center;
		boolean isGiantTable = table.isGiant;
		double speedMult = table.ballSpeedMultiplier();
		PlayerHand hand = TableGeometry.detectAutoHand(world, maid, this.lastHand);
		this.lastHand = hand;

		Vec3 ballOrigin = ball.position();
		Vec3 ballPos = ballOrigin.add(0.0, PingPongPhysics.BALL_RADIUS, 0.0);
		Vec3 oppDir = maidAxis.scale(-1.0);
		Vec3 oppRight = oppDir.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		double topspinIncoming = -ball.getSpin().dot(new Vec3(0.0, 1.0, 0.0).cross(oppDir).normalize());
		double uBall = ballPos.subtract(tableCenter).dot(maidAxis);

		double preHitSpeed = ball.getPhysicsVelocity().length();
		float preHitTop = ball.getTopSpin();
		float preHitSide = ball.getSideSpin();
		double outsideTable = table.distanceOutside(maid.position());
		BladeType heldBlade = PaddleProfileResolver.resolveBladeType(maid.getMainHandItem());
		RubberType heldRubber = PaddleProfileResolver.resolveEffectiveRubber(maid.getMainHandItem(), hand);

		MaidPingPongData maidData = maid.getAttachedOrElse(MaidPingPongExtension.PINGPONG_DATA, MaidPingPongData.DEFAULT);
		// Keep the quick approach, but use a gentle, low-spin return profile at contact.
		if (maidData.business()) diff = MaidPingPongDifficulty.NORMAL;
		PingPongMaidProfile.TierParams tp = PingPongMaidProfile.of(diff);
		double power = Mth.lerp(maid.getRandom().nextDouble(), tp.minPower, tp.maxPower);
		MaidPingPongDrillMode drillMode = isServe ? MaidPingPongDrillMode.VERSUS : maidData.drillMode();
		// #3 发球多样性：0=近网短球下旋、1=急长底线奔球、2=大角度侧旋、3=追身球
		int serveStyle = isServe ? chooseServeStyle(maid, diff) : -1;
		boolean highTier = (diff == MaidPingPongDifficulty.HARD
				|| diff == MaidPingPongDifficulty.LUNATIC
				|| diff == MaidPingPongDifficulty.GODLIKE
				|| (isGiantTable && diff == MaidPingPongDifficulty.NORMAL));
		double smashMinU = (diff == MaidPingPongDifficulty.GODLIKE ? 0.45 : 1.10) * (isGiantTable ? 3.5 : 1.0);
		boolean smashWindow = !maidData.business() && errorKind == ErrorKind.NONE
				&& drillMode == MaidPingPongDrillMode.VERSUS
				&& !isServe && highTier
				&& this.smashMeter >= 0.999F
				&& uBall >= smashMinU
				&& ballPos.y >= tableCenter.y + 0.02;
		double releaseChance = ballPos.y >= tableCenter.y + 0.20
				? (diff == MaidPingPongDifficulty.GODLIKE ? 0.98 : 0.92)
				: (diff == MaidPingPongDifficulty.GODLIKE ? 0.90 : (diff == MaidPingPongDifficulty.LUNATIC ? 0.65 : 0.55));
		if (heldRubber == RubberType.LONG_PIPS || heldRubber == RubberType.ANTI_SPIN) {
			releaseChance *= 0.45;
		} else if (heldBlade == BladeType.FAN_ZHENDONG_ALC || heldBlade == BladeType.HURRICANE_LONG_5) {
			releaseChance = Math.min(0.99, releaseChance + 0.06);
		}
		boolean maidSmash = errorKind == ErrorKind.NONE && smashWindow && maid.getRandom().nextDouble() < releaseChance;
		double ballHeightAboveTable = ballPos.y - tableCenter.y;
		StrokeType stroke = chooseStroke(maid, table, diff, hand, topspinIncoming, uBall, ballHeightAboveTable,
				isServe, serveStyle, heldBlade, heldRubber);
		if (drillMode == MaidPingPongDrillMode.BACKSPIN) {
			stroke = uBall > (isGiantTable ? table.halfAlong * 0.62 : 1.55)
					? (hand == PlayerHand.BACKHAND ? StrokeType.CHOP_BACKHAND : StrokeType.CHOP_FOREHAND)
					: (hand == PlayerHand.BACKHAND ? StrokeType.PUSH_BACKHAND : StrokeType.PUSH_FOREHAND);
		} else if (drillMode == MaidPingPongDrillMode.TOPSPIN || drillMode == MaidPingPongDrillMode.ALTERNATING) {
			stroke = hand == PlayerHand.BACKHAND ? StrokeType.LOOP_BACKHAND : StrokeType.LOOP_FOREHAND;
		}
		if (maidSmash && (stroke.isPush() || stroke.isChop())) {
			stroke = ballHeightAboveTable >= (isGiantTable ? 0.55 : 0.24)
					? (hand == PlayerHand.BACKHAND ? StrokeType.LOOP_BACKHAND : StrokeType.LOOP_FOREHAND)
					: (hand == PlayerHand.BACKHAND ? StrokeType.DRIVE_BACKHAND : StrokeType.DRIVE_FOREHAND);
		}

		Vec3 targetPoint;
		if (errorKind == ErrorKind.NET_FAULT) {
			double netW = (maid.getRandom().nextDouble() * 2.0 - 1.0) * (table.halfAcross * 0.62);
			targetPoint = tableCenter.add(oppRight.scale(netW));
		} else if (errorKind == ErrorKind.OUT_OF_BOUNDS) {
			double scale = isGiantTable ? 3.2 : 1.0;
			boolean outLong = maid.getRandom().nextBoolean();
			double outU = outLong
					? (table.halfAlong + (0.65 + maid.getRandom().nextDouble() * 0.85) * scale)
					: (table.halfAlong * (0.55 + maid.getRandom().nextDouble() * 0.40));
			double outW = outLong
					? ((maid.getRandom().nextDouble() * 2.0 - 1.0) * (table.halfAcross * 0.72))
					: ((maid.getRandom().nextBoolean() ? 1.0 : -1.0) * (table.halfAcross + (0.48 + maid.getRandom().nextDouble() * 0.65) * scale));
			targetPoint = tableCenter.add(oppDir.scale(outU)).add(oppRight.scale(outW));
		} else {
			targetPoint = chooseOpponentTarget(world, activeMatch, maid, table, opponent, diff, stroke,
					oppDir, oppRight, isServe, serveStyle, doublesMatch, smashWindow);
			if (maidData.business() && !isServe && drillMode == MaidPingPongDrillMode.VERSUS) {
				double lane = opponent == null ? 0 : opponent.position().subtract(tableCenter).dot(oppRight);
				lane = Mth.clamp(lane * 0.7, -table.halfAcross * 0.45, table.halfAcross * 0.45);
				targetPoint = tableCenter.add(oppDir.scale(table.halfAlong * 0.62))
						.add(oppRight.scale(lane + (maid.getRandom().nextDouble() - 0.5) * table.halfAcross * 0.22));
			}
			if (drillMode == MaidPingPongDrillMode.ALTERNATING) {
				this.drillCornerSide = -this.drillCornerSide;
				targetPoint = tableCenter.add(oppDir.scale(table.halfAlong * 0.58))
						.add(oppRight.scale(this.drillCornerSide * (table.halfAcross * 0.63)));
			} else if (drillMode == MaidPingPongDrillMode.BACKSPIN || drillMode == MaidPingPongDrillMode.TOPSPIN) {
				targetPoint = tableCenter.add(oppDir.scale(table.halfAlong * (drillMode == MaidPingPongDrillMode.BACKSPIN ? 0.46 : 0.62)))
						.add(oppRight.scale((maid.getRandom().nextDouble() * 2.0 - 1.0) * (table.halfAcross * 0.19)));
			}
		}
		Vec3 toTargetHoriz = new Vec3(targetPoint.x - ballOrigin.x, 0.0, targetPoint.z - ballOrigin.z);
		Vec3 forward = toTargetHoriz.lengthSqr() > 1.0e-6 ? toTargetHoriz.normalize() : oppDir;
		StrokeType.Basis basis = StrokeType.Basis.of(forward);

		double tiltHint = isServe
				? (serveStyle == 0 ? -0.35 : (serveStyle == 3 ? -0.15 : 0.12))
				: (stroke.isLoop() ? 0.38 : (stroke.isChop() ? -0.38 : (stroke.isPush() ? -0.18 : 0.10)));
		double tiltOffset = -tiltHint * PingPongBallEntity.PLAYER_TILT_MAX_DEGREES;
		double sideTilt = isServe && (serveStyle == 2 || serveStyle == 3)
				? ((serveStyle == 2 ? 1.0 : -1.0) * (this.serveVariantCounter % 2 == 0 ? 1.0 : -1.0) * Math.max(0.65, tp.maxSideTilt))
				: Mth.clamp((maid.getRandom().nextDouble() * 2.0 - 1.0) * tp.maxSideTilt, -1.0, 1.0);
		Vec3 normal = stroke.worldNormal(basis, tiltOffset);
		double sideDeg = sideTilt * PingPongBallEntity.SWING_SIDE_MAX_DEGREES * 0.55 + (hand == PlayerHand.FOREHAND ? 3.5 : -3.5);
		Vec3 swing = stroke.worldSwing(basis, sideDeg);
		PingPongContact.Result contact = PingPongContact.hit(
				ball.getPhysicsVelocity(), ball.getSpin(),
				PingPongPhysics.BALL_RADIUS, PingPongPhysics.MASS, PingPongPhysics.INERTIA,
				normal, swing, stroke.swingSpeed, power, stroke.surface);
		Vec3 spin = PingPongBallEntity.adjustStrokeSpin(stroke, contact.spin(), basis, tiltHint, power);
		if (isServe) {
			// 发球限制上旋上限以免第一跳后前冲飞出台，保留鲜明的 4 种发球旋转差异
			Vec3 topspinAxis = new Vec3(0.0, 1.0, 0.0).cross(basis.forward()).normalize();
			double curTop = spin.dot(topspinAxis);
			if (curTop > 0.85) {
				spin = PingPongPhysics.clampSpin(spin.add(topspinAxis.scale(-(curTop - 0.85))));
			}
			if (serveStyle == 0) {
				double bs = diff == MaidPingPongDifficulty.GODLIKE ? 2.45
						: (diff == MaidPingPongDifficulty.LUNATIC ? 1.45 : 1.05);
				double curBack = -curTop;
				spin = PingPongPhysics.clampSpin(spin.add(topspinAxis.scale(-Math.max(0.0, bs - curBack))));
			} else if (serveStyle == 2) {
				double sideSpin = (sideTilt >= 0.0 ? 1.0 : -1.0) * (diff == MaidPingPongDifficulty.GODLIKE ? 2.65
						: (diff == MaidPingPongDifficulty.LUNATIC ? 1.65 : 1.15));
				spin = PingPongPhysics.clampSpin(spin.add(0.0, sideSpin, 0.0));
			} else if (serveStyle == 3) {
				double sideSpin = (sideTilt >= 0.0 ? 1.0 : -1.0) * (diff == MaidPingPongDifficulty.GODLIKE ? 2.05 : 1.05);
				spin = PingPongPhysics.clampSpin(spin.add(0.0, sideSpin, 0.0));
			}
		} else if (!maidSmash) {
			Vec3 topspinAxis = new Vec3(0.0, 1.0, 0.0).cross(basis.forward()).normalize();
			double curTop = spin.dot(topspinAxis);
			if (stroke.isLoop()) {
				double wantTop = diff == MaidPingPongDifficulty.GODLIKE ? 5.2 : 3.6;
				if (curTop < wantTop) {
					spin = PingPongPhysics.clampSpin(spin.add(topspinAxis.scale(wantTop - curTop)));
				}
			} else if (stroke.isChop()) {
				double wantBack = diff == MaidPingPongDifficulty.GODLIKE ? 2.8 : 2.1;
				if (curTop > -wantBack) {
					spin = PingPongPhysics.clampSpin(spin.add(topspinAxis.scale(-wantBack - curTop)));
				}
			} else if (stroke.isPush()) {
				double wantBack = 1.3;
				if (curTop > -wantBack) {
					spin = PingPongPhysics.clampSpin(spin.add(topspinAxis.scale(-wantBack - curTop)));
				}
			} else {
				// 攻球 DRIVE：轻量上旋保证高速平击落台
				double wantTop = diff == MaidPingPongDifficulty.GODLIKE ? 2.2 : 1.2;
				if (curTop < wantTop) {
					spin = PingPongPhysics.clampSpin(spin.add(topspinAxis.scale(wantTop - curTop)));
				}
			}
			if (tp.maxSideTilt > 0.15) {
				double sideSpinBonus = sideTilt * (diff == MaidPingPongDifficulty.GODLIKE ? 1.95 : 1.15) * tp.maxSideTilt;
				spin = PingPongPhysics.clampSpin(spin.add(0.0, sideSpinBonus, 0.0));
			}
		}

		// finishBallHit 会沿实际 3D 速度方向前推 PADDLE_HIT_NUDGE 并抬高 PADDLE_HIT_LIFT
		Vec3 postNudgeOrigin = ballOrigin.add(forward.scale(PingPongBallEntity.PADDLE_HIT_NUDGE))
				.add(0.0, PingPongBallEntity.PADDLE_HIT_LIFT, 0.0);
		PaddlePhysicsProfile equipProfile = PaddleProfileResolver.resolveForEntity(
				maid, hand, power, stroke.isLoop(), stroke.isDrive(), stroke.isPush(), stroke.isChop(),
				outsideTable > 1.8, preHitSpeed);
		double equipSpeedScale = Mth.clamp(equipProfile.speedMul(), 0.84, 1.18);
		double equipDampScale = Mth.clamp(1.0 - equipProfile.incomingSpeedDamping() * 0.45, 0.72, 1.08);
		double boundedEquipSpeed = Mth.clamp(equipSpeedScale * equipDampScale, 0.80, 1.18);
		double spinGenMul = Mth.clamp(equipProfile.spinGenMul(), 0.25, 1.55);
		float solvedTopSpin = Float.NaN;
		float solvedSideSpin = Float.NaN;
		float solvedWobble = Float.NaN;
		float solvedSink = Float.NaN;
		if (isServe) {
			double styleTop = 0.25;
			double styleSide = 0.0;
			double sideSign = (this.serveVariantCounter % 2 == 0) ? 1.0 : -1.0;
			if (serveStyle == 0) {
				styleTop = diff == MaidPingPongDifficulty.GODLIKE ? -0.82
						: (diff == MaidPingPongDifficulty.LUNATIC ? -0.58 : -0.45);
				styleSide = sideSign * 0.14;
			} else if (serveStyle == 1) {
				styleTop = diff == MaidPingPongDifficulty.GODLIKE ? 0.56 : 0.38;
				styleSide = sideSign * 0.10;
			} else if (serveStyle == 2) {
				// 大角度侧旋（奇数板侧下旋，偶数板侧上旋），提前按球拍造转倍率完整结算
				styleTop = (this.serveVariantCounter % 2 == 0) ? 0.34 : -0.46;
				double baseSideMag = diff == MaidPingPongDifficulty.GODLIKE ? 1.05
						: (diff == MaidPingPongDifficulty.LUNATIC ? 0.80 : 0.60);
				styleSide = sideSign * baseSideMag;
			} else {
				// 逆向侧旋追身球
				styleTop = stroke.isPush() ? -0.36 : 0.24;
				double baseSideMag = diff == MaidPingPongDifficulty.GODLIKE ? 0.85
						: (diff == MaidPingPongDifficulty.LUNATIC ? 0.65 : 0.48);
				styleSide = -sideSign * baseSideMag;
			}
			solvedTopSpin = PingPongSpinPhysics.clampSpin(styleTop * spinGenMul);
			solvedSideSpin = PingPongSpinPhysics.clampSpin(styleSide * spinGenMul);
			solvedWobble = PingPongSpinPhysics.clampWobble(equipProfile.wobbleOut());
			solvedSink = PingPongSpinPhysics.clampSinkBias(
					Math.abs(solvedTopSpin) < 0.45F ? equipProfile.sinkBiasOut() : equipProfile.sinkBiasOut() * 0.30);
			double[] preVis = PingPongSpinPhysics.toVisualSpinVector(forward.x, forward.z, solvedTopSpin, solvedSideSpin);
			spin = PingPongPhysics.clampSpin(new Vec3(preVis[0], preVis[1], preVis[2]));
		} else if (!maidSmash) {
			// 与玩家 hitByPaddle 完全同源：走 PingPongSpinPhysics.resolveReceiveContact 结算五胶七板借转反旋转、吸能与怪球参数
			PingPongSpinPhysics.ActiveSpinInput activeSpin = PingPongSpinPhysics.computeIntuitiveActiveSpin(
					stroke.isLoop(), stroke.isDrive(), stroke.isPush(), stroke.isChop(),
					tiltHint, sideTilt, power, 0, false, 0, 0.0, false);
			boolean matchingCounter = (preHitTop > 0.30F && (stroke.isLoop() || stroke.isDrive()))
					|| (preHitTop < -0.30F && (stroke.isPush() || stroke.isChop()));
			double counterMitigation = matchingCounter ? 0.35 : 0.15;
			PingPongSpinPhysics.ReceiveContactResult receive = PingPongSpinPhysics.resolveReceiveContact(
					preHitSpeed, preHitTop, preHitSide,
					activeSpin.topSpin, activeSpin.sideSpin, power,
					stroke.isDrive(), equipProfile, counterMitigation);
			double diffSpinBias = (diff == MaidPingPongDifficulty.EASY ? 0.72
					: (diff == MaidPingPongDifficulty.NORMAL ? 0.88
					: (diff == MaidPingPongDifficulty.GODLIKE ? 1.12 : 1.00)));
			// 若是长胶/防弧借转，保持原始反转结果（绝不放大或抹平反转方向）
			boolean isReversingRubber = equipProfile.spinReverseFactor() <= -0.35;
			solvedTopSpin = isReversingRubber
					? receive.outTopSpin
					: PingPongSpinPhysics.clampSpin(receive.outTopSpin * diffSpinBias);
			solvedSideSpin = isReversingRubber
					? receive.outSideSpin
					: PingPongSpinPhysics.clampSpin(receive.outSideSpin * diffSpinBias);
			solvedWobble = receive.outWobbleAmp;
			solvedSink = receive.outSinkBias;
			boundedEquipSpeed = Mth.clamp(receive.speedScale, 0.74, 1.18);
			double[] visSpin = PingPongSpinPhysics.toVisualSpinVector(forward.x, forward.z, solvedTopSpin, solvedSideSpin);
			spin = PingPongPhysics.clampSpin(new Vec3(visSpin[0], visSpin[1], visSpin[2]));
		}
		double farScale = outsideTable <= 1.5 ? 1.0 : (1.0 + Mth.clamp((outsideTable - 1.5) * (isGiantTable ? 0.075 : 0.135), 0.0, 0.75));
		double baseCap = (diff == MaidPingPongDifficulty.GODLIKE ? 0.98 : 0.64) * speedMult * boundedEquipSpeed;
		double farMaxCap = outsideTable <= 1.5 ? baseCap : (baseCap + Mth.clamp((outsideTable - 1.5) * 0.145, 0.0, 0.65) * speedMult);

		boolean staminaActive = activeMatch != null && activeMatch.isStaminaEnabled()
				&& activeMatch.isParticipant(maid.getUUID());
		float curStamina = staminaActive ? ScoreboardMatchRegistry.getStamina(maid.getUUID())
				: io.github.hiroaaaa.ballsports.core.match.MatchStamina.MAX_STAMINA;
		double rallyStamScale = staminaActive
				? io.github.hiroaaaa.ballsports.core.match.MatchStamina.shotSpeedMultiplier(curStamina)
				: 1.0;
		double smashStamScale = staminaActive
				? Math.min(io.github.hiroaaaa.ballsports.core.match.MatchStamina.shotSpeedMultiplier(curStamina),
				io.github.hiroaaaa.ballsports.core.match.MatchStamina.smashPowerMultiplier(curStamina))
				: 1.0;

		Vec3 solvedVelocity = null;
		boolean maidSmashSolved = false;
		double normalSpeedMult = io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry
				.getPingPongNormalSpeedMultiplier(world, tableCenter, maid.getUUID());
		double ultimateSpeedMult = io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry
				.getPingPongUltimateSpeedMultiplier(world, tableCenter, maid.getUUID());
		// 困难档必杀上限固定为 0.975（受「必杀模式球速 (%)」独立倍率调节；同步体现底板速度倍率与体力衰减）
		double smashMult = isGiantTable ? 2.35 : 1.0;
		double smashCap = (diff == MaidPingPongDifficulty.HARD
				? tp.smashSpeedCap * smashMult * Mth.clamp(equipProfile.speedMul(), 0.90, 1.15)
				: Math.max(tp.smashSpeedCap * smashMult * Mth.clamp(equipProfile.speedMul(), 0.90, 1.15), farMaxCap))
				* ultimateSpeedMult * smashStamScale;
		if (errorKind == ErrorKind.NET_FAULT) {
			solvedVelocity = solveNetFaultShot(ballOrigin, table, oppDir, oppRight, targetPoint, forward, spin);
		} else if (errorKind == ErrorKind.OUT_OF_BOUNDS) {
			solvedVelocity = solveOutOfBoundsShot(ballOrigin, table, oppDir, oppRight, targetPoint, forward, spin);
		} else if (isServe) {
			double safeOriginY = io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongBallistics
					.clampServeSafeOriginY(ballOrigin.y, tableCenter.y, isGiantTable);
			if (ball.getY() < safeOriginY) {
				ball.setPos(ball.getX(), safeOriginY, ball.getZ());
				ballOrigin = ball.position();
			}
			double targetU = targetPoint.subtract(tableCenter).dot(oppDir);
			double targetW = targetPoint.subtract(tableCenter).dot(oppRight);
			double desiredServeSpeed = ((serveStyle == 0) ? 0.37 : (serveStyle == 1 ? 0.44 : 0.41))
					* speedMult * normalSpeedMult * boundedEquipSpeed * rallyStamScale;
			io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongBallistics.ServeSolveResult serveResult =
					PingPongPhysics.solveClosedLoopServe(
							ballOrigin, tableCenter, table.halfAlong, table.halfAcross, table.netHeight,
							table.physicsScale(), isGiantTable, oppDir, oppRight,
							targetU, targetW,
							solvedTopSpin, solvedSideSpin, solvedWobble, solvedSink,
							desiredServeSpeed, doublesMatch,
							PingPongBallEntity.PADDLE_HIT_NUDGE, PingPongBallEntity.PADDLE_HIT_LIFT);
			if (serveResult != null) {
				solvedVelocity = new Vec3(serveResult.vx, serveResult.vy, serveResult.vz);
				spin = new Vec3(serveResult.spinX, serveResult.spinY, serveResult.spinZ);
				solvedTopSpin = serveResult.topSpin;
				solvedSideSpin = serveResult.sideSpin;
				solvedWobble = serveResult.wobbleAmp;
				solvedSink = serveResult.sinkBias;
				Vec3 serveFlat = new Vec3(solvedVelocity.x, 0.0, solvedVelocity.z);
				if (serveFlat.lengthSqr() > 1.0e-6) {
					forward = serveFlat.normalize();
				}
			} else {
				solvedVelocity = solveTwoBounceServe(ballOrigin, table, oppDir, oppRight,
						targetPoint, forward, spin, desiredServeSpeed, 0.0, maid, doublesMatch);
			}
		} else if (maidSmash) {
			// #2 女仆必杀技能：保障击球起点抬高至安全高度 & 目标收缩到安全内区，再闭环反解速度与下扎自旋
			double safeOriginY = io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongBallistics
					.clampSafeOriginY(ballOrigin.y, tableCenter.y, isGiantTable);
			if (ball.getY() < safeOriginY) {
				ball.setPos(ball.getX(), safeOriginY, ball.getZ());
			}
			Vec3 smashOrigin = new Vec3(ballOrigin.x, safeOriginY, ballOrigin.z);

			Vec3 topspinAxis = new Vec3(0.0, 1.0, 0.0).cross(basis.forward()).normalize();
			double curTop = spin.dot(topspinAxis);
			double minTop = diff == MaidPingPongDifficulty.GODLIKE ? PingPongPhysics.MAX_SPIN : 4.8;
			if (curTop < minTop) {
				spin = PingPongPhysics.clampSpin(spin.add(topspinAxis.scale(minTop - curTop)));
			}
			double targetU = io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongBallistics.clampSafeTargetU(
					targetPoint.subtract(tableCenter).dot(oppDir), table.halfAlong, isGiantTable);
			double targetW = io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongBallistics.clampSafeTargetW(
					targetPoint.subtract(tableCenter).dot(oppRight), table.halfAcross, isGiantTable);
			double smashMinFloor = Math.min(smashCap,
					(isGiantTable ? 1.15 : 0.36) * Math.min(1.0, ultimateSpeedMult) * smashStamScale);
			io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongBallistics.SmashSolveResult smashResult =
					PingPongBallEntity.solveClosedLoopSmashForTarget(
							smashOrigin, table, oppDir, oppRight, targetU, targetW, spin, smashCap, smashMinFloor, smashCap);
			if (smashResult != null) {
				solvedVelocity = new Vec3(smashResult.vx, smashResult.vy, smashResult.vz);
				spin = new Vec3(smashResult.sx, smashResult.sy, smashResult.sz);
				maidSmashSolved = true;
			} else {
				double rescueMinSpd = (isGiantTable ? 0.92 : 0.32) * smashStamScale;
				solvedVelocity = solveBallisticShot(postNudgeOrigin, table, oppDir, oppRight,
						targetPoint, forward, spin, Math.min(smashCap, 0.85 * speedMult * smashStamScale),
						rescueMinSpd, Math.max(smashCap, farMaxCap), stroke, 0.0, maid);
			}
		} else {
			double minSpd = (diff == MaidPingPongDifficulty.GODLIKE ? 0.68 : 0.38)
					* (outsideTable > 1.5 ? Math.min(1.45, farScale) : 1.0) * speedMult * normalSpeedMult * rallyStamScale;
			if (activeMatch != null && activeMatch.getRallyHits() <= 1 && uBall < (isGiantTable ? table.halfAlong * 0.55 : 1.45)) {
				minSpd = Math.min(minSpd, 0.44 * speedMult * normalSpeedMult * rallyStamScale);
			}
			double maxSpd = (diff == MaidPingPongDifficulty.EASY ? 0.43
					: (diff == MaidPingPongDifficulty.NORMAL ? 0.50
					: (diff == MaidPingPongDifficulty.HARD ? 0.58
					: (diff == MaidPingPongDifficulty.LUNATIC ? 0.64 : 0.98)))) * farScale * speedMult * normalSpeedMult * rallyStamScale;
			double rawSpeed = (0.39 + 0.10 * power) * tp.ballSpeedMultiplier * farScale * speedMult * normalSpeedMult * rallyStamScale;
			if (stroke.isPush()) {
				rawSpeed *= (uBall < (isGiantTable ? table.halfAlong * 0.52 : 1.3) ? 0.78 : 0.88);
				minSpd = (uBall < (isGiantTable ? table.halfAlong * 0.52 : 1.3) ? 0.29 : 0.35) * speedMult * normalSpeedMult * rallyStamScale;
			} else if (stroke.isChop()) {
				rawSpeed *= 0.86;
			} else if (stroke.isDrive()) {
				rawSpeed *= 1.05;
			}
			double scaledFarMax = farMaxCap * normalSpeedMult * rallyStamScale;
			double desiredSpeed = Mth.clamp(rawSpeed * boundedEquipSpeed, minSpd, Math.min(scaledFarMax, maxSpd));
			float simSink = Float.isNaN(solvedSink) ? 0.0F : solvedSink;
			solvedVelocity = solveBallisticShot(postNudgeOrigin, table, oppDir, oppRight,
					targetPoint, forward, spin, desiredSpeed, minSpd, scaledFarMax,
					stroke, isGiantTable ? 0.0 : tp.aimNoise, simSink, maid);
		}

		snapFacingToward(maid, targetPoint);
		boolean actualSmashShot = maidSmash && maidSmashSolved;
		// 修复 Bug 1：必杀球统一播主动进攻/拉冲动作，严禁把必杀伪装成 CHOP 导致女仆看上去永远在削球
		StrokeType animStroke = actualSmashShot
				? (stroke.isLoop()
				? (hand == PlayerHand.BACKHAND ? StrokeType.LOOP_BACKHAND : StrokeType.LOOP_FOREHAND)
				: (hand == PlayerHand.BACKHAND ? StrokeType.DRIVE_BACKHAND : StrokeType.DRIVE_FOREHAND))
				: stroke;
		io.github.hiroaaaa.ballsports.core.net.ModNetworking.broadcastEntityAnim(
				world, maid, io.github.hiroaaaa.ballsports.core.net.ModNetworking.ENTITY_ANIM_SPORT_PINGPONG,
				hand, animStroke, (float) power, actualSmashShot ? 11 : 10, 0);
		UUID incomingSmash = activeMatch == null && !isServe && ball.hadSmashThisShot()
				&& errorKind == ErrorKind.NONE ? ball.getLastHitterUuid() : null;
		boolean hitOk = actualSmashShot
				? ball.hitBySolvedSmash(maid, solvedVelocity, spin, forward, 1.0, hand, animStroke)
				: (!Float.isNaN(solvedTopSpin)
				? ball.hitWithSolvedMotion(maid, solvedVelocity, spin, forward, power, hand, animStroke,
						solvedTopSpin, solvedSideSpin, solvedWobble, solvedSink)
				: ball.hitWithSolvedMotion(maid, solvedVelocity, spin, forward, power));
		if (hitOk) {
			if (incomingSmash != null) {
				MaidSpeech.returnedSmash(world, BlockPos.containing(tableCenter), MaidVoiceRules.Game.PINGPONG, maid, incomingSmash,
						java.util.Collections.singletonList(incomingSmash));
			}
			triggerVisibleMaidSwing(maid);
			this.hitCooldownTicks = diff == MaidPingPongDifficulty.GODLIKE ? 4 : 6;
			if (maidSmash) {
				this.smashMeter = 0.0F;
				world.playSound(null, maid.getX(), maid.getY(), maid.getZ(),
						SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.45F, 1.65F);
			} else if (!isServe) {
				// 加入大幅每拍随机充能系数，避免女仆对打时同回合整齐满能并同时释放必杀；逆天难度充能显著加速
				float baseGain = diff == MaidPingPongDifficulty.GODLIKE
						? (0.58F + 0.34F * (float) power)
						: (0.12F + 0.28F * (float) power);
				if (isGiantTable) {
					baseGain *= 2.4F;
				}
				float jitter = diff == MaidPingPongDifficulty.GODLIKE
						? (0.65F + 0.80F * maid.getRandom().nextFloat())
						: (0.45F + 1.15F * maid.getRandom().nextFloat());
				this.smashMeter = Math.min(1.0F, this.smashMeter + baseGain * jitter);
			} else {
				float serveSeed = diff == MaidPingPongDifficulty.GODLIKE
						? (0.35F + 0.35F * maid.getRandom().nextFloat())
						: (0.18F * maid.getRandom().nextFloat());
				this.smashMeter = Math.min(1.0F, this.smashMeter + serveSeed);
			}
			if (!isServe && teammate != null) {
				// 双打让位：击球后立刻选择远离队友与中心航道的外侧退防点让位
				double mateRight = teammate.position().subtract(tableCenter).dot(oppRight);
				double yieldDir = mateRight >= 0.0 ? -1.0 : 1.0;
				double groundY = tableCenter.y - table.topY;
				this.yieldSpot = groundPoint(tableCenter
						.add(maidAxis.scale((table.halfAlong + 0.85) + 1.05))
						.add(oppRight.scale(yieldDir * (table.halfAcross + 0.12))), groundY);
				this.yieldCooldownTicks = 45;
			}
		}
	}

	/**
	 * 女仆必杀出球的**速度上限**（格/tick）。
	 *
	 * <p>必杀求解器的候选速度档从上限往下尝试，因此必须将速度上限同时作为求解器的 {@code minSmashSpeed}
	 * 地板参数传入，否则求解器内部会回落到玩家必杀默认值 1.55。困难档压低至 0.975（75%），
	 * 与「疯狂 1.55 / 逆天 1.85」形成明显的节奏梯度。</p>
	 */
	private static double smashSpeedCap(MaidPingPongDifficulty diff) {
		return PingPongMaidProfile.of(diff).smashSpeedCap;
	}

	private int chooseServeStyle(EntityMaid maid, MaidPingPongDifficulty diff) {
		if (diff == MaidPingPongDifficulty.EASY) {
			return this.serveVariantCounter % 2;
		}
		if (diff == MaidPingPongDifficulty.GODLIKE) {
			// 逆天难度发球多样化：4 种发球旋转与线路加权随机切换，避免同套路机械循环
			double[] weights = {1.0, 1.0, 1.0, 1.0};
			if (this.lastGodlikeServeStyle >= 0 && this.lastGodlikeServeStyle < 4) {
				weights[this.lastGodlikeServeStyle] *= 0.20;
			}
			double sum = weights[0] + weights[1] + weights[2] + weights[3];
			double r = maid.getRandom().nextDouble() * sum;
			double acc = 0.0;
			for (int i = 0; i < 4; i++) {
				acc += weights[i];
				if (r <= acc) {
					this.lastGodlikeServeStyle = i;
					return i;
				}
			}
			this.lastGodlikeServeStyle = 0;
			return 0;
		}
		// #4 确定性 4 种发球方式轮换：0=近网短下旋, 1=急长底线奔球, 2=大角度外拐侧旋, 3=逆向追身突袭球
		return this.serveVariantCounter % 4;
	}

	private Vec3 chooseOpponentTarget(ServerLevel world, ScoreboardBlockEntity activeMatch,
									   EntityMaid maid, TableGeometry.TableSpec table, LivingEntity opponent, MaidPingPongDifficulty diff,
									   StrokeType stroke, Vec3 oppDir, Vec3 oppRight,
									   boolean isServe, int serveStyle, boolean doublesMatch, boolean allowSmash) {
		Vec3 tableCenter = table.center;
		if (table.isGiant) {
			double minU = isServe ? 4.50 : 4.00;
			double maxU = table.halfAlong - 1.15;
			double maxW = table.halfAcross - 0.95;
			double u;
			double w;
			if (isServe) {
				u = serveStyle == 0
						? Mth.lerp(maid.getRandom().nextDouble(), 4.50, 7.50)
						: Mth.lerp(maid.getRandom().nextDouble(), 8.50, maxU);
				w = (maid.getRandom().nextDouble() * 2.0 - 1.0) * (maxW * 0.85);
				if (doublesMatch) {
					w = -Mth.clamp(Math.abs(w) < maxW * 0.25 ? maxW * 0.48 : Math.abs(w), maxW * 0.22, maxW);
				}
			} else {
				// 大乱斗节奏多样化：60% 大角度猛攻斜线/两角，32% 底线深区追身，8% 适度调动中前场（触发帅气跃台救球而不致频繁死短球）
				double roll = maid.getRandom().nextDouble();
				if (roll < 0.60) {
					u = Mth.lerp(maid.getRandom().nextDouble(), table.halfAlong * 0.60, maxU);
					double sign = maid.getRandom().nextBoolean() ? 1.0 : -1.0;
					w = sign * Mth.lerp(maid.getRandom().nextDouble(), maxW * 0.55, maxW);
				} else if (roll < 0.92) {
					u = Mth.lerp(maid.getRandom().nextDouble(), table.halfAlong * 0.70, maxU);
					w = (maid.getRandom().nextDouble() * 2.0 - 1.0) * (maxW * 0.65);
				} else {
					u = Mth.lerp(maid.getRandom().nextDouble(), 5.50, Math.max(6.80, table.halfAlong * 0.56));
					w = (maid.getRandom().nextDouble() * 2.0 - 1.0) * (maxW * 0.80);
				}
			}
			u = Mth.clamp(u, minU, maxU);
			w = Mth.clamp(w, -maxW, maxW);
			return tableCenter.add(oppDir.scale(u)).add(oppRight.scale(w));
		}

		double minU = 0.50;
		double maxU = table.halfAlong - 0.34;
		double maxW = table.halfAcross - 0.30;

		double u;
		double w;
		if (isServe) {
			switch (serveStyle) {
				case 0: // 近网短发球
					u = Mth.lerp(maid.getRandom().nextDouble(), 0.52, 0.92);
					w = (maid.getRandom().nextDouble() * 2.0 - 1.0) * 0.65;
					break;
				case 2: // 大角度侧旋调动边角（内缩留足安全边距，给一跳侧拐留出落台空间）
					u = Mth.lerp(maid.getRandom().nextDouble(), 0.85, 1.50);
					w = (maid.getRandom().nextBoolean() ? 1.0 : -1.0)
							* Mth.lerp(maid.getRandom().nextDouble(), 0.62, Math.max(0.66, table.halfAcross - 0.34));
					break;
				case 3: // 追身发球
					u = Mth.lerp(maid.getRandom().nextDouble(), 1.25, 1.85);
					w = opponent != null
							? Mth.clamp(opponent.position().subtract(tableCenter).dot(oppRight)
							+ (maid.getRandom().nextDouble() * 2.0 - 1.0) * 0.18, -maxW, maxW)
							: 0.0;
					break;
				case 1:
				default: // 急长底线或常规中台落点
					u = diff == MaidPingPongDifficulty.EASY
							? Mth.lerp(maid.getRandom().nextDouble(), 0.95, 1.55)
							: Mth.lerp(maid.getRandom().nextDouble(), 1.50, 2.05);
					w = (maid.getRandom().nextDouble() * 2.0 - 1.0) * (diff == MaidPingPongDifficulty.EASY ? 0.32 : 0.75);
					break;
			}
			if (doublesMatch) {
				// 国际乒联双打发球：必须斜线落入对方右半区（发球方视角左侧，即 oppRight <= 0）
				w = -Mth.clamp(Math.abs(w) < 0.30 ? 0.68 : Math.abs(w), 0.30, maxW);
			}
		} else if (diff == MaidPingPongDifficulty.EASY) {
			u = Mth.lerp(maid.getRandom().nextDouble(), 1.00, 1.70);
			w = (maid.getRandom().nextDouble() * 2.0 - 1.0) * 0.38;
		} else if (diff == MaidPingPongDifficulty.NORMAL) {
			u = stroke.isPush()
					? Mth.lerp(maid.getRandom().nextDouble(), 0.75, 1.40)
					: Mth.lerp(maid.getRandom().nextDouble(), 1.00, 1.90);
			w = (maid.getRandom().nextDouble() * 2.0 - 1.0) * 0.72;
		} else if (diff == MaidPingPongDifficulty.GODLIKE) {
			List<OppSnapshot> opps = MaidTacticsSupport.scanOpponents(
					world, tableCenter, oppDir, oppRight, this.maidSideSign, activeMatch, opponent, this.oppPrevPos);
			double[] uw = PingPongGodlikeTactics.choosePingPongAttack(
					table, opps, stroke.isPush(), allowSmash, this.lastGodlikeTargetU, this.lastGodlikeTargetW,
					this.godlikeMemory, maid.getRandom());
			u = uw[0];
			w = uw[1];
			this.lastGodlikeTargetU = u;
			this.lastGodlikeTargetW = w;
			double shadeFactor = Math.abs(w) < 0.25 ? 0.0 : (0.55 + maid.getRandom().nextDouble() * 0.50);
			this.lastHitRecoveryShade = (w >= 0.0 ? 1.0 : -1.0) * 0.34 * shadeFactor;
		} else {
			u = stroke.isPush()
					? Mth.lerp(maid.getRandom().nextDouble(), minU, 1.05)
					: Mth.lerp(maid.getRandom().nextDouble(), 1.25, maxU);
			double cornerMag = diff == MaidPingPongDifficulty.LUNATIC
					? Mth.lerp(maid.getRandom().nextDouble(), 0.65, maxW)
					: Mth.lerp(maid.getRandom().nextDouble(), 0.45, maxW - 0.14);
			if (opponent != null) {
				double oppRightCoord = opponent.position().subtract(tableCenter).dot(oppRight);
				double dir = oppRightCoord >= 0.0 ? -1.0 : 1.0;
				if (maid.getRandom().nextDouble() < 0.25) {
					dir = -dir;
				}
				w = dir * cornerMag;
			} else {
				w = (maid.getRandom().nextBoolean() ? 1.0 : -1.0) * cornerMag;
			}
		}

		u = Mth.clamp(u, minU, maxU);
		w = Mth.clamp(w, -maxW, maxW);
		return tableCenter.add(oppDir.scale(u)).add(oppRight.scale(w));
	}

	private Vec3 solveTwoBounceServe(Vec3 preNudgeOrigin, TableGeometry.TableSpec table, Vec3 oppDir, Vec3 oppRight,
										Vec3 targetPoint, Vec3 forward, Vec3 spin,
										double desiredSpeed, double aimNoise, EntityMaid maid, boolean doublesMatch) {
		double randJitter = maid != null ? (maid.getRandom().nextDouble() * 2.0 - 1.0) : 0.0;
		return solveTwoBounceServePure(preNudgeOrigin, table, oppDir, oppRight,
				targetPoint, forward, spin, desiredSpeed, aimNoise, randJitter, doublesMatch);
	}

	/** 纯物理双打/单打两跳发球初速求解器（委托与实体同源的闭环两跳仿真，同步供离线复验）。 */
	public static Vec3 solveTwoBounceServePure(Vec3 preNudgeOrigin, TableGeometry.TableSpec table, Vec3 oppDir, Vec3 oppRight,
												  Vec3 targetPoint, Vec3 forward, Vec3 spin,
												  double desiredSpeed, double aimNoise, double randJitter, boolean doublesMatch) {
		Vec3 tableCenter = table.center;
		double targetU = targetPoint.subtract(tableCenter).dot(oppDir);
		double targetW = targetPoint.subtract(tableCenter).dot(oppRight);
		Vec3 topspinAxis = new Vec3(0.0, 1.0, 0.0).cross(forward).normalize();
		float desiredTop = PingPongSpinPhysics.clampSpin(spin.dot(topspinAxis) / 3.4);
		float desiredSide = PingPongSpinPhysics.clampSpin(-spin.y / 3.4);
		io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongBallistics.ServeSolveResult res =
				PingPongPhysics.solveClosedLoopServe(
						preNudgeOrigin, tableCenter, table.halfAlong, table.halfAcross, table.netHeight,
						table.physicsScale(), table.isGiant, oppDir, oppRight,
						targetU, targetW,
						desiredTop, desiredSide, 0.0F, 0.0F,
						desiredSpeed, doublesMatch,
						PingPongBallEntity.PADDLE_HIT_NUDGE, PingPongBallEntity.PADDLE_HIT_LIFT);
		if (res != null) {
			return new Vec3(res.vx, res.vy, res.vz);
		}
		double serveMult = table.isGiant ? 3.10 : 1.0;
		double fallbackSpeed = 0.41 * serveMult;
		double fallbackRad = Math.toRadians(-17.0);
		return new Vec3(
				forward.x * Math.cos(fallbackRad) * fallbackSpeed,
				Math.sin(fallbackRad) * fallbackSpeed,
				forward.z * Math.cos(fallbackRad) * fallbackSpeed);
	}

	public static Vec3 simulateServeTwoBounces(Vec3 startOrigin, Vec3 startVel, Vec3 startSpin,
												TableGeometry.TableSpec table, Vec3 oppDir, Vec3 oppRight,
												double tableTopY, double netTopY,
												double safeHalfU, double safeHalfW, boolean doublesMatch) {
		double speed = startVel.length();
		if (speed <= 1.0e-6) {
			return null;
		}
		double horiz = Math.hypot(startVel.x, startVel.z);
		double yawRad = Math.atan2(startVel.z, startVel.x);
		double elevDeg = Math.toDegrees(Math.atan2(startVel.y, horiz));
		PingPongPhysics.PhysicsScale sc = table.physicsScale();
		io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongBallistics.PhysicsParams params =
				new io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongBallistics.PhysicsParams(
						sc.ballRadius(), sc.gravity(), sc.dragLinear(), sc.dragQuadratic(),
						sc.magnusCoefficient(), sc.spinDecay(), PingPongPhysics.SMASH_MAGNUS_BOOST);
		Vec3 dir = startVel.scale(1.0 / speed);
		Vec3 topspinAxis = horiz > 1.0e-5
				? new Vec3(startVel.z / horiz, 0.0, -startVel.x / horiz)
				: new Vec3(0.0, 0.0, -1.0);
		float top = PingPongSpinPhysics.clampSpin(startSpin.dot(topspinAxis) / 3.4);
		float side = PingPongSpinPhysics.clampSpin(-startSpin.y / 3.4);
		io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongBallistics.ServeSolveResult eval =
				io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongBallistics.evaluateServeCandidate(
						startOrigin.x - dir.x * PingPongBallEntity.PADDLE_HIT_NUDGE,
						startOrigin.y - dir.y * PingPongBallEntity.PADDLE_HIT_NUDGE - PingPongBallEntity.PADDLE_HIT_LIFT,
						startOrigin.z - dir.z * PingPongBallEntity.PADDLE_HIT_NUDGE,
						table.center.x, tableTopY, table.center.z,
						table.halfAlong, table.halfAcross, netTopY, params, table.isGiant,
						oppDir.x, oppDir.z, oppRight.x, oppRight.z,
						0.0, 0.0, top, side, 0.0F, 0.0F,
						speed, yawRad, elevDeg,
						table.isGiant ? -1.40 : -0.35, Math.max(0.04, netTopY - tableTopY > 0 ? 0.06 : 0.06),
						doublesMatch, PingPongBallEntity.PADDLE_HIT_NUDGE, PingPongBallEntity.PADDLE_HIT_LIFT);
		return eval != null ? new Vec3(eval.bounce2U, eval.bounce2W, eval.bounce1U) : null;
	}

	/**
	 * 速度候选倍率。**末尾这串慢速档是「近台球打出台」的根治关键**：
	 * 原来只到 0.58×，而夹紧下限又写死 {@code min(minSpeedFloor, 0.30)}——
	 * 于是近网短球（球离网 < 1 格）只能找到「最慢 0.29~0.50 格/tick」的解，
	 * 这个速度从台内打出去必定飞过对方端线，求解器直接无解 → 掉进兜底盲打 → 出台。
	 * 现在补到 0.14×，让「轻搓一板」这种物理上唯一可行的解有机会被搜到。
	 */
	private static final double[] SPEED_FALLBACK_SCALES = {1.00, 1.12, 1.24, 1.38, 0.92, 0.84, 0.76, 0.68, 0.58,
			0.48, 0.40, 0.33, 0.27, 0.22, 0.17, 0.14};

	/** 普通回合求解允许的最低出球速度（格/tick）。低于它球几乎走不动，但近台短球必须用得上。 */
	private static final double SEARCH_MIN_SPEED = 0.13;

	/** 近网短球的仰角搜索上限：低球贴着网过去需要 45°~70°，46° 刚好不够。 */
	private static final double SEARCH_MAX_DEG_CLOSE = 72.0;

	/** 常规仰角搜索上限（非近网）。 */
	private static final double SEARCH_MAX_DEG = 46.0;

	/** 球在女仆半台、离网小于这个距离就算「近台球」，走加强搜索。 */
	private static final double CLOSE_BALL_U = 1.35;

	private Vec3 solveBallisticShot(Vec3 ballPos, TableGeometry.TableSpec table, Vec3 oppDir, Vec3 oppRight,
									 Vec3 targetPoint, Vec3 forward, Vec3 spin,
									 double desiredSpeed, double minSpeedFloor, double maxSpeedCap,
									 StrokeType stroke, double aimNoise, EntityMaid maid) {
		return solveBallisticShot(ballPos, table, oppDir, oppRight, targetPoint, forward, spin,
				desiredSpeed, minSpeedFloor, maxSpeedCap, stroke, aimNoise, 0.0F, maid);
	}

	private Vec3 solveBallisticShot(Vec3 ballPos, TableGeometry.TableSpec table, Vec3 oppDir, Vec3 oppRight,
									 Vec3 targetPoint, Vec3 forward, Vec3 spin,
									 double desiredSpeed, double minSpeedFloor, double maxSpeedCap,
									 StrokeType stroke, double aimNoise, float sinkBias, EntityMaid maid) {
		double randJitter = maid != null ? (maid.getRandom().nextDouble() * 2.0 - 1.0) : 0.0;
		return solveBallisticShotPure(ballPos, table, oppDir, oppRight, targetPoint, forward, spin,
				desiredSpeed, minSpeedFloor, maxSpeedCap, stroke, aimNoise, randJitter, sinkBias);
	}

	/** 纯物理回合击球初速求解器（同步供离线端到端仿真调用）。 */
	public static Vec3 solveBallisticShotPure(Vec3 ballPos, TableGeometry.TableSpec table, Vec3 oppDir, Vec3 oppRight,
											   Vec3 targetPoint, Vec3 forward, Vec3 spin,
											   double desiredSpeed, double minSpeedFloor, double maxSpeedCap,
											   StrokeType stroke, double aimNoise, double randJitter) {
		return solveBallisticShotPure(ballPos, table, oppDir, oppRight, targetPoint, forward, spin,
				desiredSpeed, minSpeedFloor, maxSpeedCap, stroke, aimNoise, randJitter, 0.0F);
	}

	/** 计入下沉偏置 {@code sinkBias} 的回合击球初速求解器（兼容正胶/生胶/长胶下沉弧线）。 */
	public static Vec3 solveBallisticShotPure(Vec3 ballPos, TableGeometry.TableSpec table, Vec3 oppDir, Vec3 oppRight,
											   Vec3 targetPoint, Vec3 forward, Vec3 spin,
											   double desiredSpeed, double minSpeedFloor, double maxSpeedCap,
											   StrokeType stroke, double aimNoise, double randJitter, float sinkBias) {
		Vec3 tableCenter = table.center;
		double speedMult = table.ballSpeedMultiplier();
		double tableTopY = tableCenter.y;
		double netTopY = tableTopY + table.netHeight;
		double targetU = targetPoint.subtract(tableCenter).dot(oppDir);
		double targetW = targetPoint.subtract(tableCenter).dot(oppRight);
		double safeHalfU = table.halfAlong - (table.isGiant ? 0.70 : 0.14);
		double safeHalfW = table.halfAcross - (table.isGiant ? 0.70 : 0.14);
		double minValidLandU = table.isGiant ? Math.max(3.80, table.halfAlong * 0.25) : 0.20;

		Vec3 bestVel = null;
		double bestErr = Double.MAX_VALUE;
		boolean smashMode = (minSpeedFloor / speedMult) > 0.75;
		double startDeg = smashMode ? -18.0 : (table.isGiant ? (stroke.isLoop() ? -2.0 : 1.5) : (stroke.isLoop() ? 1.0 : 4.5));
		// 球在女仆这侧离网多近（负数是女仆半台侧；取绝对值即离网距离）
		double ballToNet = -ballPos.subtract(tableCenter).dot(oppDir);
		boolean closeToNet = ballToNet < (table.isGiant ? table.halfAlong * 0.54 : CLOSE_BALL_U);
		double searchFloor = smashMode ? Math.min(minSpeedFloor, 0.30 * speedMult) : (SEARCH_MIN_SPEED * speedMult);
		double searchMaxDeg = smashMode ? SEARCH_MAX_DEG : (closeToNet ? SEARCH_MAX_DEG_CLOSE : SEARCH_MAX_DEG);

		double minNetClear = smashMode ? (table.isGiant ? 0.15 : 0.075) : (table.isGiant ? 0.21 : 0.105);
		for (int pass = 0; pass < 2; pass++) {
			double reqNetClear = pass == 0 ? minNetClear : (table.isGiant ? 0.14 : 0.075);
			for (double scale : SPEED_FALLBACK_SCALES) {
				double speed = Mth.clamp(desiredSpeed * scale, searchFloor, maxSpeedCap);
				for (double deg = startDeg; deg <= searchMaxDeg; deg += 0.5) {
					double rad = Math.toRadians(deg);
					Vec3 initVel = new Vec3(
							forward.x * Math.cos(rad) * speed,
							Math.sin(rad) * speed,
							forward.z * Math.cos(rad) * speed);
					Vec3 land = simulate3DLanding(ballPos, initVel, spin, table, oppDir, oppRight,
							tableTopY, netTopY, reqNetClear, sinkBias);
					if (land == null) {
						continue;
					}
					double landU = land.x;
					double landW = land.y;
					if (landU >= minValidLandU && landU <= safeHalfU && Math.abs(landW) <= safeHalfW) {
						double du = landU - targetU;
						double dw = landW - targetW;
						double err = du * du + dw * dw;
						if (err < bestErr) {
							bestErr = err;
							bestVel = initVel;
						}
					}
				}
				if (bestVel != null && scale == 1.00) {
					break;
				}
			}
			if (bestVel != null || minNetClear <= (table.isGiant ? 0.10 : 0.05)) {
				break;
			}
		}

		if (bestVel != null) {
			if (aimNoise > 0.01) {
				double jitterDeg = randJitter * (aimNoise * 4.5);
				double rad = Math.toRadians(jitterDeg);
				double nx = bestVel.x * Math.cos(rad) - bestVel.z * Math.sin(rad);
				double nz = bestVel.x * Math.sin(rad) + bestVel.z * Math.cos(rad);
				return new Vec3(nx, bestVel.y, nz);
			}
			return bestVel;
		}
		if (smashMode) {
			double rescueHi = (table.isGiant ? 0.72 : 0.56) * speedMult;
			double rescueLo = 0.34 * speedMult;
			double rescueStep = 0.06 * speedMult;
			for (double rescueSpd = rescueHi; rescueSpd >= rescueLo; rescueSpd -= rescueStep) {
				for (double deg = -28.0; deg <= 48.0; deg += 1.0) {
					double rad = Math.toRadians(deg);
					Vec3 initVel = new Vec3(forward.x * Math.cos(rad) * rescueSpd, Math.sin(rad) * rescueSpd, forward.z * Math.cos(rad) * rescueSpd);
					Vec3 land = simulate3DLanding(ballPos, initVel, spin, table, oppDir, oppRight,
							tableTopY, netTopY, 0.05, sinkBias);
					if (land != null && land.x >= minValidLandU && land.x <= safeHalfU && Math.abs(land.y) <= safeHalfW) {
						return initVel;
					}
				}
			}
		}

		Vec3 safeDir = targetPoint.subtract(ballPos);
		Vec3 safeHoriz = new Vec3(safeDir.x, 0.0, safeDir.z);
		if (safeHoriz.lengthSqr() < 1.0e-6) {
			safeHoriz = oppDir;
		} else {
			safeHoriz = safeHoriz.normalize();
		}
		Vec3 guaranteed = solveGuaranteedRallyShot(ballPos, table, oppDir, oppRight, targetU, targetW,
				forward, spin, tableTopY, netTopY, Mth.clamp(targetU, minValidLandU, safeHalfU), safeHalfU, safeHalfW,
				minValidLandU, startDeg, Math.max(searchMaxDeg, 72.0), maxSpeedCap);
		if (guaranteed != null) {
			return guaranteed;
		}
		// 二次保底：以台内安全中心区为基线方向带侧旋偏角补偿再解一次，彻底杜绝因大侧旋出界跌入 0.22 盲打自杀
		Vec3 centerSafeTarget = tableCenter.add(oppDir.scale(Mth.clamp(targetU, minValidLandU, safeHalfU)))
				.add(oppRight.scale(Mth.clamp(targetW * 0.25, -safeHalfW * 0.4, safeHalfW * 0.4)));
		Vec3 centerDelta = new Vec3(centerSafeTarget.x - ballPos.x, 0.0, centerSafeTarget.z - ballPos.z);
		Vec3 centerFwd = centerDelta.lengthSqr() > 1.0e-6 ? centerDelta.normalize() : safeHoriz;
		guaranteed = solveGuaranteedRallyShot(ballPos, table, oppDir, oppRight, targetU, 0.0,
				centerFwd, spin, tableTopY, netTopY, Mth.clamp(targetU, minValidLandU, safeHalfU), safeHalfU, safeHalfW,
				minValidLandU, -8.0, 72.0, Math.max(maxSpeedCap, 1.15 * speedMult));
		if (guaranteed != null) {
			return guaranteed;
		}

		double fallbackSpeed = 0.44 * speedMult;
		double fallbackRad = Math.toRadians(24.0);
		return new Vec3(
				centerFwd.x * Math.cos(fallbackRad) * fallbackSpeed,
				Math.sin(fallbackRad) * fallbackSpeed,
				centerFwd.z * Math.cos(fallbackRad) * fallbackSpeed);
	}

	private static final double[] RALLY_YAW_OFFSETS_DEG = {0.0, -5.0, 5.0, -10.0, 10.0, -16.0, 16.0, -24.0, 24.0};

	private static Vec3 solveGuaranteedRallyShot(Vec3 ballPos, TableGeometry.TableSpec table, Vec3 oppDir, Vec3 oppRight,
												  double targetU, double targetW, Vec3 forward, Vec3 spin,
												  double tableTopY, double netTopY, double aimU,
												  double safeHalfU, double safeHalfW, double minValidLandU,
												  double startDeg, double maxDeg, double maxSpeedCap) {
		Vec3 bestVel = null;
		double bestErr = Double.MAX_VALUE;
		double speedMult = table.ballSpeedMultiplier();
		double speedStart = SEARCH_MIN_SPEED * speedMult;
		double speedEnd = Math.max(1.08 * speedMult, maxSpeedCap);
		double speedStep = 0.03 * speedMult;
		for (int yi = 0; yi < RALLY_YAW_OFFSETS_DEG.length; yi++) {
			double yawRad = Math.toRadians(RALLY_YAW_OFFSETS_DEG[yi]);
			double cosY = Math.cos(yawRad);
			double sinY = Math.sin(yawRad);
			Vec3 dirHoriz = new Vec3(
					forward.x * cosY - forward.z * sinY,
					0.0,
					forward.x * sinY + forward.z * cosY);
			for (double speed = speedStart; speed <= speedEnd; speed += speedStep) {
				for (double deg = startDeg; deg <= maxDeg; deg += 1.5) {
					double rad = Math.toRadians(deg);
					Vec3 initVel = new Vec3(
							dirHoriz.x * Math.cos(rad) * speed,
							Math.sin(rad) * speed,
							dirHoriz.z * Math.cos(rad) * speed);
					Vec3 land = simulate3DLanding(ballPos, initVel, spin, table, oppDir, oppRight,
							tableTopY, netTopY, table.isGiant ? 0.15 : 0.085);
					if (land == null) {
						continue;
					}
					if (land.x < minValidLandU || land.x > safeHalfU || Math.abs(land.y) > safeHalfW) {
						continue;
					}
					double du = land.x - aimU;
					double dw = land.y - targetW * 0.5;
					double err = du * du + dw * dw;
					if (err < bestErr) {
						bestErr = err;
						bestVel = initVel;
					}
					if (yi == 0 && Math.abs(du) <= (table.isGiant ? 1.25 : 0.30)) {
						return initVel;
					}
				}
				if (bestVel != null) {
					return bestVel;
				}
			}
		}
		return bestVel;
	}

	private static Vec3 simulate3DLanding(Vec3 startPos, Vec3 startVel, Vec3 startSpin,
										   TableGeometry.TableSpec table, Vec3 oppDir, Vec3 oppRight,
										   double tableTopY, double netTopY, double minNetClearance) {
		return simulate3DLanding(startPos, startVel, startSpin, table, oppDir, oppRight,
				tableTopY, netTopY, minNetClearance, 0.0F);
	}

	private static Vec3 simulate3DLanding(Vec3 startPos, Vec3 startVel, Vec3 startSpin,
										   TableGeometry.TableSpec table, Vec3 oppDir, Vec3 oppRight,
										   double tableTopY, double netTopY, double minNetClearance, float sinkBias) {
		Vec3 tableCenter = table.center;
		PingPongPhysics.PhysicsScale scale = table.physicsScale();
		Vec3 p = startPos;
		Vec3 v = startVel;
		Vec3 s = startSpin;
		double maxApexY = Math.max(startPos.y + (table.isGiant ? 2.8 : 0.65), tableTopY + (table.isGiant ? 6.8 : 1.95));
		double netSweepHalfU = table.isGiant ? 0.38 : 0.16;
		boolean crossedNet = p.subtract(tableCenter).dot(oppDir) > netSweepHalfU + 0.02;
		int maxTicks = table.isGiant ? 220 : 160;
		for (int t = 0; t < maxTicks; t++) {
			Vec3 prev = p;
			s = PingPongPhysics.decaySpin(s, scale);
			Vec3 acc = maidSimFlightAccel(v, s, scale, t, 0.0F, sinkBias);
			v = PingPongPhysics.applyAirDrag(v.add(acc), scale);
			p = p.add(v);
			if (p.y > maxApexY) {
				return null;
			}

			double prevU = prev.subtract(tableCenter).dot(oppDir);
			double curU = p.subtract(tableCenter).dot(oppDir);
			double curW = p.subtract(tableCenter).dot(oppRight);
			double ownClear = table.isGiant ? 0.12 : 0.03;
			if (curU < -netSweepHalfU
					&& curU >= -(table.halfAlong + 0.10)
					&& Math.abs(curW) <= table.halfAcross + 0.10
					&& p.y <= tableTopY + ownClear) {
				return null;
			}
			if (!crossedNet && curU >= -netSweepHalfU) {
				double denom = curU - prevU;
				double[] sampleU = new double[]{-netSweepHalfU, 0.0, netSweepHalfU};
				for (int si = 0; si < sampleU.length; si++) {
					double su = sampleU[si];
					if (su < Math.min(prevU, curU) - 1.0e-6 || su > Math.max(prevU, curU) + 1.0e-6) {
						continue;
					}
					double frac = Math.abs(denom) > 1.0e-6 ? Mth.clamp((su - prevU) / denom, 0.0, 1.0) : 1.0;
					double yAtNet = Mth.lerp(frac, prev.y, p.y);
					if (yAtNet <= netTopY + minNetClearance) {
						return null;
					}
				}
				if (curU >= netSweepHalfU) {
					crossedNet = true;
				}
			}
			if (crossedNet && p.y <= tableTopY && v.y < 0.0) {
				double denomY = prev.y - p.y;
				double frac = Math.abs(denomY) > 1.0e-6 ? Mth.clamp((prev.y - tableTopY) / denomY, 0.0, 1.0) : 1.0;
				Vec3 hitPos = prev.lerp(p, frac);
				double landU = hitPos.subtract(tableCenter).dot(oppDir);
				double landW = hitPos.subtract(tableCenter).dot(oppRight);
				return new Vec3(landU, landW, 0.0);
			}
			if (p.y < tableTopY - (table.isGiant ? 3.5 : 1.5) || curU > table.halfAlong + (table.isGiant ? 4.5 : 1.0)) {
				return null;
			}
		}
		return null;
	}

	public static Vec3 paddleHandPos(EntityMaid maid, Vec3 oppDir, Vec3 serverRight) {
		return maid.position().add(
				oppDir.x * 0.26 + serverRight.x * PADDLE_HAND_BODY_OFFSET,
				1.08,
				oppDir.z * 0.26 + serverRight.z * PADDLE_HAND_BODY_OFFSET);
	}

	private static Vec3 maidSimFlightAccel(Vec3 velocity, Vec3 spin, PingPongPhysics.PhysicsScale scale,
											int flightAge, float wobbleAmp, float sinkBias) {
		double horiz = Math.hypot(velocity.x, velocity.z);
		float derivedTop = 0.0F;
		if (horiz > 1.0e-5) {
			double fx = velocity.x / horiz;
			double fz = velocity.z / horiz;
			double topAxisX = fz;
			double topAxisZ = -fx;
			derivedTop = PingPongSpinPhysics.clampSpin((spin.x * topAxisX + spin.z * topAxisZ) / 3.4);
		}
		float derivedSide = PingPongSpinPhysics.clampSpin(-spin.y / 3.4);
		double gravScale = scale.gravity() / PingPongSpinPhysics.BASE_GRAVITY;
		PingPongSpinPhysics.FlightAccel fa = PingPongSpinPhysics.computeFlightAcceleration(
				velocity.x, velocity.y, velocity.z,
				derivedTop, derivedSide, wobbleAmp, sinkBias, flightAge, gravScale);
		return new Vec3(fa.ax, -scale.gravity() + fa.ay, fa.az);
	}

	private static boolean shouldWaitForPingPongSweetSpot(EntityMaid maid, PingPongBallEntity ball,
														  Vec3 ballPos, Vec3 ballVel,
														  TableGeometry.TableSpec table, Vec3 maidAxis,
														  Vec3 curHandPos, double curDist, double effectiveReach) {
		PingPongPhysics.PhysicsScale scale = table.physicsScale();
		double gravScale = scale.gravity() / PingPongSpinPhysics.BASE_GRAVITY;
		PingPongSpinPhysics.FlightAccel fa = PingPongSpinPhysics.computeFlightAcceleration(
				ballVel.x, ballVel.y, ballVel.z,
				ball.getTopSpin(), ball.getSideSpin(), ball.getWobbleAmp(), ball.getSinkBias(),
				ball.getFlightAge() + 1, gravScale);
		Vec3 acc = new Vec3(fa.ax, -scale.gravity() + fa.ay, fa.az);
		Vec3 nextVel = PingPongPhysics.applyAirDrag(ballVel.add(acc), scale);
		Vec3 nextPos = ballPos.add(nextVel);
		double nextU = nextPos.subtract(table.center).dot(maidAxis);
		if (nextPos.y <= table.center.y - 0.55 || nextU < 0.35 || nextU > table.halfAlong + (table.isGiant ? 18.0 : 5.2)) {
			return false;
		}
		// 严防因过度等待让球跌破进攻高度或近台慢球发生二次弹跳失分
		if (ballPos.y <= table.center.y + (table.isGiant ? 0.55 : 0.22)
				&& (ballVel.y <= 0.0 || nextU < (table.isGiant ? table.halfAlong * 0.50 : 1.55))) {
			return false;
		}
		if (nextVel.y <= 0.0 && nextPos.y <= table.center.y + (table.isGiant ? 0.35 : 0.16)
				&& nextU <= table.halfAlong + 0.25) {
			return false;
		}
		// 严防在己方半台发生第二次弹跳失分：若下一 tick 即将向下落触己方台面，立即击球
		if (nextPos.y <= table.center.y + 0.08 && nextVel.y < 0.0 && nextU <= table.halfAlong + 0.15) {
			return false;
		}
		Vec3 maidVel = maid.getDeltaMovement();
		Vec3 nextHandPos = curHandPos.add(maidVel.x, 0.0, maidVel.z);
		double nextDist = nextHandPos.distanceTo(nextPos);
		return nextDist < curDist - 0.04 && nextDist <= effectiveReach - 0.08;
	}

	/** 失误专用下网球求解器：在真实物理模拟下瞄准球网中下部碰撞反弹落于己方半台。 */
	private static Vec3 solveNetFaultShot(Vec3 preNudgeOrigin, TableGeometry.TableSpec table,
										   Vec3 oppDir, Vec3 oppRight, Vec3 netTarget,
										   Vec3 forward, Vec3 spin) {
		Vec3 tableCenter = table.center;
		double speedMult = table.ballSpeedMultiplier();
		double tableTopY = tableCenter.y;
		double netTopY = tableTopY + table.netHeight;
		double idealY = tableTopY + table.netHeight * 0.48;
		PingPongPhysics.PhysicsScale scale = table.physicsScale();

		Vec3 bestVel = null;
		double bestErr = Double.MAX_VALUE;
		for (double spd = 0.22 * speedMult; spd <= 0.56 * speedMult; spd += 0.04 * speedMult) {
			for (double deg = -20.0; deg <= 22.0; deg += 2.0) {
				double rad = Math.toRadians(deg);
				Vec3 initDir = new Vec3(forward.x * Math.cos(rad), Math.sin(rad), forward.z * Math.cos(rad));
				Vec3 initVel = initDir.scale(spd);
				Vec3 p = preNudgeOrigin.add(initDir.scale(PingPongBallEntity.PADDLE_HIT_NUDGE))
						.add(0.0, PingPongBallEntity.PADDLE_HIT_LIFT, 0.0);
				Vec3 v = initVel;
				Vec3 s = spin;
				for (int t = 0; t < 80; t++) {
					Vec3 prev = p;
					Vec3 acc = new Vec3(0.0, -scale.gravity(), 0.0)
							.add(PingPongPhysics.magnusAcceleration(v, s, scale));
					v = PingPongPhysics.applyAirDrag(v.add(acc), scale);
					s = PingPongPhysics.decaySpin(s, scale);
					p = p.add(v);
					if (p.y <= tableTopY) {
						break;
					}
					double prevU = prev.subtract(tableCenter).dot(oppDir);
					double curU = p.subtract(tableCenter).dot(oppDir);
					if (curU >= 0.0 && prevU < 0.0) {
						double denom = curU - prevU;
						double frac = Math.abs(denom) > 1.0e-6 ? Mth.clamp(-prevU / denom, 0.0, 1.0) : 1.0;
						double yAtNet = Mth.lerp(frac, prev.y, p.y);
						if (yAtNet >= tableTopY + 0.015 && yAtNet <= netTopY - 0.02) {
							double err = Math.abs(yAtNet - idealY) + Math.abs(spd - 0.34 * speedMult) * 0.25;
							if (err < bestErr) {
								bestErr = err;
								bestVel = initVel;
							}
						}
						break;
					}
				}
			}
		}
		if (bestVel != null) {
			return bestVel;
		}
		Vec3 aimNet = netTarget.add(0.0, idealY - netTarget.y, 0.0);
		Vec3 dir = aimNet.subtract(preNudgeOrigin);
		Vec3 unit = dir.lengthSqr() > 1.0e-6 ? dir.normalize() : oppDir;
		return unit.scale(0.36 * speedMult);
	}

	/** 失误专用出界球求解器：保证越过球网且不落入对方有效台面，真实飞出端线或侧边线外。 */
	private static Vec3 solveOutOfBoundsShot(Vec3 preNudgeOrigin, TableGeometry.TableSpec table,
											  Vec3 oppDir, Vec3 oppRight, Vec3 targetPoint,
											  Vec3 forward, Vec3 spin) {
		Vec3 tableCenter = table.center;
		double speedMult = table.ballSpeedMultiplier();
		double tableTopY = tableCenter.y;
		double netTopY = tableTopY + table.netHeight;
		double targetU = targetPoint.subtract(tableCenter).dot(oppDir);
		double targetW = targetPoint.subtract(tableCenter).dot(oppRight);
		double netClear = table.isGiant ? 0.14 : 0.06;
		PingPongPhysics.PhysicsScale scale = table.physicsScale();

		Vec3 bestVel = null;
		double bestErr = Double.MAX_VALUE;
		for (double spd = 0.44 * speedMult; spd <= 0.96 * speedMult; spd += 0.06 * speedMult) {
			for (double deg = -2.0; deg <= 34.0; deg += 2.0) {
				double rad = Math.toRadians(deg);
				Vec3 initDir = new Vec3(forward.x * Math.cos(rad), Math.sin(rad), forward.z * Math.cos(rad));
				Vec3 initVel = initDir.scale(spd);
				Vec3 p = preNudgeOrigin.add(initDir.scale(PingPongBallEntity.PADDLE_HIT_NUDGE))
						.add(0.0, PingPongBallEntity.PADDLE_HIT_LIFT, 0.0);
				Vec3 v = initVel;
				Vec3 s = spin;
				boolean crossedNet = p.subtract(tableCenter).dot(oppDir) > 0.20;
				boolean validOut = false;
				double landU = 0.0;
				double landW = 0.0;
				for (int t = 0; t < 160; t++) {
					Vec3 prev = p;
					Vec3 acc = new Vec3(0.0, -scale.gravity(), 0.0)
							.add(PingPongPhysics.magnusAcceleration(v, s, scale));
					v = PingPongPhysics.applyAirDrag(v.add(acc), scale);
					s = PingPongPhysics.decaySpin(s, scale);
					p = p.add(v);
					double prevU = prev.subtract(tableCenter).dot(oppDir);
					double curU = p.subtract(tableCenter).dot(oppDir);
					if (!crossedNet && curU >= -0.20) {
						double denom = curU - prevU;
						double frac = Math.abs(denom) > 1.0e-6 ? Mth.clamp(-prevU / denom, 0.0, 1.0) : 1.0;
						double yAtNet = Mth.lerp(frac, prev.y, p.y);
						if (yAtNet <= netTopY + netClear) {
							break;
						}
						if (curU >= 0.20) {
							crossedNet = true;
						}
					}
					double curW = p.subtract(tableCenter).dot(oppRight);
					if (crossedNet && curU > table.halfAlong + (table.isGiant ? 1.2 : 0.30) && p.y >= tableTopY - 0.15) {
						validOut = true;
						landU = curU;
						landW = curW;
						break;
					}
					if (crossedNet && p.y <= tableTopY && v.y < 0.0) {
						if (Math.abs(curW) > table.halfAcross + (table.isGiant ? 0.9 : 0.25) || curU > table.halfAlong + 0.20) {
							validOut = true;
							landU = curU;
							landW = curW;
						}
						break;
					}
					if (p.y < tableTopY - (table.isGiant ? 3.5 : 1.5)) {
						break;
					}
				}
				if (validOut) {
					double du = landU - targetU;
					double dw = landW - targetW;
					double err = du * du + dw * dw;
					if (err < bestErr) {
						bestErr = err;
						bestVel = initVel;
					}
				}
			}
		}
		if (bestVel != null) {
			return bestVel;
		}
		double fbRad = Math.toRadians(18.0);
		double fbSpd = 0.64 * speedMult;
		return new Vec3(forward.x * Math.cos(fbRad) * fbSpd, Math.sin(fbRad) * fbSpd, forward.z * Math.cos(fbRad) * fbSpd);
	}

	private StrokeType chooseStroke(EntityMaid maid, TableGeometry.TableSpec table, MaidPingPongDifficulty diff, PlayerHand hand,
									double incomingTopspin, double uBall, double ballHeightAboveTable,
									boolean isServe, int serveStyle, BladeType blade, RubberType rubber) {
		return chooseStrokeCore(diff, hand, incomingTopspin, uBall, ballHeightAboveTable,
				table.halfAlong, table.isGiant, isServe, serveStyle, maid.getRandom(), blade, rubber);
	}

	/** 供运行时与离线球路分布验收共用的纯决策核心（高球/半高球/中近台主动攻拉，削球约 10%~25%，短球搓推）。 */
	public static StrokeType chooseStrokeCore(MaidPingPongDifficulty diff, PlayerHand hand,
											  double incomingTopspin, double uBall, double ballHeightAboveTable,
											  double halfAlong, boolean isGiant, boolean isServe, int serveStyle,
											  net.minecraft.util.RandomSource rng) {
		return chooseStrokeCore(diff, hand, incomingTopspin, uBall, ballHeightAboveTable,
				halfAlong, isGiant, isServe, serveStyle, rng, null, null);
	}

	/** 器材感知版本：贴合手持底板与当前面胶皮特性自动微调搓削、快攻与弧圈倾向。 */
	public static StrokeType chooseStrokeCore(MaidPingPongDifficulty diff, PlayerHand hand,
											  double incomingTopspin, double uBall, double ballHeightAboveTable,
											  double halfAlong, boolean isGiant, boolean isServe, int serveStyle,
											  net.minecraft.util.RandomSource rng,
											  BladeType blade, RubberType rubber) {
		boolean bh = (hand == PlayerHand.BACKHAND);
		double farU = halfAlong + (isGiant ? 2.50 : 1.55);
		double shortU = isGiant ? halfAlong * 0.48 : 1.25;
		double highBallThresh = isGiant ? 0.45 : 0.20;
		double halfHighThresh = isGiant ? 0.22 : 0.08;
		if (isServe) {
			if (serveStyle == 0) {
				return bh ? StrokeType.PUSH_BACKHAND : StrokeType.PUSH_FOREHAND;
			}
			if (diff == MaidPingPongDifficulty.NORMAL && serveStyle == 3 && rng.nextBoolean()) {
				return bh ? StrokeType.PUSH_BACKHAND : StrokeType.PUSH_FOREHAND;
			}
			return bh ? StrokeType.DRIVE_BACKHAND : StrokeType.DRIVE_FOREHAND;
		}

		boolean chopStyleEquip = (rubber == RubberType.LONG_PIPS || rubber == RubberType.ANTI_SPIN
				|| (blade == BladeType.JOO_SAEHYUK && rubber != RubberType.SHORT_PIPS));
		boolean pipsPunchEquip = (rubber == RubberType.SHORT_PIPS || rubber == RubberType.MEDIUM_PIPS
				|| blade == BladeType.STIGA_CLIPPER);
		boolean loopBladeEquip = (rubber == RubberType.INVERTED || rubber == null)
				&& (blade == BladeType.HURRICANE_LONG_5 || blade == BladeType.FAN_ZHENDONG_ALC
				|| blade == BladeType.MIZUTANI_JUN_ZLC);

		double roll = rng.nextDouble();
		// 高球 / 半高球机会球：果断正/反手暴冲攻球或重弧圈（绝不无脑削高球）
		if (ballHeightAboveTable >= highBallThresh) {
			if (diff == MaidPingPongDifficulty.EASY) {
				return roll < 0.85 ? (bh ? StrokeType.DRIVE_BACKHAND : StrokeType.DRIVE_FOREHAND)
						: (bh ? StrokeType.LOOP_BACKHAND : StrokeType.LOOP_FOREHAND);
			}
			double driveShare = (diff == MaidPingPongDifficulty.NORMAL) ? 0.56 : 0.46;
			if (pipsPunchEquip || chopStyleEquip) {
				driveShare = Math.min(0.85, driveShare + 0.20);
			} else if (loopBladeEquip) {
				driveShare = Math.max(0.24, driveShare - 0.16);
			}
			return roll < driveShare
					? (bh ? StrokeType.DRIVE_BACKHAND : StrokeType.DRIVE_FOREHAND)
					: (bh ? StrokeType.LOOP_BACKHAND : StrokeType.LOOP_FOREHAND);
		}

		// 远台防守反击：高弧圈反拉为主 + 快带攻球 + 适量远台放削
		if (uBall > farU) {
			if (diff == MaidPingPongDifficulty.EASY) {
				double easyDrive = chopStyleEquip ? 0.52 : 0.78;
				return roll < easyDrive ? (bh ? StrokeType.DRIVE_BACKHAND : StrokeType.DRIVE_FOREHAND)
						: (bh ? StrokeType.CHOP_BACKHAND : StrokeType.CHOP_FOREHAND);
			}
			double chopProb = incomingTopspin > 1.2 ? 0.25 : 0.18;
			if (chopStyleEquip) {
				chopProb = Math.min(0.65, chopProb + 0.28);
			}
			if (roll < chopProb) {
				return bh ? StrokeType.CHOP_BACKHAND : StrokeType.CHOP_FOREHAND;
			}
			double driveProb = pipsPunchEquip ? 0.45 : (loopBladeEquip ? 0.18 : 0.28);
			if (roll < chopProb + driveProb) {
				return bh ? StrokeType.DRIVE_BACKHAND : StrokeType.DRIVE_FOREHAND;
			}
			return bh ? StrokeType.LOOP_BACKHAND : StrokeType.LOOP_FOREHAND;
		}

		// 台内偏短低球：搓推摆短与抢拉半高结合
		if (uBall < shortU && ballHeightAboveTable < highBallThresh) {
			double pushProb = diff == MaidPingPongDifficulty.EASY ? 0.42
					: (diff == MaidPingPongDifficulty.NORMAL ? 0.48
					: (diff == MaidPingPongDifficulty.GODLIKE ? 0.24 : 0.34));
			if (chopStyleEquip) {
				pushProb = Math.min(0.72, pushProb + 0.16);
			} else if (pipsPunchEquip) {
				pushProb = Math.max(0.14, pushProb - 0.14);
			}
			if (roll < pushProb) {
				return bh ? StrokeType.PUSH_BACKHAND : StrokeType.PUSH_FOREHAND;
			}
		}

		if (diff == MaidPingPongDifficulty.EASY) {
			double chopProb = chopStyleEquip ? 0.36 : 0.15;
			if (roll < chopProb) {
				return bh ? StrokeType.CHOP_BACKHAND : StrokeType.CHOP_FOREHAND;
			}
			if (roll < chopProb + (loopBladeEquip ? 0.25 : 0.15)) {
				return bh ? StrokeType.LOOP_BACKHAND : StrokeType.LOOP_FOREHAND;
			}
			return bh ? StrokeType.DRIVE_BACKHAND : StrokeType.DRIVE_FOREHAND;
		}
		if (diff == MaidPingPongDifficulty.NORMAL) {
			double chopProb = (incomingTopspin > 1.0 ? 0.20 : 0.14) + (chopStyleEquip ? 0.26 : 0.0);
			if (roll < chopProb) {
				return bh ? StrokeType.CHOP_BACKHAND : StrokeType.CHOP_FOREHAND;
			}
			double loopProb = pipsPunchEquip ? 0.16 : (loopBladeEquip ? 0.46 : 0.34);
			if (roll < chopProb + loopProb) {
				return bh ? StrokeType.LOOP_BACKHAND : StrokeType.LOOP_FOREHAND;
			}
			return bh ? StrokeType.DRIVE_BACKHAND : StrokeType.DRIVE_FOREHAND;
		}

		// HARD / LUNATIC / GODLIKE：中近台主动快攻 + 强上旋弧圈为主轴，削球控制于 14%~22% 作为节奏变化
		double chopProb = (incomingTopspin > 1.3 && ballHeightAboveTable < halfHighThresh) ? 0.24 : 0.17;
		if (chopStyleEquip) {
			chopProb = Math.min(0.62, chopProb + 0.28);
		} else if (pipsPunchEquip) {
			chopProb = Math.max(0.06, chopProb - 0.08);
		}
		if (roll < chopProb) {
			return bh ? StrokeType.CHOP_BACKHAND : StrokeType.CHOP_FOREHAND;
		}
		double loopShare = (diff == MaidPingPongDifficulty.GODLIKE ? 0.52 : 0.48);
		if (pipsPunchEquip) {
			loopShare = Math.max(0.18, loopShare - 0.24);
		} else if (loopBladeEquip) {
			loopShare = Math.min(0.76, loopShare + 0.18);
		} else if (chopStyleEquip) {
			loopShare = Math.max(0.18, loopShare - 0.14);
		}
		if (roll < chopProb + loopShare) {
			return bh ? StrokeType.LOOP_BACKHAND : StrokeType.LOOP_FOREHAND;
		}
		return bh ? StrokeType.DRIVE_BACKHAND : StrokeType.DRIVE_FOREHAND;
	}

	private boolean isOnOrOverTable(LivingEntity entity, TableGeometry.TableSpec table, Vec3 maidAxis, Vec3 wAxis) {
		Vec3 rel = entity.position().subtract(table.center);
		double u = rel.dot(maidAxis);
		double w = rel.dot(wAxis);
		return Math.abs(u) < table.halfAlong + 0.30
				&& Math.abs(w) < table.halfAcross + 0.30;
	}

	/** 纯几何绕台换边路径规划结果（[waypointU, waypointW, overrideStopDist]），供运行时与离线仿真共用。 */
	public static double[] computePerimeterSwitchWaypoint(double curU, double curW,
														  double safeU, double safeW,
														  double halfAlong, double halfAcross,
														  boolean isRightLane, boolean hasPartner,
														  double preferredDetourSide) {
		double minCorridorW = halfAcross + 1.45;
		double corridorGateW = halfAcross + 0.88;
		double endGateU = halfAlong + 0.65;
		if (curU < endGateU) {
			double railSign;
			if (Math.abs(curW) > 0.35) {
				railSign = curW >= 0.0 ? 1.0 : -1.0;
			} else if (hasPartner) {
				railSign = isRightLane ? 1.0 : -1.0;
			} else {
				railSign = preferredDetourSide >= 0.0 ? 1.0 : -1.0;
			}
			double corridorW = railSign * minCorridorW;
			if (Math.abs(curW) < corridorGateW) {
				// 阶段 1：先从己侧端线后横向拉出至安全边线外侧走廊（|w| >= halfAcross + 1.35）
				double holdU = Math.min(curU, -(halfAlong + 0.90));
				return new double[]{holdU, corridorW, PingPongMaidProfile.SIDE_SWITCH_WAYPOINT_STOP_DIST};
			}
			// 阶段 2：沿球台外侧通道直行越过中网及对侧端线外（+1.25 确保停靠阈值 0.42 刹停后仍严格越过 endGateU +0.65）
			double forwardU = Math.max(halfAlong + 1.25, safeU);
			return new double[]{forwardU, corridorW, PingPongMaidProfile.SIDE_SWITCH_WAYPOINT_STOP_DIST};
		}
		return new double[]{safeU, safeW, -1.0};
	}

	private void moveForSideSwitchOrRally(EntityMaid maid, TableGeometry.TableSpec table, Vec3 desiredTarget,
										  Vec3 maidAxis, Vec3 wAxis, double groundY, float speed,
										  double preferredDetourSide, boolean isRightLane, boolean hasPartner,
										  boolean idleMode, boolean allowOnTableRescue, ScoreboardBlockEntity activeMatch) {
		moveForSideSwitchOrRally(maid, table, desiredTarget, maidAxis, wAxis, groundY, speed,
				preferredDetourSide, isRightLane, hasPartner, idleMode, allowOnTableRescue, activeMatch, -1.0);
	}

	private void moveForSideSwitchOrRally(EntityMaid maid, TableGeometry.TableSpec table, Vec3 desiredTarget,
										  Vec3 maidAxis, Vec3 wAxis, double groundY, float speed,
										  double preferredDetourSide, boolean isRightLane, boolean hasPartner,
										  boolean idleMode, boolean allowOnTableRescue, ScoreboardBlockEntity activeMatch,
										  double overrideStopDist) {
		double curU = maid.position().subtract(table.center).dot(maidAxis);
		if (curU < table.halfAlong + 0.25) {
			this.sideSwitchWaitTicks++;
			int timeoutTicks = table.isGiant ? 180 : 120;
			boolean countdownEnding = activeMatch != null && activeMatch.isIntermission()
					&& activeMatch.getIntermissionTicksRemaining() <= 10;
			if (countdownEnding || this.sideSwitchWaitTicks > timeoutTicks) {
				Vec3 targetRel = desiredTarget.subtract(table.center);
				double safeU = Mth.clamp(targetRel.dot(maidAxis),
						table.halfAlong + (table.isGiant ? 0.75 : 0.65),
						table.halfAlong + (table.isGiant ? 20.00 : 5.60));
				double safeW = Mth.clamp(targetRel.dot(wAxis),
						-(table.halfAcross + (table.isGiant ? 12.00 : 1.50)),
						table.halfAcross + (table.isGiant ? 12.00 : 1.50));
				Vec3 snapSpot = groundPoint(table.center.add(maidAxis.scale(safeU)).add(wAxis.scale(safeW)), groundY);
				maid.snapTo(snapSpot.x, snapSpot.y, snapSpot.z, maid.getYRot(), maid.getXRot());
				this.motionState.reset();
				MaidMotionController.forceBrakeAndStopNav(maid, true);
				this.sideSwitchWaitTicks = 0;
				return;
			}
		} else {
			this.sideSwitchWaitTicks = 0;
		}
		moveMaidSafelyCore(maid, table, desiredTarget, maidAxis, wAxis, groundY, speed,
				preferredDetourSide, isRightLane, hasPartner, idleMode, allowOnTableRescue, overrideStopDist);
	}

	private void moveMaidSafely(EntityMaid maid, TableGeometry.TableSpec table, Vec3 desiredTarget,
								Vec3 maidAxis, Vec3 wAxis, double groundY, float speed,
								double preferredDetourSide, boolean idleMode, boolean allowOnTableRescue) {
		moveMaidSafelyCore(maid, table, desiredTarget, maidAxis, wAxis, groundY, speed,
				preferredDetourSide, true, false, idleMode, allowOnTableRescue, -1.0);
	}

	private void moveMaidSafelyCore(EntityMaid maid, TableGeometry.TableSpec table, Vec3 desiredTarget,
									Vec3 maidAxis, Vec3 wAxis, double groundY, float speed,
									double preferredDetourSide, boolean isRightLane, boolean hasPartner,
									boolean idleMode, boolean allowOnTableRescue, double overrideStopDist) {
		Vec3 tableCenter = table.center;
		double endMin = table.halfAlong + (table.isGiant ? 0.55 : 0.36);
		double endMax = table.halfAlong + (table.isGiant ? 20.00 : 5.60);
		double sideClearance = table.halfAcross + (table.isGiant ? 0.55 : 0.42);
		double sideEdgeMax = table.halfAcross + (table.isGiant ? 12.00 : 1.50);

		Vec3 maidRel = maid.position().subtract(tableCenter);
		double curU = maidRel.dot(maidAxis);
		double curW = maidRel.dot(wAxis);

		Vec3 targetRel = desiredTarget.subtract(tableCenter);
		double rawTargetU = targetRel.dot(maidAxis);
		double rawTargetW = targetRel.dot(wAxis);

		double safeU;
		double safeW;
		boolean rescueOnOwnHalf = allowOnTableRescue && table.isGiant && rawTargetU > 0.35;
		if (rescueOnOwnHalf) {
			safeU = Mth.clamp(rawTargetU, 1.25, endMax);
			safeW = Mth.clamp(rawTargetW, -sideEdgeMax, sideEdgeMax);
		} else if (Math.abs(rawTargetW) >= sideClearance - 0.05) {
			safeU = Mth.clamp(rawTargetU, table.isGiant ? 2.0 : 0.85, endMax);
			safeW = Mth.clamp(rawTargetW, -sideEdgeMax, sideEdgeMax);
		} else {
			safeU = Mth.clamp(rawTargetU, endMin, endMax);
			safeW = Mth.clamp(rawTargetW, -sideEdgeMax, sideEdgeMax);
		}
		boolean destInsideTable = safeU < table.halfAlong + 0.30 && Math.abs(safeW) < table.halfAcross + 0.30;
		double destY = (rescueOnOwnHalf && destInsideTable) ? tableCenter.y : groundY;
		Vec3 safeDest = groundPoint(tableCenter.add(maidAxis.scale(safeU)).add(wAxis.scale(safeW)), destY);

		if (Math.abs(curU) < table.halfAlong + 0.30
				&& Math.abs(curW) < table.halfAcross + 0.30
				&& (!rescueOnOwnHalf || curU < 0.65)) {
			this.motionState.settled = false;
			if (maid.getY() >= tableCenter.y - 0.15) {
				Vec3 pushOut = curU >= 0.0
						? maidAxis.scale(0.18)
						: wAxis.scale(curW >= 0.0 ? 0.18 : -0.18);
				maid.push(pushOut.x, 0.0, pushOut.z);
				maid.hurtMarked = true;
			}
			double escapeU = curU >= -0.4 ? endMin + 0.75 : Mth.clamp(curU, -table.halfAlong, table.halfAlong);
			double escapeW = curU >= -0.4 ? safeW : ((curW >= 0.0 ? 1.0 : -1.0) * (table.halfAcross + 1.05));
			Vec3 escapePoint = groundPoint(tableCenter.add(maidAxis.scale(escapeU)).add(wAxis.scale(escapeW)), groundY);
			MaidMotionController.driveTo(maid, escapePoint, Math.max(speed, 0.90F), true, true,
					this.motionState, PingPongMaidProfile.MOTION_PROFILE);
			return;
		}

		// 若持救球许可并需从台下跃上 1 格高球台台面，在临近台缘时自动起跳登台
		if (rescueOnOwnHalf && destInsideTable
				&& maid.getY() < tableCenter.y - 0.25
				&& curU < table.halfAlong + 2.40
				&& Math.abs(curW) < table.halfAcross + 2.40
				&& maid.onGround()) {
			double jx = safeDest.x - maid.getX();
			double jz = safeDest.z - maid.getZ();
			double jlen = Math.hypot(jx, jz);
			double hPush = jlen > 1.0e-4 ? 0.24 : 0.0;
			maid.setDeltaMovement(jlen > 1.0e-4 ? (jx / jlen) * hPush : 0.0, 0.45, jlen > 1.0e-4 ? (jz / jlen) * hPush : 0.0);
			maid.hurtMarked = true;
		}

		if (curU < table.halfAlong + 0.65 && (curU < 0.65 || Math.abs(curW) >= table.halfAcross + 0.95)) {
			double[] wp = computePerimeterSwitchWaypoint(curU, curW, safeU, safeW,
					table.halfAlong, table.halfAcross, isRightLane, hasPartner, preferredDetourSide);
			Vec3 detour = groundPoint(tableCenter.add(maidAxis.scale(wp[0])).add(wAxis.scale(wp[1])), groundY);
			float switchSpd = Math.max(speed, table.isGiant ? 1.28F : 0.72F);
			MaidMotionController.driveTo(maid, detour, switchSpd, false, false,
					this.motionState, PingPongMaidProfile.MOTION_PROFILE, wp[2]);
			return;
		}

		boolean heightClose = Math.abs(maid.getY() - safeDest.y) < 0.9;
		if (!heightClose && rescueOnOwnHalf) {
			MaidMotionController.driveTo(maid, safeDest, speed, true, true, this.motionState, PingPongMaidProfile.MOTION_PROFILE);
			return;
		}
		float effective = idleMode ? Math.min(speed, 0.95F) : speed;
		boolean crossesTable = !rescueOnOwnHalf && curU < table.halfAlong + 0.20 && safeU < table.halfAlong + 0.20
				&& (curW * safeW < 0.0);
		if (this.motionState.frozenTarget != null && horizDist(this.motionState.frozenTarget, safeDest) > 0.85) {
			this.motionState.settled = false;
			this.motionState.frozenTarget = safeDest;
		}
		MaidMotionController.driveTo(maid, safeDest, effective, !idleMode, crossesTable,
				this.motionState, PingPongMaidProfile.MOTION_PROFILE, overrideStopDist);

		if (!idleMode && !this.motionState.settled) {
			double dx = safeDest.x - maid.getX();
			double dz = safeDest.z - maid.getZ();
			double dist = Math.hypot(dx, dz);
			boolean safeOutsideTable = curU >= table.halfAlong + 0.18
					|| Math.abs(curW) >= table.halfAcross + 0.25;
			boolean safeRescueDash = rescueOnOwnHalf && curU >= 1.15;
			if (dist >= PingPongMaidProfile.MOTION_PROFILE.decayMidDist && (safeOutsideTable || safeRescueDash) && maid.onGround()) {
				double maxDash = table.isGiant ? 0.36 : 0.125;
				double dash = Math.min(maxDash, Math.min(dist * 0.11, 0.045 + 0.095 * speed));
				maid.push((dx / dist) * dash, 0.0, (dz / dist) * dash);
				maid.hurtMarked = true;
			}
		}
	}

	private static double distToSegment(Vec3 point, Vec3 segStart, Vec3 segEnd) {
		Vec3 ab = segEnd.subtract(segStart);
		double lenSq = ab.lengthSqr();
		if (lenSq < 1.0e-8) {
			return point.distanceTo(segEnd);
		}
		double t = Mth.clamp(point.subtract(segStart).dot(ab) / lenSq, 0.0, 1.0);
		return point.distanceTo(segStart.add(ab.scale(t)));
	}

	private static Vec3 computePingPongYieldWorldSpot(TableGeometry.TableSpec table, LivingEntity teammate,
													   double ballRight, double maidLaneSign,
													   Vec3 maidAxis, Vec3 serverRight, double groundY, double fallbackLane) {
		Vec3 rel = teammate.position().subtract(table.center);
		double mateU = rel.dot(maidAxis);
		double mateW = rel.dot(serverRight);
		double[] local = PingPongDoublesHelper.computeYieldSpot(
				mateU, mateW, ballRight, maidLaneSign, table.halfAlong, table.halfAcross);
		return groundPoint(table.center
				.add(maidAxis.scale(local[0]))
				.add(serverRight.scale(local[1])), groundY);
	}

	private static LivingEntity findSameSideTeammate(ServerLevel world, EntityMaid maid, Vec3 tableCenter,
													 Vec3 uAxis, int sideSign, ScoreboardBlockEntity activeMatch) {
		if (activeMatch != null && !activeMatch.isDoublesMode()) {
			return null;
		}
		if (activeMatch != null && activeMatch.isDoublesMode() && maid != null && activeMatch.isParticipant(maid.getUUID())) {
			UUID partnerId = activeMatch.getPartnerUuid(maid.getUUID());
			if (partnerId != null) {
				Entity e = world.getEntity(partnerId);
				if (e instanceof LivingEntity && e.isAlive()) {
					return (LivingEntity) e;
				}
			}
		}
		AABB search = AABB.ofSize(tableCenter, 16.0, 6.0, 16.0);
		for (EntityMaid other : LoadedArea.entities(world, EntityMaid.class, search,
				e -> e != maid && e.isAlive()
						&& PingPongPaddleItem.isPingPongPaddle(e.getMainHandItem())
						&& MaidSportsMovement.hasSportsTask(e))) {
			double otherU = other.position().subtract(tableCenter).dot(uAxis);
			if ((sideSign >= 0 && otherU > 0.25) || (sideSign < 0 && otherU < -0.25)) {
				return other;
			}
		}
		for (Player p : LoadedArea.entities(world, Player.class, search,
				pl -> !pl.isSpectator() && pl.isAlive() && MaidPingPongCompat.isPlayerHoldingAnyPaddle(pl))) {
			double pU = p.position().subtract(tableCenter).dot(uAxis);
			if ((sideSign >= 0 && pU > TableGeometry.TABLE_HALF_ALONG - 0.10)
					|| (sideSign < 0 && pU < -(TableGeometry.TABLE_HALF_ALONG - 0.10))) {
				return p;
			}
		}
		return null;
	}

	private LivingEntity findOpponent(ServerLevel world, EntityMaid maid, TableGeometry.TableSpec table, Vec3 uAxis,
									  ScoreboardBlockEntity activeMatch) {
		Vec3 tableCenter = table.center;
		if (activeMatch != null && activeMatch.isParticipant(maid.getUUID())) {
			if (activeMatch.isNoRulesMode()) {
				int mySide = activeMatch.assignedSideSign(maid.getUUID());
				if (mySide != 0) {
					List<UUID> oppIds = activeMatch.getNoRulesTeamCopy(-mySide);
					for (int i = 0; i < oppIds.size(); i++) {
						Entity target = world.getEntity(oppIds.get(i));
						if (target instanceof LivingEntity && target.isAlive()) {
							return (LivingEntity) target;
						}
					}
				}
			} else {
				UUID otherId;
				if (activeMatch.isDoublesMode()) {
					boolean onA = maid.getUUID().equals(activeMatch.getParticipantA())
							|| maid.getUUID().equals(activeMatch.getParticipantA2());
					otherId = onA ? activeMatch.getParticipantB() : activeMatch.getParticipantA();
				} else {
					otherId = maid.getUUID().equals(activeMatch.getParticipantA())
							? activeMatch.getParticipantB()
							: activeMatch.getParticipantA();
				}
				if (otherId != null) {
					Entity target = world.getEntity(otherId);
					if (target instanceof LivingEntity && target.isAlive()) {
						return (LivingEntity) target;
					}
				}
			}
		}

		double span = table.isGiant ? 136.0 : 22.0;
		AABB search = AABB.ofSize(tableCenter, span, 14.0, span);
		List<EntityMaid> otherMaids = LoadedArea.entities(world, EntityMaid.class, search,
				other -> other != maid && other.isAlive()
						&& PingPongPaddleItem.isPingPongPaddle(other.getMainHandItem())
						&& MaidSportsMovement.hasSportsTask(other));
		EntityMaid bestMaid = null;
		double bestMaidDist = Double.MAX_VALUE;
		for (EntityMaid other : otherMaids) {
			double d = other.position().distanceToSqr(tableCenter);
			if (d < bestMaidDist) {
				bestMaidDist = d;
				bestMaid = other;
			}
		}

		List<Player> players = LoadedArea.entities(world, Player.class, search,
				p -> !p.isSpectator() && p.isAlive());
		Player bestPlayer = null;
		double bestPlayerDist = Double.MAX_VALUE;
		for (Player p : players) {
			double d = p.position().distanceToSqr(tableCenter);
			if (MaidPingPongCompat.isPlayerHoldingAnyPaddle(p)) {
				d *= 0.35;
			}
			if (MaidSportsMovement.ownerId(maid) != null && MaidSportsMovement.ownerId(maid).equals(p.getUUID())) {
				d *= 0.8;
			}
			if (d < bestPlayerDist) {
				bestPlayerDist = d;
				bestPlayer = p;
			}
		}

		// 如果球台旁已有另一名手持女仆拍打球的女仆且距离更近（或玩家不在端线对战位置），优先女仆间对战
		double maidMaxSq = table.isGiant ? (80.0 * 80.0) : 36.0;
		if (bestMaid != null && bestMaidDist <= maidMaxSq) {
			if (bestPlayer == null || !MaidPingPongCompat.isPlayerHoldingAnyPaddle(bestPlayer)) {
				return bestMaid;
			}
			double pU = Math.abs(bestPlayer.position().subtract(tableCenter).dot(uAxis));
			if (pU < (table.halfAlong - 0.4) || bestPlayer.position().distanceToSqr(tableCenter) > (table.isGiant ? (80.0 * 80.0) : 42.0)) {
				return bestMaid;
			}
		}
		return bestPlayer != null ? bestPlayer : bestMaid;
	}

	private PingPongBallEntity findActiveBall(ServerLevel world, TableGeometry.TableSpec table) {
		double span = table.isGiant ? 136.0 : 24.0;
		AABB search = AABB.ofSize(table.center, span, table.isGiant ? 96.0 : 48.0, span);
		List<PingPongBallEntity> balls = LoadedArea.entities(world, PingPongBallEntity.class, search, b -> !b.isRemoved());
		PingPongBallEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (PingPongBallEntity b : balls) {
			double d = b.position().distanceToSqr(table.center);
			if (d < bestDist) {
				bestDist = d;
				best = b;
			}
		}
		return best;
	}

	private static Vec3 groundPoint(Vec3 pos, double groundY) {
		return new Vec3(pos.x, groundY, pos.z);
	}

	private static double horizDist(Vec3 a, Vec3 b) {
		return Math.hypot(a.x - b.x, a.z - b.z);
	}

	private void lookAtHorizontally(EntityMaid maid, Vec3 pos) {
		MaidMotionController.lockLookHorizontally(maid, pos);
	}

	private static void triggerVisibleMaidSwing(EntityMaid maid) {
		if (maid == null) {
			return;
		}
		maid.swinging = false;
		maid.swingTime = 0;
		maid.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
	}

	private static void snapFacingToward(EntityMaid maid, Vec3 target) {
		double dx = target.x - maid.getX();
		double dz = target.z - maid.getZ();
		if (dx * dx + dz * dz < 1.0e-6) {
			return;
		}
		float yaw = (float) (Mth.atan2(dz, dx) * 57.29577951308232) - 90.0F;
		maid.setYRot(yaw);
		maid.setYHeadRot(yaw);
		maid.yBodyRot = yaw;
	}
}
