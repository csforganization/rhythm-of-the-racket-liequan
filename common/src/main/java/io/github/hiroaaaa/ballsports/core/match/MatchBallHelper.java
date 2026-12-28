package io.github.hiroaaaa.ballsports.core.match;

import net.minecraft.core.UUIDUtil;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

/**
 * 比赛专用临时球统一标记、校验与回收工具（Java 8 兼容）。
 *
 * <p>核心红线：只识别并清理带有 {@link #TAG_MATCH_BALL} = true 的比赛专用球，
 * 绝不触碰或干扰玩家自己合成/携带的普通羽毛球与乒乓球。</p>
 */
public final class MatchBallHelper {

	public static final String TAG_MATCH_BALL = "ballsports_match_ball";
	public static final String TAG_MATCH_POS = "ballsports_match_pos";
	public static final String TAG_MATCH_SESSION = "ballsports_match_session";

	private MatchBallHelper() {
	}

	public static boolean isBallItem(ItemStack stack) {
		return !stack.isEmpty() && (stack.is(ModItems.VOLLEYBALL) || stack.is(ModItems.SHUTTLECOCK) || stack.is(ModItems.PINGPONG_BALL));
	}

	public static boolean isMatchBall(ItemStack stack) {
		if (!isBallItem(stack)) {
			return false;
		}
		CustomData comp = stack.get(DataComponents.CUSTOM_DATA);
		if (comp == null || comp.isEmpty()) {
			return false;
		}
		return comp.copyTag().getBooleanOr(TAG_MATCH_BALL, false);
	}

	public static BlockPos getBoardPos(ItemStack stack) {
		if (!isMatchBall(stack)) {
			return null;
		}
		CustomData comp = stack.get(DataComponents.CUSTOM_DATA);
		if (comp == null || comp.isEmpty()) {
			return null;
		}
		CompoundTag nbt = comp.copyTag();
		if (nbt.getLong(TAG_MATCH_POS).isPresent()) {
			return BlockPos.of(nbt.getLongOr(TAG_MATCH_POS, 0L));
		}
		return nbt.read(TAG_MATCH_POS, BlockPos.CODEC).orElse(null);
	}

	public static UUID getSessionUuid(ItemStack stack) {
		if (!isMatchBall(stack)) {
			return null;
		}
		CustomData comp = stack.get(DataComponents.CUSTOM_DATA);
		if (comp == null || comp.isEmpty()) {
			return null;
		}
		CompoundTag nbt = comp.copyTag();
		if (!nbt.read(TAG_MATCH_SESSION, UUIDUtil.CODEC).isPresent()) {
			return null;
		}
		return nbt.read(TAG_MATCH_SESSION, UUIDUtil.CODEC).orElse(null);
	}

	public static ItemStack createMatchBall(Item item, int count, BlockPos boardPos, UUID sessionUuid) {
		ItemStack stack = new ItemStack(item, Math.max(1, count));
		CustomData.update(DataComponents.CUSTOM_DATA, stack, nbt -> {
			nbt.putBoolean(TAG_MATCH_BALL, true);
			if (boardPos != null) {
				nbt.putLong(TAG_MATCH_POS, boardPos.asLong());
			}
			if (sessionUuid != null) {
				nbt.store(TAG_MATCH_SESSION, UUIDUtil.CODEC, sessionUuid);
			}
		});
		return stack;
	}

	public static boolean matchesSession(ItemStack stack, BlockPos boardPos, UUID sessionUuid) {
		if (!isMatchBall(stack)) {
			return false;
		}
		if (boardPos != null) {
			BlockPos p = getBoardPos(stack);
			if (!boardPos.equals(p)) {
				return false;
			}
		}
		if (sessionUuid != null) {
			UUID s = getSessionUuid(stack);
			if (!sessionUuid.equals(s)) {
				return false;
			}
		}
		return true;
	}

	public static void appendMatchBallTooltip(ItemStack stack, java.util.function.Consumer<Component> tooltip) {
		if (tooltip != null && isMatchBall(stack)) {
			tooltip.accept(Component.translatable("tooltip.ballsports.match_ball").withStyle(ChatFormatting.GOLD));
		}
	}

	/**
	 * 校验物品栏/指针上的比赛专用球是否仍归属于一场已加载且处于进行中/间歇状态的同场次有效比赛。
	 */
	public static boolean isValidHeldMatchBall(Level world, Entity holder, ItemStack stack) {
		if (!(world instanceof ServerLevel) || !isMatchBall(stack) || !(holder instanceof LivingEntity)) {
			return false;
		}
		LivingEntity living = (LivingEntity) holder;
		if (!living.isAlive()) {
			return false;
		}
		BlockPos boardPos = getBoardPos(stack);
		UUID sessionUuid = getSessionUuid(stack);
		if (boardPos == null || sessionUuid == null) {
			return false;
		}
		ScoreboardBlockEntity board = ScoreboardMatchRegistry.getLoadedActiveBoard(world, boardPos, sessionUuid);
		if (board == null || !board.isParticipant(living.getUUID())) {
			return false;
		}
		if (board.isVolley()) return stack.is(ModItems.VOLLEYBALL) && living.getUUID().equals(board.getCurrentServerUuid());
		if (board.isBadmintonMode()) {
			return stack.is(ModItems.SHUTTLECOCK);
		}
		return stack.is(ModItems.PINGPONG_BALL);
	}

	/**
	 * 校验并即时销毁持有者手中失效的比赛专用球（绝对忽略普通球）。
	 */
	public static void tickValidateHeldStack(ItemStack stack, Level world, Entity entity) {
		if (world == null || world.isClientSide() || !isMatchBall(stack)) {
			return;
		}
		if (!isValidHeldMatchBall(world, entity, stack)) {
			stack.setCount(0);
		}
	}

