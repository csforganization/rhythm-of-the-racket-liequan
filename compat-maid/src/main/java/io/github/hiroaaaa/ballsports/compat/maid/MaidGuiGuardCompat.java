package io.github.hiroaaaa.ballsports.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 车万女仆 GUI 防误触守卫：
 * 开启 {@code disableMaidGuiDuringMatch} 后，禁止在任意球类比赛或麻将入座/对局中右键打开女仆 GUI。
 */
public final class MaidGuiGuardCompat {

	private static volatile boolean registered = false;
	private static final Map<UUID, Long> LAST_NOTICE_MS = new ConcurrentHashMap<UUID, Long>();

	private MaidGuiGuardCompat() {
	}

	public static void initDeferred() {
		if (registered) {
			return;
		}
		registered = true;
		net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register(
				(player, world, hand, target, hit) -> handleInteract(player, world, hand, target));
		net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.LEAVE.register(
				player -> LAST_NOTICE_MS.remove(player.getUUID()));
	}

	private static InteractionResult handleInteract(Player player, Level world, InteractionHand hand, Entity target) {
		if (player == null || world == null || !(target instanceof EntityMaid)) {
			return InteractionResult.PASS;
		}
		if (!BallSportsMatchConfig.isDisableMaidGuiDuringMatch()) {
			return InteractionResult.PASS;
		}
		EntityMaid maid = (EntityMaid) target;
		if (!isMaidInActiveMatchOrMahjong(world, maid)) {
			MaidSportsMovement.resumeSeatedSportsMaid(maid);
			return InteractionResult.PASS;
		}
		if (!world.isClientSide() && hand == InteractionHand.MAIN_HAND) {
			long now = System.currentTimeMillis();
			Long prev = LAST_NOTICE_MS.get(player.getUUID());
			if (prev == null || (now - prev.longValue()) >= 1500L) {
				LAST_NOTICE_MS.put(player.getUUID(), Long.valueOf(now));
				player.sendOverlayMessage(
						Component.translatable("message.ballsports.maid_gui_disabled_in_match").withStyle(ChatFormatting.YELLOW));
			}
		}
		return InteractionResult.FAIL;
	}

	private static boolean isMaidInActiveMatchOrMahjong(Level world, EntityMaid maid) {
		if (maid == null || !maid.isAlive()) {
			return false;
		}
		if (maid.getVehicle() instanceof MahjongSeatEntity) {
			return true;
		}
		return ScoreboardMatchRegistry.findActiveMatchForParticipant(world, maid.getUUID()) != null;
	}
}
