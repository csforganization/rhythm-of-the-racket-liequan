package io.github.hiroaaaa.ballsports.compat.maid.billiards;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidCheckRateTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.collect.ImmutableMap;
import io.github.hiroaaaa.ballsports.compat.maid.MaidBallSportsTask;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongData;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongExtension;
import io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig;
import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsDifficulty;
import io.github.hiroaaaa.ballsports.compat.maid.core.MaidMotionController;
import io.github.hiroaaaa.ballsports.compat.maid.core.MotionProfile;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.SnookerTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsAiSolver;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsApproach;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic.Phase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Touhou Little Maid Chinese 8-Ball opponent AI:
 * solves shots via {@link BilliardsAiSolver} scaled by difficulty, pathfinds cleanly around
 * the 5x3 table perimeter (with stall-safe rest-cue fallback), plays locked-origin bridge/stroke
 * animations, and executes authoritative server shots.
 */
public class MaidBilliardsBehavior extends MaidCheckRateTask {

	private static final ThreadPoolExecutor PLANNERS = new ThreadPoolExecutor(
			2, 2, 30L, TimeUnit.SECONDS, new ArrayBlockingQueue<Runnable>(8), task -> {
				Thread thread = new Thread(task, "BallSports billiards planner");
				thread.setDaemon(true);
				return thread;
			});

	static {
		PLANNERS.allowCoreThreadTimeOut(true);
	}

	private static final MotionProfile BILLIARDS_MOTION = new MotionProfile(
			0.78, 0.62,
			1.15, 0.90,
			1.45, 2.85,
			0.72F, 0.50F,
			0.20, 0.16,
			2.8);

	private final MaidMotionController.MotionState motionState = new MaidMotionController.MotionState();
	private BlockPos activeTablePos;
	private final BilliardsMaidStateLogic.Stroke stroke = new BilliardsMaidStateLogic.Stroke();
	private ShotInput plannedShot;
	private final BilliardsMaidStateLogic.Turn turn = new BilliardsMaidStateLogic.Turn();
	private FutureTask<ShotInput> pending;
	private long retryAfter;
	private Vec3 standPos;
	private final List<Vec3> approachWaypoints = new ArrayList<Vec3>();
	private int waypointIndex;
	private double bestDistance;
	private final BilliardsApproach approach = new BilliardsApproach();
	private double originX;
	private double originZ;
	private boolean poseBroadcasted;
	private BlockPos lastPoseTablePos;

	public MaidBilliardsBehavior() {
		super(ImmutableMap.of(), Integer.MAX_VALUE, Integer.MAX_VALUE);
		this.setMaxCheckRate(1);
	}

	@Override
	protected boolean timedOut(long time) {
		return false;
	}

	@Override
	protected boolean checkExtraStartConditions(ServerLevel world, EntityMaid maid) {
		if (MaidSportsMovement.atVolley(maid) || MaidSportsMovement.atWhacAMole(maid)) return false;
		if (!super.checkExtraStartConditions(world, maid) || !isValidState(maid)) {
			return false;
		}
		return resolveTargetTableForMaid(world, maid, 15.0) != null;
	}

	@Override
	protected boolean canStillUse(ServerLevel world, EntityMaid maid, long time) {
		if (MaidSportsMovement.atVolley(maid) || MaidSportsMovement.atWhacAMole(maid)) return false;
		return isValidState(maid) && resolveTargetTableForMaid(world, maid, 15.0) != null;
	}

	@Override
	protected void start(ServerLevel world, EntityMaid maid, long time) {
		this.turn.reset();
		resetPlan();
	}

	@Override
	protected void stop(ServerLevel world, EntityMaid maid, long time) {
		this.setNextCheckTickCount(0);
		clearMaidPose(world, maid);
		BilliardsTableBlockEntity active = getLoadedActiveTable(world);
		boolean valid = isValidState(maid);
		if (active != null && maid != null
				&& BilliardsMaidStateLogic.shouldReleaseDynamicSeatOnBehaviorStop(valid, active.isPractice())) {
			active.releaseDynamicMaidSeat(maid.getUUID());
		}
		boolean stillAssigned = active != null && active.controlsMaidMovement() && maid != null && valid
				&& (active.isMaidBoundHere(maid.getUUID()) || active.isMaidSeated(maid.getUUID()));
		if (!stillAssigned && maid != null && MaidSportsMovement.release(maid)) {
			maid.getNavigation().stop();
		}
		this.activeTablePos = null;
		this.turn.reset();
		resetPlan();
	}

