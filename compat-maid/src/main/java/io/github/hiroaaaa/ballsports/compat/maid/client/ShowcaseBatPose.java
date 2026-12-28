package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.state.EntityMaidRenderState;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.MaidBatPose;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** A render-only overlay on the two hand chains provided by OpenYSM Showcase. */
public final class ShowcaseBatPose {
    public interface Rig {
        List<Bone> rightHandBones();
        List<Bone> leftHandBones();
    }

    public interface Bone {
        String getName();
        float getPivotX();
        float getPivotY();
        float getPivotZ();
        float getRotationX();
        float getRotationY();
        float getRotationZ();
        float getPositionX();
        float getPositionY();
        float getPositionZ();
        float getScaleX();
        float getScaleY();
        float getScaleZ();
        void setRotationX(float x);
        void setRotationY(float y);
        void setRotationZ(float z);
    }

    private final MaidSportsFrame frame;
    private final Map<Bone, Vector3f> saved = new IdentityHashMap<>();
    public Rig rig;

    private ShowcaseBatPose(MaidSportsFrame frame) {
        this.frame = frame;
    }

    public static ShowcaseBatPose forState(LivingEntityRenderState state) {
        if (!(state instanceof EntityMaidRenderState)) return null;
        MaidSportsFrame frame = MaidSportsFrame.of((EntityMaidRenderState) state);
        return frame != null && (frame.bat != null || frame.pitching) ? new ShowcaseBatPose(frame) : null;
    }

    public void apply() {
        if (rig == null) return;
        Arm right = arm(rig.rightHandBones(), "Right");
        Arm left = arm(rig.leftHandBones(), "Left");
        if (right == null || left == null) return;
        if (frame.pitching) {
            right.pitch(frame.pose.rightArmRotX,frame.pose.rightArmRotZ,frame.pose.rightForeArmRotX);
            left.pitch(frame.pose.leftArmRotX,frame.pose.leftArmRotZ,frame.pose.leftForeArmRotX);
            return;
        }
        double length = Math.min(right.length(),left.length());
        if (length < 0.12) return;
        frame.showcase = this;
        frame.externalBatScale = (float) Math.max(0.42, Math.min(1.1,length*1.2));
        if (frame.bat.carrying) return;
        V axis = frame.bat.axis;
        V[] hands = frame.bat.hands(right.start, left.start, length, axis);
        if (hands == null) return;
        V r = right.elbow(hands[0],true), l = left.elbow(hands[1],false);
        if (r == null || l == null) {
            hands = frame.bat.arms(right.start,left.start,right.reach.length(),left.reach.length(),axis);
            if (hands == null) return;
            r = l = null;
        }
        right.pose(hands[0],r);
        left.pose(hands[1],l);
    }

    // A costume can collapse a prop bone between the wrist and the item locator.
    // Read the palm through that branch without enabling its hidden geometry.
    V missingPalm(boolean left) {
        List<Bone> bones = left ? rig.leftHandBones() : rig.rightHandBones();
        Matrix4f model = new Matrix4f();
        boolean wrist = false;
        for (Bone bone : bones) {
            if (bone.getScaleX() == 0 && bone.getScaleY() == 0 && bone.getScaleZ() == 0) {
                if (!wrist) return null;
                continue;
            }
            String name = bone.getName();
            if (name.endsWith("ForeArm") || name.endsWith("LowerArm")) wrist = true;
            float x = bone.getPivotX()/16, y = bone.getPivotY()/16, z = bone.getPivotZ()/16;
            model.translate(-bone.getPositionX()/16,bone.getPositionY()/16,bone.getPositionZ()/16).translate(x,y,z);
            if (bone == bones.get(bones.size()-1)) {
                return model.isFinite() ? new V(model.m30(),model.m31(),-model.m32()) : null;
            }
            model.rotateZYX(bone.getRotationZ(),bone.getRotationY(),bone.getRotationX())
                    .scale(bone.getScaleX(),bone.getScaleY(),bone.getScaleZ()).translate(-x,-y,-z);
        }
        return null;
    }

    private Arm arm(List<Bone> bones, String side) {
        Bone upper = null, lower = null;
        for (Bone bone : bones) {
            if ((side + "Arm").equals(bone.getName()) || (side + "UpperArm").equals(bone.getName())) upper = bone;
            if ((side + "ForeArm").equals(bone.getName()) || (side + "LowerArm").equals(bone.getName())) lower = bone;
        }
        return upper == null ? null : new Arm(upper,lower,bones.get(bones.size()-1));
    }

    private static V pivot(Bone bone) {
        return new V(bone.getPivotX(),bone.getPivotY(),-bone.getPivotZ()).scale(1.0/16);
    }

    private static Vector3f vector(V v) {
        return new Vector3f((float)v.x,(float)v.y,(float)-v.z);
    }

    private final class Arm {
        final Bone upper, lower;
        final V start, reach, segment;

        Arm(Bone upper, Bone lower, Bone palm) {
            this.upper = upper;
            this.lower = lower;
            start = pivot(upper);
            reach = pivot(palm).add(start.scale(-1));
            segment = lower == null ? reach : pivot(lower).add(start.scale(-1));
        }

        double length() { return segment.length() + reach.add(segment.scale(-1)).length(); }

        void pitch(float pitch, float roll, float elbow) {
            rotate(upper,new Quaternionf().rotationZYX(roll,0,-pitch-(lower == null ? 0.4F*elbow : 0)));
            if (lower != null) rotate(lower,new Quaternionf().rotationX(-elbow));
        }

        V elbow(V hand, boolean right) {
            return lower == null ? null : MaidBatPose.elbow(hand,segment.length(),reach.add(segment.scale(-1)).length(),right);
        }

        void pose(V hand, V elbow) {
            if (elbow == null) {
                rotate(upper,new Quaternionf().rotationTo(vector(reach),vector(hand)));
                if (lower != null) rotate(lower,new Quaternionf());
                return;
            }
            Quaternionf shoulder = new Quaternionf().rotationTo(vector(segment), vector(elbow));
            Vector3f forearm = shoulder.transformInverse(vector(hand.add(elbow.scale(-1))));
            rotate(upper,shoulder);
            rotate(lower,new Quaternionf().rotationTo(vector(reach.add(segment.scale(-1))),forearm));
        }
    }

    private void rotate(Bone bone, Quaternionf rotation) {
        saved.put(bone,new Vector3f(bone.getRotationX(),bone.getRotationY(),bone.getRotationZ()));
        set(bone,rotation.getEulerAnglesZYX(new Vector3f()));
    }

    private static void set(Bone bone, Vector3f angles) {
        bone.setRotationX(angles.x);
        bone.setRotationY(angles.y);
        bone.setRotationZ(angles.z);
    }

    public void restore() {
        saved.forEach(ShowcaseBatPose::set);
        frame.showcase = null;
        frame.externalBatScale = 0;
    }
}
