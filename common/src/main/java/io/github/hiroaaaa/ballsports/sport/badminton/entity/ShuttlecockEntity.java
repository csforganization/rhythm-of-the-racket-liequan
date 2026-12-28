package io.github.hiroaaaa.ballsports.sport.badminton.entity;

import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.damagesource.DamageSource;
import io.github.hiroaaaa.ballsports.core.util.GameData;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.core.UUIDUtil;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.match.MatchBallHelper;
import io.github.hiroaaaa.ballsports.core.match.MatchStamina;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.match.SportType;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModEntities;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonPhysics;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonNetCrossing;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * 羽毛球实体（服务端权威子步物理 + 空气动力学急坠 + 落地即判分）：
 * - 飞行期间软木球头始终朝向速度方向（尾羽在后），普通飞行无遮挡粒子；
 * - 扣杀 / 跳杀阶段触发专属暴扣轨迹与高亮粒子特效；
 * - 落地瞬间按 13×25 单/双打边线 + 白线容差立即判分，并通过原子运动同步包消除客户端抖动。
 */
public class ShuttlecockEntity extends Entity {

	private static final EntityDataAccessor<Boolean> RETURNING =
			SynchedEntityData.defineId(ShuttlecockEntity.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> AWAITING_SERVE =
			SynchedEntityData.defineId(ShuttlecockEntity.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> POINT_ENDED =
			SynchedEntityData.defineId(ShuttlecockEntity.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> SMASH_SHOT =
			SynchedEntityData.defineId(ShuttlecockEntity.class, EntityDataSerializers.BOOLEAN);

	public static final int HIT_COOLDOWN_TICKS = 3;
	public static final int RETURN_DELAY_TICKS = 14;
	public static final int MAX_LIFE_TICKS = 1200;
	public static final double MAX_STEP = BadmintonPhysics.MAX_STEP;
	public static final double HIT_NUDGE = 0.22;
	public static final double HIT_LIFT = 0.04;
	public static final double MAX_CLEANUP_RADIUS = 64.0;

	private static BiConsumer<LivingEntity, ItemStack> nonPlayerReturnHandler;

	private Vec3 physicsVelocity = Vec3.ZERO;
	private int lifeTicks;
	private int hitCooldown;
	private int noSelfCollisionTicks;
	private int returnTicks;
	private int pointEndTicks;
	private UUID ownerUuid;
	private UUID serveOwnerUuid;
	private UUID lastHitterUuid;
	private int lastHitterSide;
	private boolean maidOwnedShuttle;
	private boolean hitByServe;
	private boolean pointHadSmash;
	private boolean crossedOverNet;
    private boolean passedUnderNet;
    private BadmintonCourtGeometry.CourtSpec shotCourt;
	private BlockPos matchBoardPos;
	private UUID lastNegSideHitterUuid;
	private UUID lastPosSideHitterUuid;
	private long teamHitLockUntilTick = -1L;
	private int teamHitLockSide = 0;
	private boolean itemReturned;
	private boolean ceilingFaultedThisPoint;
	private Vec3 serveStartPos;
	private boolean matchBall;
	private UUID matchSessionUuid;

	private int motionRevision = 1;
	private int shotRevision = 1;
	private int clientMotionRevision = 0;
	private int clientMotionGraceTicks = 0;
	private int smashFlightTicks = 0;
	private Vec3 clientTrackedPos = Vec3.ZERO;
	private boolean hasClientTrackedPos;
	private boolean clientPosInitialized;

	public ShuttlecockEntity(EntityType<? extends ShuttlecockEntity> entityType, Level world) {
		super(entityType, world);
		this.setNoGravity(true);
	}

	public static void registerReturnHandler(BiConsumer<LivingEntity, ItemStack> handler) {
		nonPlayerReturnHandler = handler;
	}

	public static ShuttlecockEntity tossFromMaid(Level world, LivingEntity maid, Vec3 forwardDir, double verticalSpeed) {
		return spawnTossed(world, maid, forwardDir, verticalSpeed, true);
	}

	public static ShuttlecockEntity toss(Level world, LivingEntity thrower, double verticalSpeed) {
		return spawnTossed(world, thrower, null, verticalSpeed, false);
	}

	/** 未持拍单手使用羽毛球物品时：仅在身前做极轻短距抛/丢出，避免高抛遮挡。 */
	public static ShuttlecockEntity tossShortFront(Level world, LivingEntity thrower,
												   double verticalSpeed, double forwardSpeed) {
		ShuttlecockEntity shuttle = spawnTossed(world, thrower, null, verticalSpeed, false);
		Vec3 dir = thrower.getViewVector(1.0F);
		Vec3 flat = new Vec3(dir.x, 0.0, dir.z);
		flat = flat.lengthSqr() < 1.0e-6 ? new Vec3(0.0, 0.0, 1.0) : flat.normalize();
		shuttle.setPhysicsVelocity(new Vec3(flat.x * forwardSpeed, verticalSpeed, flat.z * forwardSpeed));
		shuttle.bumpMotionRevision();
		return shuttle;
	}

	/**
	 * 羽毛球专属发球生成入口（禁止高抛补拍）：
	 * - {@code backhandStyle == true}（反手发球）：身前胸腹低位（玩家 y+1.05，女仆 y+0.96）放出；
	 * - {@code backhandStyle == false}（正手发球）：持拍右手侧腰下位置（向右偏 0.25 格，玩家 y+0.92，女仆 y+0.88）放出。
	 */
	public static ShuttlecockEntity launchUnderhandServe(Level world, LivingEntity server, Vec3 velocity,
														 boolean backhandStyle, boolean maidOwned,
														 BlockPos boardPos, int hitterSide) {
		ShuttlecockEntity shuttle = new ShuttlecockEntity(ModEntities.SHUTTLECOCK, world);
		Vec3 flat = new Vec3(velocity.x, 0.0, velocity.z);
		if (flat.lengthSqr() < 1.0e-6) {
			Vec3 look = server.getViewVector(1.0F);
			flat = new Vec3(look.x, 0.0, look.z);
		}
		flat = flat.lengthSqr() < 1.0e-6 ? new Vec3(0.0, 0.0, 1.0) : flat.normalize();
		Vec3 rightFlat = new Vec3(-flat.z, 0.0, flat.x);

		double spawnY = server.getY() + (backhandStyle
				? (maidOwned ? 0.96 : 1.05)
				: (maidOwned ? 0.88 : 0.92));
		double sideOffset = backhandStyle ? 0.0 : 0.25;
		double fwdOffset = backhandStyle ? 0.50 : 0.45;
		Vec3 pos = new Vec3(
				server.getX() + flat.x * fwdOffset + rightFlat.x * sideOffset,
				spawnY,
				server.getZ() + flat.z * fwdOffset + rightFlat.z * sideOffset);
		if (!LoadedArea.loaded(world, shuttle.getBoundingBox().move(pos.subtract(shuttle.position())))) {
			pos = Vec3.atBottomCenterOf(server.blockPosition()).add(0, pos.y - server.blockPosition().getY(), 0);
		}
		shuttle.snapTo(pos.x, pos.y, pos.z, server.getYRot(), -25.0F);
		shuttle.ownerUuid = server.getUUID();
		shuttle.serveOwnerUuid = server.getUUID();
		shuttle.lastHitterUuid = server.getUUID();

		BlockPos resolvedBoardPos = boardPos;
		int physicalSide = shuttle.courtHalfSide(server.position());
		int matchSide = 0;
		if (!world.isClientSide()) {
			ScoreboardBlockEntity matchBoard = resolvedBoardPos != null
					&& world.hasChunkAt(resolvedBoardPos) && world.getBlockEntity(resolvedBoardPos) instanceof ScoreboardBlockEntity
					? (ScoreboardBlockEntity) world.getBlockEntity(resolvedBoardPos)
					: ScoreboardMatchRegistry.findActiveMatchNear(world, pos);
			if (matchBoard != null) {
				resolvedBoardPos = matchBoard.getBlockPos();
				matchSide = matchBoard.assignedSideSign(server.getUUID());
			}
		}
		int resolvedSide = io.github.hiroaaaa.ballsports.sport.badminton.core.BadmintonMaidPolicy
				.resolveHitterSide(hitterSide, matchSide, physicalSide);
		shuttle.matchBoardPos = resolvedBoardPos;
		shuttle.lastHitterSide = resolvedSide;
		shuttle.maidOwnedShuttle = maidOwned;
		shuttle.hitByServe = true;
		shuttle.serveStartPos = server.position();
		shuttle.shotCourt = BadmintonCourtGeometry.findCourtSpec(world, pos);
		shuttle.ceilingFaultedThisPoint = false;
		shuttle.noSelfCollisionTicks = 4;
		shuttle.hitCooldown = HIT_COOLDOWN_TICKS;
		shuttle.setPointEnded(false);
		shuttle.setAwaitingServe(false);
		shuttle.setSmashShot(false);
		shuttle.setPhysicsVelocity(velocity);
		shuttle.updateRotationFromVec(velocity);
		shuttle.bumpMotionRevision();
		shuttle.bumpShotRevision();

		if (!world.isClientSide()) {
			ScoreboardMatchRegistry.clearRallySmashNear(world, pos);
			for (ShuttlecockEntity old : LoadedArea.entities(world, ShuttlecockEntity.class,
					server.getBoundingBox().inflate(MAX_CLEANUP_RADIUS, 256.0, MAX_CLEANUP_RADIUS), e -> e != shuttle)) {
				if (!old.isMatchBall()) {
					old.refundItemBeforeDiscard();
				}
				old.discard();
			}
		}

		world.addFreshEntity(shuttle);
		if (!world.isClientSide()) {
			ScoreboardMatchRegistry.onBadmintonShuttleHit(shuttle, server, true);
			if (server instanceof net.minecraft.server.level.ServerPlayer) {
				io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(
						(net.minecraft.server.level.ServerPlayer) server, "badminton_first_serve");
			}
			ModNetworking.broadcastShuttleMotion(shuttle);
		}
		world.playSound(null, shuttle.getX(), shuttle.getY(), shuttle.getZ(),
				SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.65F, 1.35F);
		return shuttle;
	}

	private static ShuttlecockEntity spawnTossed(Level world, LivingEntity thrower, Vec3 explicitForward,
												 double verticalSpeed, boolean maidOwned) {
		ShuttlecockEntity shuttle = new ShuttlecockEntity(ModEntities.SHUTTLECOCK, world);
		Vec3 dirSrc = explicitForward != null ? explicitForward : thrower.getViewVector(1.0F);
		Vec3 flat = new Vec3(dirSrc.x, 0.0, dirSrc.z);
		flat = flat.lengthSqr() < 1.0e-6 ? new Vec3(0.0, 0.0, 1.0) : flat.normalize();
		Vec3 base = thrower.getEyePosition().add(flat.scale(0.45)).add(0.0, -0.15, 0.0);

		Vec3 pos = base;
		boolean placed = false;
		for (int i = 0; i <= 4; i++) {
			Vec3 cand = base.add(0.0, 0.15 * i, 0.0);
			if (LoadedArea.space(world, shuttle, shuttle.getBoundingBox().move(cand.subtract(shuttle.position())))) {
				pos = cand;
				placed = true;
				break;
			}
		}
		if (!placed) {
			pos = new Vec3(thrower.getX(), thrower.getEyePosition().y + 0.30, thrower.getZ());
		}

		if (!LoadedArea.loaded(world, shuttle.getBoundingBox().move(pos.subtract(shuttle.position())))) {
			pos = Vec3.atBottomCenterOf(thrower.blockPosition()).add(0, pos.y - thrower.blockPosition().getY(), 0);
		}
		shuttle.snapTo(pos.x, pos.y, pos.z, thrower.getYRot(), -85.0F);
		shuttle.ownerUuid = thrower.getUUID();
		shuttle.serveOwnerUuid = thrower.getUUID();
		shuttle.lastHitterUuid = thrower.getUUID();
		net.minecraft.core.BlockPos boardPos = null;
		int resolvedSide = shuttle.courtHalfSide(thrower.position());
		if (!world.isClientSide()) {
			ScoreboardBlockEntity tossBoard = ScoreboardMatchRegistry.findActiveMatchNear(world, pos);
			if (tossBoard != null) {
				boardPos = tossBoard.getBlockPos();
				if (resolvedSide == 0) {
					resolvedSide = tossBoard.assignedSideSign(thrower.getUUID());
				}
			}
		}
		shuttle.matchBoardPos = boardPos;
		shuttle.lastHitterSide = resolvedSide;
		shuttle.maidOwnedShuttle = maidOwned;
		shuttle.shotCourt = BadmintonCourtGeometry.findCourtSpec(world, pos);
		shuttle.setPhysicsVelocity(new Vec3(0.0, verticalSpeed, 0.0));
		shuttle.setAwaitingServe(true);
		shuttle.noSelfCollisionTicks = 2;
		shuttle.bumpMotionRevision();
		shuttle.bumpShotRevision();

		if (!world.isClientSide()) {
			ScoreboardMatchRegistry.clearRallySmashNear(world, pos);
			for (ShuttlecockEntity old : LoadedArea.entities(world, ShuttlecockEntity.class,
					thrower.getBoundingBox().inflate(MAX_CLEANUP_RADIUS, 256.0, MAX_CLEANUP_RADIUS), e -> e != shuttle)) {
				if (!old.isMatchBall()) {
					old.refundItemBeforeDiscard();
				}
				old.discard();
			}
		}

		world.addFreshEntity(shuttle);
		return shuttle;
	}

	@Override
	public boolean isCurrentlyGlowing() {
		return true;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(RETURNING, false);
		builder.define(AWAITING_SERVE, false);
		builder.define(POINT_ENDED, false);
		builder.define(SMASH_SHOT, false);
	}

	public Vec3 getPhysicsVelocity() {
		return this.physicsVelocity;
	}

	private void setPhysicsVelocity(Vec3 velocity) {
		this.physicsVelocity = velocity;
		this.setDeltaMovement(velocity);
	}

	public boolean isReturning() {
		return this.entityData.get(RETURNING);
	}

	public boolean isAwaitingServe() {
		return this.entityData.get(AWAITING_SERVE);
	}

	public void setAwaitingServe(boolean awaiting) {
		this.entityData.set(AWAITING_SERVE, awaiting);
	}

	public boolean isPointEnded() {
		return this.entityData.get(POINT_ENDED);
	}

	public boolean isHitByServe() {
		return this.hitByServe;
	}

	public Vec3 getServeStartPos() {
		return this.serveStartPos;
	}

	public void setPointEnded(boolean ended) {
		this.entityData.set(POINT_ENDED, ended);
	}

	public boolean isSmashShot() {
		return this.entityData.get(SMASH_SHOT);
	}

	public void setSmashShot(boolean smash) {
		this.entityData.set(SMASH_SHOT, smash);
	}

	public boolean hadSmashThisShot() {
		return this.pointHadSmash;
	}

	public UUID getOwnerUuid() {
		return this.ownerUuid;
	}

	public UUID getServeOwnerUuid() {
		return this.serveOwnerUuid;
	}

	public UUID getLastHitterUuid() {
		return this.lastHitterUuid;
	}

	public int getLastHitterSide() {
		return this.lastHitterSide;
	}

	public int getMotionRevision() {
		return this.motionRevision;
	}

	public void bumpMotionRevision() {
		this.motionRevision++;
	}

	public int getShotRevision() {
		return this.shotRevision;
	}

	public void bumpShotRevision() {
		this.shotRevision++;
	}

	public BlockPos getMatchBoardPos() {
		return this.matchBoardPos;
	}

	public void setMatchBoardPos(BlockPos boardPos) {
		this.matchBoardPos = boardPos != null ? boardPos.immutable() : null;
	}

	public boolean isMatchBall() {
		return this.matchBall;
	}

	public UUID getMatchSessionUuid() {
		return this.matchSessionUuid;
	}

	public void setMatchBallInfo(boolean matchBall, BlockPos boardPos, UUID sessionUuid) {
		this.matchBall = matchBall;
		if (boardPos != null) {
			this.matchBoardPos = boardPos.immutable();
		}
		this.matchSessionUuid = sessionUuid;
	}

	public UUID getLastTeamHitterUuid(int teamSideSign) {
		return teamSideSign < 0 ? this.lastNegSideHitterUuid : (teamSideSign > 0 ? this.lastPosSideHitterUuid : null);
	}

	public boolean isTeamHitLocked(int teamSide, long worldTime) {
		return teamSide != 0 && this.teamHitLockSide == teamSide && worldTime < this.teamHitLockUntilTick;
	}

	public void lockTeamHit(int teamSide, long worldTime, int durationTicks) {
		if (teamSide != 0 && durationTicks > 0) {
			this.teamHitLockSide = teamSide;
			this.teamHitLockUntilTick = worldTime + durationTicks;
		}
	}

	public boolean canBeHitNow() {
		return !this.isRemoved() && this.hitCooldown <= 0 && !this.isReturning() && !this.isPointEnded();
	}

	public int getSmashFlightTicks() {
		return this.smashFlightTicks;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 192.0 * 192.0;
	}

	@Override
	public boolean shouldRender(double cameraX, double cameraY, double cameraZ) {
		double dx = this.getX() - cameraX;
		double dy = this.getY() - cameraY;
		double dz = this.getZ() - cameraZ;
		return (dx * dx + dy * dy + dz * dz) < 192.0 * 192.0;
	}

	@Override
	public void playerTouch(Player player) {
		if (this.level().isClientSide() || this.isRemoved() || this.isReturning() || !this.isPointEnded()) {
			return;
		}
		if (this.pointEndTicks < 4 || player == null || player.isSpectator() || !player.isAlive()) {
			return;
		}
		if (this.matchBall) {
			ScoreboardBlockEntity board = ScoreboardMatchRegistry.getLoadedActiveBoard(
					this.level(), this.matchBoardPos, this.matchSessionUuid);
			if (board == null) {
				this.discard();
				return;
			}
			UUID serverUuid = board.getCurrentServerUuid();
			if (serverUuid == null || !serverUuid.equals(player.getUUID())) {
				return;
			}
			finishReturnSilent(player);
			return;
		}
		if (ScoreboardMatchRegistry.findMatchBoardForShuttle(this) != null) {
			return;
		}
		finishReturnSilent(player);
	}

	public void applyAuthoritativeMotion(double x, double y, double z,
										 double vx, double vy, double vz,
										 boolean smashShot, int revision) {
		if (revision > 0 && revision < this.clientMotionRevision) {
			return;
		}
		if (revision > this.clientMotionRevision) {
			Vec3 authPos = new Vec3(x, y, z);
			this.setPos(x, y, z);
			this.xo = x;
			this.yo = y;
			this.zo = z;
			this.clientTrackedPos = authPos;
			this.hasClientTrackedPos = false;
			this.clientPosInitialized = true;
			this.clientMotionGraceTicks = 3;
			this.clientMotionRevision = revision;
			this.smashFlightTicks = smashShot ? BadmintonPhysics.SMASH_FLIGHT_TICKS : 0;
		}
		this.entityData.set(SMASH_SHOT, smashShot);
		this.setDeltaMovement(vx, vy, vz);
		this.updateRotationFromVec(new Vec3(vx, vy, vz));
	}

	@Override
	public boolean canCollideWith(Entity other) {
		if (this.noSelfCollisionTicks > 0 && other.getUUID().equals(this.ownerUuid)) {
			return false;
		}
		return super.canCollideWith(other);
	}

	private final InterpolationHandler tracking = new InterpolationHandler(this) {
		@Override
		public void interpolateTo(Vec3 target, float yaw, float pitch) {
			receivePosition(target, yaw, pitch);
		}
	};

	@Override
	public InterpolationHandler getInterpolation() {
		return tracking;
	}

	private void receivePosition(Vec3 incoming, float yaw, float pitch) {
		this.setRot(yaw, pitch);
		if (this.level().isClientSide()) {
			if (this.clientMotionGraceTicks > 0) {
				return;
			}
			if (!this.clientPosInitialized || this.tickCount <= 1 || this.position().distanceToSqr(incoming) > 9.0) {
				this.setPos(incoming);
				this.xo = incoming.x;
				this.yo = incoming.y;
				this.zo = incoming.z;
				this.clientTrackedPos = incoming;
				this.hasClientTrackedPos = false;
				this.clientPosInitialized = true;
			} else {
				this.clientTrackedPos = incoming;
				this.hasClientTrackedPos = true;
			}
			return;
		}
		this.snapTo(incoming, yaw, pitch);
	}

	@Override
	public void tick() {
		if (!level().isClientSide() && !level().hasChunkAt(blockPosition())) return;
		super.tick();
		if (this.level().isClientSide()) {
			tickClient();
			return;
		}

		if (this.hitCooldown > 0) {
			this.hitCooldown--;
		}
		if (this.noSelfCollisionTicks > 0) {
			this.noSelfCollisionTicks--;
		}
		this.lifeTicks++;
		if (this.matchBall && (this.lifeTicks % 10 == 0)
				&& ScoreboardMatchRegistry.getLoadedActiveBoard(this.level(), this.matchBoardPos, this.matchSessionUuid) == null) {
			this.discard();
			return;
		}

		if (this.isReturning()) {
			tickReturning();
			return;
		}

		if (this.isPointEnded()) {
			this.setPhysicsVelocity(Vec3.ZERO);
			this.setDeltaMovement(Vec3.ZERO);
			this.pointEndTicks++;
			int delay = this.maidOwnedShuttle ? 10 : RETURN_DELAY_TICKS;
			if (this.pointEndTicks >= delay) {
				startReturn();
			}
			return;
		}

		if (this.smashFlightTicks > 0) {
			this.smashFlightTicks--;
		}
		boolean smashActive = this.isSmashShot() && this.smashFlightTicks > 0;
		this.setPhysicsVelocity(BadmintonPhysics.stepVelocity(this.physicsVelocity, smashActive));
		this.stepMovement();
		this.updateRotationFromVec(this.physicsVelocity);
		ModNetworking.broadcastShuttleMotionIfPeriodic(this);

		// 飞行/高空吊球绝不因高度或滞空时间被提前销毁，仅在跌出世界虚空下界时兜底回收
		if (this.getY() < this.level().getMinY() - 16) {
			startReturn();
		}
	}

	private void tickClient() {
		this.clientPosInitialized = true;
		if (this.clientMotionGraceTicks > 0) {
			this.clientMotionGraceTicks--;
		}
		Vec3 curPos = this.position();

		if (this.isPointEnded()) {
			if (this.hasClientTrackedPos) {
				Vec3 next = curPos.distanceToSqr(this.clientTrackedPos) > 1.5
						? this.clientTrackedPos
						: curPos.lerp(this.clientTrackedPos, 0.72);
				this.setPos(next.x, next.y, next.z);
				if (next.distanceToSqr(this.clientTrackedPos) < 1.0e-5) {
					this.hasClientTrackedPos = false;
				}
			}
			return;
		}

		if (this.isReturning()) {
			Vec3 stepped = curPos.add(this.getDeltaMovement());
			if (this.hasClientTrackedPos) {
				double errSq = stepped.distanceToSqr(this.clientTrackedPos);
				stepped = errSq > 2.25 ? this.clientTrackedPos : stepped.lerp(this.clientTrackedPos, 0.60);
				this.hasClientTrackedPos = false;
			}
			this.setPos(stepped.x, stepped.y, stepped.z);
			return;
		}

		// 仅扣杀/跳杀飞行期间显示特效粒子，普通飞行零粒子不遮挡视线
		if (this.isSmashShot() && this.tickCount % 2 == 0) {
			this.level().addParticle(ParticleTypes.CRIT,
					this.getX(), this.getY() + 0.12, this.getZ(), 0.0, 0.0, 0.0);
		}

		if (this.smashFlightTicks > 0) {
			this.smashFlightTicks--;
		}
		Vec3 velocity = this.getDeltaMovement();
		boolean smashActive = this.isSmashShot() && this.smashFlightTicks > 0;
		Vec3 nextVel = BadmintonPhysics.stepVelocity(velocity, smashActive);
		this.setDeltaMovement(nextVel);
		this.updateRotationFromVec(nextVel);

		Vec3 predictedPos = curPos.add(nextVel);
		if (this.hasClientTrackedPos) {
			double velLenSq = nextVel.lengthSqr();
			double trackedAhead = this.clientTrackedPos.subtract(predictedPos).dot(nextVel);
			boolean trackedBehind = velLenSq > 0.04 && trackedAhead < -0.25 * velLenSq;
			if (!trackedBehind) {
				double errSq = predictedPos.distanceToSqr(this.clientTrackedPos);
				if (errSq > 3.5) {
					predictedPos = this.clientTrackedPos;
				} else if (errSq > 0.03) {
					predictedPos = predictedPos.lerp(this.clientTrackedPos, 0.55);
				} else {
					predictedPos = predictedPos.lerp(this.clientTrackedPos, 0.35);
				}
			}
			this.hasClientTrackedPos = false;
		}
		this.setPos(predictedPos.x, predictedPos.y, predictedPos.z);
	}

	private boolean checkNet(Vec3 before) {
        BadmintonCourtGeometry.CourtSpec court = shotCourt;
        if (court == null || ceilingFaultedThisPoint || isPointEnded()) return false;
        Vec3 after = position();
        Vec3 center = court.center;
        BadmintonNetCrossing.Result crossing = BadmintonNetCrossing.sweep(court.alongX, court.floorY,
                before.x - center.x, before.y, before.z - center.z,
                after.x - center.x, after.y, after.z - center.z);
        if (crossing == BadmintonNetCrossing.Result.NONE) return false;
        if (crossing == BadmintonNetCrossing.Result.OVER) {
            crossedOverNet = true;
            return false;
        }
        Vec3 axis = court.uAxis();
        double from = before.subtract(center).dot(axis);
        double travel = after.subtract(before).dot(axis);
        Vec3 impact = before.lerp(after, -from / travel);
        setPos(impact);
        if (crossing == BadmintonNetCrossing.Result.UNDER) {
            passedUnderNet = true;
            ScoreboardMatchRegistry.notifyBadmintonPointWon(this,
                    BadmintonNetCrossing.winner(lastHitterSide, true, crossedOverNet, false), "badminton_under_net");
            ScoreboardMatchRegistry.clearRallySmashNear(level(), impact);
            endPoint();
        } else {
            Vec3 normal = axis.scale(-Math.signum(travel));
            Vec3 incoming = physicsVelocity;
            setPhysicsVelocity(BadmintonPhysics.bounce(incoming, normal, BadmintonPhysics.Surface.NET));
            setSmashShot(false);
            resolveNetEscape(true, incoming, normal);
        }
        ModNetworking.broadcastShuttleMotion(this);
        return true;
    }

    private void stepMovement() {
		int steps = BadmintonPhysics.computeSubstepCount(this.physicsVelocity);
		if (steps <= 0) {
			return;
		}
		Vec3 step = this.physicsVelocity.scale(1.0 / steps);

		for (int i = 0; i < steps; i++) {
			Vec3 preVel = this.physicsVelocity;
			Vec3 before = this.position();
			this.move(MoverType.SELF, step);
			if (checkNet(before)) return;
			Vec3 actual = this.position().subtract(before);
			Vec3 residual = step.subtract(actual);

			if (residual.lengthSqr() > 1.0e-8) {
				Vec3 normal = dominantCollisionNormal(step, residual);
				if (normal != null) {
					BadmintonPhysics.Surface surface = surfaceFor(normal);
					Vec3 bounced = BadmintonPhysics.bounce(preVel, normal, surface);
					this.setPhysicsVelocity(bounced);
					this.setPos(this.position().add(normal.scale(1.0e-3)));
					this.bumpMotionRevision();
					this.bumpShotRevision();

					if (surface == BadmintonPhysics.Surface.NET) {

						this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
								SoundEvents.WOOL_HIT, SoundSource.PLAYERS, 0.45F, 1.35F);
						this.setSmashShot(false);
						// 撞网或擦网顶时绝不原地冻结或判停：推离网片厚度并给予清晰滑落初速，直到真正触地再判分
						resolveNetEscape(true, preVel, normal);
						ModNetworking.broadcastShuttleMotion(this);
					} else if (surface == BadmintonPhysics.Surface.FLOOR && normal.y > 0.5) {
						// 羽毛球落地瞬间立即判分（若本回合已因撞顶/撞墙判过分，则只稳稳落地不重复计分）
						this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
								SoundEvents.WOOL_STEP, SoundSource.PLAYERS, 0.55F, 1.45F);
						if (!this.ceilingFaultedThisPoint) {
							judgeLanding();
						}
						endPoint();
						ModNetworking.broadcastShuttleMotion(this);
						return;
					} else {
						// 撞墙 / 撞顶处理：
						// - 撞到室内球馆天花板（normal.y < -0.5）：比赛模式下记界外判分，同时令球正常向下弹落可见，绝不在高空原地冻结/消失；
						// - 自由打球时撞顶/撞墙仅自然反弹下落并继续飞行。
						this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
								SoundEvents.STONE_HIT, SoundSource.PLAYERS, 0.35F, 1.5F);
						ScoreboardBlockEntity activeBoard = ScoreboardMatchRegistry.findMatchBoardForShuttle(this);
						if (normal.y < -0.5) {
							if (bounced.y > -0.05) {
								bounced = new Vec3(bounced.x, -0.06, bounced.z);
								this.setPhysicsVelocity(bounced);
							}
							if (activeBoard != null && !this.ceilingFaultedThisPoint && this.lastHitterSide != 0) {
								this.ceilingFaultedThisPoint = true;
								ScoreboardMatchRegistry.notifyBadmintonPointWon(this, -this.lastHitterSide, "badminton_out");
							}
							this.setSmashShot(false);
							ModNetworking.broadcastShuttleMotion(this);
						} else if (activeBoard != null) {
							if (!this.ceilingFaultedThisPoint && this.lastHitterSide != 0) {
								this.ceilingFaultedThisPoint = true;
								ScoreboardMatchRegistry.notifyBadmintonPointWon(this, -this.lastHitterSide, "badminton_out");
							}
							endPoint();
							ModNetworking.broadcastShuttleMotion(this);
							return;
						} else {
							ModNetworking.broadcastShuttleMotion(this);
						}
					}

					step = this.physicsVelocity.scale(1.0 / steps);
					if (this.physicsVelocity.lengthSqr() < 1.0e-6) {
						break;
					}
				}
			}
		}

		// 子步结束后兜底检查：绝不允许球卡停或重叠在 BadmintonNetBlock 上方/内部
		if (!this.isPointEnded() && !this.isReturning()) {
			resolveNetEscape(false, this.physicsVelocity, Vec3.ZERO);
		}
	}