	private void cancelPlanning() {
		if (this.pending != null) {
			this.pending.cancel(true);
			PLANNERS.remove(this.pending);
			this.pending = null;
		}
	}

	private void resetPlan() {
		cancelPlanning();
		this.retryAfter = 0;
		this.stroke.reset();
		this.plannedShot = null;
		this.standPos = null;
		this.approachWaypoints.clear();
		this.waypointIndex = 0;
		this.approach.reset();
		this.motionState.reset();
	}

	@Override
	protected void tick(ServerLevel world, EntityMaid maid, long time) {
		BilliardsTableBlockEntity table = resolveTargetTableForMaid(world, maid, 15.0);
		if (table == null) {
			stop(world, maid, time);
			return;
		}
		if (table.isMaidBoundHere(maid.getUUID())) {
			table.repairBoundSeat(maid.getUUID());
		}
		if (this.stroke.phase() == Phase.FOLLOW_THROUGH && table.getBlockPos().equals(this.activeTablePos)) {
			takeControl(maid);
			this.stroke.advance(true, true);
			if (this.stroke.phase() == Phase.IDLE || table.isRackingInProgress()
					|| !BilliardsMaidStateLogic.hasReachedStandPosition(MaidMotionController.horizDist(maid.position(), this.standPos))) {
				clearMaidPose(world, maid);
				this.turn.reset();
				resetPlan();
			} else {
				MaidMotionController.forceBrakeAndStopNav(maid, true);
				faceShotDirection(maid, table, this.plannedShot.yaw());
				syncPose(world, maid, table);
			}
			return;
		}
		if (this.activeTablePos != null && !this.activeTablePos.equals(table.getBlockPos())) {
			clearMaidPose(world, maid);
			releaseCurrentTable(world, maid);
			resetPlan();
		}
		if (this.activeTablePos != null && !table.isMaidBoundHere(maid.getUUID()) && !table.isMaidSeated(maid.getUUID())) {
			maid.getNavigation().stop();
			stop(world, maid, time);
			return;
		}
		this.activeTablePos = table.getBlockPos();
		boolean canAct = table.canMaidAct(maid.getUUID(), isHumanNearHoldingCue(world, table));
		boolean boundOrSeated = table.isMaidBoundHere(maid.getUUID()) || table.isMaidSeated(maid.getUUID());
		if (!canAct && !boundOrSeated) {
			stop(world, maid, time);
			return;
		}
		takeControl(maid);
		guardNoTableJumpOrClimb(world, maid, table);

		if (!canAct) {
			clearMaidPose(world, maid);
			this.turn.reset();
			resetPlan();
			stationNearTable(maid, table, true);
			return;
		}

		table.claimMaidSeat(maid.getUUID());
		BilliardsMatchEngine match = table.getMatchEngine();
		BilliardsDifficulty diff = effectiveDifficulty(maid, table);
		if (this.turn.update(table.getShotSequence(), diff, time)) {
			clearMaidPose(world, maid);
			MaidMotionController.forceBrakeAndStopNav(maid, true);
			resetPlan();
		}

		table.reserveMaidTurnTime();
		if (this.turn.blocked(time)) {
			clearMaidPose(world, maid);
			MaidMotionController.forceBrakeAndStopNav(maid, true);
			resetPlan();
			table.expireBlockedMaidTurn(maid.getUUID());
			return;
		}
		if (time < this.retryAfter) {
			return;
		}
		if (match.isSnookerMissDecisionPending()) {
			if (time - this.turn.startTick() < 18L) {
				return;
			}
			boolean askReplay = BilliardsAiSolver.shouldAskSnookerMissReplay(match, diff);
			table.resolveSnookerMissDecision(askReplay, maid);
			this.turn.progress(time);
			resetPlan();
			return;
		}
		if (match.phase() == MatchPhase.BALL_IN_HAND
				|| (match.phase() == MatchPhase.BREAK_READY
						&& table.getDimensions().isSnooker()
						&& BilliardsAiSolver.isSnookerBreakCueBlocked(table.getDimensions(), match.balls()))) {
			double[] placement = BilliardsAiSolver.chooseFreeBallPlacementForMode(
					table.getDimensions(), match.balls(), match.legalTargetBalls(), false, match.isFreeBallInD());
			if (placement == null || !table.placeCueBall(placement[0], placement[1])) {
				this.retryAfter = time + 10;
				return;
			}
			this.turn.progress(time);
			resetPlan();
		}

		if (this.stroke.phase() == Phase.IDLE) {
			boolean planTimedOut = table.getDimensions().isSnooker()
					? (time - this.turn.startTick() >= 80)
					: this.turn.needsFallback(time);
			if (planTimedOut && (this.pending == null || !this.pending.isDone())) {
				cancelPlanning();
				this.plannedShot = null;
			} else {
				if (this.pending == null) {
					BilliardsMatchEngine board = BilliardsAiSolver.trialMatch(match);
					boolean rest = BilliardsCueItem.isUsingRestCue(maid);
					double yaw = maid.getRandom().nextDouble() * 2.0 - 1.0;
					double power = maid.getRandom().nextDouble() * 2.0 - 1.0;
					this.pending = new FutureTask<ShotInput>(() -> BilliardsAiSolver.planMaidShot(board, diff, rest, yaw, power));
					try {
						PLANNERS.execute(this.pending);
					} catch (RejectedExecutionException busy) {
						cancelPlanning();
						this.retryAfter = time + 5;
					}
					return;
				}
				if (!this.pending.isDone()) {
					return;
				}
				try {
					this.plannedShot = this.pending.get();
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
				} catch (ExecutionException failed) {
					BallSportsMod.LOGGER.warn("Billiards shot planning failed", failed.getCause());
				}
				this.pending = null;
			}
			this.standPos = this.plannedShot == null ? null : standFor(world, maid, table, this.plannedShot);
			if (this.standPos == null) {
				this.plannedShot = recoveryShot(world, maid, table);
				this.standPos = this.plannedShot == null ? null : standFor(world, maid, table, this.plannedShot);
				if (this.standPos == null) {
					this.plannedShot = edgeShot(world, maid, table);
					if (this.plannedShot != null) this.standPos = maid.position();
				}
				if (this.standPos == null) {
					this.retryAfter = time + 10;
					return;
				}
			}
			this.turn.progress(time);
			rebuildWaypointQueue(maid, table, this.standPos, null);
			this.stroke.walk();
		}

		double distance = MaidMotionController.horizDist(maid.position(), this.standPos);
		boolean inPosition = BilliardsMaidStateLogic.hasReachedStandPosition(distance) && maid.onGround()
				&& canStrikeFrom(world, maid, table, maid.position(), this.plannedShot.yaw(), this.plannedShot.isUsingRestCue());
		if (!inPosition || !BilliardsMaidStateLogic.settled(distance, maid.getDeltaMovement().horizontalDistance(), maid.onGround())) {
			if (this.stroke.phase() != Phase.WALKING) {
				clearMaidPose(world, maid);
				this.stroke.walk();
				rebuildWaypointQueue(maid, table, this.standPos, null);
			}
			if (inPosition) {
				MaidMotionController.forceBrakeAndStopNav(maid, true);
			} else {
				walkToStand(world, maid, table, time);
			}
			if (!this.poseBroadcasted && this.stroke.phase() == Phase.WALKING) syncPose(world, maid, table);
			return;
		}

		MaidMotionController.forceBrakeAndStopNav(maid, true);
		boolean aligned = faceShotDirection(maid, table, this.plannedShot.yaw());
		boolean contact = this.stroke.advance(true, aligned);
		if (this.stroke.phase() == Phase.WALKING) {
			clearMaidPose(world, maid);
			return;
		}
		if (BilliardsMaidStateLogic.isActiveStrokePhase(this.stroke.phase())) this.turn.progress(time);
		BallState cue = match.findBall(BallId.CUE_BALL);
		this.originX = cue.x();
		this.originZ = cue.z();
		syncPose(world, maid, table);
		if (contact && !table.submitShot(this.plannedShot, maid)) {
			clearMaidPose(world, maid);
			resetPlan();
		}
	}

