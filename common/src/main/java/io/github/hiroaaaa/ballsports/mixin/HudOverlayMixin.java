package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClient;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public class HudOverlayMixin {
    // Several writers may replace the action bar before the next frame is extracted.
    @Inject(method = "setOverlayMessage", at = @At("TAIL"))
    private void ballsports$rememberPrompt(Component message, boolean animated, CallbackInfo ci) {
        Hud hud = (Hud) (Object) this;
        WhacAMoleClient.onOverlay(message, hud.getGuiTicks(), ((HudAccessor) hud).ballsports$messageTime());
    }
}
