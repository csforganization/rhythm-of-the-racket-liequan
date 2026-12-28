package io.github.hiroaaaa.ballsports;

import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.core.match.MatchStamina;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModEntities;
import io.github.hiroaaaa.ballsports.core.registry.ModItemGroups;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.core.registry.ModSounds;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker;
import io.github.hiroaaaa.ballsports.core.util.BuilderPreviewState;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

/**
 * 乒乓球 Mod 跨加载器通用主入口（Fabric / Forge / NeoForge 共用）。
 */
public final class BallSportsMod {
	/** Stable namespace for registry keys, assets, saved games and network channels. */
	public static final String MOD_ID = "ballsports";
	public static final Logger LOGGER = LoggerFactory.getLogger("BallSports");

	private static boolean initialized;

	private BallSportsMod() {
	}

	/** 从当前加载器元数据动态读取版本号，用于 `/ballsports diag` 排查。 */
	public static String version() {
		return BallSportsServices.PLATFORM.modVersion();
	}

	/** 统一构造 Identifier，避免到处写字符串。 */
	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	/** 由各加载器主入口调用一次，顺序触发注册、网络、事件与可选联动。 */
	public static void init() {
		if (initialized) {
			return;
		}
		initialized = true;

		// Creative groups and card tables consult the policy during registration.
		io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig.load();
		Baseball.register();
		io.github.hiroaaaa.ballsports.whacamole.WhacAMole.register();
		ModItems.register();
		ModBlocks.register();
		ModItemGroups.register();
		ModEntities.register();
		ModSounds.register();
		ModNetworking.registerCommon();
		io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.load();
		registerServerEvents();
		io.github.hiroaaaa.ballsports.core.server.BallSportsCommands.register();
		if (BallSportsServices.hasMaidMod()) {
			BallSportsServices.PLATFORM.initOptionalMaidCommon();
		}

		LOGGER.info("[ballsports] 方庭球韵：洌泉 {} ({}) 已加载",
				version(), BallSportsServices.PLATFORM.loaderName());
	}

