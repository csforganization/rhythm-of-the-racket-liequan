package io.github.hiroaaaa.ballsports.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Hud.class)
public interface HudAccessor {
	@Invoker("extractCameraOverlays")
	void ballsports$camera(GuiGraphicsExtractor graphics, DeltaTracker ticks);

	@Invoker("extractCrosshair")
	void ballsports$crosshair(GuiGraphicsExtractor graphics, DeltaTracker ticks);

	@Invoker("extractChat")
	void ballsports$chat(GuiGraphicsExtractor graphics, DeltaTracker ticks);

	@Accessor("overlayMessageString")
	Component ballsports$message();

	@Accessor("overlayMessageTime")
	int ballsports$messageTime();

	@Accessor("overlayMessageTime")
	void ballsports$messageTime(int ticks);
}
