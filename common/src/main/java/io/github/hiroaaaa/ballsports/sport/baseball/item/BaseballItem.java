package io.github.hiroaaaa.ballsports.sport.baseball.item;

import net.minecraft.world.item.component.TooltipDisplay;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPitchType;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.sounds.SoundSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

public final class BaseballItem extends Item {
	private final Map<Player, BaseballPitchType> pitches = new WeakHashMap<>();

	public BaseballItem(Properties properties) {
		super(properties.stacksTo(16));
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
		tooltip.accept(Component.translatable("baseball.ballsports.controls"));
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) { return 72000; }

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) { return ItemUseAnimation.SPEAR; }

	private BaseballPitchType selected(Player player) {
		return pitches.getOrDefault(player, BaseballPitchType.FASTBALL);
	}

	private void show(Player player, int ticks) {
		BaseballPitchType type = selected(player);
		player.sendOverlayMessage(Component.translatable("baseball.ballsports.charge",
				Component.translatable("baseball.ballsports." + type.name().toLowerCase(Locale.ROOT)),
				Math.round(type.speedAt(ticks) * 3.6)));
	}

	@Override
	public InteractionResult use(Level world, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (player.isShiftKeyDown()) {
			if (!world.isClientSide()) {
				BaseballPitchType[] types = BaseballPitchType.values();
				pitches.put(player, types[(selected(player).ordinal() + 1) % types.length]);
				show(player, 0);
				player.getCooldowns().addCooldown(stack, 8);
			}
			return InteractionResult.SUCCESS;
		}
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public void onUseTick(Level world, LivingEntity user, ItemStack stack, int remaining) {
		if (!world.isClientSide() && user instanceof Player && remaining % 2 == 0) {
			show((Player) user, getUseDuration(stack, user) - remaining);
		}
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level world, LivingEntity user, int remaining) {
		if (world.isClientSide() || !(user instanceof Player)) return false;
		Player player = (Player) user;
		BaseballEntity ball = new BaseballEntity(Baseball.ENTITY, world);
		ball.pitch(player, selected(player), getUseDuration(stack, user) - remaining);
		if (!LoadedArea.loaded(world, ball.getBoundingBox()) || !world.addFreshEntity(ball)) return false;
		player.swing(player.getUsedItemHand(), true);
		world.playSound(null, player.getX(), player.getY(), player.getZ(), Baseball.THROW, SoundSource.PLAYERS, 0.8F, 1);
		if (!player.isCreative()) stack.shrink(1);
		return true;
	}
}
