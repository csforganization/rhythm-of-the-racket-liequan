package io.github.hiroaaaa.ballsports.sport.pingpong.item;

import net.minecraft.world.item.component.TooltipDisplay;
import io.github.hiroaaaa.ballsports.core.match.MatchBallHelper;
import io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

/**
 * 乒乓球物品：右键按住蓄力、松手将球垂直上抛发球，抛球高度随按住时长线性增长并设上限。
 * 使用原版物品使用计时（{@link #getMaxUseTime} + {@link #onStoppedUsing}）实现，不依赖额外库。
 */
public class PingPongBallItem extends Item {

	/** 最短蓄力（tick）：点一下也有这么高 */
	private static final int MIN_CHARGE_TICKS = 3;
	/** 蓄满需要的 tick 数（1.1 秒） */
	private static final int FULL_CHARGE_TICKS = 22;

	/**
	 * 上抛初速度下限 / 上限（格/tick）。
	 *
	 * 【单位换算】峰值高度 ≈ v²/(2g)，0.20~0.32 对应约 0.67~1.71 格高度、滞空 13~21 tick
	 * （0.65~1.05 秒），方便玩家在发球时调整拍形击球。
	 */
	public static final double MIN_TOSS_SPEED = 0.20;
	public static final double MAX_TOSS_SPEED = 0.32;

	public PingPongBallItem(Properties settings) {
		super(settings);
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		// 上限给足，让玩家能一直举着球调整位置
		return 72000;
	}

	/**
	 * 举球蓄力动作：使用原版 {@code UseAction.BOW} 呈现举球准备姿态，松手时触发 {@link #onStoppedUsing} 抛出。
	 */
	@Override
	public net.minecraft.world.item.ItemUseAnimation getUseAnimation(ItemStack stack) {
		return net.minecraft.world.item.ItemUseAnimation.BOW;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
		super.appendHoverText(stack, context, display, tooltip, type);
		MatchBallHelper.appendMatchBallTooltip(stack, tooltip);
	}

	@Override
	public void inventoryTick(ItemStack stack, net.minecraft.server.level.ServerLevel world, Entity entity, net.minecraft.world.entity.EquipmentSlot slot) {
		if (!world.isClientSide() && entity != null && ((entity.tickCount + (slot == null ? 0 : slot.ordinal())) % 10 == 0) && MatchBallHelper.isMatchBall(stack)) {
			MatchBallHelper.tickValidateHeldStack(stack, world, entity);
		}
	}

	@Override
	public InteractionResult use(Level world, Player user, InteractionHand hand) {
		ItemStack stack = user.getItemInHand(hand);
		if (!world.isClientSide() && MatchBallHelper.isMatchBall(stack)) {
			MatchBallHelper.tickValidateHeldStack(stack, world, user);
			if (stack.isEmpty()) {
				return InteractionResult.FAIL;
			}
		}
		if (!world.isClientSide()
				&& !io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.checkServeAllowed(user, user.position())) {
			return InteractionResult.FAIL;
		}
		// 开始蓄力：只举个球在手里，等松手（onStoppedUsing）才真正抛出去
		user.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level world, net.minecraft.world.entity.LivingEntity user, int remainingUseTicks) {
		if (!(user instanceof Player)) {
			return false;
		}
		// 【Java 8 兼容】显式强转代替 instanceof 模式匹配
		Player player = (Player) user;
		int usedTicks = this.getUseDuration(stack, user) - remainingUseTicks;
		double speed = tossSpeedFor(usedTicks);

		if (!world.isClientSide()) {
			boolean isMatchBall = MatchBallHelper.isMatchBall(stack);
			BlockPos matchBoardPos = MatchBallHelper.getBoardPos(stack);
			UUID matchSession = MatchBallHelper.getSessionUuid(stack);
			if (isMatchBall && !MatchBallHelper.isValidHeldMatchBall(world, player, stack)) {
				stack.setCount(0);
				return false;
			}
			if (!io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.checkServeAllowed(player, player.position())) {
				return false;
			}
			PingPongBallEntity ball = PingPongBallEntity.toss(world, player, speed);
			if (isMatchBall && ball != null) {
				ball.setMatchBallInfo(true, matchBoardPos, matchSession);
			}
			world.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS,
					0.45F + 0.25F * (float) chargeRatio(usedTicks),
					1.35F - 0.35F * (float) chargeRatio(usedTicks));

			// 抛出时消耗物品（比赛球/非创造模式），回合结束后球实体会自动飞回物品栏；保留 4 tick 冷却防连发。
			if (isMatchBall || !player.getAbilities().instabuild) {
				stack.shrink(1);
			}
			player.getCooldowns().addCooldown(this.getDefaultInstance(), 4);
		}
		return true;
	}

	/** 按住时长 → 上抛初速度（线性映射并在上下限间夹紧）。 */
	public static double tossSpeedFor(int usedTicks) {
		return Mth.lerp(chargeRatio(usedTicks), MIN_TOSS_SPEED, MAX_TOSS_SPEED);
	}

	/** 蓄力进度 0~1，HUD 用它画进度条。 */
	public static double chargeRatio(int usedTicks) {
		double ratio = (double) (usedTicks - MIN_CHARGE_TICKS) / (FULL_CHARGE_TICKS - MIN_CHARGE_TICKS);
		return Mth.clamp(ratio, 0.0, 1.0);
	}
}
