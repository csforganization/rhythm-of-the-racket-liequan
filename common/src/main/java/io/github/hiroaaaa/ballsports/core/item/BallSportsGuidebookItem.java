package io.github.hiroaaaa.ballsports.core.item;

import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 匠魂风格图鉴书：《乒乓图鉴》（Materials and Paddles / Ping Pong Compendium）。
 * 右键打开图文双页精装手册，涵盖物理机制、配方、辅助模式、女仆 AI 与难度、11 分记分牌与双打规则。
 */
public class BallSportsGuidebookItem extends Item {

	private static volatile Runnable clientOpener;

	public BallSportsGuidebookItem(Properties settings) {
		super(settings);
	}

	public static void setClientOpener(Runnable opener) {
		clientOpener = opener;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
		tooltip.accept(Component.translatable("item.ballsports.pingpong_guidebook.tooltip").withStyle(ChatFormatting.GRAY));
		tooltip.accept(Component.translatable("item.ballsports.pingpong_guidebook.hint").withStyle(ChatFormatting.GOLD));
	}

	@Override
	public InteractionResult use(Level world, Player user, InteractionHand hand) {
		ItemStack stack = user.getItemInHand(hand);
		if (world.isClientSide()) {
			Runnable opener = clientOpener;
			if (opener != null) {
				opener.run();
			}
			world.playSound(user, user.getX(), user.getY(), user.getZ(),
					SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.85F, 1.0F);
		}
		return InteractionResult.SUCCESS;
	}
}