	/**
	 * 球网脱离保护：一旦碰撞或重叠在 {@code BadmintonNetBlock} 上/内部，
	 * 立即推出网片有效厚度之外并赋予清晰的水平滑离 + 下坠速度，彻底杜绝卡网悬停。
	 */
	private void resolveNetEscape(boolean fromContact, Vec3 preVel, Vec3 normal) {
		BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(this.level(), this.position());
		boolean overlapsNet = isOverlappingNetBlock();
		if (!fromContact && !overlapsNet) {
			return;
		}
		double minClearU = 0.095 + BadmintonPhysics.SHUTTLE_RADIUS + 0.08;
		if (court != null) {
			Vec3 uAxis = court.uAxis();
			Vec3 wAxis = court.wAxis();
			Vec3 rel = this.position().subtract(court.center);
			double u = rel.dot(uAxis);
			double w = rel.dot(wAxis);
			double uVel = preVel != null ? preVel.dot(uAxis) : this.physicsVelocity.dot(uAxis);
			boolean nearNetPlane = Math.abs(u) <= minClearU + 0.04
					&& Math.abs(w) <= court.halfAcrossDoubles + 1.0
					&& this.getY() >= court.floorY + 0.55
					&& this.getY() <= court.floorY + court.netHeight + BadmintonPhysics.SHUTTLE_RADIUS + 0.14;
			if (!fromContact && !nearNetPlane && !overlapsNet) {
				return;
			}
			int pushSign;
			if (fromContact && normal != null && normal.y > 0.5) {
				// 擦网顶滚动：若有足够前冲动量则翻过球网，否则回落击球者一侧
				if (Math.abs(uVel) >= 0.05) {
					pushSign = uVel >= 0.0 ? 1 : -1;
				} else if (this.lastHitterSide != 0) {
					pushSign = this.lastHitterSide;
				} else {
					pushSign = u >= 0.0 ? 1 : -1;
				}
			} else if (this.lastHitterSide != 0) {
				pushSign = this.lastHitterSide;
			} else if (Math.abs(uVel) > 1.0e-4) {
				pushSign = uVel > 0.0 ? -1 : 1;
			} else {
				pushSign = u >= 0.0 ? 1 : -1;
			}

			double targetAbsU = Math.max(Math.abs(u), minClearU);
			Vec3 escaped = new Vec3(
					court.center.x + uAxis.x * (pushSign * targetAbsU) + wAxis.x * w,
					this.getY(),
					court.center.z + uAxis.z * (pushSign * targetAbsU) + wAxis.z * w);
			if (fromContact && normal != null && normal.y > 0.5 && pushSign == -lastHitterSide
                    && Math.abs(w) <= court.halfAcrossDoubles && getY() >= court.floorY + court.netHeight - 1.0e-6) {
                crossedOverNet = true;
            }
            this.setPos(escaped);

			double outU = Math.max(0.14, Math.min(0.28, Math.abs(this.physicsVelocity.dot(uAxis)) + 0.10));
			double outW = this.physicsVelocity.dot(wAxis) * 0.55;
			double outY = Math.min(this.physicsVelocity.y, -0.07);
			this.setPhysicsVelocity(new Vec3(
					uAxis.x * (pushSign * outU) + wAxis.x * outW,
					outY,
					uAxis.z * (pushSign * outU) + wAxis.z * outW));
			this.bumpMotionRevision();
			this.bumpShotRevision();
			return;
		}

		// 无场地几何登记时的通用脱离兜底
		Vec3 pushAxis = Math.abs(this.physicsVelocity.x) >= Math.abs(this.physicsVelocity.z)
				? new Vec3(this.physicsVelocity.x >= 0.0 ? -1.0 : 1.0, 0.0, 0.0)
				: new Vec3(0.0, 0.0, this.physicsVelocity.z >= 0.0 ? -1.0 : 1.0);
		if (fromContact && normal != null && (Math.abs(normal.x) > 0.4 || Math.abs(normal.z) > 0.4)) {
			pushAxis = new Vec3(normal.x, 0.0, normal.z).normalize();
		}
		this.setPos(this.position().add(pushAxis.scale(0.18)));
		this.setPhysicsVelocity(new Vec3(
				pushAxis.x * 0.15,
				Math.min(this.physicsVelocity.y, -0.07),
				pushAxis.z * 0.15));
		this.bumpMotionRevision();
		this.bumpShotRevision();
	}

