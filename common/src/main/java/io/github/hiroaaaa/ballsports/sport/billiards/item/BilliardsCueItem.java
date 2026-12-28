package io.github.hiroaaaa.ballsports.sport.billiards.item;

import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.SnookerTablePartBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import java.util.List;

/**
 * Standard Chinese 8-Ball pool cue item.
 */
public class BilliardsCueItem extends Item {

	public BilliardsCueItem(Properties settings) {
		super(settings);
	}

	public static boolean isCueStack(ItemStack stack) {
		return stack != null && !stack.isEmpty() && stack.getItem() instanceof BilliardsCueItem;
	}

	public static boolean isRestCueStack(ItemStack stack) {
		return stack != null && !stack.isEmpty() && stack.getItem() instanceof BilliardsRestCueItem;
	}

	public static boolean isHoldingCue(LivingEntity entity) {
		return entity != null && isCueStack(entity.getMainHandItem());
	}

	public static boolean isUsingRestCue(LivingEntity entity) {
		return entity != null
				&& (isRestCueStack(entity.getMainHandItem()) || isRestCueStack(entity.getOffhandItem()));
	}

	public boolean isRestCue() {
		return false;
	}

	public double reachBonus() {
		return 0.0;
	}

	public double powerScale() {
		return 1.0;
	}

	public double spinScale() {
		return 1.0;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Player player = context.getPlayer();
		if (player == null || !player.isSecondaryUseActive()) return InteractionResult.PASS;
		BlockPos pos = context.getClickedPos();
		BlockState state = context.getLevel().getBlockState(pos);
		if (state.getBlock() instanceof BilliardsTablePartBlock) {
			pos = BilliardsTablePartBlock.centerPosOf(pos, state);
		} else if (state.getBlock() instanceof SnookerTablePartBlock) {
			pos = SnookerTablePartBlock.centerPosOf(pos, state);
		} else if (!(state.getBlock() instanceof BilliardsTableBlock)) {
			return InteractionResult.PASS;
		}
		return BilliardsTableBlock.handleInteraction(context.getLevel(), pos, player);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
		tooltip.accept(Component.translatable("item.ballsports.billiards_cue.tip1").withStyle(ChatFormatting.AQUA));
		tooltip.accept(Component.translatable("item.ballsports.billiards_cue.tip2").withStyle(ChatFormatting.GRAY));
	}
}
