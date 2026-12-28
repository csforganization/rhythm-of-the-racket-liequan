package io.github.hiroaaaa.ballsports.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.hiroaaaa.ballsports.client.AvatarFrame;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
public abstract class BaseballHeldItemMixin {
    @Unique private static AvatarFrame.Hand ballsports$hand(ArmedEntityRenderState state, HumanoidArm arm) {
        if (!(state instanceof AvatarFrame.Access)) return null;
        AvatarFrame frame = ((AvatarFrame.Access) state).ballsports$getFrame();
        return frame == null ? null : frame.hand(arm);
    }

    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void ballsports$bat(ArmedEntityRenderState state, ItemStackRenderState renderState, ItemStack stack,
                                HumanoidArm arm, PoseStack matrices, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        AvatarFrame.Hand hand = ballsports$hand(state, arm);
        if (hand != null && hand.replace(matrices, collector)) ci.cancel();
    }

    @Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void ballsports$wrist(ArmedEntityRenderState state, ItemStackRenderState renderState, ItemStack stack,
                                  HumanoidArm arm, PoseStack matrices, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        AvatarFrame.Hand hand = ballsports$hand(state, arm);
        if (hand != null) hand.transform(matrices);
    }
}
