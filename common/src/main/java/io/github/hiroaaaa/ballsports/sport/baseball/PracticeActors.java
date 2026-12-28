package io.github.hiroaaaa.ballsports.sport.baseball;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballHitResult;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Short-lived server poses. Optional actors need no client or task types here. */
public final class PracticeActors {
	public static final Identifier POSE = BallSportsMod.id("practice_pose");
	private static final Map<LivingEntity, PracticeActors> ACTIVE = new WeakHashMap<>();
	private final Batting aim = new Batting();
	private Vec3 forward;
	private double swing = -100;
	private long seen;
	private int lastPitch = -1;
	private boolean hit;

	public static boolean waiting(LivingEntity e) {
		if (!e.isAlive() || !e.getMainHandItem().is(Baseball.BAT)) return false;
		boolean player = e instanceof Player;
		PracticeActors actor = ACTIVE.get(e);
		return Practice.ready(player, player && BattingServer.active((Player) e),
				actor != null && actor.lastPitch < 0 && e.level().getGameTime() - actor.seen <= 2);
	}

	static LivingEntity ready(ServerLevel world, Vec3 plate, Vec3 out, LivingEntity current) {
		LivingEntity best = null;
		double nearest = 4;
		for (LivingEntity e : LoadedArea.entities(world, LivingEntity.class, new AABB(plate, plate).inflate(2), PracticeActors::waiting)) {
			double d = e.distanceToSqr(plate);
			if (d >= 4 || forward(e).dot(out) > -0.5) continue;
			if (e == current) return e;
			if (d < nearest) {
				best = e;
				nearest = d;
			}
		}
		return best;
	}

	public static LivingEntity target(LivingEntity pitcher) {
		return target(pitcher,null);
	}

	public static LivingEntity target(LivingEntity pitcher, UUID owner) {
		LivingEntity best = null;
		double nearest = 24*24;
		Vec3 look = Vec3.directionFromRotation(0, pitcher.getYRot());
		for (LivingEntity e : LoadedArea.entities(pitcher.level(), LivingEntity.class, pitcher.getBoundingBox().inflate(24),
				v -> !v.isSpectator() && v.isAlive() && v.getMainHandItem().is(Baseball.BAT))) {
			double d = pitcher.distanceToSqr(e);
			if (d < 36 || d >= 24*24) continue;
			boolean partner = e.getUUID().equals(owner);
			if (!partner && (d >= nearest || e.position().subtract(pitcher.position()).dot(look) <= 0)) continue;
			if (!waiting(e) || forward(e).dot(pitcher.position().subtract(e.position()).normalize()) < 0.5
					|| !pitcher.hasLineOfSight(e)) continue;
			if (partner) return e;
			best = e;
			nearest = d;
		}
		return best;
	}

	public static Vec3 forward(LivingEntity e) {
		return e instanceof Player ? BattingServer.forward((Player) e) : ACTIVE.get(e).forward;
	}

	public static Vec3 zone(LivingEntity e) {
		Vec3 f = forward(e);
		double offset = e instanceof Player && e.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT
				? -Batting.CENTER : Batting.CENTER;
		return e.position().add(f.scale(Batting.PLATE)).add(f.cross(new Vec3(0,1,0)).scale(offset)).add(0,1.10,0);
	}

	public static void update(LivingEntity actor, Vec3 forward, float x, float y, double swing, int windup) {
		long now = actor.level().getGameTime();
		PracticeActors pose = ACTIVE.computeIfAbsent(actor, key -> new PracticeActors());
		boolean changed = pose.swing != swing || pose.aim.aimX != x || pose.aim.aimY != y || pose.seen+1 != now;
		if (pose.swing != swing) pose.hit = false;
		pose.seen = now;
		pose.forward = forward;
		pose.aim.aimX = x;
		pose.aim.aimY = y;
		pose.swing = swing;
		boolean cue = windup == 1 || windup == Practice.WINDUP || (windup == 0 && pose.lastPitch != 0);
		pose.lastPitch = windup;
		if (!changed && !cue && now % 6 != 0) return;
		BallSportsServices.PLATFORM.sendToTracking(actor, null, POSE, buf -> {
			buf.writeUUID(actor.getUUID());
			buf.writeVarInt(actor.getId());
			buf.writeFloat(actor.yBodyRot);
			buf.writeFloat(x);
			buf.writeFloat(y);
			buf.writeDouble(swing);
			buf.writeFloat((float) (now - swing));
			buf.writeInt(windup);
		});
	}

	public static void clear(LivingEntity actor) {
		PracticeActors pose = ACTIVE.get(actor);
		if (pose == null) return;
		// A neutral pose ends a two-handed grip even if the bat remains equipped.
		if (!actor.isRemoved()) update(actor,pose.forward,0,0,-100,0);
		ACTIVE.remove(actor);
	}

	public static boolean contact(BaseballEntity ball, Vec3 start, Vec3 delta, int step, BaseballPhysics.Flight flight) {
		for (Map.Entry<LivingEntity, PracticeActors> entry : ACTIVE.entrySet()) {
			LivingEntity actor = entry.getKey();
			PracticeActors pose = entry.getValue();
			if (actor == null || pose.hit || actor.level() != ball.level() || !ball.intendedFor(actor) || !waiting(actor)
					|| actor.distanceToSqr(ball) > 9) continue;
			double tick = actor.level().getGameTime() - pose.swing + (double) step/BaseballPhysics.STEPS;
			Vec3 f = pose.forward, right = f.cross(new Vec3(0,1,0));
			Vec3 p = start.subtract(actor.position());
			V a = new V(p.dot(right), p.y, p.dot(f));
			V d = new V(delta.dot(right), delta.y, delta.dot(f));
			Batting.Contact c = pose.aim.sweep(a, a.add(d), tick, 1.0/BaseballPhysics.STEPS);
			if (c == null || !actor.hasLineOfSight(ball)) continue;
			BaseballHitResult result = BaseballPhysics.hit(c.horizontal, c.height, c.timing, flight.velocity.length(),
					flight.spin.x*right.x + flight.spin.z*right.z, flight.spin.y);
			if (result.kind == BaseballHitResult.Kind.SWING_MISS) continue;
			pose.hit = true;
			ball.applyHit(actor, result, f);
			return true;
		}
		return false;
	}
}
