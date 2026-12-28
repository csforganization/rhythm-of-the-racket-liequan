package io.github.hiroaaaa.ballsports.sport.billiards.item;

import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import java.util.List;

/**
 * Mechanical bridge / rest cue item providing extended reach (+0.65m)
 * with rest-cue power and spin modifiers aligned to ShotInput.usingRestCue.
 */
public class BilliardsRestCueItem extends BilliardsCueItem {

	public BilliardsRestCueItem(Properties settings) {
		super(settings);
	}

	@Override
	public boolean isRestCue() {
		return true;
	}

	@Override
	public double reachBonus() {
		return 0.65;
	}

	@Override
	public double powerScale() {
		return 0.92;
	}

	@Override
	public double spinScale() {
		return 0.80;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
		tooltip.accept(Component.translatable("item.ballsports.billiards_rest_cue.tip1").withStyle(ChatFormatting.GOLD));
		tooltip.accept(Component.translatable("item.ballsports.billiards_rest_cue.tip2").withStyle(ChatFormatting.GRAY));
	}
}
