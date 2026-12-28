package io.github.hiroaaaa.ballsports.sport.billiards.network;

import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Optional soft-dependency bridge for scanning and resolving nearby tamed Touhou Little Maids
 * for billiards seat binding (zero hard references to optional mod classes).
 */
public interface BilliardsMaidBridge {

	enum MaidBindStatus {
		VALID,
		UNLOADED,
		WRONG_TASK,
		INVALID_OR_DEAD
	}

	final class NearbyMaidInfo {
		public final UUID uuid;
		public final String name;
		public final boolean holdingCue;

		public NearbyMaidInfo(UUID uuid, String name, boolean holdingCue) {
			this.uuid = uuid;
			this.name = name != null ? name : "";
			this.holdingCue = holdingCue;
		}
	}

	boolean isAvailable();

	List<NearbyMaidInfo> findNearbyTamedMaids(ServerLevel world, BlockPos tablePos, double radius, Player requester);

	String resolveMaidName(ServerLevel world, UUID maidUuid);

	MaidBindStatus checkMaidStatus(ServerLevel world, UUID maidUuid);

	NearbyMaidInfo resolveBindableMaid(ServerLevel world, UUID maidUuid, Player requester);

	default void controlBilliards(ServerLevel world, UUID uuid, BlockPos table) {}

	static void tryControlBilliards(ServerLevel world, UUID uuid, BlockPos table) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable()) b.controlBilliards(world, uuid, table);
	}

	void releaseMaidMovement(ServerLevel world, UUID maidUuid);

	default boolean isMaidEntity(net.minecraft.world.entity.Entity entity) {
		return false;
	}

	default double getMaidSeatYOffset(net.minecraft.world.entity.Entity entity) {
		return 0.0D;
	}

	default void prepareMaidForSeat(ServerLevel world, UUID maidUuid) {
	}

	final class Registry {
		private static volatile BilliardsMaidBridge bridge;

		private Registry() {
		}
	}

	static void register(BilliardsMaidBridge bridge) {
		Registry.bridge = bridge;
	}

	static boolean isMaidSupportAvailable() {
		BilliardsMaidBridge b = Registry.bridge;
		return b != null && b.isAvailable();
	}

	static List<NearbyMaidInfo> tryFindNearbyTamedMaids(ServerLevel world,
														BlockPos tablePos,
														double radius,
														Player requester) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable() && world != null && tablePos != null) {
			return b.findNearbyTamedMaids(world, tablePos, radius, requester);
		}
		return Collections.emptyList();
	}

	static String tryResolveMaidName(ServerLevel world, UUID maidUuid) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable() && world != null && maidUuid != null) {
			return b.resolveMaidName(world, maidUuid);
		}
		return "";
	}

	static MaidBindStatus tryCheckMaidStatus(ServerLevel world, UUID maidUuid) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable() && world != null && maidUuid != null) {
			return b.checkMaidStatus(world, maidUuid);
		}
		return MaidBindStatus.UNLOADED;
	}

	static NearbyMaidInfo tryResolveBindableMaid(ServerLevel world, UUID maidUuid, Player requester) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable() && world != null && maidUuid != null) {
			return b.resolveBindableMaid(world, maidUuid, requester);
		}
		return null;
	}

	static void tryReleaseMaidMovement(ServerLevel world, UUID maidUuid) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable() && world != null && maidUuid != null) {
			b.releaseMaidMovement(world, maidUuid);
		}
	}

	static boolean tryIsMaid(net.minecraft.world.entity.Entity entity) {
		BilliardsMaidBridge b = Registry.bridge;
		return b != null && b.isAvailable() && entity != null && b.isMaidEntity(entity);
	}

	static double tryGetMaidSeatYOffset(net.minecraft.world.entity.Entity entity) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable() && entity != null) {
			return b.getMaidSeatYOffset(entity);
		}
		return 0.0D;
	}

	static void tryPrepareMaidForSeat(ServerLevel world, UUID maidUuid) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable() && world != null && maidUuid != null) {
			b.prepareMaidForSeat(world, maidUuid);
		}
	}
}
