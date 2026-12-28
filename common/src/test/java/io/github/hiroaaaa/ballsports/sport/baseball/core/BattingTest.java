package io.github.hiroaaaa.ballsports.sport.baseball.core;

import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BattingTest {
	@Test
	void stanceLocksOnlyBodyAndExitsOnSlotOrUnsafePlayer() {
		Batting b = new Batting();
		assertFalse(b.active);
		b.enter(170, 2);
		assertTrue(b.check(true, 2));
		assertEquals(250, b.bodyLockYaw);
		assertEquals(170, b.head(170));
		assertEquals(190, b.head(-170));
		assertEquals(162, b.head(140));
		assertEquals(336, b.head(-10));
		for (int i = -720; i <= 720; i++) {
			assertTrue(Math.abs(b.head(i) - 250) <= 88);
			assertEquals(250, b.bodyLockYaw);
		}
		assertFalse(b.check(true, 3));
		assertFalse(b.check(true, 2));
		b.enter(0, 2);
		assertFalse(b.check(false, 2));
	}

	@Test
	void movementAcceleratesCoastsAndStopsAtEdges() {
		Batting b = new Batting();
		b.enter(0, 0);
		b.steer(-1, 1);
		float first = b.aimY;
		b.steer(-1, 1);
		assertTrue(b.aimY > 2*first);
		float before = b.aimY;
		b.steer(0, 0);
		assertTrue(b.aimY > before && b.aimY < before + first);
		for (int i = 0; i < 30; i++) b.steer(0, 0);
		float hold = b.aimY;
		b.steer(0, 0);
		assertEquals(hold, b.aimY);
		assertEquals(-hold, b.aimX);
		for (int i = 0; i < 30; i++) b.steer(1, -1);
		assertEquals(1, b.aimX);
		assertEquals(-1, b.aimY);
		assertEquals(0, Batting.limit(Float.NaN));
	}

	private BaseballHitResult cross(double time, double height) {
		Batting b = new Batting();
		V before = Batting.pose(0, 0, time-0.1, 1).sweet.add(new V(0, height, 0.36));
		V after = Batting.pose(0, 0, time+0.1, 1).sweet.add(new V(0, height, -0.36));
		Batting.Contact hit = b.sweep(before, after, time-0.1, 0.2);
		assertNotNull(hit);
		return BaseballPhysics.hit(hit.horizontal, hit.height, hit.timing, 40, 0, 0);
	}

	@Test
	void sweptWindowMapsTimeAndHeight() {
		assertEquals(BaseballHitResult.Kind.HOME_RUN, cross(3, 0.054).kind);
		assertEquals(BaseballHitResult.Kind.GROUNDER, cross(3, -0.05).kind);
		assertTrue(cross(3.9, 0).sprayAngle < 0);
		assertTrue(cross(2.1, 0).sprayAngle > 0);
		Batting b = new Batting();
		V target = Batting.zone(0, 0);
		V start = target.add(new V(0, 0, 0.3));
		V end = target.add(new V(0, 0, -0.3));
		assertNotNull(b.sweep(start, end, 2.9, 0.2));
		assertNull(b.sweep(end, start, 2.9, 0.2));
		assertNull(b.sweep(start, end, 0, 0.2));
		assertNull(b.sweep(start, end, 5, 0.2));
		b.aimY = 1;
		assertNull(b.sweep(start, end, 2.9, 0.2));
	}

	@Test
	void leftHandedStanceMirrorsReachAndContactWithoutReversingAim() {
		Batting left = new Batting();
		left.enter(170, 2, true);
		assertEquals(90, left.bodyLockYaw);
		assertEquals(170, left.forwardYaw());
		assertEquals(178, left.head(-170));
		assertEquals(4, left.head(-25));
		for (int x = -1; x <= 1; x++) {
			left.aimX = x;
			V target = Batting.pose(x, 0, Batting.CONTACT, 1, true).sweet;
			assertEquals(left.zoneCenter() + x * Batting.WIDTH, target.x, 1e-8);
			V start = target.add(new V(0, 0, 0.3));
			V end = target.add(new V(0, 0, -0.3));
			assertNotNull(left.sweep(start, end, 2.9, 0.2));
			assertNull(left.sweep(mirror(start), mirror(end), 2.9, 0.2));
		}
		left.enter(170, 2);
		assertEquals(250, left.bodyLockYaw);
		assertEquals(Batting.CENTER, left.zoneCenter());
	}

	private static V mirror(V v) {
		return new V(-v.x, v.y, v.z);
	}

	@Test
	void elbowsFollowTheCorrectHandThroughoutTheMirroredSwing() {
		for (int i = 0; i <= 2 * Batting.END; i++) {
			for (double blend : new double[] {0, 0.5, 1}) {
				Batting.Pose right = Batting.pose(0.6, -0.4, i / 2.0, blend);
				Batting.Pose left = Batting.pose(-0.6, -0.4, i / 2.0, blend, true);
				assertEquals(-right.turn, left.turn, 1e-8);
				assertEquals(0, mirror(right.sweet).add(left.sweet.scale(-1)).length(), 1e-8);
				for (boolean main : new boolean[] {true, false}) {
					V[] a = right.arm(main, Math.toRadians(Batting.SIDE), blend);
					V[] b = left.arm(!main, Math.toRadians(-Batting.SIDE), blend);
					for (int j = 0; j < a.length; j++) {
						assertEquals(0, mirror(a[j]).add(b[j].scale(-1)).length(), 1e-8);
					}
				}
			}
		}
	}

	@Test
	void guidedSwingUsesTheVisibleCrossingAtEverySpeedFromEitherSide() {
		V toward = new V(0,0,-1);
		for (boolean left : new boolean[]{false,true}) {
			Batting bat = new Batting();
			bat.enter(0,0,left);
			for (int tier=0;tier<4;tier++) for (BaseballPitchType type : BaseballPitchType.values()) {
				for (int x=-1;x<=1;x++) for (int y=-1;y<=1;y++) {
					bat.aimX = x * 0.65F;
					bat.aimY = y * 0.65F;
					V start = new V(left ? -1 : 1,0.72,17.32);
					V goal = Batting.pose(bat.aimX,bat.aimY,Batting.CONTACT,1,left).sweet;
					BaseballPhysics.Flight ball = Practice.aim(goal.add(start.scale(-1)),type,Practice.speed(tier),tier==3);
					Practice.Crossing crossing = Practice.predict(ball,toward,start.z-Batting.PLATE);
					assertNotNull(crossing);
					int contacts = 0;
					for (int i=0;i<(crossing.ticks+1)*BaseballPhysics.STEPS;i++) {
						ball = ball.step();
						V end = start.add(ball.velocity.scale(BaseballPhysics.DT));
						double phase = i/(double)BaseballPhysics.STEPS - crossing.ticks + Batting.CONTACT;
						Batting.Contact hit = bat.plateContact(start,end,phase,1.0/BaseballPhysics.STEPS);
						if (hit != null) {
							contacts++;
							assertEquals(0,hit.horizontal,0.015);
							assertEquals(0,hit.height,0.015);
							assertEquals(0,hit.timing,1e-8);
						}
						start = end;
					}
					assertEquals(1,contacts);
				}
			}
		}
	}

	@Test
	void guidedContactRejectsBadAimWrongDirectionAndOutOfTimeSwings() {
		Batting bat = new Batting();
		V target = Batting.zone(0,0);
		V incoming = target.add(new V(0,0,0.18));
		V past = target.add(new V(0,0,-0.18));
		assertNotNull(bat.plateContact(incoming,target,2.8,0.2));
		assertNull(bat.plateContact(target,past,3,0.2));
		assertNull(bat.plateContact(past,incoming,3,0.2));
		assertNull(bat.plateContact(incoming,past,0.5,0.2));
		assertNull(bat.plateContact(incoming,past,5,0.2));
		assertTrue(bat.plateContact(incoming,past,2,0.2).timing>0);
		assertTrue(bat.plateContact(incoming,past,4,0.2).timing<0);
		bat.aimY = 1;
		assertNull(bat.plateContact(incoming,past,3,0.2));
	}

	@Test
	void bothViewsShareFiniteGripAndElbowsThroughoutSwing() {
		for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) {
			assertEquals(0, Batting.pose(x,y,3,1).sweet.add(Batting.zone(x,y).scale(-1)).length(), 1e-8);
			for (int i = 0; i <= 150; i++) for (int step = 0; step <= 4; step++) {
				double blend = step / 4.0;
				Batting.Pose p = Batting.pose(x,y,i/10.0,blend);
				assertEquals(1, p.axis.length(), 1e-8);
				assertTrue(Double.isFinite(p.turn + p.pivot + p.crouch + p.sweet.length()));
				for (boolean right : new boolean[] {false,true}) {
					V[] arm = p.arm(right, Math.toRadians(80), blend);
					for (V point : arm) assertTrue(Double.isFinite(point.length()));
					if (step == 4) assertEquals(0, arm[2].add(p.hand(right).scale(-1)).length(), 1e-8);
				}
			}
			assertEquals(0, Batting.pose(x,y,15,1).turn, 1e-8);
			assertEquals(0, Batting.pose(x,y,0,1).grip.add(Batting.pose(x,y,15,1).grip.scale(-1)).length(), 1e-8);
		}
	}
}
