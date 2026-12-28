package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.github.tartaricacid.touhoulittlemaid.client.model.bedrock.EntityMaidModel;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.molang.util.StringPool;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoBone;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoModel;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.MaidBatPose;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/** Both model families consume one snapshot. Never edit the sampled angles in a render pass. */
public final class MaidBoneAnimHelper {
	private MaidBoneAnimHelper() {
	}

	public static void applyToBedrock(EntityMaidModel model, MaidSportsFrame frame) {
		MaidBatPose held = frame.bat;
		if (held != null && held.carrying) {
			BedrockPart arm = frame.carryLeft ? model.getLeftArm() : model.getRightArm();
			if (arm != null) {
				arm.xRot = arm.getInitRotX() + held.pitch;
				arm.yRot = arm.getInitRotY() + (frame.carryLeft ? -held.rightYaw : held.rightYaw);
				arm.zRot = arm.getInitRotZ();
			}
			return;
		}
		EntityAnimCache.BonePose pose = frame.pose;
		boolean batting = pose != null && pose.hasHeadOverride;
		if (pose == null) {
			return;
		}
		BedrockPart rightArm = model.getRightArm();
		BedrockPart leftArm = model.getLeftArm();
		HashMap<String, BedrockPart> map = model.getModelMap();
		float lift = frame.lift;
		if (lift > 0) {
			BedrockPart leg = frame.throwsLeft ? firstBedrock(map, "legRight", "rightLeg", "RightLeg")
					: firstBedrock(map, "legLeft", "leftLeg", "LeftLeg");
			if (leg != null) leg.xRot = leg.getInitRotX() - lift;
		}
		BedrockPart body = firstBedrock(map, "body", "upperBody", "waist", "torso");
		BedrockPart head = model.getHead();
		if (head == null) {
			head = firstBedrock(map, "head", "Head");
		}

		float rightYaw = pose.rightArmRotY, leftYaw = pose.leftArmRotY;
		if (batting) {
			if (rightArm == null) rightArm = firstBedrock(map, "armRight", "RightArm", "rightArm");
			if (leftArm == null) leftArm = firstBedrock(map, "armLeft", "LeftArm", "leftArm");
			if (isBedrockDescendant(rightArm, body)) rightYaw -= pose.bodyRotY;
			if (isBedrockDescendant(leftArm, body)) leftYaw -= pose.bodyRotY;
			if (body != null) {
				body.xRot = body.getInitRotX();
				body.yRot = body.getInitRotY();
			}
		}

		if (pose.celebrateActive) {
			if (rightArm != null) {
				rightArm.xRot = rightArm.getInitRotX() + pose.rightArmRotX;
				rightArm.yRot = rightArm.getInitRotY() + rightYaw;
				rightArm.zRot = rightArm.getInitRotZ() + pose.rightArmRotZ;
			}
			if (leftArm != null) {
				leftArm.xRot = leftArm.getInitRotX() + pose.leftArmRotX;
				leftArm.yRot = leftArm.getInitRotY() + leftYaw;
				leftArm.zRot = leftArm.getInitRotZ() + pose.leftArmRotZ;
			}
			if (body != null) {
				body.xRot += pose.bodyRotX;
				body.yRot += pose.bodyRotY;
				body.zRot += pose.bodyRotZ;
			}
			return;
		}

		// 挥拍/发球期间同样基于初始静态角权威覆盖，彻底屏蔽原版 walk/attackTime 摆臂冲突
		if (rightArm != null) {
			rightArm.xRot = rightArm.getInitRotX() + pose.rightArmRotX + 0.45F * pose.rightForeArmRotX;
			rightArm.yRot = rightArm.getInitRotY() + rightYaw;
			rightArm.zRot = rightArm.getInitRotZ() + pose.rightArmRotZ;
		}
		if (leftArm != null) {
			leftArm.xRot = leftArm.getInitRotX() + pose.leftArmRotX + 0.35F * pose.leftForeArmRotX;
			leftArm.yRot = leftArm.getInitRotY() + leftYaw;
			leftArm.zRot = leftArm.getInitRotZ() + pose.leftArmRotZ;
		}
		if (body != null) {
			body.xRot += pose.bodyRotX;
			body.yRot += pose.bodyRotY;
			body.zRot += pose.bodyRotZ;
		}
		if (held != null && rightArm != null && leftArm != null && rightArm.getParent() == leftArm.getParent()) {
			V right = new V(-rightArm.x, -rightArm.y, -rightArm.z).scale(1.0 / 16);
			V left = new V(-leftArm.x, -leftArm.y, -leftArm.z).scale(1.0 / 16);
			V r = MaidBatRenderer.palmOffset(model,true);
			V l = MaidBatRenderer.palmOffset(model,false);
			V[] arms = held.arms(right,left,r.length(),l.length(),barrel(held,pose,isBedrockDescendant(rightArm,body)));
			if (arms != null) {
				Vector3f ra = rotation(r,arms[0]), la = rotation(l,arms[1]);
				rightArm.setRotation(ra.x,ra.y,ra.z);
				leftArm.setRotation(la.x,la.y,la.z);
			}
		}
		if (pose.hasHeadOverride && head != null) {
			boolean headChildOfBody = isBedrockDescendant(head, body);
			float rx = headChildOfBody ? (pose.headWorldRotX - pose.bodyRotX) : pose.headWorldRotX;
			float ry = headChildOfBody ? (pose.headWorldRotY - pose.bodyRotY) : pose.headWorldRotY;
			head.xRot = head.getInitRotX() + rx;
			head.yRot = head.getInitRotY() + ry;
		}
	}