	private void walkToStand(ServerLevel world, EntityMaid maid, BilliardsTableBlockEntity table, long time) {
		Vec3 target = currentWaypointTarget();
		double distance = MaidMotionController.horizDist(maid.position(), target);
		if (this.waypointIndex < this.approachWaypoints.size() - 1
				&& distance <= BilliardsMaidStateLogic.MAID_WAYPOINT_ADVANCE_TOLERANCE_BLOCKS) {
			this.waypointIndex++;
			this.motionState.reset();
			target = currentWaypointTarget();
			distance = MaidMotionController.horizDist(maid.position(), target);
			this.bestDistance = distance;
			this.turn.progress(time);
		}
		if (distance < this.bestDistance - 0.06) {
			this.bestDistance = distance;
			this.turn.progress(time);
		}
		BilliardsApproach.Action action = approach.update(time, maid.getX(), maid.getZ());
		if (action == BilliardsApproach.Action.RECOVER) {
			MaidMotionController.forceBrakeAndStopNav(maid, true);
			Vec3 here = maid.position();
			ShotInput shot = BilliardsAiSolver.recoveryShot(table.getMatchEngine(),
					yaw -> canStrikeFrom(world, maid, table, here, yaw, true));
			if (!maid.onGround() || shot == null || !canStrikeFrom(world, maid, table, here, shot.yaw(), shot.isUsingRestCue())) {
				shot = edgeShot(world, maid, table);
			}
			if (shot == null) {
				table.expireBlockedMaidTurn(maid.getUUID());
				clearMaidPose(world, maid);
				resetPlan();
				return;
			}
			this.plannedShot = shot;
			this.standPos = here;
			this.turn.progress(time);
			this.approach.reset();
			return;
		}
		if (action == BilliardsApproach.Action.REPLAN) {
			if (target == this.standPos) {
				Vec3 other = findStand(world, maid, table, plannedShot.yaw(), plannedShot.isUsingRestCue(),
						new HashSet<BlockPos>(), target);
				if (other != null) this.standPos = other;
			}
			maid.getNavigation().recomputePath();
			rebuildWaypointQueue(maid, table, this.standPos, target);
			target = currentWaypointTarget();
			if (approachWaypoints.isEmpty()) {
				MaidMotionController.forceBrakeAndStopNav(maid, true);
				return;
			}
			maid.getNavigation().stop();
			maid.getMoveControl().setWantedPosition(target.x, target.y, target.z, 0.45F);
			return;
		}
		if (approachWaypoints.isEmpty()) {
			MaidMotionController.forceBrakeAndStopNav(maid, true);
			return;
		}
		MaidMotionController.lockLookHorizontally(maid, target);
		if (distance <= 1.15) {
			if (!maid.getNavigation().isDone()) {
				maid.getNavigation().stop();
			}
			this.motionState.reset();
			maid.getMoveControl().setWantedPosition(target.x, target.y, target.z, 0.45F);
			return;
		}
		MaidMotionController.driveTo(maid, target, 0.82F, false, distance > 1.15,
				this.motionState, BILLIARDS_MOTION, 0.04);
	}

