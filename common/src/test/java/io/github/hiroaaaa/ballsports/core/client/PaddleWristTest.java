package io.github.hiroaaaa.ballsports.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.core.util.StrokeType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PaddleWristTest {
    @Test
    void allSwingPhasesMirrorWithoutReversingWinding() {
        Matrix4f mirror = new Matrix4f().scaling(-1, 1, 1);
        for (StrokeType stroke : StrokeType.values()) {
            for (PlayerHand hand : PlayerHand.values()) {
                for (float phase : new float[]{0, .2F, .4F, .6F, .8F, 1}) {
                    BallSportsAnimations.Phases motion =
                            BallSportsAnimations.computePhases(true, phase, false, 0, .8F);
                    PoseStack left = new PoseStack();
                    PoseStack right = new PoseStack();
                    BallSportsAnimations.applyFirstPerson(left, .6, -.3, motion, hand, phase, stroke, true, true);
                    BallSportsAnimations.applyFirstPerson(right, .6, -.3, motion, hand, phase, stroke, true, false);
                    Matrix4f expected = new Matrix4f(mirror).mul(right.last().pose()).mul(mirror);
                    assertTrue(expected.equals(left.last().pose(), .00001F));
                    assertEquals(1F, left.last().pose().determinant(), .00001F);
                }
            }
        }
    }

    @Test
    void thirdPersonPaddleMirrorsForAllStrokesAndTilts() {
        Matrix4f mirror = new Matrix4f().scaling(-1, 1, 1);
        for (StrokeType stroke : StrokeType.values()) {
            for (PlayerHand hand : PlayerHand.values()) {
                for (float phase : new float[]{0, .25F, .5F, .75F, 1}) {
                    BallSportsAnimations.Phases motion =
                            BallSportsAnimations.computePhases(true, phase, false, 0, .8F);
                    PoseStack right = new PoseStack(), left = new PoseStack();
                    BallSportsModelPose.PoseState pose = new BallSportsModelPose.PoseState();
                    pose.active = true;
                    pose.curElbowBend = 62;
                    BallSportsAnimations.applyThirdPersonWrist(right, -.5, .2, phase, hand, stroke, motion, pose, false);
                    pose.paddleLeftHand = true;
                    BallSportsAnimations.applyThirdPersonWrist(left, -.5, .2, phase, hand, stroke, motion, pose, true);
                    Matrix4f expected = new Matrix4f(mirror).mul(right.last().pose()).mul(mirror);
                    assertTrue(expected.equals(left.last().pose(), .00001F));
                }
            }
        }
    }

    @Test
    void badmintonHandleStaysInThePalmThroughoutEachStroke() {
        for (BallSportsClientState.BadmintonMotionType motion : BallSportsClientState.BadmintonMotionType.values()) {
            for (boolean left : new boolean[]{true, false}) {
                BallSportsModelPose.PoseState pose = new BallSportsModelPose.PoseState();
                pose.active = true;
                pose.paddleLeftHand = left;
                pose.curArmPitch = -33;
                pose.curArmYaw = left ? 16 : -16;
                pose.curElbowBend = 58;
                for (int i = 0; i <= 20; i++) {
                    BallSportsAnimations.BadmintonPhases phase =
                            BallSportsAnimations.computeBadmintonPhases(true, i / 20F, false, 0, .95F, motion);
                    PoseStack stack = new PoseStack();
                    BallSportsAnimations.applyBadmintonThirdPerson(stack, phase, motion, pose, left);
                    Matrix4f display = stack.last().pose().translate(0, 2.6F / 16, 1.4F / 16)
                            .rotateX((float) Math.toRadians(68)).scale(.85F).translate(-.5F, -.5F, -.5F);
                    Vector3f handle = display.transformPosition(.5F, 2.6F / 16, .5F, new Vector3f());
                    assertTrue(handle.equals(new Vector3f(0, -2F / 16, 1F / 16), .00001F));
                }
            }
        }
    }
}
