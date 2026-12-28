package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.client.AvatarFrame;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AvatarRenderState.class)
public abstract class AvatarStateMixin implements AvatarFrame.Access {
    @Unique private AvatarFrame ballsports$frame;
    @Override public AvatarFrame ballsports$getFrame() { return ballsports$frame; }
    @Override public void ballsports$setFrame(AvatarFrame frame) { ballsports$frame = frame; }
}