	private void syncPose(ServerLevel world, EntityMaid maid, BilliardsTableBlockEntity table) {
		double[] local = BilliardsTableCoords.worldToLocal(table.getBlockPos(), table.getFacing(), maid.getX(), maid.getZ());
		double anchor = BilliardsMaidStateLogic.computeMaidAnchorYaw(local[0], local[1], this.originX, this.originZ);
		ShotInput shot = this.plannedShot;
		BilliardsNetwork.broadcastPose(world, maid.getUUID(), maid.getId(), table.getBlockPos(), this.stroke.phase().cueVisible(),
				(float) shot.yaw(), (float) shot.power(), shot.isUsingRestCue(), false, (float) shot.tipX(), (float) shot.tipY(),
				true, this.originX, this.originZ, (float) anchor, (float) shot.elevation(), null,
				this.stroke.phase(), this.stroke.ticks(), (float) local[0], (float) local[1]);
		this.poseBroadcasted = true;
		this.lastPoseTablePos = table.getBlockPos();
	}

	private void clearMaidPose(ServerLevel world, EntityMaid maid) {
		if (!this.poseBroadcasted || world == null || maid == null) {
			return;
		}
		BlockPos pos = this.lastPoseTablePos != null ? this.lastPoseTablePos : this.activeTablePos;
		if (pos != null) {
			BilliardsNetwork.broadcastPose(
					world, maid.getUUID(), maid.getId(), pos, false,
					0.0F, 0.5F, false, false, 0.0F, 0.0F, false, 0.0, 0.0, 0.0F, null);
		}
		this.poseBroadcasted = false;
		this.lastPoseTablePos = null;
	}

