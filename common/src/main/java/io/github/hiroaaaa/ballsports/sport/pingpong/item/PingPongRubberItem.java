package io.github.hiroaaaa.ballsports.sport.pingpong.item;

import net.minecraft.world.item.component.TooltipDisplay;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RubberType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import java.util.List;

/**
 * Modular table tennis rubber sheet item used for crafting dual-sided custom paddles.
 */
public class PingPongRubberItem extends Item {

	private final RubberType rubberType;

	public PingPongRubberItem(RubberType rubberType, Properties settings) {
		super(settings);
		this.rubberType = rubberType != null ? rubberType : RubberType.INVERTED;
	}

	public RubberType rubberType() {
		return this.rubberType;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
		tooltip.accept(Component.translatable(this.rubberType.traitKey).withStyle(ChatFormatting.GOLD));
		tooltip.accept(Component.translatable("tooltip.ballsports.rubber.stats",
				Math.round(this.rubberType.speedMul * 100.0),
				Math.round(this.rubberType.spinGenMul * 100.0),
				Math.round(this.rubberType.spinSensitivity * 100.0)).withStyle(ChatFormatting.GRAY));
		if (this.rubberType.spinReverseFactor < -0.15 || this.rubberType.wobbleOut >= 0.015 || this.rubberType.sinkBiasOut >= 0.05) {
			tooltip.accept(Component.translatable("tooltip.ballsports.rubber.weird_stats",
					Math.round(-this.rubberType.spinReverseFactor * 100.0),
					Math.round(this.rubberType.wobbleOut * 1000.0),
					Math.round(this.rubberType.sinkBiasOut * 100.0)).withStyle(ChatFormatting.AQUA));
		}
		tooltip.accept(Component.translatable("tooltip.ballsports.rubber.craft_hint").withStyle(ChatFormatting.DARK_GRAY));
	}
}
