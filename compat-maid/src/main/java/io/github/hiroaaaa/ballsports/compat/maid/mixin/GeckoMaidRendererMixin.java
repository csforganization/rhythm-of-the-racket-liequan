package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.state.EntityMaidRenderState;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.AnimatableEntity;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.GeckoRenderData;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.RenderContext;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoModel;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidBoneAnimHelper;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidSportsFrame;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = AnimatableEntity.class, remap = false)
public abstract class GeckoMaidRendererMixin {
    @Unique private boolean ballsports$refreshCachedPose;

    @WrapMethod(method = "extractRenderData")
    private void ballsports$applyGeckoMaidAnim(EntityRenderState state, RenderContext context, GeckoRenderData data,
                                               boolean ticked, Operation<Void> original) {
        MaidSportsFrame frame = state instanceof EntityMaidRenderState ? MaidSportsFrame.of((EntityMaidRenderState) state) : null;
        AnimatedGeoModel model = ((AnimatableEntity<?>) (Object) this).getLoadedGeoModel();
        boolean apply = model != null && frame != null && frame.hasBonePose();
        // The immutable context reuses its previous matrices on throttled ticks. Rebuild once when a pose ends.
        if (context.immutable()) {
            ticked |= ballsports$refreshCachedPose;
            ballsports$refreshCachedPose = apply;
        }
        if (!apply) {
            original.call(state, context, data, ticked);
            return;
        }
        try (MaidBoneAnimHelper.BoneChanges changes = new MaidBoneAnimHelper.BoneChanges()) {
            MaidBoneAnimHelper.applyToGecko(model, frame, changes);
            original.call(state, context, data, true);
        }
    }
}