	public static int countPlayerMatchBalls(Player player, BlockPos boardPos, UUID sessionUuid) {
		if (player == null) {
			return 0;
		}
		int total = 0;
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (matchesSession(s, boardPos, sessionUuid)) {
				total += s.getCount();
			}
		}
		if (player.containerMenu != null) {
			ItemStack cursor = player.containerMenu.getCarried();
			if (matchesSession(cursor, boardPos, sessionUuid)) {
				total += cursor.getCount();
			}
		}
		if (player.inventoryMenu != null && player.inventoryMenu != player.containerMenu) {
			ItemStack cursor = player.inventoryMenu.getCarried();
			if (matchesSession(cursor, boardPos, sessionUuid)) {
				total += cursor.getCount();
			}
		}
		return total;
	}

	/**
	 * 清理玩家身上的比赛专用球（主背包、快捷栏、护甲、副手以及鼠标指针抓着的槽位），同步客户端防止残影。
	 *
	 * @param maxKeep 允许保留的最大同场有效球数（非本场回收传 0；维持单球发球上限传 1）
	 * @return 清除掉的总颗数
	 */
	public static int reclaimPlayerMatchBalls(ServerPlayer player,
											  BlockPos filterBoardPos, UUID filterSessionUuid,
											  boolean removeOnlyInvalid, int maxKeep) {
		if (player == null) {
			return 0;
		}
		int removed = 0;
		int kept = 0;
		boolean changed = false;

		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (!shouldCleanStack(player.level(), player, s, filterBoardPos, filterSessionUuid, removeOnlyInvalid)) {
				continue;
			}
			if (maxKeep > 0 && kept < maxKeep) {
				int allow = Math.min(maxKeep - kept, s.getCount());
				if (s.getCount() > allow) {
					removed += s.getCount() - allow;
					s.setCount(allow);
					changed = true;
				}
				kept += allow;
			} else {
				removed += s.getCount();
				inv.setItem(i, ItemStack.EMPTY);
				changed = true;
			}
		}

		if (player.containerMenu != null) {
			ItemStack cursor = player.containerMenu.getCarried();
			if (shouldCleanStack(player.level(), player, cursor, filterBoardPos, filterSessionUuid, removeOnlyInvalid)) {
				if (maxKeep > 0 && kept < maxKeep) {
					int allow = Math.min(maxKeep - kept, cursor.getCount());
					if (cursor.getCount() > allow) {
						removed += cursor.getCount() - allow;
						cursor.setCount(allow);
						changed = true;
					}
					kept += allow;
				} else {
					removed += cursor.getCount();
					player.containerMenu.setCarried(ItemStack.EMPTY);
					changed = true;
				}
			}
		}

		if (player.inventoryMenu != null && player.inventoryMenu != player.containerMenu) {
			ItemStack cursor = player.inventoryMenu.getCarried();
			if (shouldCleanStack(player.level(), player, cursor, filterBoardPos, filterSessionUuid, removeOnlyInvalid)) {
				removed += cursor.getCount();
				player.inventoryMenu.setCarried(ItemStack.EMPTY);
				changed = true;
			}
		}

		if (changed) {
			inv.setChanged();
			player.inventoryMenu.broadcastChanges();
			if (player.containerMenu != null) {
				player.containerMenu.broadcastChanges();
				player.containerMenu.sendAllDataToRemote();
			}
		}
		return removed;
	}

	private static boolean shouldCleanStack(Level world, Entity holder, ItemStack stack,
											BlockPos filterBoardPos, UUID filterSessionUuid,
											boolean removeOnlyInvalid) {
		if (!isMatchBall(stack)) {
			return false;
		}
		if (removeOnlyInvalid) {
			return !isValidHeldMatchBall(world, holder, stack);
		}
		if (filterBoardPos == null && filterSessionUuid == null) {
			return true;
		}
		return matchesSession(stack, filterBoardPos, filterSessionUuid)
				|| !isValidHeldMatchBall(world, holder, stack);
	}

	public static boolean givePlayerMatchBall(ServerPlayer player, ItemStack matchBall) {
		if (player == null || matchBall.isEmpty()) {
			return false;
		}
		boolean volley = matchBall.is(ModItems.VOLLEYBALL);
		if (volley ? player.getMainHandItem().isEmpty() : player.getOffhandItem().isEmpty()) {
			player.setItemInHand(volley ? net.minecraft.world.InteractionHand.MAIN_HAND : net.minecraft.world.InteractionHand.OFF_HAND, matchBall);
			player.getInventory().setChanged();
			if (player.containerMenu != null) {
				player.containerMenu.broadcastChanges();
			}
			return true;
		}
		if (volley && player.getInventory().getFreeSlot()<0) return false;
		boolean inserted = volley ? player.getInventory().add(matchBall) : player.addItem(matchBall);
		if (inserted) {
			player.getInventory().setChanged();
			if (player.containerMenu != null) {
				player.containerMenu.broadcastChanges();
			}
		}
		return inserted;
	}

	/** 立即销毁世界中的比赛专用球掉落物。 */
	public static boolean discardIfMatchBallItemEntity(ItemEntity itemEntity) {
		if (itemEntity == null) {
			return false;
		}
		ItemStack stack = itemEntity.getItem();
		if (isMatchBall(stack)) {
			itemEntity.setItem(ItemStack.EMPTY);
			itemEntity.discard();
			return true;
		}
		return false;
	}
}
