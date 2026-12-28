package io.github.hiroaaaa.ballsports.sport.pingpong.item;

import net.minecraft.world.item.component.TooltipDisplay;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.BladeType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import java.util.List;

/**
 * Unassembled competitive table tennis blade item (7 iconic real-world models).
 */
public class PingPongBladeItem extends Item {

	private final BladeType bladeType;

	public PingPongBladeItem(BladeType bladeType, Properties settings) {
		super(settings);
		this.bladeType = bladeType != null ? bladeType : BladeType.VISCARIA;
	}

	public BladeType bladeType() {
		return this.bladeType;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
		tooltip.accept(Component.translatable(this.bladeType.passiveKey).withStyle(ChatFormatting.AQUA));
		tooltip.accept(Component.translatable("tooltip.ballsports.blade.stats",
				Math.round(this.bladeType.speedScale * 100.0),
				Math.round(this.bladeType.spinGenScale * 100.0),
				Math.round(this.bladeType.hitRadiusScale * 100.0)).withStyle(ChatFormatting.GRAY));
		tooltip.accept(Component.translatable("tooltip.ballsports.blade.craft_hint").withStyle(ChatFormatting.DARK_GRAY));
	}
}
