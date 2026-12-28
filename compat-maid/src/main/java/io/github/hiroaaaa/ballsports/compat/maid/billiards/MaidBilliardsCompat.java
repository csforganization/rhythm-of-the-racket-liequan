package io.github.hiroaaaa.ballsports.compat.maid.billiards;

import io.github.hiroaaaa.ballsports.core.match.ParticipantNames;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Deferred Touhou Little Maid bridge for billiards seat binding UI & server validation.
 */
public final class MaidBilliardsCompat implements BilliardsMaidBridge {

	private static volatile boolean initialized;
	private static volatile boolean available;
	private final TlmScanner scanner;

	private MaidBilliardsCompat(TlmScanner scanner) {
		this.scanner = scanner;
	}

	public static void initDeferred() {
		if (initialized) {
			return;
		}
		try {
			Class.forName("com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid");
			available = true;
			initialized = true;
			BilliardsMaidBridge.register(new MaidBilliardsCompat(new TlmScanner()));
		} catch (Throwable err) {
			available = false;
			initialized = true;
			BallSportsMod.LOGGER.debug("[ballsports] Optional Touhou Little Maid not detected for billiards binding: {}", err.toString());
		}
	}

	@Override
	public boolean isAvailable() {
		return initialized && available && this.scanner != null;
	}

	@Override
	public List<NearbyMaidInfo> findNearbyTamedMaids(ServerLevel world,
													 BlockPos tablePos,
													 double radius,
													 Player requester) {
		if (!isAvailable()) {
			return Collections.emptyList();
		}
		return this.scanner.findNearby(world, tablePos, radius, requester);
	}

	@Override
	public String resolveMaidName(ServerLevel world, UUID maidUuid) {
		if (!isAvailable()) {
			return "";
		}
		return this.scanner.resolveName(world, maidUuid);
	}

	@Override
	public MaidBindStatus checkMaidStatus(ServerLevel world, UUID maidUuid) {
		if (!isAvailable() || world == null || maidUuid == null) {
			return MaidBindStatus.UNLOADED;
		}
		return this.scanner.checkStatus(world, maidUuid);
	}

	@Override
	public NearbyMaidInfo resolveBindableMaid(ServerLevel world, UUID maidUuid, Player requester) {
		if (!isAvailable() || world == null || maidUuid == null) {
			return null;
		}
		return this.scanner.resolveBindable(world, maidUuid, requester);
	}

	@Override
	public void controlBilliards(ServerLevel world, UUID uuid, BlockPos table) {
		this.scanner.control(world, uuid, table);
	}

	@Override
	public void releaseMaidMovement(ServerLevel world, UUID maidUuid) {
		if (!isAvailable() || world == null || maidUuid == null) {
			return;
		}
		this.scanner.releaseMovement(world, maidUuid);
	}

	@Override
	public boolean isMaidEntity(Entity entity) {
		return isAvailable() && entity instanceof EntityMaid;
	}

	@Override
	public double getMaidSeatYOffset(Entity entity) {
		return isAvailable() && entity instanceof EntityMaid ? io.github.hiroaaaa.ballsports.compat.maid.MaidSeatHeight.offset(entity, 0.020D) : 0.0D;
	}

	@Override
	public void prepareMaidForSeat(ServerLevel world, UUID maidUuid) {
		if (!isAvailable() || world == null || maidUuid == null) {
			return;
		}
		this.scanner.prepareForSeat(world, maidUuid);
	}