	/** 玩家进出服务器、挖块拦截与持拍移速加成。 */
	private static void registerServerEvents() {
		BallSportsServices.PLATFORM.registerMatchBallAntiDupeHooks();

		BallSportsServices.PLATFORM.registerServerPlayerJoin(joined -> {
			if (io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.shouldRunLoginSafetyDismount(
					io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.isModSeatEntity(joined.getVehicle()))) {
				io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.dismountEntitySafely(joined, true, true);
			}
			ScoreboardMatchRegistry.reclaimAllInvalidPlayerMatchBalls(joined);
			ModNetworking.syncConfigAccess(joined);
			ModNetworking.sendPaddlePose(joined, joined, PaddlePoseTracker.get(joined));
		});

		BallSportsServices.PLATFORM.registerServerPlayerDisconnect((server, player) -> {
			// Xiangqi keeps the seat reserved in an active match but must cancel outstanding offers.
			boolean suppressCallback = !(player.getVehicle() instanceof io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity);
			io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.dismountEntitySafely(player, suppressCallback, false);
			BuilderPreviewState.clearPlayer(player.getUUID());
			ModNetworking.notifyPlayerDisconnect(player);
			PaddlePoseTracker.forget(player.getUUID());
			io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.notifyPlayerDisconnect(server, player);
		});

		BallSportsServices.PLATFORM.registerServerWorldUnload(world -> {
			io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.dismountAllSeatedPlayersInWorld(world);
			ScoreboardMatchRegistry.unloadWorld(world);
			io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity.unloadWorld(world);
			io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity.unloadWorld(world);
		});

		BallSportsServices.PLATFORM.registerServerStopping(server -> {
			for (net.minecraft.server.level.ServerLevel world : server.getAllLevels()) {
				io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.dismountAllSeatedPlayersInWorld(world);
			}
		});

		// 主手球拍用于击球，副手球拍不妨碍使用主手工具。
		BallSportsServices.PLATFORM.registerPlayerBlockBreakBefore(
				(world, player, pos, state, blockEntity) ->
						!PingPongPaddleItem.isHoldingAnyPaddle(player) && !BadmintonRacketItem.isAnyRacket(player.getMainHandItem()));

		// 手里没拿球拍时把姿态复位；更新持拍移速加成、记分牌间歇倒计时与权威比赛体力条
		BallSportsServices.PLATFORM.registerEndServerTick(server -> {
			ScoreboardMatchRegistry.tickServer(server);
			io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanManager.tickServer(server);
			boolean validateMatchBallsThisTick = (server.getTickCount() % 10) == 0;
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				BuilderPreviewState.tick(player);
				io.github.hiroaaaa.ballsports.sport.volleyball.VolleyDive.tick(player);
				if (validateMatchBallsThisTick) {
					ScoreboardMatchRegistry.reclaimAllInvalidPlayerMatchBalls(player);
				}
				PaddlePoseTracker.State state = PaddlePoseTracker.get(player);
				boolean holdingPingPong = player.getMainHandItem().getItem() instanceof PingPongPaddleItem;
				boolean holdingBadminton = player.getMainHandItem().getItem() instanceof BadmintonRacketItem;
				boolean holdingMain = holdingPingPong || holdingBadminton;
				if ((!holdingPingPong || player.isSpectator() || !player.isAlive())
						&& state.setCharge(0, player.level().getGameTime())) {
					state.swingPower = 0.0F;
					PaddlePoseTracker.broadcast(server, player, false);
				}
				updatePaddleSpeedModifier(player, holdingPingPong ? state.paddleSpeedLevel : 0);
				updateBadmintonSpeedEffect(player, state, holdingBadminton);

				if (state.pendingBadmintonServeTicks > 0) {
					state.pendingBadmintonServeTicks--;
					if (state.pendingBadmintonServeTicks == 0) {
						completePendingPlayerBadmintonServe(player, state);
					}
				}

				// 比赛体力推进与跳跃软惩罚（台球比赛模式与手持台球杆时彻底屏蔽体力消耗；换边间歇期间免耗体并顺畅恢复）
				ScoreboardBlockEntity activeMatch = ScoreboardMatchRegistry.findActiveMatchForParticipant(player.level(), player.getUUID());
				boolean holdingBilliardsCue = BilliardsCueItem.isHoldingCue(player)
						|| BilliardsCueItem.isCueStack(player.getOffhandItem());
				boolean staminaActiveNow = !holdingBilliardsCue && activeMatch != null
						&& !activeMatch.isBilliardsMode() && activeMatch.isStaminaEnabled();
				boolean inIntermission = activeMatch != null && activeMatch.isIntermission();
				state.staminaActive = staminaActiveNow;
				double curX = player.getX();
				double curZ = player.getZ();
				double horizDelta = 0.0D;
				if (state.hasPrevStaminaPos) {
					double d = Math.hypot(curX - state.prevStaminaX, curZ - state.prevStaminaZ);
					horizDelta = d <= 4.0D ? d : 0.0D;
				}
				state.prevStaminaX = curX;
				state.prevStaminaZ = curZ;
				state.hasPrevStaminaPos = true;

				if (staminaActiveNow) {
					state.stamina = ScoreboardMatchRegistry.getStamina(player.getUUID());
					boolean onGroundNow = player.onGround();
					long worldNow = player.level().getGameTime();
					boolean swingingNow = state.isSwinging(worldNow) || state.pendingBadmintonServeTicks > 0;
					if (inIntermission) {
						state.wasOnGround = onGroundNow;
						state.staminaRecoverDelayTicks = 0;
						state.stamina = MatchStamina.recover(state.stamina, MatchStamina.IDLE_RECOVER_PER_TICK);
					} else {
						float drainMul = MatchStamina.drainMultiplier(activeMatch.getStaminaDrainPercent());
						if (state.wasOnGround && !onGroundNow && player.getDeltaMovement().y > 0.10) {
							state.stamina = MatchStamina.drain(state.stamina, MatchStamina.JUMP_DRAIN * drainMul);
							state.staminaRecoverDelayTicks = MatchStamina.IDLE_RECOVER_DELAY_TICKS;
							double jumpScale = MatchStamina.jumpVelocityScale(state.stamina);
							if (jumpScale < 0.999) {
								net.minecraft.world.phys.Vec3 v = player.getDeltaMovement();
								player.setDeltaMovement(v.x, v.y * jumpScale, v.z);
								player.hurtMarked = true;
							}
						}
						state.wasOnGround = onGroundNow;
						if (player.isSprinting()) {
							state.stamina = MatchStamina.drain(state.stamina, MatchStamina.SPRINT_DRAIN_PER_TICK * drainMul);
							state.staminaRecoverDelayTicks = MatchStamina.IDLE_RECOVER_DELAY_TICKS;
						} else if (onGroundNow && horizDelta > MatchStamina.WALK_MOVE_DEADZONE) {
							state.stamina = MatchStamina.drain(state.stamina, MatchStamina.WALK_DRAIN_PER_TICK * drainMul);
							state.staminaRecoverDelayTicks = MatchStamina.IDLE_RECOVER_DELAY_TICKS;
						} else if (horizDelta <= MatchStamina.WALK_MOVE_DEADZONE && !swingingNow) {
							if (state.staminaRecoverDelayTicks > 0) {
								state.staminaRecoverDelayTicks--;
							} else {
								state.stamina = MatchStamina.recover(state.stamina, MatchStamina.IDLE_RECOVER_PER_TICK);
							}
						} else if (swingingNow) {
							state.staminaRecoverDelayTicks = Math.max(state.staminaRecoverDelayTicks, 4);
						}
					}
					ScoreboardMatchRegistry.setStamina((net.minecraft.server.level.ServerLevel) player.level(), player.getUUID(), state.stamina);
					if (state.stamina <= MatchStamina.EXHAUSTED_THRESHOLD && player.isSprinting()) {
						player.setSprinting(false);
					}
				} else {
					state.stamina = MatchStamina.MAX_STAMINA;
					state.staminaRecoverDelayTicks = 0;
					state.wasOnGround = player.onGround();
				}

				if (state.lastSyncedStaminaActive != state.staminaActive
						|| Math.abs(state.lastSyncedStamina - state.stamina) >= 1.25F) {
					state.lastSyncedStaminaActive = state.staminaActive;
					state.lastSyncedStamina = state.stamina;
					PaddlePoseTracker.broadcast(server, player, true);
				}

				if (state.swingUntil > 0L && state.swingUntil <= player.level().getGameTime()) {
					state.swingUntil = 0L;
					state.swingPower = 0.0F;
				}
				if (holdingMain) {
					continue;
				}
				if (state.hand == PlayerHand.FOREHAND
						&& state.tilt == 0.0F && state.sideTilt == 0.0F
						&& state.swingUntil <= player.level().getGameTime()) {
					continue;
				}
				state.hand = PlayerHand.FOREHAND;
				state.tilt = 0.0F;
				state.sideTilt = 0.0F;
				state.swingUntil = 0L;
				state.swingPower = 0.0F;
				state.pendingBadmintonServeTicks = 0;
				PaddlePoseTracker.broadcast(server, player, true);
			}
		});
	}

	private static final Identifier PADDLE_SPEED_MODIFIER_ID = id("paddle_speed");

	private static void updatePaddleSpeedModifier(ServerPlayer player, int level) {
		AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (attr == null) {
			return;
		}
		int clamped = Math.max(0, Math.min(4, level));
		double targetAmount = clamped * 0.20;
		AttributeModifier existing = attr.getModifier(PADDLE_SPEED_MODIFIER_ID);
		if (clamped == 0) {
			if (existing != null) {
				attr.removeModifier(PADDLE_SPEED_MODIFIER_ID);
			}
			return;
		}
		if (existing != null && Math.abs(existing.amount() - targetAmount) < 1.0e-6) {
			return;
		}
		if (existing != null) {
			attr.removeModifier(PADDLE_SPEED_MODIFIER_ID);
		}
		attr.addTransientModifier(new AttributeModifier(
				PADDLE_SPEED_MODIFIER_ID,
				targetAmount,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}

	private static void updateBadmintonSpeedEffect(ServerPlayer player, PaddlePoseTracker.State state, boolean holdingBadminton) {
		net.minecraft.world.effect.MobEffectInstance existing =
				player.getEffect(net.minecraft.world.effect.MobEffects.SPEED);
		boolean shouldHave = holdingBadminton && state.badmintonSpeedLevel >= 1;
		if (shouldHave) {
			int amp = Math.max(0, Math.min(9, state.badmintonSpeedLevel - 1));
			boolean externalStronger = existing != null && existing.getDuration() > 25
					&& (existing.getAmplifier() > amp || existing.isVisible());
			if (!externalStronger && (existing == null || existing.getAmplifier() != amp || existing.getDuration() <= 10)) {
				player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
						net.minecraft.world.effect.MobEffects.SPEED, 20, amp, false, false, true));
				state.appliedBadmintonSpeed = true;
			}
		} else if (state.appliedBadmintonSpeed) {
			if (existing != null && existing.getDuration() <= 22 && !existing.isVisible()) {
				player.removeEffect(net.minecraft.world.effect.MobEffects.SPEED);
			}
			state.appliedBadmintonSpeed = false;
		}
	}

	private static void completePendingPlayerBadmintonServe(ServerPlayer player, PaddlePoseTracker.State state) {
		if (player.isRemoved() || player.isSpectator()) {
			return;
		}
		if (!(player.getMainHandItem().getItem() instanceof BadmintonRacketItem)) {
			return;
		}
		net.minecraft.world.item.ItemStack offhand = player.getOffhandItem();
		if (!offhand.is(io.github.hiroaaaa.ballsports.core.registry.ModItems.SHUTTLECOCK)) {
			return;
		}
		boolean isMatchBall = io.github.hiroaaaa.ballsports.core.match.MatchBallHelper.isMatchBall(offhand);
		net.minecraft.core.BlockPos itemBoardPos = io.github.hiroaaaa.ballsports.core.match.MatchBallHelper.getBoardPos(offhand);
		java.util.UUID itemSession = io.github.hiroaaaa.ballsports.core.match.MatchBallHelper.getSessionUuid(offhand);
		if (isMatchBall && !io.github.hiroaaaa.ballsports.core.match.MatchBallHelper.isValidHeldMatchBall(player.level(), player, offhand)) {
			offhand.setCount(0);
			return;
		}
		net.minecraft.world.level.Level world = player.level();
		if (io.github.hiroaaaa.ballsports.sport.badminton.item.ShuttlecockItem.hasLiveRallyShuttleNear(world, player.position())) {
			return;
		}
		io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry.CourtSpec spec =
				io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry.findCourtSpec(world, player.position());
		net.minecraft.world.phys.Vec3 ref = spec != null ? spec.center : player.position();
		if (!ScoreboardMatchRegistry.checkServeAllowed(player, ref)) {
			return;
		}
		ScoreboardBlockEntity board = ScoreboardMatchRegistry.findActiveMatchNear(world, ref);
		if (board != null && io.github.hiroaaaa.ballsports.sport.badminton.item.ShuttlecockItem.hasActiveMatchShuttle(
				world, spec, player.position())) {
			return;
		}
		if (isMatchBall || !player.getAbilities().instabuild) {
			offhand.shrink(1);
		}
		double stamMul = state.staminaActive ? MatchStamina.shotSpeedMultiplier(state.stamina) : 1.0;
		double yawRad = Math.toRadians(player.getYRot());
		double hx = -Math.sin(yawRad);
		double hz = Math.cos(yawRad);
		double rx = -hz;
		double rz = hx;
		boolean bh = state.pendingBadmintonServeBackhand;
		net.minecraft.world.phys.Vec3 launchOrigin = new net.minecraft.world.phys.Vec3(
				player.getX() + hx * (bh ? 0.50 : 0.45) + rx * (bh ? 0.0 : 0.25),
				player.getY() + (bh ? 1.05 : 0.92),
				player.getZ() + hz * (bh ? 0.50 : 0.45) + rz * (bh ? 0.0 : 0.25));
		net.minecraft.world.phys.Vec3 vel = io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry
				.solvePlayerUnderhandServe(world, launchOrigin, player.position(),
						player.getYRot(), bh, state.pendingBadmintonServeUseCharge,
						state.pendingBadmintonServePower, state.pendingBadmintonServeTier, stamMul);
		int side = spec != null ? spec.sideSignOf(player.position()) : 0;
		if (side == 0 && board != null) {
			side = board.assignedSideSign(player.getUUID());
		}
		io.github.hiroaaaa.ballsports.sport.badminton.entity.ShuttlecockEntity shuttle =
				io.github.hiroaaaa.ballsports.sport.badminton.entity.ShuttlecockEntity.launchUnderhandServe(
						world, player, vel, bh, false,
						itemBoardPos != null ? itemBoardPos : (board != null ? board.getBlockPos() : null), side);
		if (isMatchBall && shuttle != null) {
			shuttle.setMatchBallInfo(true,
					itemBoardPos != null ? itemBoardPos : (board != null ? board.getBlockPos() : null),
					itemSession);
		}
		if (state.staminaActive) {
			double tierPwr = state.pendingBadmintonServeUseCharge
					? state.pendingBadmintonServePower
					: io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonPhysics.powerForTier(state.pendingBadmintonServeTier);
			float drainMul = board != null
					? MatchStamina.drainMultiplier(board.getStaminaDrainPercent())
					: ScoreboardMatchRegistry.getStaminaDrainMultiplier(world, player.getUUID());
			state.stamina = MatchStamina.drain(state.stamina,
					MatchStamina.badmintonHitCost(tierPwr, false, false) * 0.6F * drainMul);
		}
	}
}