	private static V barrel(MaidBatPose bat, EntityAnimCache.BonePose pose, boolean child) {
		if (!child) return bat.axis;
		Vector3f v = vector(bat.axis);
		new Quaternionf().rotationZYX(pose.bodyRotZ,pose.bodyRotY,pose.bodyRotX).transformInverse(v);
		return new V(v.x,v.y,v.z);
	}

	private static Vector3f vector(V v) {
		return new Vector3f((float)v.x,(float)v.y,(float)v.z);
	}

	private static Vector3f rotation(V from, V to) {
		return new Quaternionf().rotationTo(vector(from),vector(to)).getEulerAnglesZYX(new Vector3f());
	}

	/** Restore the exact animation after matrix extraction, even when the maid skips her next animation tick. */
	public static final class BoneChanges implements AutoCloseable {
		private final Map<Vector3f, Vector3f> original = new IdentityHashMap<>();

		private Vector3f edit(Vector3f value) {
			original.computeIfAbsent(value, Vector3f::new);
			return value;
		}

		private Vector3f rotation(AnimatedGeoBone bone) {
			return edit(bone.getRotation());
		}

		@Override
		public void close() {
			original.forEach((target, saved) -> target.set(saved));
		}
	}

	private static void seatMiniFox(AnimatedGeoModel model, float seat, BoneChanges changes) {
		if (Float.isNaN(seat)) return;
		AnimatedGeoBone root = firstGeo(model, "Root"), legs = firstGeo(model, "Leg");
		AnimatedGeoBone left = firstGeo(model, "LeftLeg"), right = firstGeo(model, "RightLeg");
		if (root == null || legs == null || left == null || right == null) return;
		changes.edit(root.getPosition()).y = seat;
		changes.edit(legs.getPosition()).zero();
		changes.rotation(legs).zero();
		changes.rotation(left).set((float) Math.PI / 2, 0, 0);
		changes.rotation(right).set((float) Math.PI / 2, 0, 0);
		AnimatedGeoBone tail = firstGeo(model, "MTail");
		if (tail != null) changes.rotation(tail).x = -0.85F;
	}

