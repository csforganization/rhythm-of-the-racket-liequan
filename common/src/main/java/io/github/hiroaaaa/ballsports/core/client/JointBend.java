package io.github.hiroaaaa.ballsports.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.hiroaaaa.ballsports.mixin.ModelPartAccessor;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A hinge in the part's local pixel coordinates. The model's cubes and UVs remain immutable. */
public final class JointBend {
    public interface Access {
        JointBend ballsports$getJoint();
        void ballsports$setJoint(JointBend bend);
    }

    // Visit children individually if another renderer would otherwise batch the whole player as rigid.
    public static final JointBend ROOT = new JointBend(0, 0, 0, 0, false);
    private final float x, y, axisX, axisZ, slope, lengthScale;
    private final Quaternionf rotation;
    private final boolean upper;

    JointBend(float x, float y, float degrees, float axisDegrees, boolean upper) {
        this(x, y, degrees, axisDegrees, upper, 1.0F);
    }

    private JointBend(float x, float y, float degrees, float axisDegrees, boolean upper, float lengthScale) {
        this.lengthScale = lengthScale;
        this.x = x;
        this.y = y;
        this.upper = upper;
        float axis = (float) -Math.toRadians(axisDegrees);
        axisX = (float) Math.cos(axis);
        axisZ = (float) Math.sin(axis);
        float angle = (float) Math.toRadians(degrees);
        rotation = new Quaternionf().rotationAxis(angle, axisX, 0, axisZ);
        // Intersection of the two side planes. Limit the extension on thick armour at full flexion.
        slope = Math.max(-1.3F, Math.min(1.3F, (float) Math.tan(angle * 0.5)));
    }

    public static void bindArm(ModelPart arm, ModelPart sleeve, float degrees, float axisDegrees) {
        if (Math.abs(degrees) < 0.05F) return;
        ModelPart.Cube skin = skin(arm);
        if (skin == null) return;
        JointBend hinge = new JointBend((skin.minX + skin.maxX) * 0.5F, 4, degrees, axisDegrees, false);
        bind(arm, hinge);
        bind(sleeve, hinge);
    }

    private static ModelPart.Cube skin(ModelPart part) {
        java.util.List<ModelPart.Cube> cubes = ((ModelPartAccessor) (Object) part).ballsports$getCuboids();
        return cubes.isEmpty() ? null : cubes.get(0);
    }

    /** Solve the shoulder transform once per swing frame. Positions are in model pixels. */
    public static final class Arm {
        private final Vector3f elbow, angles;
        private final Quaternionf shoulder;
        private final float bend, axis, length;

        public Arm(Vector3f start, Vector3f middle, Vector3f end) {
            elbow = new Vector3f(middle);
            Vector3f upper = new Vector3f(middle).sub(start);
            Vector3f lower = new Vector3f(end).sub(middle);
            length = upper.length() / 6;
            shoulder = new Quaternionf().rotationTo(0, 1, 0, upper.x, upper.y, upper.z);
            angles = shoulder.getEulerAnglesZYX(new Vector3f());
            // In shoulder space the upper arm points down +Y. Express the elbow axis in the XZ plane.
            shoulder.transformInverse(lower.normalize());
            axis = (float) Math.toDegrees(Math.atan2(lower.x, lower.z));
            bend = (float) Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, lower.y))));
        }

        public void apply(ModelPart arm, ModelPart sleeve) {
            ModelPart.Cube skin = skin(arm);
            if (skin == null) return;
            float x = (skin.minX + skin.maxX) * 0.5F;
            Vector3f origin = origin(x);
            arm.setPos(origin.x, origin.y, origin.z);
            arm.setRotation(angles.x, angles.y, angles.z);
            JointBend joint = hinge(x);
            bind(arm, joint);
            bind(sleeve, joint);
        }

        Vector3f origin(float x) {
            return shoulder.transform(new Vector3f(-x, -4, 0)).add(elbow);
        }

        JointBend hinge(float x) {
            return new JointBend(x, 4, bend, axis, false, length);
        }
    }

    public static void bind(ModelPart part, JointBend bend) {
        ((Access) (Object) part).ballsports$setJoint(bend);
    }

    public static void hand(ModelPart part, HumanoidArm arm, PoseStack stack) {
        JointBend joint = ((Access) (Object) part).ballsports$getJoint();
        if (joint != null && joint != ROOT) {
            // PlayerModel has already shifted slim arms by half a pixel.
            joint.rotateHand(stack, arm == HumanoidArm.RIGHT ? -1.0F : 1.0F);
        }
    }

    void rotateHand(PoseStack stack, float handX) {
        stack.translate(handX / 16, y / 16, 0);
        stack.mulPose(rotation);
        stack.translate(-handX / 16, -y / 16, 0);
    }

    Vector3f rotate(float px, float py, float pz, Vector3f out) {
        return rotation.transform(out.set(px - x, (py - y) * lengthScale, pz)).add(x, y, 0);
    }

    private boolean rotates(float py) {
        return upper ? py < y : py > y;
    }

    public void compile(ModelPart.Cube cube, PoseStack.Pose pose, VertexConsumer buffer,
                        int light, int overlay, int color) {
        Vector3f normal = new Vector3f(), point = new Vector3f();
        for (ModelPart.Polygon polygon : cube.polygons) {
            ModelPart.Vertex[] v = polygon.vertices();
            // Start on a vertical edge, preserving the winding even for mirrored skin faces.
            int start = v[0].y() == v[1].y() ? 1 : 0;
            ModelPart.Vertex a = v[start], b = v[start + 1], c = v[start + 2], d = v[(start + 3) & 3];
            boolean cut = Math.min(a.y(), b.y()) < y && Math.max(a.y(), b.y()) > y;
            int count = cut ? 2 : 1;
            for (int half = 0; half < count; half++) {
                boolean moving = rotates(cut ? (half == 0 ? a.y() : b.y()) : (a.y() + b.y()) * 0.5F);
                normal.set(polygon.normal());
                if (moving) rotation.transform(normal);
                pose.transformNormal(normal, normal);
                for (int i = 0; i < 4; i++) {
                    ModelPart.Vertex p = v[(start + i) & 3];
                    float u = p.u(), texV = p.v();
                    if (cut && ((i == 1 || i == 2) == (half == 0))) {
                        ModelPart.Vertex from = i < 2 ? a : d;
                        ModelPart.Vertex to = i < 2 ? b : c;
                        float t = (y - from.y()) / (to.y() - from.y());
                        u = from.u() + t * (to.u() - from.u());
                        texV = from.v() + t * (to.v() - from.v());
                        // The same ring of vertices is shared by both halves, including at the sleeve seam.
                        float depth = axisX * from.z() - axisZ * (from.x() - x);
                        point.set(from.x(), y - slope * depth, from.z());
                    } else if (moving) {
                        rotate(p.x(), p.y(), p.z(), point);
                    } else {
                        point.set(p.x(), y + (p.y() - y) * lengthScale, p.z());
                    }
                    pose.pose().transformPosition(point.mul(1.0F / 16.0F));
                    buffer.addVertex(point.x, point.y, point.z, color, u, texV, overlay, light,
                            normal.x, normal.y, normal.z);
                }
            }
        }
    }
}
