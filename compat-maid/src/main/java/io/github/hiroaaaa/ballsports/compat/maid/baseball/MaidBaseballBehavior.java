package io.github.hiroaaaa.ballsports.compat.maid.baseball;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidCheckRateTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.collect.ImmutableMap;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongData;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongExtension;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.core.match.MaidSpeech;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules.Game;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules.Line;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.BaseballPitchingMachineBlockEntity;
import io.github.hiroaaaa.ballsports.sport.baseball.PracticeActors;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPitchType;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public final class MaidBaseballBehavior extends MaidCheckRateTask {
	private static final int PARTNER_GRACE_TICKS = 160;
	private final Practice.Motion motion = new Practice.Motion();
	private Vec3 stand, forward, freePlate;
	private long lastPitcher, lastPractice;
	private boolean pitching, placed, resting;
	private double swing = -100, vertical, horizontal, delay;
	private int tracked = -1, recipient = -1;
	private final Batting bat = new Batting();

	public MaidBaseballBehavior() {
		super(ImmutableMap.of(), 2400, 2400);
		setMaxCheckRate(1);
	}

	private static InteractionHand hand(int slot) { return slot == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND; }

	private static int heldBall(EntityMaid maid) {
		return Practice.stock(2, i -> maid.getItemInHand(hand(i)).is(Baseball.BALL));
	}

	private static void consume(EntityMaid maid, int slot) {
		InteractionHand used = hand(slot);
		maid.getItemInHand(used).shrink(1);
		if (heldBall(maid) >= 0) return;
		cn.sh1rocu.touhoulittlemaid.util.transfer.CombinedResourceHandler<net.fabricmc.fabric.api.transfer.v1.item.ItemVariant> bag = maid.getAvailableBackpackInv();
		int next = Practice.stock(bag.getSlotCount(), i -> cn.sh1rocu.touhoulittlemaid.util.transfer.ItemUtil.getStack(bag, i).is(Baseball.BALL));
		if (next >= 0) maid.setItemInHand(used, com.github.tartaricacid.touhoulittlemaid.util.ItemsUtil.extractItem(bag, next, bag.getAmountAsInt(next), false, null));
	}

	private static boolean valid(EntityMaid maid) {
		return !MaidSportsMovement.atCards(maid) && !MaidSportsMovement.atXiangqi(maid)
				&& MaidSportsMovement.hasSportsTask(maid) && maid.isAlive() && !maid.isMaidInSittingPose()
				&& !maid.isPassenger() && (maid.getMainHandItem().is(Baseball.BAT) || Baseball.holdsPitch(maid))
				&& BallSportsServerConfig.isItemEnabled(Baseball.BAT) && BallSportsServerConfig.isItemEnabled(Baseball.BALL);
	}

	@Override
	protected boolean timedOut(long time) {
		return false;
	}

	@Override
	protected boolean checkExtraStartConditions(ServerLevel world, EntityMaid maid) {
		if (MaidSportsMovement.atVolley(maid) || MaidSportsMovement.atWhacAMole(maid)) return false;
		return valid(maid) && super.checkExtraStartConditions(world, maid);
	}

	@Override
	protected boolean canStillUse(ServerLevel world, EntityMaid maid, long time) {
		if (MaidSportsMovement.atVolley(maid) || MaidSportsMovement.atWhacAMole(maid)) return false;
		return valid(maid) && Baseball.holdsPitch(maid) == pitching;
	}

	@Override
	protected void start(ServerLevel world, EntityMaid maid, long time) {
		pitching = Baseball.holdsPitch(maid);
		resting = false;
		lastPractice = time;
		recipient = -1;
		stand = maid.position();
		freePlate = null;
		placed = false;
		forward = Vec3.directionFromRotation(0, maid.getYRot());
		placed = pitching || locate(world, maid);
	}

	private boolean locate(ServerLevel world, EntityMaid maid) {
		BaseballPitchingMachineBlockEntity machine = BaseballPitchingMachineBlockEntity.nearest(world, maid.position());
		if (machine != null) {
			freePlate = null;
			forward = Vec3.atLowerCornerOf(machine.facing().getOpposite().getUnitVec3i());
			stand = machine.plate().subtract(right().scale(Batting.CENTER));
			return true;
		}
		// A quartz plate with a yellow batter marker also works away from machines.
		BlockPos feet = maid.blockPosition();
		for (BlockPos p : BlockPos.betweenClosed(feet.offset(-5,-2,-5),feet.offset(5,0,5))) {
			if (!world.hasChunkAt(p) || !world.getBlockState(p).is(Blocks.QUARTZ_BLOCK)) continue;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (!world.hasChunkAt(p.relative(d)) || !world.getBlockState(p.relative(d)).is(Blocks.CONCRETE.yellow())) continue;
				freePlate = null;
				forward = Vec3.atLowerCornerOf(d.getClockWise().getUnitVec3i());
				stand = Vec3.atBottomCenterOf(p.above()).subtract(right().scale(Batting.CENTER));
				return true;
			}
		}
		// Turn around the original plate, never around the previous offset batting position.
		if (freePlate == null) freePlate = maid.position();
		return facePitcher(world,maid);
	}

	private boolean facePitcher(ServerLevel world, EntityMaid maid) {
		double distance = 25*25;
		java.util.UUID owner = MaidSportsMovement.ownerId(maid);
		LivingEntity best = null;
		for (LivingEntity e : LoadedArea.entities(world, LivingEntity.class, maid.getBoundingBox().inflate(25),
				v -> v.isAlive() && !v.isSpectator() && Baseball.holdsPitch(v))) {
			boolean partner = e.getUUID().equals(owner);
			double d = e.distanceToSqr(freePlate);
			if (d >= 25*25 || (!partner && d >= distance) || e.position().subtract(freePlate).horizontalDistance() < 3
					|| !maid.hasLineOfSight(e)) continue;
			best = e;
			distance = d;
			if (partner) break;
		}
		// Keep tracking the last ball after it leaves the pitcher's hand.
		if (best == null) return placed && world.getGameTime()-lastPitcher <= 40;
		lastPitcher = world.getGameTime();
		Vec3 toward = best.position().subtract(freePlate);
		forward = new Vec3(toward.x,0,toward.z).normalize();
		stand = freePlate.subtract(right().scale(Batting.CENTER));
		return true;
	}

	private Vec3 right() { return forward.cross(new Vec3(0,1,0)); }

	private boolean hasPartner(ServerLevel world, EntityMaid maid) {
		if (!pitching) {
			BaseballPitchingMachineBlockEntity machine = BaseballPitchingMachineBlockEntity.nearest(world, maid.position());
			if (machine != null && machine.isArmed()) return true;
		}
		for (LivingEntity actor : LoadedArea.entities(world, LivingEntity.class, maid.getBoundingBox().inflate(25),
				e -> e != maid && e.isAlive() && !e.isSpectator() && (pitching ? PracticeActors.waiting(e) : Baseball.holdsPitch(e)))) {
			if (actor.distanceToSqr(maid) < 25 * 25 && maid.hasLineOfSight(actor)) return true;
		}
		return false;
	}

	@Override
	protected void tick(ServerLevel world, EntityMaid maid, long time) {
		// Free practice has no board. Allow time to swap slots or fetch a ball without pinning an idle maid.
		if (time % 10 == 0 && hasPartner(world, maid)) {
			if (resting) start(world, maid, time);
			lastPractice = time;
		}
		if (resting) return;
		if (time - lastPractice >= PARTNER_GRACE_TICKS && time - swing >= Batting.END) {
			resting = true;
			PracticeActors.clear(maid);
			motion.advance(false, false, false, 0);
			maid.getNavigation().stop();
			MaidSportsMovement.release(maid);
			return;
		}
		MaidSportsMovement.playing(maid);
		int tier = maid.getAttachedOrElse(MaidPingPongExtension.PINGPONG_DATA, MaidPingPongData.DEFAULT).difficulty().id;
		maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		if (stand == null || maid.distanceToSqr(stand) > 196) start(world,maid,time);
		if (time-swing >= Batting.END) {
			if (!placed && time%20 == 0) placed = locate(world,maid);
			else if (freePlate != null && time%10 == 0) placed = facePitcher(world,maid);
		}
		if (!placed) {
			PracticeActors.clear(maid);
			maid.getNavigation().stop();
			motion.advance(false,false,false,tier);
			return;
		}
		double distance = maid.distanceToSqr(stand);
		if (distance > 0.04) {
			PracticeActors.clear(maid);
			motion.advance(false,pitching,false,tier);
			if (distance > 1.2) {
				if (maid.getNavigation().isDone() || time%15 == 0)
					maid.getNavigation().moveTo(stand.x,stand.y,stand.z,0.85);
			} else {
				maid.getNavigation().stop();
				maid.getMoveControl().setWantedPosition(stand.x,stand.y,stand.z,0.38);
			}
			return;
		}
		maid.getNavigation().stop();
		maid.getMoveControl().setWantedPosition(maid.getX(),maid.getY(),maid.getZ(),0);
		LivingEntity target = pitching ? PracticeActors.target(maid,MaidSportsMovement.ownerId(maid)) : null;
		int next = target == null ? -1 : target.getId();
		if (next != recipient) {
			motion.advance(true, pitching, false, tier);
			recipient = next;
		}
		Practice.Motion.Phase phase = motion.advance(maid.onGround(), pitching, target != null, tier);
		if (phase == Practice.Motion.Phase.WALK) return;
		if (target != null) {
			Vec3 toward = PracticeActors.zone(target).subtract(maid.position());
			forward = new Vec3(toward.x,0,toward.z).normalize();
		}
		float yaw = (float) Math.toDegrees(Math.atan2(-forward.x,forward.z));
		maid.setYRot(yaw);
		maid.setYHeadRot(yaw);
		maid.yBodyRot = yaw + (pitching ? 0 : Batting.SIDE);
		if (pitching && phase == Practice.Motion.Phase.RELEASE) pitch(world,maid,target,tier);
		if (!pitching && world.getGameTime()-swing >= Batting.END) track(world,maid,tier);
		PracticeActors.update(maid,forward,bat.aimX,bat.aimY,swing,pitching ? motion.tick : -1);
	}

	private void pitch(ServerLevel world, EntityMaid maid, LivingEntity target, int tier) {
		double dx = Practice.corner(2*world.getRandom().nextDouble()-1) + (2*world.getRandom().nextDouble()-1)*Practice.pitchSpread(tier);
		double dy = Practice.corner(2*world.getRandom().nextDouble()-1) + (2*world.getRandom().nextDouble()-1)*Practice.pitchSpread(tier);
		Vec3 across = PracticeActors.forward(target).cross(new Vec3(0,1,0));
		Vec3 goal = PracticeActors.zone(target).add(across.scale(dx*Batting.WIDTH)).add(0,dy*Batting.HEIGHT,0);
		Vec3 start = maid.getEyePosition().add(0,0.18,0).add(right().scale(Baseball.throwsLeft(maid) ? -0.28 : 0.28)).add(forward.scale(0.44));
		BaseballPitchType type = BaseballPitchType.values()[Practice.pitchType(tier,world.getRandom().nextDouble())];
		if (!Practice.release(heldBall(maid),
				() -> BaseballEntity.fire(world,start,goal,type,Practice.pitchSpeed(tier),maid,target),
				slot -> consume(maid,slot))) return;
		if (Math.abs(dx) <= 1 && Math.abs(dy) <= 1 && world.getRandom().nextFloat() < 0.28F)
			MaidSpeech.say(world,maid.blockPosition(),Game.BASEBALL,maid,Line.SERVE,false,null,
					java.util.Collections.singletonList(target.getUUID()));
	}

	private void track(ServerLevel world, EntityMaid maid, int tier) {
		BaseballEntity next = null;
		Practice.Crossing cross = null;
		for (BaseballEntity ball : LoadedArea.entities(world, BaseballEntity.class, maid.getBoundingBox().inflate(26),
				b -> b.intendedFor(maid) && b.flight().velocity.length() > 7)) {
			double distance = ball.position().subtract(maid.position()).dot(forward)-0.54;
			if (distance <= 0 || !maid.hasLineOfSight(ball)) continue;
			Practice.Crossing c = Practice.predict(ball.flight(), new V(-forward.x,0,-forward.z),distance);
			if (c == null || c.ticks > 30 || cross != null && c.ticks >= cross.ticks) continue;
			if (tier == 4) {
				Vec3 at = ball.position().add(c.point.x,c.point.y+0.09,c.point.z).subtract(maid.position());
				if (Math.abs(at.dot(right())-0.72)>Batting.WIDTH+0.25
						|| Math.abs(at.y-1.10)>Batting.HEIGHT+0.13) continue;
			}
			cross = c;
			next = ball;
		}
		if (next == null) {
			bat.aimX *= 0.75F;
			bat.aimY *= 0.75F;
			if (Math.abs(bat.aimX)<0.005) bat.aimX = 0;
			if (Math.abs(bat.aimY)<0.005) bat.aimY = 0;
			return;
		}
		if (tracked != next.getId()) {
			tracked = next.getId();
			vertical = (world.getRandom().nextDouble()*2-1)*Practice.aimError(tier);
			horizontal = (world.getRandom().nextDouble()*2-1)*Practice.aimError(tier);
			delay = (world.getRandom().nextDouble()*2-1)*Practice.timingError(tier);
		}
		Vec3 point = next.position().add(cross.point.x, cross.point.y+0.09, cross.point.z).subtract(maid.position());
		double until = Practice.track(bat,tier,point.dot(right()),point.y,cross.ticks,
				next.advancedThisTick(),horizontal,vertical,delay);
		if (until < 1) swing = world.getGameTime()+until;
	}

	@Override
	protected void stop(ServerLevel world, EntityMaid maid, long time) {
		PracticeActors.clear(maid);
		MaidSportsMovement.idle(maid);
		motion.advance(false,false,false,0);
		stand = null;
		swing = -100;
		tracked = -1;
		bat.aimX = bat.aimY = 0;
	}
}