	public static BilliardsTableBlockEntity resolveTargetTableForMaid(ServerLevel world,
																	   EntityMaid maid,
																	   double unboundRadius) {
		if (world == null || maid == null) {
			return null;
		}
		BilliardsTableBlockEntity bound = BilliardsTableBlockEntity.findBoundTable(world, maid.getUUID());
		if (bound != null) {
			double dSq = Vec3.atCenterOf(bound.getBlockPos()).distanceToSqr(maid.position());
			return bound.controlsMaidMovement() && dSq <= 48.0 * 48.0
					&& BallSportsServerConfig.isBlockEnabled(bound.getBlockState()) ? bound : null;
		}
		BilliardsTableBlockEntity nearby = BilliardsTableCoords.findNearestTable(world, maid.position(), unboundRadius);
		if (nearby == null || !nearby.controlsMaidMovement() || !BallSportsServerConfig.isBlockEnabled(nearby.getBlockState())) return null;
		return !maid.isMaidInSittingPose() || nearby.isMaidSeated(maid.getUUID()) ? nearby : null;
	}

	private static boolean isHumanNearHoldingCue(ServerLevel world, BilliardsTableBlockEntity table) {
		if (world == null || table == null) {
			return false;
		}
		if (table.isWithinHumanRackGrace(world.getGameTime())) {
			return true;
		}
		BlockPos tablePos = table.getBlockPos();
		double rangeSq = table.getDimensions().isSnooker() ? (7.0 * 7.0) : (5.5 * 5.5);
		for (ServerPlayer p : world.players()) {
			if (p.distanceToSqr(tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) <= rangeSq) {
				if (BilliardsCueItem.isHoldingCue(p)) {
					return true;
				}
			}
		}
		return false;
	}

	static void takeControl(EntityMaid maid) {
		if (maid.isPassenger()) maid.stopRiding();
		if (maid.isMaidInSittingPose()) maid.setInSittingPose(false);
		maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
		MaidSportsMovement.playing(maid);
	}

	static boolean isValidState(EntityMaid maid) {
		if (maid == null || !maid.isAlive() || MaidSportsMovement.atCards(maid) || MaidSportsMovement.atXiangqi(maid)
				|| maid.getVehicle() instanceof io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity) {
			return false;
		}
		if (maid.getTask() == null || !MaidBallSportsTask.UID.equals(maid.getTask().getUid())) {
			return false;
		}
		return BilliardsCueItem.isCueStack(maid.getMainHandItem()) && BallSportsServerConfig.isItemEnabled(maid.getMainHandItem())
				|| BilliardsCueItem.isCueStack(maid.getOffhandItem()) && BallSportsServerConfig.isItemEnabled(maid.getOffhandItem());
	}

	public static BilliardsDifficulty effectiveDifficulty(EntityMaid maid, BilliardsTableBlockEntity table) {
		MaidPingPongData preferences = maid.getAttachedOrElse(MaidPingPongExtension.PINGPONG_DATA, MaidPingPongData.DEFAULT);
		return BilliardsDifficulty.resolve(table == null || table.isPractice() ? -1 : table.getMaidDifficulty(),
				preferences.isDifficultyConfigured() ? preferences.difficulty().id : -1,
				BallSportsMatchConfig.getBilliardsMaidDifficulty());
	}

	private static Vec3 localBlocksToWorldFloor(BilliardsTableBlockEntity table, double localBlockX, double localBlockZ) {
		Vec3 pt = BilliardsTableCoords.localToWorld(
				table.getBlockPos(),
				table.getFacing(),
				localBlockX / BilliardsTableCoords.RENDER_SCALE,
				localBlockZ / BilliardsTableCoords.RENDER_SCALE);
		return new Vec3(pt.x, table.getBlockPos().getY(), pt.z);
	}

