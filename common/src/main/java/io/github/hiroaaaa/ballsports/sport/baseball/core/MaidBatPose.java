package io.github.hiroaaaa.ballsports.sport.baseball.core;

import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;

/** Maid model space in blocks: right, up, forward. The bat wraps around model Y = -1. */
public final class MaidBatPose {
	public static final float SCALE = 0.60F;
	private static final double KNOB = -6*SCALE/16, TIP = 24*SCALE/16;
	// 8-pixel head including hair, bat cross-section diagonal and a visible air gap.
	private static final double CLEARANCE = 0.46 + 0.091 + 0.025;
	public final V axis;
	private final V reach;
	public final float pitch, rightYaw, leftYaw;
	public final boolean carrying;

	private MaidBatPose(double azimuth, double elevation, double lift, double right, double left, V reach) {
		double a = Math.toRadians(azimuth), e = Math.toRadians(elevation);
		axis = new V(Math.sin(a)*Math.cos(e), Math.sin(e), Math.cos(a)*Math.cos(e));
		pitch = (float)Math.toRadians(-lift);
		rightYaw = (float)Math.toRadians(right);
		leftYaw = (float)Math.toRadians(left);
		this.reach = reach;
		carrying = reach == null;
	}

	public static MaidBatPose carry() {
		return new MaidBatPose(54,-29,19,28,0,null);
	}

	public static MaidBatPose swing(double x, double y, double tick) {
		double load = Batting.smooth(tick)*(1-Batting.smooth((tick-1)/2));
		double strike = Batting.smooth((tick-1)/2);
		double finish = Batting.smooth((tick-3)/3);
		double hold = 1-Batting.smooth((tick-8)/7);
		double through = (strike-finish)*hold, follow = finish*hold;
		double ready = 1-through-follow;
		double azimuth = (60+6*x)*ready + 8*load - 67*follow;
		double elevation = (40+7*y)*ready + 7*y*through + 34*follow;
		double lift = 61+9*y + 3*load - 10*through + 5*follow;
		return new MaidBatPose(azimuth,elevation,lift,
				-14+6*x+5*load-18*through-37*follow,48+5*x-13*through-27*follow,
				new V((0.19+0.06*x)*ready + 0.06*load - 0.28*through - 0.24*follow,
						(-0.16+0.11*y)*ready + (-0.43+0.24*y)*through - 0.09*follow,
						0.61 + 0.09*through - 0.06*load));
	}

	/** Shoulder-relative targets for articulated models. Keep the palms on one handle,
	 * shortening the reach of both arms together near full extension. */
	public V[] hands(V right, V left, double length, V barrel) {
		if (carrying || !Double.isFinite(length) || length < 0.12 || right.add(left.scale(-1)).length() < 0.08) return null;
		V half = barrel.unit().scale(Math.min(0.11,0.14*length));
		V lateral = right.add(left.scale(-1)).scale(0.5).add(half.scale(-1));
		V direction = reach.unit();
		double along = Math.abs(lateral.dot(direction));
		double remaining = 0.96*length*length - lateral.dot(lateral);
		if (!(remaining > 0) || half.length() == 0) return null;
		double radius = Math.sqrt(remaining + along*along) - along;
		V aim = direction.scale(Math.min(radius,reach.length()*length));
		return new V[]{aim.add(lateral.scale(-1)), aim.add(lateral)};
	}

	/** Elbow on the intersection of the upper and lower arm spheres. */
	public static V elbow(V hand, double upper, double lower, boolean right) {
		double d = hand.length();
		if (!(d < upper+lower && d > Math.abs(upper-lower))) return null;
		V n = hand.unit(), pole = new V(right ? 0.85 : -0.85,-1,-0.4);
		V bend = pole.add(n.scale(-pole.dot(n))).unit();
		if (bend.length() < 0.99) return null;
		double along = (upper*upper - lower*lower + d*d)/(2*d);
		double height = Math.sqrt(Math.max(0, upper*upper - along*along));
		return n.scale(along).add(bend.scale(height));
	}

	/** Straight-arm fallback for a rig without an explicit hand locator. */
	public V wrist(double length, double shoulder) {
		double reach = -Math.sin(pitch)*length;
		return new V(shoulder+Math.sin(rightYaw)*reach,17.5/16-Math.cos(pitch)*length,Math.cos(rightYaw)*reach);
	}

	/** A rigid arm reaches a sphere around its shoulder. Offset those spheres by
	 * half the grip spacing and pick a point on their intersection in front of the chest.
	 * Return shoulder-to-palm vectors, in the same frame as the shoulders. */
	public V[] arms(V right, V left, double rightLength, double leftLength, V barrel) {
		double span = right.add(left.scale(-1)).length();
		double length = Math.min(rightLength, leftLength);
		if (length < 0.12 || span < 0.08) return null;
		V half = barrel.unit().scale(Math.min(0.076, Math.min(0.24 * span, 0.18 * length)));
		V r = right.add(half.scale(-1)), l = left.add(half);
		V across = r.add(l.scale(-1));
		double distance = across.length();
		if (distance >= rightLength + leftLength || distance <= Math.abs(rightLength - leftLength)) return null;
		V normal = across.scale(1 / distance);
		double along = (leftLength * leftLength - rightLength * rightLength + distance * distance) / (2 * distance);
		double radius = Math.sqrt(Math.max(0, leftLength * leftLength - along * along));
		double lift = Math.min(-pitch, Math.toRadians(length < 0.32 ? 51 : 64));
		V reach = new V(0, -Math.cos(lift), Math.sin(lift));
		V radial = reach.add(normal.scale(-reach.dot(normal))).unit();
		if (radial.length() < 0.99) return null;
		V center = l.add(normal.scale(along)).add(radial.scale(radius));
		return new V[]{center.add(r.scale(-1)), center.add(l.scale(-1))};
	}

	/** Translate along the nearest separating normal only if the actual animated hand needs it. */
	public V safeGrip(V hand, V head) {
		V relative = hand.add(head.scale(-1));
		double along = Math.max(KNOB, Math.min(TIP,-relative.dot(axis)));
		V nearest = relative.add(axis.scale(along));
		double distance = nearest.length();
		if (distance >= CLEARANCE) return hand;
		V normal = distance > 1e-8 ? nearest.scale(1/distance) : axis.cross(BaseballPhysics.UP).unit();
		return hand.add(normal.scale(CLEARANCE-distance));
	}
}