	private boolean isOverlappingNetBlock() {
		AABB box = this.getBoundingBox().inflate(0.015);
		int minX = Mth.floor(box.minX);
		int maxX = Mth.floor(box.maxX);
		int minY = Mth.floor(box.minY);
		int maxY = Mth.floor(box.maxY);
		int minZ = Mth.floor(box.minZ);
		int maxZ = Mth.floor(box.maxZ);
		for (int x = minX; x <= maxX; x++) {
			for (int y = minY; y <= maxY; y++) {
				for (int z = minZ; z <= maxZ; z++) {
					BlockPos p = new BlockPos(x, y, z);
					BlockState st = LoadedBlocks.stateOrAir(this.level(), p);
					if (st.is(ModBlocks.BADMINTON_NET)) {
						VoxelShape shape = st.getCollisionShape(this.level(), p);
						if (!shape.isEmpty()) {
							List<AABB> boxes = shape.toAabbs();
							for (int i = 0; i < boxes.size(); i++) {
								if (boxes.get(i).move(x, y, z).intersects(box)) {
									return true;
								}
							}
						}
					}
				}
			}
		}
		return false;
	}

	private void judgeLanding() {
		if (this.lastHitterSide == 0) {
			return;
		}
		BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(this.level(), this.position());
		if (court == null) {
			ScoreboardMatchRegistry.notifyBadmintonPointWon(this, -this.lastHitterSide, "badminton_out");
			return;
		}
		if (passedUnderNet || !crossedOverNet) {
            ScoreboardMatchRegistry.notifyBadmintonPointWon(this, -lastHitterSide,
                    passedUnderNet ? "badminton_under_net" : "badminton_net");
            ScoreboardMatchRegistry.clearRallySmashNear(level(), position());
            return;
        }
        ScoreboardBlockEntity board = ScoreboardMatchRegistry.findJudgeBoardForBadminton(this, court.center);
		boolean doubles = board != null && board.isEffectiveBadmintonDoubles();
		double tol = BadmintonPhysics.SHUTTLE_RADIUS + 0.18;
		if (this.hitByServe && (board == null || !board.isNoRulesMode())) {
			boolean expectRight;
			if (board != null) {
				expectRight = board.isCurrentBadmintonServeRightCourt();
			} else if (this.serveStartPos != null) {
				expectRight = this.serveStartPos.subtract(court.center)
						.dot(court.serviceRightAxis(this.lastHitterSide)) >= 0.0;
			} else {
				expectRight = true;
			}
			BadmintonCourtGeometry.ServeJudgment sj = BadmintonCourtGeometry.judgeServeLanding(
					court, this.position(), this.lastHitterSide, expectRight, doubles, tol);
			ScoreboardMatchRegistry.notifyBadmintonPointWon(this,
					BadmintonNetCrossing.winner(lastHitterSide, passedUnderNet, crossedOverNet, sj.inBounds), sj.reasonKey);
			ScoreboardMatchRegistry.clearRallySmashNear(this.level(), this.position());
			return;
		}
		boolean inBounds = court.isInBounds(this.position(), doubles, tol);
		int landSide = court.sideSignOf(this.position());

		if (BadmintonNetCrossing.winner(lastHitterSide, passedUnderNet, crossedOverNet,
                inBounds && landSide == -lastHitterSide) == lastHitterSide) {
			ScoreboardMatchRegistry.notifyBadmintonPointWon(this, this.lastHitterSide, "badminton_in");
		} else {
			ScoreboardMatchRegistry.notifyBadmintonPointWon(this, -this.lastHitterSide, "badminton_out");
		}
		ScoreboardMatchRegistry.clearRallySmashNear(this.level(), this.position());
	}

