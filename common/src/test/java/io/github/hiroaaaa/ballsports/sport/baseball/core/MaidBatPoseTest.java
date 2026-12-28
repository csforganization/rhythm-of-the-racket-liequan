package io.github.hiroaaaa.ballsports.sport.baseball.core;

import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MaidBatPoseTest {
	@Test
	void articulatedArmsKeepTheirBoneLengthsAndBothPalmsOnTheHandle() {
		// Shoulder offset, upper arm and forearm lengths on both sides, in model pixels.
		double[][] rigs = {{3.3,6.17,6.05,6.17,6.05}, {2.46,6.01,4.97,6.01,4.38},
				{3.4,5.99,5.5,5.99,5.5}, {1.6,2.08,2.06,2.15,2.0}};
		for (double[] rig : rigs) {
			V right = new V(rig[0]/16,1,0), left = new V(-rig[0]/16,1,0);
			double length = Math.min(rig[1]+rig[2],rig[3]+rig[4])/16;
			for (int x=-1;x<=1;x++) for (int y=-1;y<=1;y++) {
				V[] last = new V[2];
				for (int f=0;f<=20*Batting.END;f++) {
					MaidBatPose pose = MaidBatPose.swing(x,y,f/20.0);
					V[] hands = pose.hands(right,left,length,pose.axis);
					assertNotNull(hands);
					V span = right.add(hands[0]).add(left.add(hands[1]).scale(-1));
					assertEquals(Math.min(0.22,0.28*length),span.length(),1e-8);
					assertEquals(1,span.unit().dot(pose.axis),1e-8);
					for (int side=0;side<2;side++) {
						double upper = rig[2*side+1]/16, lower = rig[2*side+2]/16;
						V elbow = MaidBatPose.elbow(hands[side],upper,lower,side==0);
						assertNotNull(elbow);
						assertEquals(upper,elbow.length(),1e-8);
						assertEquals(lower,hands[side].add(elbow.scale(-1)).length(),1e-8);
						if (last[side] != null) assertTrue(elbow.add(last[side].scale(-1)).length()<0.05);
						last[side] = elbow;
					}
				}
			}
		}
	}

	@Test
	void unusableRigsFallBackWithoutInvalidRotations() {
		V right = new V(0.22,0,0), left = right.scale(-1);
		MaidBatPose pose = MaidBatPose.swing(0,0,0);
		assertNull(MaidBatPose.carry().hands(right,left,0.7,pose.axis));
		assertNull(pose.hands(right,left,0.12,pose.axis));
		assertNull(pose.hands(right,left,Double.NaN,pose.axis));
		assertNull(pose.hands(right,left,0.7,BaseballPhysics.ZERO));
		assertNull(pose.hands(left,left,0.7,pose.axis));
		assertNull(MaidBatPose.elbow(BaseballPhysics.ZERO,0.2,0.2,true));
		assertNull(MaidBatPose.elbow(right,0.1,0.1,false));
		assertNull(MaidBatPose.elbow(right,0.5,0.1,true));
		assertNull(MaidBatPose.elbow(right,Double.NaN,0.1,true));
	}

	@Test
	void bothPalmsTrackTheHandleWithoutStretchingTheArms() {
		// Half shoulder width and arm lengths, in model pixels.
		double[][] rigs = {{2.5,Math.hypot(1,7.5),Math.hypot(1,7.5)},
				{3,Math.hypot(1,7.5),Math.hypot(1,7.5)}, {3.25,12.83,12.83}, {1.6,4.02,4.22}};
		for (double[] rig : rigs) {
			V right = new V(rig[0]/16,0,0), left = right.scale(-1);
			for (int x=-1;x<=1;x++) for (int y=-1;y<=1;y++) {
				V last = null;
				for (int frame=0;frame<=300;frame++) {
					MaidBatPose pose = MaidBatPose.swing(x,y,frame/20.0);
					V[] arms = pose.arms(right,left,rig[1]/16,rig[2]/16,pose.axis);
					assertNotNull(arms);
					assertEquals(rig[1]/16,arms[0].length(),1e-8);
					assertEquals(rig[2]/16,arms[1].length(),1e-8);
					V r = right.add(arms[0]), l = left.add(arms[1]);
					V span = r.add(l.scale(-1));
					assertEquals(1,span.unit().dot(pose.axis),1e-8);
					assertTrue(span.length() > 0.08 && span.length() < 0.16);
					V grip = r.add(l).scale(0.5);
					assertTrue(grip.z > 0);
					if (last != null) assertTrue(grip.add(last.scale(-1)).length() < 0.05);
					last = grip;
				}
			}
		}
	}

	@Test
	void completeBatClearsRotatingHeadOnBothRigs() {
		double minimum = Double.POSITIVE_INFINITY;
		int samples = 0;
		for (int rig=0;rig<2;rig++) {
			for (int x=-1;x<=1;x++) for (int y=-1;y<=1;y++) {
				for (int frame=-2;frame<=Batting.END*20;frame++) {
					MaidBatPose pose = frame == -2 ? MaidBatPose.carry() : MaidBatPose.swing(x,y,frame/20.0);
					V wrist = pose.wrist(rig == 0 ? 0.44 : 0.40,rig == 0 ? 0.25 : 0.20);
					for (int yaw=-90;yaw<=90;yaw+=30) for (int pitch=-45;pitch<=45;pitch+=15) {
						double angle = Math.toRadians(yaw), tilt = Math.toRadians(pitch);
						V head = new V(0.25*Math.sin(tilt)*Math.sin(angle),
								1.125+0.25*Math.cos(tilt),0.25*Math.sin(tilt)*Math.cos(angle));
						V grip = pose.safeGrip(wrist,head);
						V base = grip.add(pose.axis.scale(-6*MaidBatPose.SCALE/16));
						V tip = grip.add(pose.axis.scale(24*MaidBatPose.SCALE/16));
						V segment = tip.add(base.scale(-1));
						V relative = head.add(base.scale(-1));
						double t = Math.max(0,Math.min(1,relative.dot(segment)/segment.dot(segment)));
						double clearance = relative.add(segment.scale(-t)).length()-0.46-0.091;
						assertTrue(clearance>0);
						minimum = Math.min(minimum,clearance);
						samples++;
					}
				}
			}
		}
		System.out.printf("Maid bat: %d poses, minimum clearance %.5f blocks%n",samples,minimum);
	}

	@Test
	void batPointsOutwardAndReturnsContinuously() {
		assertTrue(MaidBatPose.carry().axis.y<0);
		assertTrue(MaidBatPose.carry().axis.x>0);
		for (int x=-1;x<=1;x++) for (int y=-1;y<=1;y++) {
			MaidBatPose ready = MaidBatPose.swing(x,y,0);
			assertTrue(ready.axis.x>0 && ready.axis.y>0);
			assertTrue(MaidBatPose.swing(x,y,3).axis.z>0.9);
			assertTrue(MaidBatPose.swing(x,y,7).axis.x<0 && MaidBatPose.swing(x,y,7).axis.y>0);
			V last = ready.axis;
			for (int i=1;i<=300;i++) {
				V next = MaidBatPose.swing(x,y,i/20.0).axis;
				assertTrue(next.dot(last)>0.99);
				last = next;
			}
			assertEquals(1,ready.axis.dot(last),1e-7);
		}
	}
}