	private static ShotInput edgeShot(ServerLevel world, EntityMaid maid, BilliardsTableBlockEntity table) {
		BallState cue = table.getMatchEngine().findBall(BallId.CUE_BALL);
		if (cue == null || !maid.onGround()) return null;
		double[] local = BilliardsTableCoords.worldToLocal(table.getBlockPos(), table.getFacing(), maid.getX(), maid.getZ());
		double anchor = BilliardsMaidStateLogic.computeMaidAnchorYaw(local[0], local[1], cue.x(), cue.z());
		if (!canStrikeFrom(world, maid, table, maid.position(), anchor, true)) return null;
		return BilliardsAiSolver.edgeShot(table.getMatchEngine(), anchor);
	}

	private static ShotInput recoveryShot(ServerLevel world, EntityMaid maid, BilliardsTableBlockEntity table) {
		Set<BlockPos> unreachable = new HashSet<BlockPos>();
		return BilliardsAiSolver.recoveryShot(table.getMatchEngine(),
				yaw -> findStand(world, maid, table, yaw, true, unreachable, null) != null);
	}

	private static Vec3 standFor(ServerLevel world, EntityMaid maid, BilliardsTableBlockEntity table, ShotInput shot) {
		return findStand(world, maid, table, shot.yaw(), shot.isUsingRestCue(), new HashSet<BlockPos>(), null);
	}

	private static boolean canStrikeFrom(ServerLevel world, EntityMaid maid, BilliardsTableBlockEntity table,
										 Vec3 pos, double yaw, boolean rest) {
		BallState cue = table.getMatchEngine().findBall(BallId.CUE_BALL);
		if (cue == null || cue.isPocketed() || !isWalkableStandPos(world, pos)
				|| Math.abs(pos.y - table.getBlockPos().getY()) > 0.5
				|| !LoadedArea.space(world, maid, maid.getBoundingBox().move(pos.subtract(maid.position())).expandTowards(0, Math.max(0, 2 - maid.getBbHeight()), 0))) {
			return false;
		}
		double[] local = BilliardsTableCoords.worldToLocal(table.getBlockPos(), table.getFacing(), pos.x, pos.z);
		double anchor = BilliardsMaidStateLogic.computeMaidAnchorYaw(local[0], local[1], cue.x(), cue.z());
		return Math.hypot(local[0] - cue.x(), local[1] - cue.z()) <= BilliardsStanceLogic.maxCueReachMeters(table.getDimensions(), rest)
				&& BilliardsMaidStateLogic.isMaidAlignedWithShot(yaw, anchor, rest);
	}

	private static Vec3 findStand(ServerLevel world, EntityMaid maid, BilliardsTableBlockEntity table,
								   double localYaw, boolean rest, Set<BlockPos> unreachable, Vec3 avoid) {
		TableDimensions dims = table.getDimensions();
		BallState cue = table.getMatchEngine().findBall(BallId.CUE_BALL);
		double cx = cue != null ? cue.x() : dims.headStringX();
		double cz = cue != null ? cue.z() : 0.0;
		double halfLenBlocks = dims.footprintHalfLenBlocks();
		double halfWidBlocks = dims.footprintHalfWidBlocks();

		double[] stand = BilliardsApproach.nearest(cx, cz, localYaw, BilliardsTableCoords.RENDER_SCALE,
				halfLenBlocks, halfWidBlocks, rest, point -> {
					Vec3 candidate = localBlocksToWorldFloor(table, point[0], point[1]);
					if (avoid != null && MaidMotionController.horizDist(avoid, candidate) < 0.35) return false;
					if (!canStrikeFrom(world, maid, table, candidate, localYaw, rest)) return false;
					if (MaidMotionController.horizDist(maid.position(), candidate) <= 1.1) return true;
					BlockPos block = BlockPos.containing(candidate);
					if (unreachable.contains(block)) return false;
					net.minecraft.world.level.pathfinder.Path path = maid.getNavigation().createPath(block, 0);
					if (path != null && path.canReach()) return true;
					unreachable.add(block);
					return false;
				});
		if (stand != null) return localBlocksToWorldFloor(table, stand[0], stand[1]);
		return canStrikeFrom(world, maid, table, maid.position(), localYaw, rest) ? maid.position() : null;
	}

