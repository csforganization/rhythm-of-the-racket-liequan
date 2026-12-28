package io.github.hiroaaaa.ballsports.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.hiroaaaa.ballsports.client.AvatarFrame;
import io.github.hiroaaaa.ballsports.core.client.JointBend;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sleeves, jackets, hats and pant legs inherit the transform of their parent bone. */
@Mixin(value = PlayerModel.class, priority = 1500)
public abstract class PlayerEntityModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("RETURN"))
    private void ballsports$applyPaddlePose(AvatarRenderState state, CallbackInfo ci) {
        PlayerModel model = (PlayerModel) (Object) this;
        AvatarFrame frame = ((AvatarFrame.Access) state).ballsports$getFrame();
        if (frame != null) frame.apply(model);
    }

    @Inject(method = "translateToHand(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
            at = @At("RETURN"))
    private void ballsports$followElbow(AvatarRenderState state, HumanoidArm arm, PoseStack matrices, CallbackInfo ci) {
        PlayerModel model = (PlayerModel) (Object) this;
        JointBend.hand(arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm, arm, matrices);
    }
}
