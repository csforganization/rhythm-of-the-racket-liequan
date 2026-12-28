package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.hiroaaaa.ballsports.compat.maid.client.ShowcaseBatPose;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The external renderer snapshots the mesh and submits equipment in either order. */
@Pseudo
@Mixin(targets = "org.openysm.showcase.internal.compat.touhoulittlemaid.fabric.client.ShowcaseMaidRenderer", remap = false)
public abstract class ShowcaseMaidRendererMixin {
    private static final String ACTOR = "Lorg/openysm/showcase/internal/compat/touhoulittlemaid/fabric/client/ShowcaseMaidAnimatable;";

    @WrapMethod(method = "submitBody", require = 0)
    private static boolean ballsports$submit(@Coerce Object actor, @Coerce Object look, LivingEntityRenderState state,
            PoseStack poses, SubmitNodeCollector nodes, @Coerce Object rotations, float partial, @Coerce Object access,
            Object renderer, Operation<Boolean> original, @Share("swing") LocalRef<ShowcaseBatPose> swing) {
        ShowcaseBatPose bat = ShowcaseBatPose.forState(state);
        swing.set(bat);
        try {
            return original.call(actor, look, state, poses, nodes, rotations, partial, access, renderer);
        } finally {
            if (bat != null) bat.restore();
        }
    }

    @ModifyExpressionValue(method = "submitBody", require = 0, at = @At(value = "INVOKE",
            target = ACTOR + "getCurrentModel()Lorg/openysm/showcase/geckolib3/geo/animated/AnimatedGeoModel;"))
    @Coerce
    private static Object ballsports$model(@Coerce Object model, @Share("swing") LocalRef<ShowcaseBatPose> swing) {
        if (swing.get() != null && model instanceof ShowcaseBatPose.Rig) swing.get().rig = (ShowcaseBatPose.Rig) model;
        return model;
    }

    @Inject(method = "submitBody", require = 0, at = @At(value = "INVOKE", target = ACTOR + "resetAnimationState()V"))
    private static void ballsports$pose(CallbackInfoReturnable<Boolean> ci, @Share("swing") LocalRef<ShowcaseBatPose> swing) {
        if (swing.get() != null) swing.get().apply();
    }
}

@Pseudo
@Mixin(targets = "org.openysm.showcase.geckolib3.geo.animated.AnimatedGeoModel", remap = false)
abstract class ShowcaseModelMixin implements ShowcaseBatPose.Rig {}

@Pseudo
@Mixin(targets = "org.openysm.showcase.geckolib3.geo.animated.AnimatedGeoBone", remap = false)
abstract class ShowcaseBoneMixin implements ShowcaseBatPose.Bone {}