	private static Vec3 dominantCollisionNormal(Vec3 intent, Vec3 residual) {
		double rx = intent.x != 0.0 ? Math.abs(residual.x) : 0.0;
		double ry = intent.y != 0.0 ? Math.abs(residual.y) : 0.0;
		double rz = intent.z != 0.0 ? Math.abs(residual.z) : 0.0;
		if (rx <= 1.0e-9 && ry <= 1.0e-9 && rz <= 1.0e-9) {
			return null;
		}
		if (rx >= ry && rx >= rz) {
			return new Vec3(-Math.signum(intent.x), 0.0, 0.0);
		}
		if (ry >= rx && ry >= rz) {
			return new Vec3(0.0, -Math.signum(intent.y), 0.0);
		}
		return new Vec3(0.0, 0.0, -Math.signum(intent.z));
	}

	private BadmintonPhysics.Surface surfaceFor(Vec3 normal) {
		Vec3 probe = this.position().add(normal.scale(-0.05));
		BlockPos p = BlockPos.containing(probe.x, probe.y, probe.z);
		BlockState st = LoadedBlocks.stateOrAir(this.level(), p);
		if (st.is(ModBlocks.BADMINTON_NET) && (shotCourt == null
                || getY() > shotCourt.floorY + 0.01 || normal.y < 0.5)) {
            return BadmintonPhysics.Surface.NET;
		}
		if (normal.y > 0.5) {
			return BadmintonPhysics.Surface.FLOOR;
		}
		return BadmintonPhysics.Surface.WALL;
	}

