package io.github.hiroaaaa.ballsports.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JointBendTest {
    @Test
    void bothWristsFollowTheBatThroughContactAndRecovery() {
        for (boolean leftHanded : new boolean[]{false, true}) {
            for (boolean rightArm : new boolean[]{false, true}) {
                for (int frame = 0; frame <= Batting.END * 4; frame++) {
                    double bodyYaw = Math.toRadians(leftHanded ? -80 : 80);
                    double time = frame / 4.0;
                    Batting.Pose pose = Batting.pose(Math.sin(time), Math.cos(time), time, 1, leftHanded);
                    V[] points = pose.arm(rightArm, bodyYaw, 1);
                    Vector3f shoulder = pixels(points[0]), elbow = pixels(points[1]), grip = pixels(points[2]);
                    JointBend.Arm arm = new JointBend.Arm(shoulder, elbow, grip);
                    Vector3f direction = new Vector3f(elbow).sub(shoulder).normalize();
                    Quaternionf orientation = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), direction);
                    for (float halfOffset : new float[]{.5F, 1F}) {
                        float x = rightArm ? -halfOffset : halfOffset;
                        Vector3f origin = arm.origin(x);
                        Vector3f joint = orientation.transform(new Vector3f(x, 4, 0)).add(origin);
                        Vector3f wrist = arm.hinge(x).rotate(x, 10, 0, new Vector3f());
                        orientation.transform(wrist).add(origin);
                        assertTrue(joint.equals(elbow, .0001F), "elbow at " + time);
                        assertTrue(wrist.equals(grip, .0001F), "grip at " + time + " " + wrist + " != " + grip);
                    }
                }
            }
        }
    }

    private static Vector3f pixels(V point) {
        return new Vector3f((float) -point.x, (float) -point.y, (float) -point.z).mul(16F / .9375F);
    }

    @Test
    void standardAndSlimArmsRotateTheItemAboutTheSameAxisAsTheWrist() {
        for (int side : new int[]{-1, 1}) {
            for (float width : new float[]{3, 4}) {
                float x = (width - 2) * 0.5F * side;
                for (float angle : new float[]{-125, -72, -46, 0}) {
                    JointBend bend = new JointBend(x, 4, angle, 18 * side, false);
                    PoseStack hand = new PoseStack();
                    hand.translate((x - side) / 16, 0, 0);
                    bend.rotateHand(hand, side);
                    Vector3f item = hand.last().pose().transformPosition(side / 16F, 9 / 16F, 0, new Vector3f());
                    Vector3f skin = bend.rotate(x, 9, 0, new Vector3f()).div(16);
                    assertTrue(item.equals(skin, .00001F));
                    if (angle < 0) assertTrue(item.z < 0);
                }
            }
        }
    }

    @Test
    void theTwoHalvesSharePositionsAndUvsOnAllFourEdges() {
        for (boolean mirror : new boolean[]{true, false}) {
            for (float pad : new float[]{0, .25F, 1}) {
                ModelPart.Cube skin = new ModelPart.Cube(40, 16, -3, -2, -2, 4, 12, 4, pad, pad, pad,
                        mirror, 64, 64, EnumSet.allOf(Direction.class));
                JointBend bend = new JointBend(-1, 4, -88, 12, false);
                List<Object[]> vertices = new ArrayList<>();
                VertexConsumer target = (VertexConsumer) Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[]{VertexConsumer.class}, (proxy, method, args) -> {
                            assertEquals("addVertex", method.getName());
                            vertices.add(args);
                            return null;
                        });
                bend.compile(skin, new PoseStack().last(), target, 156, 234, 56);
                assertEquals(40, vertices.size());
                int index = 0;
                for (ModelPart.Polygon face : skin.polygons) {
                    if (Math.abs(face.normal().y()) < .01F) {
                        for (int field = 0; field < 6; field++) {
                            assertEquals(vertices.get(index + 1)[field], vertices.get(index + 4)[field]);
                            assertEquals(vertices.get(index + 2)[field], vertices.get(index + 7)[field]);
                        }
                        index += 8;
                    } else {
                        index += 4;
                    }
                }
                for (Object[] vertex : vertices) {
                    assertEquals(56, vertex[3]);
                    assertEquals(234, vertex[6]);
                    assertEquals(156, vertex[7]);
                    Vector3f normal = new Vector3f((float) vertex[8], (float) vertex[9], (float) vertex[10]);
                    assertEquals(1, normal.length(), .00001);
                }
            }
        }
    }
}
