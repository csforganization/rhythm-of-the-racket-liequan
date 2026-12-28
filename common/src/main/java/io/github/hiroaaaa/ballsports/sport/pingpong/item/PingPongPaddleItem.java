package io.github.hiroaaaa.ballsports.sport.pingpong.item;


import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 乒乓球拍。
 *
 * 操作：
 * - 左键：挥拍击球（击球力度由按住时长决定，客户端打包发给服务端判定，见 ModNetworking），不改变玩家视角
 * - C 键：切换正手 / 反手（在选项→控制→按键绑定里可改键）
 * - V 键：切换跟球视角
 * - 潜行 + 右键：回收场上的乒乓球，方便重新开始
 *
 * 【注意】球拍<b>只负责击球</b>，普通右键不会自动生成或发射乒乓球；
 * 发球由 {@link PingPongBallItem} 垂直上抛后再行击打，保留手动发球手感。
 */
public class PingPongPaddleItem extends Item {

	/** 默认经典乒乓球拍红胶皮颜色 */
	public static final int DEFAULT_RUBBER_COLOR = 0xC82828;
	/** 定制双面球拍正/反手红胶皮纯正红色 */
	public static final int CUSTOM_RED_RUBBER_COLOR = 0xC82828;
	/** 潜行右键回收球的半径（格） */
	public static final double CLEAR_RADIUS = 16.0;

	public PingPongPaddleItem(Properties settings) {
		super(settings);
	}

	public boolean hasCustomColor(ItemStack stack) {
		return stack != null && !stack.isEmpty() && stack.has(DataComponents.DYED_COLOR);
	}

	public int getColor(ItemStack stack) {
		DyedItemColor dyed = stack.get(DataComponents.DYED_COLOR);
		return dyed != null ? dyed.rgb() : DEFAULT_RUBBER_COLOR;
	}

	public void setColor(ItemStack stack, int rgb) {
		stack.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb & 0xFFFFFF));
	}

	/** 构造指定胶皮颜色的球拍堆叠（创造模式物品栏与球馆装备箱复用）。 */
	public static ItemStack dyedStack(int rgb) {
		ItemStack stack = new ItemStack(ModItems.PINGPONG_PADDLE);
		((PingPongPaddleItem) ModItems.PINGPONG_PADDLE).setColor(stack, rgb);
		return stack;
	}

	@Override
	public InteractionResult use(Level world, Player user, InteractionHand hand) {
		ItemStack stack = user.getItemInHand(hand);

		// 普通右键：什么都不做（球拍不产生球）
		if (!user.isShiftKeyDown()) {
			return InteractionResult.PASS;
		}

		// 潜行右键：若有可击打在场球（正在下蹲搓下旋），不误清场内球；否则回收附近的球
		if (!LoadedArea.entities(world, PingPongBallEntity.class, user.getBoundingBox().inflate(4.2),
				ball -> !ball.isRemoved() && !ball.isReturning() && !ball.isPointEnded()).isEmpty()) {
			return InteractionResult.PASS;
		}
		if (!world.isClientSide()) {
			int removed = clearNearbyBalls(world, user);
			if (removed > 0 && user instanceof ServerPlayer) {
				// 【Java 8 兼容】显式强转代替 instanceof 模式匹配
				ServerPlayer serverPlayer = (ServerPlayer) user;
				serverPlayer.sendOverlayMessage(
						Component.translatable("message.ballsports.cleared", removed).withStyle(ChatFormatting.GRAY));
			}
		}
		return InteractionResult.SUCCESS;
	}

	/** 右键方块时不要触发放置逻辑。 */
	@Override
	public InteractionResult useOn(UseOnContext context) {
		return InteractionResult.PASS;
	}

	private static int clearNearbyBalls(Level world, Player user) {
		AABB area = user.getBoundingBox().inflate(CLEAR_RADIUS);
		List<PingPongBallEntity> balls = LoadedArea.entities(world, PingPongBallEntity.class, area, ball -> true);
		for (PingPongBallEntity ball : balls) {
			ball.discard();
		}
		return balls.size();
	}

	/** 判断物品堆叠是否为玩家乒乓球拍（兼容经典单色拍与双面定制拍）。 */
	public static boolean isPingPongPaddle(ItemStack stack) {
		return stack != null && !stack.isEmpty() && stack.getItem() instanceof PingPongPaddleItem;
	}

	/** 供客户端 HUD / 挥拍判定判断「手里是不是球拍」。 */
	public static boolean isHoldingPaddle(Player player) {
		return player != null && isPingPongPaddle(player.getMainHandItem());
	}

	/**
	 * 手里拿的是不是「任意可击球的球拍」——经典拍与双面定制拍均算（供玩家与车万女仆共用）。
	 *
	 * <p>【用途】手持球拍时<b>禁止破坏方块</b>（见 {@code MinecraftClientMixin#ballsports$blockBreaking}
	 * 与 {@code BallSportsMod} 里注册的 {@code PlayerBlockBreakEvents.BEFORE}）。</p>
	 */
	public static boolean isPaddleStack(ItemStack stack) {
		return isPingPongPaddle(stack);
	}

	/** 主手是否拿着任意球拍（球拍 = 禁止挖方块）。 */
	public static boolean isHoldingAnyPaddle(Player player) {
		return player != null && isPaddleStack(player.getMainHandItem());
	}

	/**
	 * 球拍的击球点（拍面中心）。
	 * 击球点区分正反手且不随视角旋转，而是由球台朝向与玩家站位侧共同决定，
	 * 具体几何计算在 {@link TableGeometry}。
	 */
	public static Vec3 paddlePoint(Player player, PlayerHand hand) {
		return paddlePoint(player, hand, 0.0);
	}

	/**
	 * 带引拍进度的版本：引拍越深，击球点越靠后、越靠下并绕肘画弧，确保命中判定与动作模型对齐。
	 *
	 * @param windUp 引拍进度 0~1（= 蓄力比例）
	 */
	public static Vec3 paddlePoint(Player player, PlayerHand hand, double windUp) {
		Vec3 look = player.getViewVector(1.0F);
		Vec3 outward = TableGeometry.outward(player.level(), player.position());
		boolean inTable = TableGeometry.inTable(player.level(), player.position());
		return TableGeometry.paddlePoint(player.getEyePosition(), look, outward, hand, windUp, inTable);
	}
}
