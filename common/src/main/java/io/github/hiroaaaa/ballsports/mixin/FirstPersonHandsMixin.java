package io.github.hiroaaaa.ballsports.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper;
import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingRenderer;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsClientAnimator;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
public abstract class FirstPersonHandsMixin {
    // Showcase draws a background before the vanilla method starts, and Hold My Items can
    // replace both arm calls inside it. Choose the owner before either pass submits a mesh.
    @WrapWithCondition(method = "renderItemInHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;submitHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V"))
    private boolean ballsports$renderHands(ItemInHandRenderer renderer, float partial, PoseStack poses,
                                           SubmitNodeCollector collector, LocalPlayer player, int light) {
        if (TableTopDownCamera.isTopDownOrBlending() || SeatSafetyHelper.isModSeatEntity(player.getVehicle())) return false;
        if (player.getMainHandItem().getItem() instanceof BilliardsCueItem
                && BilliardsClientAnimator.shouldHideFirstPersonCue(player)) return false;
        return !VolleyClient.first(player, poses, collector, light)
                && !BattingRenderer.firstStance(player, partial, poses, collector, light);
    }
}
