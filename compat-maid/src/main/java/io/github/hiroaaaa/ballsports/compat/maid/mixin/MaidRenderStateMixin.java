package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.entity.GeckoMaidEntity;
import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.state.EntityMaidRenderState;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidSportsFrame;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.item.ItemModelResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = EntityMaidRenderState.class, remap = false)
public abstract class MaidRenderStateMixin implements MaidSportsFrame.Access {
    @Unique private MaidSportsFrame ballsports$sports;

    @Override
    public MaidSportsFrame ballsports$getSports() {
        return ballsports$sports;
    }

    @Override
    public void ballsports$setSports(MaidSportsFrame frame) {
        ballsports$sports = frame;
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private static void ballsports$capture(EntityMaid maid, EntityMaidRenderState state, float partial,
                                           BlockModelResolver blocks, ItemModelResolver items,
                                           GeckoMaidEntity<?> gecko, CallbackInfo ci) {
        ((MaidSportsFrame.Access) state).ballsports$setSports(MaidSportsFrame.extract(maid, items, partial));
    }

    // The renderer clears the frame before extraction. Leave the maid's live bubble queue untouched.
    @WrapWithCondition(method = "extractRenderState", require = 0, at = @At(value = "INVOKE",
            target = "Lcom/github/tartaricacid/touhoulittlemaid/client/renderer/entity/state/EntityMaidRenderState;"
                    + "extractChatBubbleState(Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;"
                    + "Lcom/github/tartaricacid/touhoulittlemaid/client/renderer/entity/state/EntityMaidRenderState;F)V"))
    private static boolean ballsports$showBubbles(EntityMaid maid, EntityMaidRenderState state, float partial) {
        return !TableTopDownCamera.isTableCameraActive();
    }

    @Inject(method = "clear", at = @At("HEAD"))
    private void ballsports$clear(CallbackInfo ci) {
        ballsports$sports = null;
    }
}
