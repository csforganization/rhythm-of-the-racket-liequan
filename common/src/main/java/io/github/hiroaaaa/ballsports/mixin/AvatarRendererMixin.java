package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.client.AvatarFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.PlayerModelType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
    @Unique private PlayerModel ballsports$scratch;

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void ballsports$extract(Avatar avatar, AvatarRenderState state, float partial, CallbackInfo ci) {
        AvatarFrame.Access data = (AvatarFrame.Access) state;
        data.ballsports$setFrame(null);
        if (!(avatar instanceof AbstractClientPlayer)) return;
        if (ballsports$scratch == null) {
            boolean slim = state.skin.model() == PlayerModelType.SLIM;
            ballsports$scratch = new PlayerModel(Minecraft.getInstance().getEntityModels()
                    .bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER), slim);
        }
        data.ballsports$setFrame(AvatarFrame.extract((AbstractClientPlayer) avatar, state, partial, ballsports$scratch));
    }
}
