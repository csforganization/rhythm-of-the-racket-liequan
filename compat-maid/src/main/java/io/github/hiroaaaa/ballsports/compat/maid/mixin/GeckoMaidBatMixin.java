package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.gecko.layer.GeckoLayerMaidHeld;
import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.gecko.GeckoMaidRenderData;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.state.EntityMaidRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidBatRenderer;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidSportsFrame;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GeckoLayerMaidHeld.class, remap = false)
public abstract class GeckoMaidBatMixin {
    @Inject(method = "submit(Lnet/minecraft/client/renderer/SubmitNodeCollector;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/github/tartaricacid/touhoulittlemaid/client/renderer/entity/state/EntityMaidRenderState;Lcom/github/tartaricacid/touhoulittlemaid/client/renderer/entity/gecko/GeckoMaidRenderData;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"))
    private void ballsports$bat(SubmitNodeCollector nodes, PoseStack poses, EntityMaidRenderState state,
                                GeckoMaidRenderData data, CameraRenderState camera, CallbackInfo ci) {
        MaidSportsFrame frame = MaidSportsFrame.of(state);
        if (frame != null && (frame.rendersBat(state, state.rightHandItemState) || frame.rendersBat(state, state.leftHandItemState))) {
            MaidBatRenderer.gecko(state, data, poses, nodes);
        }
    }

    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void ballsports$hide(EntityMaidRenderState state, ItemStackRenderState item,
                                 PoseStack poses, SubmitNodeCollector nodes, CallbackInfo ci) {
        MaidSportsFrame frame = MaidSportsFrame.of(state);
        if (frame == null) return;
        HumanoidArm arm = item == state.rightHandItemState ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
        if (frame.rendersBat(state, item)) {
            ci.cancel();
        } else if (frame.hidden(arm)) {
            ci.cancel();
        }
    }

    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void ballsports$wrist(EntityMaidRenderState state, ItemStackRenderState item,
                                 PoseStack poses, SubmitNodeCollector nodes, CallbackInfo ci) {
        MaidSportsFrame frame = MaidSportsFrame.of(state);
        if (frame == null) return;
        HumanoidArm arm = item == state.rightHandItemState ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
        frame.transform(arm, poses);
    }
}
