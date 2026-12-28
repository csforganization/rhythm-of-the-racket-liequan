package io.github.hiroaaaa.ballsports.sport.badminton.item;

import net.minecraft.world.item.component.TooltipDisplay;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.match.MatchBallHelper;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.sport.badminton.entity.ShuttlecockEntity;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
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
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

/**
 * 羽毛球物品形态：右键按住蓄力垂直抛球（准备发球/自由练习），非创造模式正常消耗并由回合结束返还。
 */
public class ShuttlecockItem extends Item {

	public static final int MAX_CHARGE_TICKS = 14;
	private static final double MIN_TOSS_SPEED = 0.22;
	private static final double MAX_TOSS_SPEED = 0.34;

	public ShuttlecockItem(Properties settings) {
		super(settings);
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return 72000;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return ItemUseAnimation.BOW;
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
		// 玩家主手持羽毛球拍 + 副手持羽毛球：发球与捞球均由 BallSportsClient 专属分支接管，绝不进入原版高抛拉弓流程
		if (hand == InteractionHand.OFF_HAND
				&& user.getMainHandItem().getItem() instanceof BadmintonRacketItem) {
			return InteractionResult.PASS;
		}
		if (!world.isClientSide()) {
			BadmintonCourtGeometry.CourtSpec spec = BadmintonCourtGeometry.findCourtSpec(world, user.position());
			Vec3 ref = spec != null ? spec.center : user.position();
			if (!ScoreboardMatchRegistry.checkServeAllowed(user, ref)) {
				return InteractionResult.FAIL;
			}
			io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity board =
					ScoreboardMatchRegistry.findActiveMatchNear(world, ref);
			if (board != null && hasActiveMatchShuttle(world, spec, user.position())) {
				return InteractionResult.FAIL;
			}
		}
		user.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	public static boolean hasLiveRallyShuttleNear(Level world, Vec3 pos) {
		if (world == null || pos == null) {
			return false;
		}
		net.minecraft.world.phys.AABB box = net.minecraft.world.phys.AABB.ofSize(pos, 48.0, 256.0, 48.0);
		return !LoadedArea.entities(world,
				ShuttlecockEntity.class, box,
				s -> s != null && !s.isRemoved() && !s.isReturning() && !s.isPointEnded() && !s.isAwaitingServe()).isEmpty();
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level world, LivingEntity user, int remainingUseTicks) {
		if (world.isClientSide() || stack.isEmpty()) {
			return false;
		}
		BadmintonCourtGeometry.CourtSpec spec = BadmintonCourtGeometry.findCourtSpec(world, user.position());
		Vec3 ref = spec != null ? spec.center : user.position();
		if (user instanceof Player) {
			Player player = (Player) user;
			if (!ScoreboardMatchRegistry.checkServeAllowed(player, ref)) {
				return false;
			}
		}
		io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity board =
				ScoreboardMatchRegistry.findActiveMatchNear(world, ref);
		if (board != null && hasActiveMatchShuttle(world, spec, user.position())) {
			return false;
		}
		boolean isMatchBall = MatchBallHelper.isMatchBall(stack);
		BlockPos matchBoardPos = MatchBallHelper.getBoardPos(stack);
		UUID matchSession = MatchBallHelper.getSessionUuid(stack);
		if (isMatchBall && !MatchBallHelper.isValidHeldMatchBall(world, user, stack)) {
			stack.setCount(0);
			return false;
		}

		int usedTicks = this.getUseDuration(stack, user) - remainingUseTicks;
		double ratio = chargeRatio(usedTicks);
		double tossSpeed = 0.14 + 0.08 * ratio;

		ShuttlecockEntity shuttle = ShuttlecockEntity.tossShortFront(world, user, tossSpeed, 0.13);
		if (isMatchBall && shuttle != null) {
			shuttle.setMatchBallInfo(true, matchBoardPos, matchSession);
		}
		if (isMatchBall || !(user instanceof Player) || !((Player) user).getAbilities().instabuild) {
			stack.shrink(1);
		}
		world.playSound(null, user.getX(), user.getY(), user.getZ(),
				SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS,
				0.45F, (float) (1.20 + 0.20 * ratio));
		return true;
	}

	public static boolean hasActiveMatchShuttle(Level world, BadmintonCourtGeometry.CourtSpec spec, Vec3 fallbackPos) {
		Vec3 center = spec != null ? spec.center : fallbackPos;
		net.minecraft.world.phys.AABB box = net.minecraft.world.phys.AABB.ofSize(center, 64.0, 256.0, 64.0);
		return !LoadedArea.entities(world,
				ShuttlecockEntity.class, box,
				s -> s != null && !s.isRemoved() && !s.isReturning() && !s.isPointEnded()).isEmpty();
	}

	public static double chargeRatio(int usedTicks) {
		return Mth.clamp(usedTicks / (double) MAX_CHARGE_TICKS, 0.15, 1.0);
	}
}