	private static final class TlmScanner {
		List<NearbyMaidInfo> findNearby(ServerLevel world, BlockPos tablePos, double radius, Player requester) {
			if (world == null || tablePos == null || radius <= 0.0) {
				return Collections.emptyList();
			}
			Vec3 center = Vec3.atCenterOf(tablePos);
			AABB box = new AABB(
					center.x - radius, center.y - 8.0, center.z - radius,
					center.x + radius, center.y + 8.0, center.z + radius);
			List<EntityMaid> maids = LoadedArea.entities(world, EntityMaid.class, box, maid -> {
				if (maid == null || !maid.isAlive() || !maid.isTame()) {
					return false;
				}
				if (requester == null || requester.isCreative()) {
					return true;
				}
				return requester.getUUID().equals(MaidSportsMovement.ownerId(maid));
			});
			Collections.sort(maids, new Comparator<EntityMaid>() {
				@Override
				public int compare(EntityMaid a, EntityMaid b) {
					return Double.compare(a.distanceToSqr(center), b.distanceToSqr(center));
				}
			});
			List<NearbyMaidInfo> out = new ArrayList<NearbyMaidInfo>(maids.size());
			for (int i = 0; i < maids.size(); i++) {
				EntityMaid m = maids.get(i);
				boolean cue = BilliardsCueItem.isCueStack(m.getMainHandItem())
						|| BilliardsCueItem.isCueStack(m.getOffhandItem());
				out.add(new NearbyMaidInfo(m.getUUID(), ParticipantNames.snapshot(m), cue));
			}
			return out;
		}

		void control(ServerLevel world, UUID uuid, BlockPos table) {
			Entity entity = world.getEntity(uuid);
			if (entity instanceof EntityMaid && entity.distanceToSqr(Vec3.atCenterOf(table)) <= 48 * 48) {
				EntityMaid maid = (EntityMaid) entity;
				if (MaidBilliardsBehavior.isValidState(maid)) MaidBilliardsBehavior.takeControl(maid);
			}
		}

		String resolveName(ServerLevel world, UUID maidUuid) {
			if (world == null || maidUuid == null) {
				return "";
			}
			Entity ent = world.getEntity(maidUuid);
			if (ent instanceof EntityMaid && ent.isAlive() && ((EntityMaid) ent).isTame()) {
				return ParticipantNames.snapshot(ent);
			}
			return "";
		}

		MaidBindStatus checkStatus(ServerLevel world, UUID maidUuid) {
			Entity ent = world.getEntity(maidUuid);
			if (ent == null) {
				return MaidBindStatus.UNLOADED;
			}
			if (!(ent instanceof EntityMaid)) {
				return MaidBindStatus.INVALID_OR_DEAD;
			}
			EntityMaid maid = (EntityMaid) ent;
			if (!maid.isAlive() || maid.isRemoved() || !maid.isTame()) {
				return MaidBindStatus.INVALID_OR_DEAD;
			}
			if (!MaidSportsMovement.hasSportsTask(maid)) {
				return MaidBindStatus.WRONG_TASK;
			}
			return MaidBindStatus.VALID;
		}

		NearbyMaidInfo resolveBindable(ServerLevel world, UUID maidUuid, Player requester) {
			Entity ent = world.getEntity(maidUuid);
			if (!(ent instanceof EntityMaid)) {
				return null;
			}
			EntityMaid maid = (EntityMaid) ent;
			if (!maid.isAlive() || maid.isRemoved() || !maid.isTame()) {
				return null;
			}
			if (requester != null && !requester.isCreative() && !requester.getUUID().equals(MaidSportsMovement.ownerId(maid))) {
				return null;
			}
			boolean cue = BilliardsCueItem.isCueStack(maid.getMainHandItem())
					|| BilliardsCueItem.isCueStack(maid.getOffhandItem());
			return new NearbyMaidInfo(maid.getUUID(), ParticipantNames.snapshot(maid), cue);
		}

		void prepareForSeat(ServerLevel world, UUID maidUuid) {
			Entity ent = world.getEntity(maidUuid);
			if (ent instanceof EntityMaid) {
				EntityMaid maid = (EntityMaid) ent;
				maid.getNavigation().stop();
				maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
				if (maid.isMaidInSittingPose()) {
					maid.setInSittingPose(false);
				}
				MaidSportsMovement.playing(maid);
			}
		}

		void releaseMovement(ServerLevel world, UUID maidUuid) {
			Entity ent = world.getEntity(maidUuid);
			if (ent instanceof EntityMaid) {
				EntityMaid maid = (EntityMaid) ent;
				maid.getNavigation().stop();
				maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
				if (maid.isMaidInSittingPose()) {
					maid.setInSittingPose(false);
				}
				MaidSportsMovement.release(maid);
			}
		}
	}
}