	public static void applyToGecko(AnimatedGeoModel model, MaidSportsFrame frame, BoneChanges changes) {
		seatMiniFox(model, frame.seat, changes);
		AnimatedGeoBone right = firstGeo(model, "RightArm", "armRight", "rightArm", "RightUpperArm");
		AnimatedGeoBone left = firstGeo(model, "LeftArm", "armLeft", "leftArm", "LeftUpperArm");
		MaidBatPose held = frame.bat;
		if (held != null) {
			if (!frame.carryLeft) resetGrip(model,changes,right,"RightForeArm","RightHand","RightHandLocator");
			if (!held.carrying || frame.carryLeft) resetGrip(model,changes,left,"LeftForeArm","LeftHand","LeftHandLocator");
		}
		if (held != null && held.carrying) {
			AnimatedGeoBone arm = frame.carryLeft ? left : right;
			if (arm != null) changes.rotation(arm).set(arm.getInitialRotation()).add(-held.pitch, frame.carryLeft ? held.rightYaw : -held.rightYaw, 0);
			return;
		}
		EntityAnimCache.BonePose pose = frame.pose;
		if (pose == null) return;
		AnimatedGeoBone rightFore = firstGeo(model, "RightForeArm", "armRightFore", "RightHand");
		AnimatedGeoBone leftFore = firstGeo(model, "LeftForeArm", "armLeftFore", "LeftHand");
		if (frame.lift > 0) {
			AnimatedGeoBone leg = frame.throwsLeft ? firstGeo(model, "RightLeg", "legRight", "rightLeg", "RightThigh")
					: firstGeo(model, "LeftLeg", "legLeft", "leftLeg", "LeftThigh");
			if (leg != null) changes.rotation(leg).x = leg.getInitialRotation().x + frame.lift;
		}
		AnimatedGeoBone body = firstGeo(model, "UpperBody", "UpBody", "AllBody", "body", "Body");
		float rightYaw = pose.rightArmRotY, leftYaw = pose.leftArmRotY;
		if (pose.hasHeadOverride) {
			if (isGeoDescendant(body, right)) rightYaw -= pose.bodyRotY;
			if (isGeoDescendant(body, left)) leftYaw -= pose.bodyRotY;
			if (body != null) changes.rotation(body).set(body.getInitialRotation());
		}

		// Gecko uses the opposite X/Y rotation signs. Models without elbows fold part of the pitch into the shoulder.
		if (right != null) {
			float pitch = pose.rightArmRotX;
			if (!pose.celebrateActive && rightFore == null) pitch += 0.45F * pose.rightForeArmRotX;
			changes.rotation(right).set(right.getInitialRotation()).add(-pitch, -rightYaw, pose.rightArmRotZ);
		}
		if (rightFore != null) changes.rotation(rightFore).x = rightFore.getInitialRotation().x - pose.rightForeArmRotX;
		if (left != null) {
			float pitch = pose.leftArmRotX;
			if (!pose.celebrateActive && leftFore == null) pitch += 0.35F * pose.leftForeArmRotX;
			changes.rotation(left).set(left.getInitialRotation()).add(-pitch, -leftYaw, pose.leftArmRotZ);
		}
		if (leftFore != null) changes.rotation(leftFore).x = leftFore.getInitialRotation().x - pose.leftForeArmRotX;
		if (body != null) changes.rotation(body).add(-pose.bodyRotX, -pose.bodyRotY, pose.bodyRotZ);
		if (held != null && right != null && left != null) {
			AnimatedGeoBone rh = firstGeo(model,"RightHandLocator","RightHand");
			AnimatedGeoBone lh = firstGeo(model,"LeftHandLocator","LeftHand");
			if (isGeoDescendant(right,rh) && isGeoDescendant(left,lh)) {
				V rs = pivot(right), ls = pivot(left);
				V r = pivot(rh).add(rs.scale(-1)), l = pivot(lh).add(ls.scale(-1));
				V[] arms = held.arms(rs,ls,r.length(),l.length(),barrel(held,pose,isGeoDescendant(body,right)));
				if (arms != null) {
					changes.rotation(right).set(rotation(r,arms[0])).mul(-1,-1,1);
					changes.rotation(left).set(rotation(l,arms[1])).mul(-1,-1,1);
				}
			}
		}
		if (pose.hasHeadOverride) {
			AnimatedGeoBone head = firstGeo(model, "Head", "head");
			if (head == null) return;
			boolean child = isGeoDescendant(body, head);
			Vector3f rotation = changes.rotation(head);
			rotation.x = head.getInitialRotation().x - pose.headWorldRotX + (child ? pose.bodyRotX : 0);
			rotation.y = head.getInitialRotation().y - pose.headWorldRotY + (child ? pose.bodyRotY : 0);
		}
	}

	private static V pivot(AnimatedGeoBone bone) {
		Vector3f point = bone.getPivot();
		return new V(point.x,point.y,-point.z).scale(1.0 / 16);
	}

	private static void resetGrip(AnimatedGeoModel model, BoneChanges changes, AnimatedGeoBone arm, String... names) {
		for (String name : names) {
			AnimatedGeoBone bone = model.boneMap().get(StringPool.getName(name));
			if (isGeoDescendant(arm, bone)) {
				changes.rotation(bone).zero();
				changes.edit(bone.getPosition()).zero();
			}
		}
	}

	private static boolean isBedrockDescendant(BedrockPart node, BedrockPart ancestor) {
		if (node == null || ancestor == null) {
			return false;
		}
		BedrockPart cur = node.getParent();
		int guard = 0;
		while (cur != null && guard++ < 16) {
			if (cur == ancestor) {
				return true;
			}
			cur = cur.getParent();
		}
		return false;
	}

	private static boolean isGeoDescendant(AnimatedGeoBone parent, AnimatedGeoBone target) {
		if (parent == null || target == null) return false;
		int offset = target.geoBone().traverseOrder() - parent.geoBone().traverseOrder();
		return offset > 0 && offset <= parent.geoBone().subTreeSize();
	}

	private static BedrockPart firstBedrock(HashMap<String, BedrockPart> map, String... names) {
		if (map == null) {
			return null;
		}
		for (int i = 0; i < names.length; i++) {
			BedrockPart p = map.get(names[i]);
			if (p != null) {
				return p;
			}
		}
		return null;
	}

	private static AnimatedGeoBone firstGeo(AnimatedGeoModel model, String... names) {
		for (String name : names) {
			AnimatedGeoBone bone = model.boneMap().get(StringPool.getName(name));
			if (bone != null) return bone;
		}
		return null;
	}
}
