package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.layer.LayerMaidHeldItem;
import com.github.tartaricacid.touhoulittlemaid.client.model.bedrock.EntityMaidModel;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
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

@Mixin(value = LayerMaidHeldItem.class, remap = false)
public abstract class BedrockMaidBatMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void ballsports$hide(EntityMaidRenderState state, ItemStackRenderState item,
                                 HumanoidArm arm, PoseStack poses, SubmitNodeCollector nodes, CallbackInfo ci) {
        MaidSportsFrame frame = MaidSportsFrame.of(state);
        if (frame == null) return;
        if (frame.rendersBat(state, item)) {
            EntityMaidModel model = (EntityMaidModel) ((RenderLayer<?, ?>) (Object) this).getParentModel();
            MaidBatRenderer.bedrock(state, model, poses, nodes);
            ci.cancel();
        } else if (frame.hidden(arm)) {
            ci.cancel();
        }
    }

    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void ballsports$wrist(EntityMaidRenderState state, ItemStackRenderState item,
                                 HumanoidArm arm, PoseStack poses, SubmitNodeCollector nodes, CallbackInfo ci) {
        MaidSportsFrame frame = MaidSportsFrame.of(state);
        if (frame == null) return;
        frame.transform(arm, poses);
    }
}