	private void rebuildWaypointQueue(EntityMaid maid, BilliardsTableBlockEntity table, Vec3 finalStandPos, Vec3 avoid) {
		this.approachWaypoints.clear();
		this.waypointIndex = 0;
		if (finalStandPos == null) {
			return;
		}
		TableDimensions dims = table.getDimensions();
		double[] curMeters = BilliardsTableCoords.worldToLocal(
				table.getBlockPos(), table.getFacing(), maid.getX(), maid.getZ());
		double[] tgtMeters = BilliardsTableCoords.worldToLocal(
				table.getBlockPos(), table.getFacing(), finalStandPos.x, finalStandPos.z);
		List<double[]> seq = BilliardsMaidStateLogic.route(
				curMeters[0] * BilliardsTableCoords.RENDER_SCALE,
				curMeters[1] * BilliardsTableCoords.RENDER_SCALE,
				tgtMeters[0] * BilliardsTableCoords.RENDER_SCALE,
				tgtMeters[1] * BilliardsTableCoords.RENDER_SCALE,
				dims.footprintHalfLenBlocks(),
				dims.footprintHalfWidBlocks(),
				BilliardsMaidStateLogic.SAFE_CORRIDOR_CORNER_MARGIN_BLOCKS, point -> {
					Vec3 corner = localBlocksToWorldFloor(table, point[0], point[1]);
					return (avoid == null || MaidMotionController.horizDist(avoid, corner) > 0.1)
							&& isWalkableStandPos((ServerLevel) maid.level(), corner);
				});
		for (int i = 0; i < seq.size() - 1; i++) {
			double[] pt = seq.get(i);
			this.approachWaypoints.add(localBlocksToWorldFloor(table, pt[0], pt[1]));
		}
		if (!seq.isEmpty()) this.approachWaypoints.add(finalStandPos);
		this.motionState.reset();
		this.bestDistance = MaidMotionController.horizDist(maid.position(), currentWaypointTarget());
	}

	private Vec3 currentWaypointTarget() {
		if (this.approachWaypoints.isEmpty()) {
			return this.standPos;
		}
		int idx = Math.max(0, Math.min(this.waypointIndex, this.approachWaypoints.size() - 1));
		return this.approachWaypoints.get(idx);
	}

	private static void guardNoTableJumpOrClimb(ServerLevel world, EntityMaid maid, BilliardsTableBlockEntity table) {
		TableDimensions dims = table.getDimensions();
		double halfLenBlocks = dims.footprintHalfLenBlocks();
		double halfWidBlocks = dims.footprintHalfWidBlocks();
		double[] curMeters = BilliardsTableCoords.worldToLocal(
				table.getBlockPos(), table.getFacing(), maid.getX(), maid.getZ());
		double curBx = curMeters[0] * BilliardsTableCoords.RENDER_SCALE;
		double curBz = curMeters[1] * BilliardsTableCoords.RENDER_SCALE;

		BlockPos feetPos = maid.blockPosition();
		double lookRad = Math.toRadians(maid.getYRot());
		Vec3 vel = maid.getDeltaMovement();
		double dirX = Math.hypot(vel.x, vel.z) > 0.02 ? vel.x : -Math.sin(lookRad);
		double dirZ = Math.hypot(vel.x, vel.z) > 0.02 ? vel.z : Math.cos(lookRad);
		double dirLen = Math.hypot(dirX, dirZ);
		BlockPos aheadPos = dirLen > 1.0e-4
				? BlockPos.containing(maid.getX() + (dirX / dirLen) * 0.85, maid.getY() + 0.1, maid.getZ() + (dirZ / dirLen) * 0.85)
				: feetPos;

		boolean nearTableBorder = isTableBlock(world, aheadPos)
				|| isTableBlock(world, aheadPos.above())
				|| BilliardsMaidStateLogic.isInsideTableExclusionZone(
				curBx, curBz, halfLenBlocks, halfWidBlocks, 0.90);
		if (nearTableBorder) {
			maid.setJumping(false);
			if (vel.y > 0.0) {
				maid.setDeltaMovement(vel.x, 0.0, vel.z);
				maid.hurtMarked = true;
			}
		}
	}

	private static boolean isTableBlock(ServerLevel world, BlockPos pos) {
		if (!world.hasChunkAt(pos)) return false;
		Block blk = world.getBlockState(pos).getBlock();
		return blk instanceof BilliardsTableBlock
				|| blk instanceof BilliardsTablePartBlock
				|| blk instanceof SnookerTablePartBlock;
	}

