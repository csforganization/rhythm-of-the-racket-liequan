package io.github.hiroaaaa.ballsports.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.core.match.MaidFollowPause;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.volleyball.VolleyPractice;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;

import io.github.hiroaaaa.ballsports.card.CardBindings;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiBindings;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;
import java.util.Map;
import java.util.WeakHashMap;

/** Server-only movement ownership. A brain replacement may skip finishRunning. */
public final class MaidSportsMovement {
	private static final Map<EntityMaid, MaidFollowPause> PAUSES = new WeakHashMap<>();

	private MaidSportsMovement() {}

	public static java.util.UUID ownerId(EntityMaid maid) {
		return maid.getOwnerReference() == null ? null : maid.getOwnerReference().getUUID();
	}

	public static boolean hasSportsTask(EntityMaid maid) {
		return maid.getTask() != null && MaidBallSportsTask.UID.equals(maid.getTask().getUid());
	}

	static void resumeSeatedSportsMaid(EntityMaid maid) {
		if (!(maid.level() instanceof ServerLevel) || !maid.isMaidInSittingPose() || !hasSportsTask(maid)) return;
		// Newer Maid builds also refresh navigation and the activity schedule on leaving standby.
		try {
			EntityMaid.class.getMethod("setStandby", boolean.class).invoke(maid, false);
		} catch (NoSuchMethodException legacy) {
			maid.setInSittingPose(false);
		} catch (ReflectiveOperationException failure) {
			BallSportsMod.LOGGER.warn("Could not refresh maid activity on leaving standby", failure);
			maid.setInSittingPose(false);
		}
	}

	public static void playing(EntityMaid maid) {
		PAUSES.computeIfAbsent(maid, m -> new MaidFollowPause()).play(maid.level().getGameTime());
		clearReturnPath(maid);
	}

	/** A practice partner may switch slots before the next serve. */
	public static boolean idle(EntityMaid maid) {
		MaidFollowPause pause = PAUSES.get(maid);
		return pause != null && pause.idle();
	}

	public static boolean release(EntityMaid maid) {
		MaidFollowPause pause = PAUSES.get(maid);
		return pause != null && pause.release();
	}

	public static boolean atCards(EntityMaid maid) {
		return maid.level() instanceof ServerLevel
				&& CardBindings.find((ServerLevel)maid.level(),maid.getUUID())!=null;
	}

	public static boolean atXiangqi(EntityMaid maid) {
		return maid.level() instanceof ServerLevel
				&& XiangqiBindings.find((ServerLevel) maid.level(), maid.getUUID()) != null;
	}

	public static boolean atWhacAMole(EntityMaid maid) {
		return maid != null && maid.level() instanceof ServerLevel
				&& io.github.hiroaaaa.ballsports.whacamole.WhacAMoleServer.isMaidBoundToAnyMachine(maid.getUUID());
	}

	public static boolean atVolley(EntityMaid maid) {
		io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity b =
				ScoreboardMatchRegistry.findActiveMatchForParticipant(maid.level(),maid.getUUID());
		return hasSportsTask(maid) && (b != null ? b.isVolley()
				: VolleyPractice.controls(maid));
	}

	public static boolean controlsMovement(EntityMaid maid) {
		if (!(maid.level() instanceof ServerLevel) || !maid.isAlive() || maid.getSwimManager().isGoingToBreath()) return false;
		if (MaidSeatHeight.atTable(maid) || atWhacAMole(maid)) return true;
		if (!hasSportsTask(maid)) {
			PAUSES.remove(maid);
			return false;
		}
		if (atCards(maid) || atXiangqi(maid) || VolleyPractice.controls(maid)
				|| ScoreboardMatchRegistry.holdsMaidPosition(maid)
				|| ScoreboardMatchRegistry.getCelebrationFacePos(maid.level(), maid.getUUID()) != null) return true;
		if (!maid.canBrainMoving() || maid.isNoAi()) {
			PAUSES.remove(maid);
			return false;
		}
		BilliardsTableBlockEntity table = BilliardsTableBlockEntity.findBoundTable(maid.level(), maid.getUUID());
		if (table != null && !table.isPractice() && (table.controlsMaidMovement() || table.isRackingInProgress())
				&& BallSportsServerConfig.isBlockEnabled(table.getBlockState()) && BallSportsServerConfig.isItemEnabled(ModItems.BILLIARDS_CUE)
				&& table.getBlockPos().closerToCenterThan(maid.position(), 48)) return true;
		boolean ready = MaidBallSportsTask.hasSportsGear(maid) || BilliardsCueItem.isCueStack(maid.getOffhandItem())
				|| maid.getMainHandItem().is(ModItems.VOLLEYBALL) || preparingVolley(maid);
		return PAUSES.computeIfAbsent(maid, m -> new MaidFollowPause()).pause(maid.level().getGameTime(), ready);
	}

	private static boolean preparingVolley(EntityMaid maid) {
		BlockPos below = maid.blockPosition().below();
		if (!maid.level().hasChunkAt(below)) return false;
		BlockState floor = maid.level().getBlockState(below);
		if (!floor.is(ModBlocks.VOLLEY_FLOOR) && !floor.is(ModBlocks.BEACH_SAND)) return false;
		LivingEntity owner = maid.getOwner();
		return owner != null && owner.isHolding(ModItems.VOLLEYBALL);
	}

	public static boolean pauseReturn(EntityMaid maid) {
		if (!controlsMovement(maid)) return false;
		clearReturnPath(maid);
		return true;
	}

	/** A pre-existing walk target survives a stopped follow task. Keep the sport's own navigation. */
	private static void clearReturnPath(EntityMaid maid) {
		WalkTarget walk = maid.getBrain().getMemory(MemoryModuleType.WALK_TARGET).orElse(null);
		if (walk == null) return;
		if (walk.getTarget() instanceof EntityTracker) {
			LivingEntity owner = maid.getOwner();
			net.minecraft.world.entity.Entity target = ((EntityTracker) walk.getTarget()).getEntity();
			if (owner == null || target != owner && target != owner.getVehicle()) return;
		} else if (!maid.hasHome() || !maid.getHomePosition().equals(walk.getTarget().currentBlockPosition())) return;
		maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		maid.getBrain().eraseMemory(MemoryModuleType.PATH);
		maid.getNavigation().stop();
	}
}