	/** 球拍命中羽毛球（由玩家或女仆调用），执行体力扣减、速度下发、音效与粒子特效。 */
	public boolean hitByRacket(LivingEntity hitter, Vec3 velocity, double hitPower, boolean smash, boolean jumpSmash) {
		if (!this.canBeHitNow() || hitter == null) {
			return false;
		}
		boolean wasServe = this.isAwaitingServe();
		boolean actualSmash = smash && !wasServe;
		boolean actualJumpSmash = jumpSmash && !wasServe;

		// 比赛模式下记录并扣减体力，低体力下按软惩罚系数减弱出球速度（绝不锁死）
		double speedMult = 1.0;
		if (hitter instanceof ServerPlayer) {
			ServerPlayer sp = (ServerPlayer) hitter;
			PaddlePoseTracker.State st = PaddlePoseTracker.get(sp);
			if (st.staminaActive) {
				speedMult = MatchStamina.shotSpeedMultiplier(st.stamina);
				if (actualSmash) {
					speedMult = Math.min(speedMult, MatchStamina.smashPowerMultiplier(st.stamina));
				}
				float drainMul = ScoreboardMatchRegistry.getStaminaDrainMultiplier(this.level(), sp.getUUID());
				st.stamina = MatchStamina.drain(st.stamina,
						MatchStamina.badmintonHitCost(hitPower, actualSmash, actualJumpSmash) * drainMul);
			}
		}

		Vec3 finalVel = speedMult < 0.999 ? velocity.scale(speedMult) : velocity;
		this.setPhysicsVelocity(finalVel);
		Vec3 dir = finalVel.lengthSqr() > 1.0e-8 ? finalVel.normalize() : new Vec3(0.0, 0.0, 1.0);
		Vec3 contact = position();
		this.setPos(contact.add(dir.scale(HIT_NUDGE)).add(0.0, HIT_LIFT, 0.0));

		this.noPhysics = false;
		this.hitCooldown = HIT_COOLDOWN_TICKS;
		this.lifeTicks = 0;
		this.pointEndTicks = 0;
		this.hitByServe = wasServe;
		if (wasServe) {
			this.serveStartPos = hitter.position();
		}
		this.crossedOverNet = false;
        this.passedUnderNet = false;
        this.shotCourt = BadmintonCourtGeometry.findCourtSpec(level(), contact);
		this.ceilingFaultedThisPoint = false;
		this.lastHitterUuid = hitter.getUUID();
		int physicalSide = courtHalfSide(hitter.position());
		int matchSide = 0;
		if (!this.level().isClientSide()) {
			ScoreboardBlockEntity matchBoard = ScoreboardMatchRegistry.findActiveMatchNear(this.level(), this.position());
			if (matchBoard != null) {
				if (this.matchBoardPos == null) {
					this.matchBoardPos = matchBoard.getBlockPos();
				}
				matchSide = matchBoard.assignedSideSign(hitter.getUUID());
			}
		}
		int resolvedSide = io.github.hiroaaaa.ballsports.sport.badminton.core.BadmintonMaidPolicy
				.resolveHitterSide(0, matchSide, physicalSide);
		this.lastHitterSide = resolvedSide;
		this.setPointEnded(false);
		this.setAwaitingServe(false);
		this.pointHadSmash = actualSmash;
		this.smashFlightTicks = actualSmash ? BadmintonPhysics.SMASH_FLIGHT_TICKS : 0;
		this.setSmashShot(actualSmash);
		if (this.lastHitterSide < 0) {
			this.lastNegSideHitterUuid = hitter.getUUID();
		} else if (this.lastHitterSide > 0) {
			this.lastPosSideHitterUuid = hitter.getUUID();
		}
		if (!this.level().isClientSide() && this.lastHitterSide != 0 && !wasServe) {
			lockTeamHit(this.lastHitterSide, this.level().getGameTime(), 12);
		}
		if (!this.maidOwnedShuttle && hitter instanceof Player) {
			this.ownerUuid = hitter.getUUID();
		}
		this.bumpMotionRevision();
		this.bumpShotRevision();

		boolean legalHit = ScoreboardMatchRegistry.onBadmintonShuttleHit(this, hitter, wasServe);
		if (legalHit) {
			if (hitter instanceof net.minecraft.server.level.ServerPlayer) {
				io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(
						(net.minecraft.server.level.ServerPlayer) hitter, "badminton_first_serve");
			}
			checkNet(contact);
		} else {
			this.setPhysicsVelocity(Vec3.ZERO);
			this.setPointEnded(true);
		}

		ModNetworking.broadcastShuttleMotion(this);

		double hitSpd = finalVel.length();
		boolean fastSmash = actualSmash && hitSpd >= 2.45;
		float vol = actualJumpSmash ? 1.32F : (actualSmash ? (fastSmash ? 1.18F : 1.05F) : (float) Mth.clamp(0.60 + 0.35 * hitPower, 0.55, 0.95));
		float pitch = actualJumpSmash ? (fastSmash ? 1.95F : 1.85F) : (actualSmash ? (fastSmash ? 1.78F : 1.65F) : (float) Mth.clamp(1.25 + 0.30 * hitPower, 1.15, 1.60));
		this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
				SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, vol * 0.75F, pitch);
		if (actualSmash || actualJumpSmash) {
			this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
					SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS,
					actualJumpSmash ? 1.22F : (fastSmash ? 1.02F : 0.85F),
					fastSmash ? 1.70F : 1.55F);
			if (this.level() instanceof ServerLevel) {
				ServerLevel sw = (ServerLevel) this.level();
				sw.sendParticles(actualJumpSmash ? ParticleTypes.FLAME : ParticleTypes.CRIT,
						this.getX(), this.getY() + 0.14, this.getZ(),
						actualJumpSmash ? (fastSmash ? 18 : 14) : (fastSmash ? 12 : 8), 0.12, 0.12, 0.12, 0.05);
			}
		}
		return true;
	}

	private int courtHalfSide(Vec3 pos) {
		BadmintonCourtGeometry.CourtSpec spec = BadmintonCourtGeometry.findCourtSpec(this.level(), pos);
		return spec != null ? spec.sideSignOf(pos) : 0;
	}

	private void endPoint() {
		if (this.isPointEnded() || this.isReturning()) {
			return;
		}
		this.setPointEnded(true);
		this.setSmashShot(false);
		this.pointHadSmash = false;
		this.pointEndTicks = 0;
		this.setAwaitingServe(false);
		this.setPhysicsVelocity(Vec3.ZERO);
		this.setDeltaMovement(Vec3.ZERO);
	}

	private void startReturn() {
		if (this.matchBall && !this.level().isClientSide()
				&& ScoreboardMatchRegistry.getLoadedActiveBoard(this.level(), this.matchBoardPos, this.matchSessionUuid) == null) {
			this.discard();
			return;
		}
		LivingEntity recipient = resolveReturnRecipient();
		if (recipient == null || !(recipient instanceof Player) || this.maidOwnedShuttle) {
			finishReturnSilent(recipient);
			return;
		}
		if (this.matchBall || ScoreboardMatchRegistry.findMatchBoardForShuttle(this) != null) {
			finishReturnSilent(recipient);
			return;
		}
		this.returnTicks = 0;
		this.noPhysics = true;
		this.setPhysicsVelocity(Vec3.ZERO);
		this.setDeltaMovement(Vec3.ZERO);
		this.entityData.set(RETURNING, true);
	}

	private void finishReturnSilent(LivingEntity recipient) {
		if (!this.itemReturned && recipient != null) {
			this.itemReturned = true;
			if (this.matchBall) {
				ScoreboardBlockEntity board = ScoreboardMatchRegistry.getLoadedActiveBoard(
						this.level(), this.matchBoardPos, this.matchSessionUuid);
				if (board != null && board.isParticipant(recipient.getUUID())
						&& !ScoreboardMatchRegistry.hasMatchBallForSession(recipient, this.matchBoardPos, this.matchSessionUuid)) {
					ItemStack stack = MatchBallHelper.createMatchBall(
							ModItems.SHUTTLECOCK, 1, this.matchBoardPos, this.matchSessionUuid);
					if (recipient instanceof ServerPlayer) {
						MatchBallHelper.givePlayerMatchBall((ServerPlayer) recipient, stack);
					} else if (nonPlayerReturnHandler != null) {
						nonPlayerReturnHandler.accept(recipient, stack);
					}
				}
				this.discard();
				return;
			}
			ItemStack stack = new ItemStack(ModItems.SHUTTLECOCK);
			if (recipient instanceof ServerPlayer) {
				ServerPlayer sp = (ServerPlayer) recipient;
				boolean skipCreativeDup = sp.getAbilities().instabuild && hasAnyShuttlecock(sp);
				if (!skipCreativeDup && !sp.addItem(stack)) {
					sp.drop(stack, false);
				}
			} else if (nonPlayerReturnHandler != null) {
				nonPlayerReturnHandler.accept(recipient, stack);
			}
		}
		this.discard();
	}

	public void discardFromMatchCleanup() {
		if (this.matchBall) {
			this.discard();
			return;
		}
		this.refundItemBeforeDiscard();
		this.discard();
	}

	private void refundItemBeforeDiscard() {
		if (this.isRemoved() || this.itemReturned) {
			return;
		}
		LivingEntity target = resolveReturnRecipient();
		if (target == null) {
			return;
		}
		this.itemReturned = true;
		if (this.matchBall) {
			ScoreboardBlockEntity board = ScoreboardMatchRegistry.getLoadedActiveBoard(
					this.level(), this.matchBoardPos, this.matchSessionUuid);
			if (board != null && board.isParticipant(target.getUUID())
					&& !ScoreboardMatchRegistry.hasMatchBallForSession(target, this.matchBoardPos, this.matchSessionUuid)) {
				ItemStack stack = MatchBallHelper.createMatchBall(
						ModItems.SHUTTLECOCK, 1, this.matchBoardPos, this.matchSessionUuid);
				if (target instanceof ServerPlayer) {
					MatchBallHelper.givePlayerMatchBall((ServerPlayer) target, stack);
				} else if (nonPlayerReturnHandler != null) {
					nonPlayerReturnHandler.accept(target, stack);
				}
			}
			return;
		}
		ItemStack stack = new ItemStack(ModItems.SHUTTLECOCK);
		if (target instanceof ServerPlayer) {
			ServerPlayer sp = (ServerPlayer) target;
			boolean skipCreativeDup = sp.getAbilities().instabuild && hasAnyShuttlecock(sp);
			if (!skipCreativeDup && !sp.addItem(stack)) {
				sp.drop(stack, false);
			}
		} else if (nonPlayerReturnHandler != null) {
			nonPlayerReturnHandler.accept(target, stack);
		}
	}

	private static boolean hasAnyShuttlecock(ServerPlayer player) {
		if (player.getOffhandItem().is(ModItems.SHUTTLECOCK) || player.getMainHandItem().is(ModItems.SHUTTLECOCK)) {
			return true;
		}
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (player.getInventory().getItem(i).is(ModItems.SHUTTLECOCK)) {
				return true;
			}
		}
		return false;
	}

	private LivingEntity resolveReturnRecipient() {
		if (this.matchBall) {
			if (this.level().isClientSide()) {
				return null;
			}
			return ScoreboardMatchRegistry.resolveActiveMatchServerEntity(
					this.level(), this.matchBoardPos, this.matchSessionUuid);
		}
		if (!this.level().isClientSide() && ScoreboardMatchRegistry.findMatchBoardForShuttle(this) == null) {
			LivingEntity matchServer = ScoreboardMatchRegistry.resolveShuttleMatchServerEntity(this);
			if (matchServer != null) {
				return matchServer;
			}
		}
		if (this.ownerUuid != null && this.level() instanceof ServerLevel) {
			Entity e = ((ServerLevel) this.level()).getEntity(this.ownerUuid);
			if (e instanceof LivingEntity && e.isAlive()) {
				return (LivingEntity) e;
			}
		}
		Player closest = this.level().getNearestPlayer(
				this.getX(), this.getY(), this.getZ(), 64.0, p -> p.isAlive() && !p.isSpectator());
		if (closest != null) {
			return closest;
		}
		return null;
	}

	private void tickReturning() {
		this.returnTicks++;
		this.noPhysics = true;
		LivingEntity target = resolveReturnRecipient();
		if (target == null) {
			if (this.returnTicks > 40) {
				this.discard();
			}
			return;
		}
		Vec3 toTarget = target.getEyePosition().subtract(this.position());
		if (toTarget.length() < 0.95 || this.returnTicks > 40) {
			finishReturnSilent(target);
			return;
		}
		double spd = Math.min(1.40, 0.55 + 0.09 * this.returnTicks);
		Vec3 vel = toTarget.normalize().scale(spd);
		this.setPhysicsVelocity(vel);
		this.move(MoverType.SELF, vel);
		this.updateRotationFromVec(vel);
	}

	private void updateRotationFromVec(Vec3 velocity) {
		if (velocity == null) {
			return;
		}
		if (!Double.isFinite(velocity.x) || !Double.isFinite(velocity.y) || !Double.isFinite(velocity.z)) {
			return;
		}
		double h = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
		if (h > 1.0e-4) {
			float nextYaw = (float) (Mth.atan2(velocity.x, velocity.z) * 57.29577951308232);
			float nextPitch = (float) (-Mth.atan2(velocity.y, h) * 57.29577951308232);
			if (Float.isFinite(nextYaw) && Float.isFinite(nextPitch)) {
				this.setYRot(nextYaw);
				this.setXRot(Mth.clamp(nextPitch, -89.5F, 89.5F));
			}
		} else if (Math.abs(velocity.y) > 1.0e-4) {
			// 纯垂直飞行/急坠与 Y 轴共线时沿用现有水平 yaw，避免 atan2(0,0) 突变，仅更新安全俯仰角
			float nextPitch = velocity.y > 0.0 ? -88.0F : 88.0F;
			this.setXRot(nextPitch);
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		CompoundTag nbt = new CompoundTag();
		nbt.putInt("LifeTicks", this.lifeTicks);
		nbt.putBoolean("AwaitingServe", this.isAwaitingServe());
		nbt.putBoolean("MaidOwned", this.maidOwnedShuttle);
		nbt.putBoolean("MatchBall", this.matchBall);
		if (this.matchBoardPos != null) {
			nbt.putLong("MatchBoardPos", this.matchBoardPos.asLong());
		}
		if (this.matchSessionUuid != null) {
			nbt.store("MatchSession", UUIDUtil.CODEC, this.matchSessionUuid);
		}
		if (this.ownerUuid != null) {
			nbt.store("Owner", UUIDUtil.CODEC, this.ownerUuid);
		}
		GameData.write(output, nbt);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		CompoundTag nbt = GameData.read(input);
		this.lifeTicks = nbt.getIntOr("LifeTicks", 0);
		this.setAwaitingServe(nbt.getBooleanOr("AwaitingServe", false));
		this.maidOwnedShuttle = nbt.getBooleanOr("MaidOwned", false);
		this.matchBall = nbt.getBooleanOr("MatchBall", false);
		if (nbt.contains("MatchBoardPos")) {
			this.matchBoardPos = BlockPos.of(nbt.getLongOr("MatchBoardPos", 0L));
		}
		if (nbt.read("MatchSession", UUIDUtil.CODEC).isPresent()) {
			this.matchSessionUuid = nbt.read("MatchSession", UUIDUtil.CODEC).orElse(null);
		}
		if (nbt.read("Owner", UUIDUtil.CODEC).isPresent()) {
			this.ownerUuid = nbt.read("Owner", UUIDUtil.CODEC).orElse(null);
		}
	}

	@Override
	public boolean hurtServer(ServerLevel world, DamageSource source, float amount) {
		return false;
	}
}
