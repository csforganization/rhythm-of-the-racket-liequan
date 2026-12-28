package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.model.bedrock.EntityMaidModel;
import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.state.EntityMaidRenderState;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidBoneAnimHelper;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidSportsFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = EntityMaidModel.class, remap = false)
public abstract class BedrockMaidModelMixin {
    @Inject(method = "setupAnim(Lcom/github/tartaricacid/touhoulittlemaid/client/renderer/entity/state/EntityMaidRenderState;)V",
            at = @At("RETURN"))
    private void ballsports$applyBedrockMaidAnim(EntityMaidRenderState state, CallbackInfo ci) {
        MaidSportsFrame frame = MaidSportsFrame.of(state);
        if (frame != null) MaidBoneAnimHelper.applyToBedrock((EntityMaidModel) (Object) this, frame);
    }
}