	private static boolean isWalkableStandPos(ServerLevel world, Vec3 pos) {
		BlockPos footPos = BlockPos.containing(pos.x, pos.y + 0.1, pos.z);
		BlockPos headPos = footPos.above();
		BlockPos floorPos = footPos.below();
		if (!world.hasChunkAt(footPos) || isTableBlock(world, footPos) || isTableBlock(world, headPos) || isTableBlock(world, floorPos)) {
			return false;
		}
		BlockState footState = world.getBlockState(footPos);
		BlockState headState = world.getBlockState(headPos);
		BlockState floorState = world.getBlockState(floorPos);
		return footState.getCollisionShape(world, footPos).isEmpty()
				&& headState.getCollisionShape(world, headPos).isEmpty()
				&& floorState.isFaceSturdy(world, floorPos, net.minecraft.core.Direction.UP);
	}

	private static boolean faceShotDirection(EntityMaid maid, BilliardsTableBlockEntity table, double localYaw) {
		float mcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), localYaw);
		float delta = Mth.wrapDegrees(mcYaw - maid.yBodyRot);
		float yaw = maid.yBodyRot + Mth.clamp(delta, -26.0F, 26.0F);
		maid.setYRot(yaw);
		maid.setYHeadRot(yaw);
		maid.yBodyRot = yaw;
		maid.setXRot(maid.getXRot() + Mth.clamp(8.0F - maid.getXRot(), -5.0F, 5.0F));
		maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
		return Math.abs(delta) <= 5.0F;
	}

	private static void faceTableCenter(EntityMaid maid, BilliardsTableBlockEntity table) {
		Vec3 c = Vec3.atCenterOf(table.getBlockPos());
		double dx = c.x - maid.getX();
		double dz = c.z - maid.getZ();
		if (dx * dx + dz * dz > 1.0e-4) {
			float mcYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			maid.setYRot(mcYaw);
			maid.setYHeadRot(mcYaw);
			maid.yBodyRot = mcYaw;
		}
	}

	private void stationNearTable(EntityMaid maid, BilliardsTableBlockEntity table, boolean stopNav) {
		Vec3 center = Vec3.atCenterOf(table.getBlockPos());
		if (MaidMotionController.horizDist(maid.position(), center) > 6.5) {
			TableDimensions dims = table.getDimensions();
			double[] curMeters = BilliardsTableCoords.worldToLocal(
					table.getBlockPos(), table.getFacing(), maid.getX(), maid.getZ());
			double halfL = dims.footprintHalfLenBlocks() + 0.95;
			double halfW = dims.footprintHalfWidBlocks() + 0.95;
			double bx = curMeters[0] * BilliardsTableCoords.RENDER_SCALE;
			double bz = curMeters[1] * BilliardsTableCoords.RENDER_SCALE;
			double tx = Math.max(-halfL, Math.min(halfL, bx));
			double tz = Math.max(-halfW, Math.min(halfW, bz));
			if (Math.abs(tx) < halfL - 0.1 && Math.abs(tz) < halfW - 0.1) {
				if (Math.abs(tx) / halfL > Math.abs(tz) / halfW) {
					tx = tx >= 0.0 ? halfL : -halfL;
				} else {
					tz = tz >= 0.0 ? halfW : -halfW;
				}
			}
			Vec3 waitTarget = localBlocksToWorldFloor(table, tx, tz);
			MaidMotionController.driveTo(maid, waitTarget, 0.78F, false, true,
					this.motionState, BILLIARDS_MOTION, 0.04);
			return;
		}
		MaidMotionController.forceBrakeAndStopNav(maid, stopNav);
		faceTableCenter(maid, table);
	}

	private BilliardsTableBlockEntity getLoadedActiveTable(ServerLevel world) {
		if (world == null || this.activeTablePos == null || !world.hasChunkAt(this.activeTablePos)) {
			return null;
		}
		BlockEntity be = world.getBlockEntity(this.activeTablePos);
		return be instanceof BilliardsTableBlockEntity ? (BilliardsTableBlockEntity) be : null;
	}

	private void releaseCurrentTable(ServerLevel world, EntityMaid maid) {
		BilliardsTableBlockEntity active = getLoadedActiveTable(world);
		if (active != null && maid != null) {
			active.releaseDynamicMaidSeat(maid.getUUID());
		}
		this.activeTablePos = null;
		this.turn.reset();
	}

}
