package io.github.hiroaaaa.ballsports.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.hiroaaaa.ballsports.core.client.JointBend;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Map;

/** Intercept only articulated sports models before renderers that batch rigid cubes. */
@Mixin(value = ModelPart.class, priority = 500)
public abstract class ModelPartBendCompatMixin implements JointBend.Access {
    @Shadow public boolean visible;
    @Shadow public boolean skipDraw;
    @Shadow @Final private List<ModelPart.Cube> cubes;
    @Shadow @Final private Map<String, ModelPart> children;
    @Shadow public abstract void translateAndRotate(PoseStack matrices);

    @Unique private JointBend ballsports$joint;

    @Override public JointBend ballsports$getJoint() { return ballsports$joint; }
    @Override public void ballsports$setJoint(JointBend bend) { ballsports$joint = bend; }

    @Inject(method = "loadPose", at = @At("HEAD"))
    private void ballsports$resetJoint(PartPose pose, CallbackInfo ci) {
        if (ballsports$joint == null) return;
        // A first-person arm may reset on its own, without a full PlayerModel.setupAnim pass.
        for (ModelPart child : children.values()) {
            if (((JointBend.Access) (Object) child).ballsports$getJoint() == ballsports$joint) {
                JointBend.bind(child, null);
            }
        }
        ballsports$joint = null;
    }

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
            at = @At("HEAD"), cancellable = true)
    private void ballsports$renderBent(PoseStack matrices, VertexConsumer vertices, int light, int overlay,
                                      int color, CallbackInfo ci) {
        if (!visible || (cubes.isEmpty() && children.isEmpty())) return;
        JointBend joint = ballsports$joint;
        if (joint == null) return;

        matrices.pushPose();
        this.translateAndRotate(matrices);
        if (!skipDraw) {
            for (ModelPart.Cube cube : cubes) {
                if (joint == JointBend.ROOT) cube.compile(matrices.last(), vertices, light, overlay, color);
                else joint.compile(cube, matrices.last(), vertices, light, overlay, color);
            }
        }
        for (ModelPart child : children.values()) child.render(matrices, vertices, light, overlay, color);
        matrices.popPose();
        ci.cancel();
    }
}
