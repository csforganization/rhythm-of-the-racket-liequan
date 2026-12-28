package io.github.hiroaaaa.ballsports.core.net;

import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.match.MatchStamina;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.sport.badminton.entity.ShuttlecockEntity;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.core.util.ArmPose;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.core.util.StrokeType;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

/**
 * 球拍与记分牌网络协议。
 *
 * <pre>
 * 上行 C2S  paddle_action ：玩家的持拍交互
 *            0 = POSE  拍形/手型变了（滚轮、切正反手）
 *            1 = SWING 松手挥拍，带蓄力力度 → 服务端做命中判定与物理出球
 *            2 = CHARGE 同步蓄力按键，用于远端引拍动作
 *            3 = BALL_CAM 跟球视角开/关
 * 下行 S2C  paddle_pose ：服务端广播某玩家的权威持拍状态（第三人称渲染 / 自己对齐）
 * 下行 S2C  ball_motion ：击球瞬间广播球的新速度与自旋
 * </pre>
 *
 * 所有游戏逻辑都只在服务端执行（server.execute 里），客户端永远不能直接改球的状态。
 */
public final class ModNetworking {

	public static final Identifier ACTION_CHANNEL = BallSportsMod.id("paddle_action");
	public static final Identifier POSE_CHANNEL = BallSportsMod.id("paddle_pose");
	public static final Identifier MOTION_CHANNEL = BallSportsMod.id("ball_motion");
	public static final Identifier VOLLEY_MOTION_CHANNEL = BallSportsMod.id("volley_motion");
	public static final Identifier SHUTTLE_MOTION_CHANNEL = BallSportsMod.id("shuttle_motion");
	public static final Identifier BADMINTON_SWING_CHANNEL = BallSportsMod.id("badminton_swing");
	public static final Identifier BADMINTON_SERVE_CHANNEL = BallSportsMod.id("badminton_serve");
	public static final Identifier SCOREBOARD_ACTION_CHANNEL = BallSportsMod.id("scoreboard_action");
	public static final Identifier SCOREBOARD_RULE_CHANNEL = BallSportsMod.id("scoreboard_rule");
	public static final Identifier MATCH_CONFIG_SYNC_CHANNEL = BallSportsMod.id("match_config_sync");
	public static final Identifier SERVER_CONFIG_SET_CHANNEL = BallSportsMod.id("server_config_set");
	public static final Identifier SERVER_CONFIG_SYNC_CHANNEL = BallSportsMod.id("server_config_sync");
	public static final Identifier SERVER_CONFIG_ACCESS_CHANNEL = BallSportsMod.id("server_config_access");
	public static final Identifier SETTINGS_CHANNEL = BallSportsMod.id("player_settings");
	public static final Identifier ENTITY_ANIM_CHANNEL = BallSportsMod.id("entity_anim");
	public static final Identifier PINGPONG_HIT_VFX_CHANNEL = BallSportsMod.id("pingpong_hit_vfx");

	/** 动作 ID */
	public static final byte ACTION_POSE = 0;
	public static final byte ACTION_SWING = 1;
	public static final byte ACTION_CHARGE = 2;
	public static final byte ACTION_HAND_MODE = 3;
	public static final byte ACTION_SMASH_ACTIVATE = 4;
	public static final byte ACTION_BADMINTON_STATE = 5;
	public static final byte ACTION_TWIDDLE = 6;
	public static final byte ACTION_HIDDEN_SERVE = 7;

	/** 实体骨骼动画同步包运动类型标识（服务端广播与客户端缓存共用）。 */
	public static final byte ENTITY_ANIM_SPORT_PINGPONG = 0;
	public static final byte ENTITY_ANIM_SPORT_BADMINTON = 1;
	public static final byte ENTITY_ANIM_SPORT_BILLIARDS = 2;

	public static final int PINGPONG_SWING_TICKS = 6;
	private static final int TWIDDLE_COOLDOWN_TICKS = 6;
	private static final int BADMINTON_SERVE_ANIM_TICKS = 11;
	private static final int BADMINTON_CLEAR_ANIM_TICKS = 9;
	private static final int BADMINTON_SMASH_ANIM_TICKS = 10;
	private static final int BADMINTON_SCOOP_ANIM_TICKS = 7;

	/** 核心精准命中半径（格） */
	private static final double CORE_HIT_DISTANCE = 1.20;
	/** 宽松概率命中最大半径（格） */
	private static final double HIT_REACH = 2.15;
	/** 台内短球时的精准与最大击球半径（格） */
	private static final double IN_TABLE_CORE_DISTANCE = 1.95;
	private static final double IN_TABLE_HIT_REACH = 2.60;
	/** 同一个玩家两次挥拍之间的最小间隔（tick），防连点刷包 */
	private static final int SWING_COOLDOWN_TICKS = 2;

	/** 记录每个玩家上次挥拍的游戏时间，用于限流 */
	private static final Map<UUID, Long> LAST_SWING = new HashMap<>();
	/** 记录每个玩家上次倒板的时间（6 tick 防连发）。 */
	private static final Map<UUID, Long> LAST_TWIDDLE = new HashMap<>();

	private ModNetworking() {
	}

	private static void logMalformedPacket(Identifier channel, ServerPlayer player) {
		BallSportsMod.LOGGER.debug("忽略格式错误的客户端包 {} from {}", channel,
				player == null ? "<unknown>" : player.getName().getString());
	}

	// ==================================================================
	// 注册
	// ==================================================================

	/** 两端共用：注册服务端接收器。 */
	public static void registerCommon() {
		BallSportsServices.PLATFORM.registerC2S(ACTION_CHANNEL, (server, player, buf) -> {
			if (buf.readableBytes() < 10) {
				logMalformedPacket(ACTION_CHANNEL, player);
				return null;
			}
			byte action = buf.readByte();
			float a = buf.readFloat();
			float b = buf.readFloat();
			byte handId = buf.readByte();
			int forwardInput = buf.isReadable() ? buf.readByte() : 0;
			boolean sneaking = buf.isReadable() && buf.readBoolean();
			float yawSwipeDeg = buf.readableBytes() >= 4 ? buf.readFloat() : 0.0F;
			if (!Float.isFinite(a) || !Float.isFinite(b) || !Float.isFinite(yawSwipeDeg)) return null;
			if (action == 99) {
				return () -> {
					if (BallSportsServerConfig.isItemEnabled(ModItems.VOLLEYBALL)) {
						io.github.hiroaaaa.ballsports.sport.volleyball.VolleyballEntity.swing(player, (int) a, handId, (int) b);
					}
				};
			}
			return () -> handleAction(player, action, a, b, handId, forwardInput, sneaking, yawSwipeDeg);
		});

		BallSportsServices.PLATFORM.registerC2S(SCOREBOARD_ACTION_CHANNEL, (server, player, buf) -> {
			if (buf.readableBytes() < 9) {
				logMalformedPacket(SCOREBOARD_ACTION_CHANNEL, player);
				return null;
			}
			BlockPos pos = buf.readBlockPos();
			int action = buf.readVarInt();
			return () -> {
				if (player.level().hasChunkAt(pos)
						&& player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 144.0) {
					net.minecraft.world.level.block.entity.BlockEntity be = player.level().getBlockEntity(pos);
					if (be instanceof io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity
							&& BallSportsServerConfig.isBlockEnabled(be.getBlockState())) {
						((io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity) be).handleGuiAction(player, action);
					}
				}
			};
		});

		BallSportsServices.PLATFORM.registerC2S(SCOREBOARD_RULE_CHANNEL, (server, player, buf) -> {
			if (buf.readableBytes() < 11) {
				logMalformedPacket(SCOREBOARD_RULE_CHANNEL, player);
				return null;
			}
			BlockPos pos = buf.readBlockPos();
			String ruleId = buf.readUtf(64);
			boolean isStep = buf.readBoolean();
			int valueOrDir = buf.readVarInt();
			return () -> {
				if (player.level().hasChunkAt(pos)
						&& player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 144.0) {
					net.minecraft.world.level.block.entity.BlockEntity be = player.level().getBlockEntity(pos);
					if (be instanceof io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity
							&& BallSportsServerConfig.isBlockEnabled(be.getBlockState())) {
						io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity board =
								(io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity) be;
						if (board.canManageMatch(player)) {
							if (isStep) {
								board.stepRuleOption(ruleId, valueOrDir);
							} else {
								board.applyRuleOptionInt(ruleId, valueOrDir);
							}
						} else {
							player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.ballsports.config.no_permission")
									.withStyle(net.minecraft.ChatFormatting.RED));
						}
					}
				}
			};
		});

		BallSportsServices.PLATFORM.registerC2S(SERVER_CONFIG_SET_CHANNEL, (server, player, buf) -> {
			boolean game = buf.readBoolean();
			String id = buf.readUtf(128);
			boolean disabled = buf.readBoolean();
			if (buf.isReadable()) return null;
			return () -> {
				if (!mayConfigure(player)) {
					syncConfigAccess(player);
					player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.ballsports.config.no_permission")
							.withStyle(net.minecraft.ChatFormatting.RED));
					return;
				}
				if (!BallSportsServerConfig.setDisabled(game, id, disabled)) {
					sendServerConfigToPlayer(player);
					player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.ballsports.config.save_failed")
							.withStyle(net.minecraft.ChatFormatting.RED));
					return;
				}
				for (ServerPlayer p : server.getPlayerList().getPlayers()) sendServerConfigToPlayer(p);
			};
		});

		BallSportsServices.PLATFORM.registerC2S(MATCH_CONFIG_SYNC_CHANNEL, (server, player, buf) -> {
			if (buf.readableBytes() < 4) {
				logMalformedPacket(MATCH_CONFIG_SYNC_CHANNEL, player);
				return null;
			}
			int sportId = buf.readVarInt();
			String ruleId = buf.readUtf(64);
			boolean isStep = buf.readBoolean();
			int valueOrDir = buf.readVarInt();
			return () -> {
				io.github.hiroaaaa.ballsports.core.match.SportType sport =
						io.github.hiroaaaa.ballsports.core.match.SportType.byId(sportId);
				if (mayConfigure(player)) {
					if (io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.applyGlobalExtRule(ruleId, isStep, valueOrDir)) {
						io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity.propagateGlobalDefaultsToAll(server, ruleId);
					} else {
						if (isStep) {
							io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.stepDefaultRule(sport, ruleId, valueOrDir);
						} else {
							io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.setDefaultRuleInt(sport, ruleId, valueOrDir);
						}
						ScoreboardMatchRegistry.propagateGlobalConfigToWaitingBoards(sport);
					}
					broadcastMatchConfigSync(server);
				} else {
					syncConfigAccess(player);
					player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.ballsports.config.no_permission")
							.withStyle(net.minecraft.ChatFormatting.RED));
				}
			};
		});

		BallSportsServices.PLATFORM.registerC2S(SETTINGS_CHANNEL, (server, player, buf) -> {
			if (buf.readableBytes() < 6) {
				logMalformedPacket(SETTINGS_CHANNEL, player);
				return null;
			}
			boolean serveMode = buf.readBoolean();
			boolean prefAutoHand = buf.readBoolean();
			boolean prefAutoTilt = buf.readBoolean();
			boolean prefAutoSide = buf.readBoolean();
			boolean prefAutoPower = buf.readBoolean();
			int paddleSpeedLevel = Math.max(0, Math.min(4, buf.readVarInt()));
			boolean showStaminaHud = !buf.isReadable() || buf.readBoolean();
			int badmintonSpeedLevel = buf.isReadable() ? Math.max(0, Math.min(10, buf.readVarInt())) : 2;
			return () -> {
				PaddlePoseTracker.State state = PaddlePoseTracker.get(player);
				state.serveMode = serveMode;
				state.prefAutoHand = prefAutoHand;
				state.prefAutoTilt = prefAutoTilt;
				state.prefAutoSide = prefAutoSide;
				state.prefAutoPower = prefAutoPower;
				state.paddleSpeedLevel = paddleSpeedLevel;
				state.showStaminaHud = showStaminaHud;
				state.badmintonSpeedLevel = badmintonSpeedLevel;
			};
		});

		BallSportsServices.PLATFORM.registerC2S(BADMINTON_SWING_CHANNEL, (server, player, buf) -> {
			if (buf.readableBytes() < 6) {
				logMalformedPacket(BADMINTON_SWING_CHANNEL, player);
				return null;
			}
			float power = buf.readFloat();
			if (!Float.isFinite(power)) return null;
			boolean rightButton = buf.readBoolean();
			boolean airborne = buf.readBoolean();
			return () -> handleBadmintonSwing(player, power, rightButton, airborne);
		});

		BallSportsServices.PLATFORM.registerC2S(BADMINTON_SERVE_CHANNEL, (server, player, buf) -> {
			boolean backhandStyle = !buf.isReadable() || buf.readBoolean();
			boolean useChargePower = buf.isReadable() && buf.readBoolean();
			float chargePower = buf.readableBytes() >= 4 ? buf.readFloat() : 0.5F;
			if (!Float.isFinite(chargePower)) return null;
			int fallbackTier = buf.isReadable() ? buf.readVarInt() : 5;
			return () -> handleBadmintonServe(player, backhandStyle, useChargePower, chargePower, fallbackTier);
		});

		io.github.hiroaaaa.ballsports.card.CardTableBlockEntity.register();
		io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity.register();
		io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork.registerCommon();
		io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork.registerCommon();
	}

	public static void sendScoreboardAction(BlockPos pos, int action) {
		BallSportsServices.PLATFORM.sendToServer(SCOREBOARD_ACTION_CHANNEL, buf -> {
			buf.writeBlockPos(pos);
			buf.writeVarInt(action);
		});
	}

	public static void sendScoreboardRule(BlockPos pos, String ruleId, boolean isStep, int valueOrDir) {
		BallSportsServices.PLATFORM.sendToServer(SCOREBOARD_RULE_CHANNEL, buf -> {
			buf.writeBlockPos(pos);
			buf.writeUtf(ruleId, 64);
			buf.writeBoolean(isStep);
			buf.writeVarInt(valueOrDir);
		});
	}

	public static void sendGlobalMatchRule(String ruleId, boolean isStep, int valueOrDir) {
		sendGlobalMatchRule(io.github.hiroaaaa.ballsports.core.match.SportType.PINGPONG, ruleId, isStep, valueOrDir);
	}

	public static void sendGlobalMatchRule(io.github.hiroaaaa.ballsports.core.match.SportType sport,
											 String ruleId, boolean isStep, int valueOrDir) {
		if (!BallSportsServerConfig.canClientViewServerConfig()) return;
		int sportId = sport != null ? sport.id : io.github.hiroaaaa.ballsports.core.match.SportType.PINGPONG.id;
		BallSportsServices.PLATFORM.sendToServer(MATCH_CONFIG_SYNC_CHANNEL, buf -> {
			buf.writeVarInt(sportId);
			buf.writeUtf(ruleId, 64);
			buf.writeBoolean(isStep);
			buf.writeVarInt(valueOrDir);
		});
	}

	public static void sendDisabled(boolean game, String id, boolean disabled) {
		if (!BallSportsServerConfig.canClientViewServerConfig()) return;
		BallSportsServices.PLATFORM.sendToServer(SERVER_CONFIG_SET_CHANNEL, buf -> {
			buf.writeBoolean(game);
			buf.writeUtf(id, 128);
			buf.writeBoolean(disabled);
		});
	}

	public static boolean mayConfigure(ServerPlayer player) {
		if (player == null || !player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) return false;
		net.minecraft.server.MinecraftServer server = player.level().getServer();
		return server.getPlayerList().getOps().get(player.nameAndId()) != null || server.isSingleplayerOwner(player.nameAndId());
	}

	private static void sendMatchConfigToPlayer(ServerPlayer player) {
		if (!mayConfigure(player) || !BallSportsServices.PLATFORM.canSendToPlayer(player, MATCH_CONFIG_SYNC_CHANNEL)) {
			return;
		}
		BallSportsServices.PLATFORM.sendToPlayer(player, MATCH_CONFIG_SYNC_CHANNEL,
				io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig::writeAllToBuf);
	}

	private static void sendServerConfigToPlayer(ServerPlayer player) {
		if (!mayConfigure(player) || !BallSportsServices.PLATFORM.canSendToPlayer(player, SERVER_CONFIG_SYNC_CHANNEL)) {
			return;
		}
		BallSportsServices.PLATFORM.sendToPlayer(player, SERVER_CONFIG_SYNC_CHANNEL,
				io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig::writeToBuf);
	}

	/** Per-table state travels separately. Global defaults and policy are only sent to operators. */
	public static void syncConfigAccess(ServerPlayer player) {
		if (player == null || !BallSportsServices.PLATFORM.canSendToPlayer(player, SERVER_CONFIG_ACCESS_CHANNEL)) {
			return;
		}
		boolean allowed = mayConfigure(player);
		BallSportsServices.PLATFORM.sendToPlayer(player, SERVER_CONFIG_ACCESS_CHANNEL, buf -> buf.writeBoolean(allowed));
		if (allowed) {
			sendMatchConfigToPlayer(player);
			sendServerConfigToPlayer(player);
		}
	}

	/** Clears per-player packet rate-limit state when a client leaves the server. */
	public static void notifyPlayerDisconnect(ServerPlayer player) {
		if (player == null) {
			return;
		}
		UUID uuid = player.getUUID();
		LAST_SWING.remove(uuid);
		LAST_TWIDDLE.remove(uuid);
	}

	public static void broadcastMatchConfigSync(net.minecraft.server.MinecraftServer server) {
		if (server == null) {
			return;
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			sendMatchConfigToPlayer(p);
		}
	}

	/** 客户端注入的当前手型序号提供器（避免通用网络类静态引用客户端状态类）。 */
	private static volatile IntSupplier clientHandOrdinalSupplier = () -> PlayerHand.FOREHAND.ordinal();

	public static void setClientHandSupplier(IntSupplier supplier) {
		clientHandOrdinalSupplier = supplier != null ? supplier : () -> PlayerHand.FOREHAND.ordinal();
	}

	/** 广播非玩家实体（女仆）的挥拍或胜利庆祝动作给周围跟踪客户端。 */
	public static void broadcastEntityAnim(ServerLevel world, Entity actor, byte sportType,
										   PlayerHand hand, StrokeType stroke, float power,
										   int swingDurationTicks, int celebrationTicks) {
		if (world == null || actor == null) {
			return;
		}
		final int entityId = actor.getId();
		final byte hId = (byte) (hand != null ? hand.ordinal() : 0);
		final byte sId = (byte) (stroke != null ? stroke.ordinal() : 0);
		java.util.Set<ServerPlayer> receivers = new java.util.HashSet<ServerPlayer>(
				BallSportsServices.PLATFORM.trackingPlayers(actor));
		for (ServerPlayer p : world.players()) {
			if (p.distanceToSqr(actor) <= 112.0 * 112.0) {
				receivers.add(p);
			}
		}
		receivers.forEach(BallSportsServices.PLATFORM.publicPacket(ENTITY_ANIM_CHANNEL, buf -> {
			buf.writeVarInt(entityId);
			buf.writeByte(sportType);
			buf.writeByte(hId);
			buf.writeByte(sId);
			buf.writeFloat(power);
			buf.writeVarInt(swingDurationTicks);
			buf.writeVarInt(celebrationTicks);
		}));
	}

	// ==================================================================
	// 客户端 → 服务端
	// ==================================================================

	/** 拍形/手型变了（滚轮调节、切正反手、切槽位读档）。 */
	public static void sendPose(double tilt, double sideTilt, PlayerHand hand) {
		BallSportsServices.PLATFORM.sendToServer(ACTION_CHANNEL, buf -> {
			buf.writeByte(ACTION_POSE);
			buf.writeFloat((float) tilt);
			buf.writeFloat((float) sideTilt);
			buf.writeByte((byte) hand.ordinal());
		});
	}

	public static void sendVolley(int tier, int action, int forward) {
		BallSportsServices.PLATFORM.sendToServer(ACTION_CHANNEL, buf -> {
			buf.writeByte(99);
			buf.writeFloat(tier);
			buf.writeFloat(forward);
			buf.writeByte(action);
		});
	}

	public static void sendSwing(double power) {
		sendSwing(power, false);
	}

	/**
	 * 松手挥拍。
	 *
	 * @param power       蓄力力度 0~1
	 * @param rightButton true = 右键（搓球/削球），false = 左键（攻球/弧圈）
	 */
	public static void sendSwing(double power, boolean rightButton) {
		sendSwing(power, rightButton, 0);
	}

	/**
	 * 松手挥拍。
	 *
	 * @param power       蓄力力度 0~1
	 * @param rightButton true = 右键（搓球/削球），false = 左键（攻球/弧圈）
	 * @param strafeDir   -1 = 按住 A（向左变线），+1 = 按住 D（向右变线），0 = 无横向变线按键
	 */
	public static void sendSwing(double power, boolean rightButton, int strafeDir) {
		sendSwing(power, rightButton, strafeDir, 0, false, 0.0F);
	}

	/**
	 * 松手挥拍（含 Stage 1 直觉造转输入：前推/后拉 + 潜行下蹲 + 视角横向挥动）。
	 *
	 * @param power        蓄力力度 0~1
	 * @param rightButton  true = 右键（搓球/削球），false = 左键（攻球/弧圈）
	 * @param strafeDir    -1 = A（向左变线），+1 = D（向右变线），0 = 无
	 * @param forwardInput +1 = W（前压上旋），-1 = S，0 = 无
	 * @param sneaking     true = 按住 Shift（下蹲搓削下旋）
	 * @param yawSwipeDeg  近期水平视角横扫角度（deg）
	 */
	public static void sendSwing(double power, boolean rightButton, int strafeDir,
								 int forwardInput, boolean sneaking, float yawSwipeDeg) {
		final int handId = ballSportsClientHand();
		final int packed = (handId & 0x7F) | (rightButton ? 0x80 : 0);
		final byte clampedFwd = (byte) Math.max(-1, Math.min(1, forwardInput));
		final float clampedYaw = Float.isNaN(yawSwipeDeg) ? 0.0F : Math.max(-45.0F, Math.min(45.0F, yawSwipeDeg));
		BallSportsServices.PLATFORM.sendToServer(ACTION_CHANNEL, buf -> {
			buf.writeByte(ACTION_SWING);
			buf.writeFloat((float) power);
			buf.writeFloat((float) strafeDir);
			buf.writeByte((byte) packed);
			buf.writeByte(clampedFwd);
			buf.writeBoolean(sneaking);
			buf.writeFloat(clampedYaw);
		});
	}

	/** Send the key transition only. Peers interpolate the windup without per-tick packets. */
	public static void sendCharge(int button) {
		BallSportsServices.PLATFORM.sendToServer(ACTION_CHANNEL, buf -> {
			buf.writeByte(ACTION_CHARGE);
			buf.writeFloat(0.0F);
			buf.writeFloat(0.0F);
			buf.writeByte(button);
		});
	}

	/** 自动/手动正反手模式开关。 */
	public static void sendHandMode(boolean autoHand) {
		final int handId = ballSportsClientHand();
		BallSportsServices.PLATFORM.sendToServer(ACTION_CHANNEL, buf -> {
			buf.writeByte(ACTION_HAND_MODE);
			buf.writeFloat(autoHand ? 1.0F : 0.0F);
			buf.writeFloat(0.0F);
			buf.writeByte((byte) handId);
		});
	}

	/** 激活必杀模式。 */
	public static void sendSmashActivate() {
		final int handId = ballSportsClientHand();
		BallSportsServices.PLATFORM.sendToServer(ACTION_CHANNEL, buf -> {
			buf.writeByte(ACTION_SMASH_ACTIVATE);
			buf.writeFloat(0.0F);
			buf.writeFloat(0.0F);
			buf.writeByte((byte) handId);
		});
	}

	/** 按 B 键切换定制乒乓球拍的正反手击球胶皮面（红 <-> 黑倒板）。 */
	public static void sendTwiddlePaddle() {
		final int handId = ballSportsClientHand();
		BallSportsServices.PLATFORM.sendToServer(ACTION_CHANNEL, buf -> {
			buf.writeByte(ACTION_TWIDDLE);
			buf.writeFloat(0.0F);
			buf.writeFloat(0.0F);
			buf.writeByte((byte) handId);
		});
	}

	/** 触发乒乓球遮挡发球准备动作（侧身+副手掩护，在发球击球瞬间隐蔽旋转与轨迹线索）。 */
	public static void sendHiddenServe() {
		final int handId = ballSportsClientHand();
		BallSportsServices.PLATFORM.sendToServer(ACTION_CHANNEL, buf -> {
			buf.writeByte(ACTION_HIDDEN_SERVE);
			buf.writeFloat(0.0F);
			buf.writeFloat(0.0F);
			buf.writeByte((byte) handId);
		});
	}

	/** 同步客户端设置菜单选项到服务端。 */
	public static void sendPlayerSettings(boolean serveMode, boolean autoHand, boolean autoTilt,
										  boolean autoSide, boolean autoPower, int paddleSpeedLevel,
										  boolean showStaminaHud, int badmintonSpeedLevel) {
		final int clampedSpeed = Math.max(0, Math.min(4, paddleSpeedLevel));
		final int clampedBadmintonSpeed = Math.max(0, Math.min(10, badmintonSpeedLevel));
		BallSportsServices.PLATFORM.sendToServer(SETTINGS_CHANNEL, buf -> {
			buf.writeBoolean(serveMode);
			buf.writeBoolean(autoHand);
			buf.writeBoolean(autoTilt);
			buf.writeBoolean(autoSide);
			buf.writeBoolean(autoPower);
			buf.writeVarInt(clampedSpeed);
			buf.writeBoolean(showStaminaHud);
			buf.writeVarInt(clampedBadmintonSpeed);
		});
	}

	/** 客户端同步羽毛球持拍待发就绪、正反手发球式与右键/左键蓄力状态给服务端及周围玩家。 */
	public static void sendBadmintonPose(byte holdState, boolean backhandServe, float chargeRatio) {
		final float clampedCharge = Mth.clamp(chargeRatio, 0.0F, 1.0F);
		BallSportsServices.PLATFORM.sendToServer(ACTION_CHANNEL, buf -> {
			buf.writeByte(ACTION_BADMINTON_STATE);
			buf.writeFloat(clampedCharge);
			buf.writeFloat(backhandServe ? 1.0F : 0.0F);
			buf.writeByte(holdState);
		});
	}

	/** 客户端发送羽毛球挥拍（短按档位/长按蓄力 + 左右键 + 空中跳杀）。 */
	public static void sendBadmintonSwing(double power, boolean rightButton, boolean airborne) {
		BallSportsServices.PLATFORM.sendToServer(BADMINTON_SWING_CHANNEL, buf -> {
			buf.writeFloat((float) power);
			buf.writeBoolean(rightButton);
			buf.writeBoolean(airborne);
		});
	}

	/** 客户端发送羽毛球双模式发球（反手/正手 + 连续蓄力或回落档位）。 */
	public static void sendBadmintonServe(boolean backhandStyle, boolean useChargePower,
										  float chargePower, int fallbackTier) {
		final float clampedPower = Mth.clamp(chargePower, 0.05F, 1.0F);
		final int clampedTier = Mth.clamp(fallbackTier, 1, 9);
		BallSportsServices.PLATFORM.sendToServer(BADMINTON_SERVE_CHANNEL, buf -> {
			buf.writeBoolean(backhandStyle);
			buf.writeBoolean(useChargePower);
			buf.writeFloat(clampedPower);
			buf.writeVarInt(clampedTier);
		});
	}

	/** 小工具：取当前客户端手型序号（经由客户端初始化注入回调，避免通用类依赖客户端状态）。 */
	private static int ballSportsClientHand() {
		return clientHandOrdinalSupplier.getAsInt();
	}

	// ==================================================================
	// 服务端 → 客户端
	// ==================================================================

	/** 服务端：把一个玩家的持拍状态发给指定接收者。 */
	public static void sendPaddlePose(ServerPlayer receiver, ServerPlayer owner,
									  PaddlePoseTracker.State state) {
		BallSportsServices.PLATFORM.sendToPlayer(receiver, POSE_CHANNEL, paddlePose(owner, state));
	}

	public static void broadcastPaddlePose(ServerPlayer owner, PaddlePoseTracker.State state, boolean includeSelf) {
		BallSportsServices.PLATFORM.sendToTracking(owner, includeSelf ? owner : null, POSE_CHANNEL, paddlePose(owner, state));
	}

	private static Consumer<FriendlyByteBuf> paddlePose(ServerPlayer owner, PaddlePoseTracker.State state) {
		return buf -> {
			buf.writeUUID(owner.getUUID());
			buf.writeFloat(state.tilt);
			buf.writeFloat(state.sideTilt);
			buf.writeByte((byte) state.hand.ordinal());
			buf.writeFloat(state.swingPower);
			buf.writeBoolean(state.autoHand);
			buf.writeByte((byte) state.lastStroke.ordinal());
			buf.writeFloat(state.smashMeter);
			buf.writeBoolean(state.smashActive);
			buf.writeFloat(state.stamina);
			buf.writeBoolean(state.staminaActive);
			buf.writeByte(state.badmintonHoldState);
			buf.writeBoolean(state.badmintonServeBackhand);
			buf.writeFloat(state.badmintonHoldCharge);
			buf.writeVarInt(state.swingDurationTicks);
			buf.writeVarInt(state.hiddenServeRemainingTicks(owner.level().getGameTime()));
			buf.writeByte(state.chargeAt(owner.level().getGameTime()));
		};
	}

	public static void broadcastVolleyMotion(Entity ball, boolean hold) {
		Vec3 pos = ball.position(), velocity = ball.getDeltaMovement();
		BallSportsServices.PLATFORM.sendToTracking(ball, null, VOLLEY_MOTION_CHANNEL, buf -> {
			buf.writeVarInt(ball.getId());
			Vec3.STREAM_CODEC.encode(buf, pos);
			Vec3.STREAM_CODEC.encode(buf, velocity);
			buf.writeBoolean(hold);
		});
	}

	private static ServerPlayer ownerInLevel(ServerLevel world, UUID id) {
		Entity owner = id == null ? null : world.getEntity(id);
		return owner instanceof ServerPlayer ? (ServerPlayer) owner : null;
	}

	/** 服务端：把羽毛球的最新位置 / 速度 / 扣杀标记与修订号推给所有能看到它的玩家。 */
	public static void broadcastShuttleMotion(ShuttlecockEntity shuttle) {
		if (!(shuttle.level() instanceof ServerLevel)) {
			return;
		}
		final ServerLevel serverWorld = (ServerLevel) shuttle.level();
		final int shuttleId = shuttle.getId();
		final Vec3 pos = shuttle.position();
		final Vec3 vel = shuttle.getPhysicsVelocity();
		final boolean smashShot = shuttle.isSmashShot();
		final int revision = shuttle.getMotionRevision();

		BallSportsServices.PLATFORM.sendToTracking(shuttle, ownerInLevel(serverWorld, shuttle.getOwnerUuid()),
				SHUTTLE_MOTION_CHANNEL, buf -> {
			buf.writeVarInt(shuttleId);
			buf.writeDouble(pos.x);
			buf.writeDouble(pos.y);
			buf.writeDouble(pos.z);
			buf.writeDouble(vel.x);
			buf.writeDouble(vel.y);
			buf.writeDouble(vel.z);
			buf.writeBoolean(smashShot);
			buf.writeVarInt(revision);
		});
	}

	public static void broadcastShuttleMotionIfPeriodic(ShuttlecockEntity shuttle) {
		if (!(shuttle.level() instanceof ServerLevel) || shuttle.isPointEnded() || shuttle.isReturning()) {
			return;
		}
		if (shuttle.tickCount % MOTION_RESYNC_TICKS != 0) {
			return;
		}
		broadcastShuttleMotion(shuttle);
	}

	/** 服务端：向可见玩家广播乒乓球击球瞬间爆发粒子事件，由客户端按独立开关决定是否渲染。 */
	public static void broadcastPingPongHitParticles(PingPongBallEntity ball, double px, double py, double pz,
													 byte vfxKind, float hitPower, boolean hiddenServeCloud) {
		if (ball == null || !(ball.level() instanceof ServerLevel)) {
			return;
		}
		final ServerLevel serverWorld = (ServerLevel) ball.level();
		java.util.Set<ServerPlayer> receivers = new java.util.HashSet<>(
				BallSportsServices.PLATFORM.trackingPlayers(ball));
		ServerPlayer owner = ownerInLevel(serverWorld, ball.getOwnerUuid());
		if (owner != null) receivers.add(owner);
		for (ServerPlayer player : serverWorld.players()) {
			if (player.distanceToSqr(px, py, pz) <= 64.0 * 64.0) {
				receivers.add(player);
			}
		}
		receivers.forEach(BallSportsServices.PLATFORM.publicPacket(PINGPONG_HIT_VFX_CHANNEL, buf -> {
			buf.writeDouble(px);
			buf.writeDouble(py);
			buf.writeDouble(pz);
			buf.writeByte(vfxKind);
			buf.writeFloat(hitPower);
			buf.writeBoolean(hiddenServeCloud);
		}));
	}

	/** 服务端：把球的最新位置 / 速度 / 自旋 / 必杀标记与修订号原子推给所有能看到它的玩家。 */
	public static void broadcastBallMotion(PingPongBallEntity ball) {
		if (!(ball.level() instanceof ServerLevel)) {
			return;
		}
		final ServerLevel serverWorld = (ServerLevel) ball.level();
		final int ballId = ball.getId();
		final Vec3 pos = ball.position();
		final Vec3 velocity = ball.getDeltaMovement();
		final Vec3 spin = ball.getSpin();
		final boolean smashShot = ball.isSmashShot();
		final int revision = ball.getMotionRevision();

		final float topSpin = ball.getTopSpin();
		final float sideSpin = ball.getSideSpin();
		final float wobbleAmp = ball.getWobbleAmp();
		final float sinkBias = ball.getSinkBias();
		final int flightAge = ball.getFlightAge();

		BallSportsServices.PLATFORM.sendToTracking(ball, ownerInLevel(serverWorld, ball.getOwnerUuid()),
				MOTION_CHANNEL, buf -> {
			buf.writeVarInt(ballId);
			buf.writeDouble(pos.x);
			buf.writeDouble(pos.y);
			buf.writeDouble(pos.z);
			buf.writeDouble(velocity.x);
			buf.writeDouble(velocity.y);
			buf.writeDouble(velocity.z);
			buf.writeFloat((float) spin.x);
			buf.writeFloat((float) spin.y);
			buf.writeFloat((float) spin.z);
			buf.writeBoolean(smashShot);
			buf.writeVarInt(revision);
			buf.writeFloat(topSpin);
			buf.writeFloat(sideSpin);
			buf.writeFloat(wobbleAmp);
			buf.writeFloat(sinkBias);
			buf.writeVarInt(flightAge);
		});
	}

	/**
	 * 服务端每 tick 的「按需同步」：只在球的自旋/怪球状态够大、而且离上次同步够久时才发。
	 */
	public static void syncBallMotionIfNeeded(PingPongBallEntity ball) {
		if (!(ball.level() instanceof ServerLevel) || ball.isPointEnded() || ball.isReturning()) {
			return;
		}
		Vec3 spin = ball.getSpin();
		if (!ball.hasActiveSpinState() && spin.lengthSqr() < MOTION_SYNC_MIN_SPIN_SQ) {
			return;
		}
		if (ball.tickCount % MOTION_RESYNC_TICKS != 0) {
			return;
		}
		broadcastBallMotion(ball);
	}

	/** 自旋大于这个值时才开始按需补包（半速自旋就够明显了） */
	private static final double MOTION_SYNC_MIN_SPIN_SQ = 0.25;
	/** 补包间隔（tick）：2 tick 一次 ≈ 每秒 10 个包，一局里最多也就几十个球 */
	private static final int MOTION_RESYNC_TICKS = 2;

	// ==================================================================
	// 服务端逻辑
	// ==================================================================

	private static void handleAction(ServerPlayer player, byte action, float a, float b, byte handId,
									 int forwardInput, boolean sneaking, float yawSwipeDeg) {
		if (player.isRemoved() || player.isSpectator()) {
			return;
		}
		if (!BallSportsServerConfig.isItemEnabled(player.getMainHandItem())) return;
		if (!Float.isFinite(a) || !Float.isFinite(b) || !Float.isFinite(yawSwipeDeg)) {
			return;
		}
		PaddlePoseTracker.State state = PaddlePoseTracker.get(player);

		// 【Java 8 兼容】传统 switch 语句（原来是箭头式 case，Java 14+）
		switch (action) {
			case ACTION_POSE:
				// 校验：必须真的拿着球拍（客户端可以伪造包，服务端说了算）
				if (!ModItems.isPingPongPaddle(player.getMainHandItem())) {
					return;
				}
				state.hand = PlayerHand.byId(handId);
				state.tilt = clampPose(a);
				state.sideTilt = clampPose(b);
				state.swingPower = 0.0F;
				PaddlePoseTracker.broadcast(player.level().getServer(), player, true);
				break;
			case ACTION_SWING:
				swing(player, a, Math.round(b), handId, forwardInput, sneaking, yawSwipeDeg, state);
				break;
			case ACTION_CHARGE:
				if (!ModItems.isPingPongPaddle(player.getMainHandItem())
						&& !(player.getMainHandItem().getItem() instanceof BadmintonRacketItem)) {
					return;
				}
				int button = handId;
				if (state.setCharge(button, player.level().getGameTime())) {
					state.swingPower = 0.0F;
					PaddlePoseTracker.broadcast(player.level().getServer(), player, false);
				}
				break;
			case ACTION_HAND_MODE:
				if (!ModItems.isPingPongPaddle(player.getMainHandItem())) {
					return;
				}
				state.autoHand = a > 0.5F;
				PaddlePoseTracker.broadcast(player.level().getServer(), player, true);
				break;
			case ACTION_SMASH_ACTIVATE:
				if (!ModItems.isPingPongPaddle(player.getMainHandItem())
						&& !(player.getMainHandItem().getItem() instanceof BadmintonRacketItem)) {
					return;
				}
				if (state.smashMeter >= 0.999F && !state.smashActive) {
					state.smashActive = true;
					player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
							net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP,
							net.minecraft.sounds.SoundSource.PLAYERS, 0.55F, 1.65F);
					PaddlePoseTracker.broadcast(player.level().getServer(), player, true);
				}
				break;
			case ACTION_BADMINTON_STATE:
				boolean holdingBadminton = player.getMainHandItem().getItem() instanceof BadmintonRacketItem;
				byte nextHold = holdingBadminton ? (byte) Math.max(0, Math.min(4, handId)) : 0;
				state.badmintonHoldState = nextHold;
				state.badmintonServeBackhand = b > 0.5F;
				state.badmintonHoldCharge = nextHold == 0 ? 0.0F : Math.max(0.0F, Math.min(1.0F, a));
				state.swingPower = 0.0F;
				PaddlePoseTracker.broadcast(player.level().getServer(), player, false);
				break;
			case ACTION_TWIDDLE:
				handleTwiddlePaddle(player);
				break;
			case ACTION_HIDDEN_SERVE:
				if (!PingPongPaddleItem.isPingPongPaddle(player.getMainHandItem())) {
					return;
				}
				long hideNow = player.level().getGameTime();
				state.hiddenServeUntil = hideNow + 15L;
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
						net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_LEATHER,
						net.minecraft.sounds.SoundSource.PLAYERS, 0.55F, 1.25F);
				player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.ballsports.hidden_serve.ready")
						.withStyle(net.minecraft.ChatFormatting.AQUA));
				PaddlePoseTracker.broadcast(player.level().getServer(), player, true);
				break;
			default:
				break;
		}
	}

	private static void handleTwiddlePaddle(ServerPlayer player) {
		net.minecraft.world.item.ItemStack stack = player.getMainHandItem();
		if (!(stack.getItem() instanceof io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem)) {
			return;
		}
		long now = player.level().getGameTime();
		Long last = LAST_TWIDDLE.get(player.getUUID());
		if (last != null && now - last < TWIDDLE_COOLDOWN_TICKS) {
			return;
		}
		LAST_TWIDDLE.put(player.getUUID(), now);
		io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PaddleConfig cfg =
				io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem.twiddle(stack);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
				net.minecraft.sounds.SoundEvents.WOODEN_BUTTON_CLICK_ON,
				net.minecraft.sounds.SoundSource.PLAYERS, 0.55F, 1.55F);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
				net.minecraft.sounds.SoundEvents.BAMBOO_WOOD_TRAPDOOR_OPEN,
				net.minecraft.sounds.SoundSource.PLAYERS, 0.45F, 1.85F);
		net.minecraft.network.chat.Component faceLabel = net.minecraft.network.chat.Component.translatable(
				cfg.isBackhandSideActive()
						? "tooltip.ballsports.paddle.face.black"
						: "tooltip.ballsports.paddle.face.red");
		net.minecraft.network.chat.Component activeRubberLabel = net.minecraft.network.chat.Component.translatable(cfg.activeRubber().translationKey);
		net.minecraft.network.chat.Component inactiveRubberLabel = net.minecraft.network.chat.Component.translatable(cfg.inactiveRubber().translationKey);
		player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable(
				"message.ballsports.paddle.twiddled",
				faceLabel, activeRubberLabel, inactiveRubberLabel)
				.withStyle(cfg.isBackhandSideActive() ? net.minecraft.ChatFormatting.AQUA : net.minecraft.ChatFormatting.GOLD));
	}

	/** 处理一次挥拍：校验 → 找球 → 算物理 → 播放动画。 */
	private static void swing(ServerPlayer player, float charge, int strafeDir, byte handId,
							  int forwardInput, boolean sneaking, float yawSwipeDeg,
							  PaddlePoseTracker.State state) {
		// 校验 1：必须真的拿着球拍
		if (!(player.getMainHandItem().getItem() instanceof PingPongPaddleItem)) {
			return;
		}
		// 校验 2：挥拍频率限流（结合底板与胶皮击球冷却倍率）
		long now = player.level().getGameTime();
		long swingCd = Math.max(1L, Math.round(SWING_COOLDOWN_TICKS
				* io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PaddleProfileResolver.cooldownMultiplier(player.getMainHandItem())));
		Long last = LAST_SWING.get(player.getUUID());
		boolean wasCharging = state.setCharge(0, now);
		if (last != null && now - last < swingCd) {
			if (wasCharging) PaddlePoseTracker.broadcast(player.level().getServer(), player, false);
			return;
		}
		LAST_SWING.put(player.getUUID(), now);

		io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity matchBoard =
				io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.findActiveMatchNear(player.level(), player.position());
		boolean restricted = matchBoard != null && matchBoard.isParticipant(player.getUUID());
		boolean effAutoHand = state.autoHand && state.prefAutoHand && (!restricted || matchBoard.isAllowAutoHand());
		boolean effAutoTilt = state.autoHand && state.prefAutoTilt && (!restricted || matchBoard.isAllowAutoTilt());
		boolean effAutoSide = state.autoHand && state.prefAutoSide && (!restricted || matchBoard.isAllowAutoSide());
		boolean effAutoPower = state.autoHand && state.prefAutoPower && (!restricted || matchBoard.isAllowAutoPower());

		PlayerHand hand = PlayerHand.byId(handId & 0x7F);
		if (effAutoHand) {
			hand = TableGeometry.detectAutoHand(player.level(), player, hand);
			state.hand = hand;
		} else if (hand != state.hand) {
			hand = state.hand;
		}

		// 按键映射到击球类型：
		//   左键：蓄力大 → 拉弧圈；否则 → 攻球
		//   右键：蓄力 ≥ 57% → 削球；否则 → 搓球
		boolean rightButton = (handId & 0x80) != 0;
		float power = clampPose(charge);
		StrokeType stroke = StrokeType.select(hand == PlayerHand.BACKHAND, rightButton, power);

		// 击球点跟随动作中球拍的实际位置计算：
		// 由 util/ArmPose 按「击球类型 + 力度 + 手型」算出手臂姿态并取球拍中心，
		// 与客户端动画使用同一套坐标计算，确保视觉位置与服务端判定点一致。
		// 判定相位取击球中段 (windup=0.2, forward=0.8)，对齐挥拍至身前的击球瞬间。
		Vec3 eyePos = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 flatLook = new Vec3(look.x, 0.0, look.z);
		if (flatLook.lengthSqr() < 1.0e-6) {
			double yawRad = Math.toRadians(player.getYRot());
			flatLook = new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
		} else {
			flatLook = flatLook.normalize();
		}
		Vec3 outward = TableGeometry.outward(player.level(), player.position());
		Vec3 toward = outward.lengthSqr() < 1.0e-8 ? flatLook : outward.scale(-1.0);
		Vec3 faceForward = (outward.lengthSqr() >= 1.0e-8 && flatLook.dot(toward) >= -0.25)
				? toward
				: flatLook;
		boolean playerInTable = TableGeometry.inTable(player.level(), player.position());
		ArmPose.Angles paddlePose = ArmPose.anglesFor(stroke, hand == PlayerHand.FOREHAND,
				0.2, 0.8, 0.0);
		Vec3 paddlePos = ArmPose.paddleWorld(eyePos, look, outward, paddlePose,
				hand == PlayerHand.FOREHAND);
		Vec3 inTableReachPos = paddlePos.add(toward.scale(0.55));
		Vec3 chestCenter = player.position().add(0.0, player.getEyeHeight() * 0.72, 0.0);
		Vec3 waistCenter = player.position().add(0.0, player.getEyeHeight() * 0.44, 0.0);

		double radiusMul = io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PaddleProfileResolver
				.hitRadiusMultiplier(player.getMainHandItem());
		AABB searchBox = AABB.unitCubeFromLowerCorner(eyePos).inflate(IN_TABLE_HIT_REACH * radiusMul + 1.5);
		PingPongBallEntity target = null;
		double bestHitDist = Double.MAX_VALUE;
		double targetCoreLimit = CORE_HIT_DISTANCE * radiusMul;
		double targetReachLimit = HIT_REACH * radiusMul;
		TableGeometry.TableSpec nearSpec = TableGeometry.findTableSpec(player.level(), player.position());
		for (PingPongBallEntity ball : LoadedArea.entities(player.level(), PingPongBallEntity.class, searchBox,
						ball -> !ball.isRemoved() && !ball.isReturning() && !ball.isPointEnded() && !ball.isResolvedDeadBall())) {
				if (!ScoreboardMatchRegistry.canPlayerHitMatchBall(player, ball)) {
					continue;
				}
			Vec3 ballCenter = ball.getBoundingBox().getCenter();
			Vec3 prevBallCenter = ballCenter.subtract(ball.getPhysicsVelocity());
			boolean ballOverTable = nearSpec != null
					&& nearSpec.isWithinTableSurface(ballCenter, 0.35)
					&& ballCenter.y >= nearSpec.center.y - 0.10
					&& ballCenter.y <= nearSpec.center.y + 1.45;
			boolean useInTableReach = playerInTable && ballOverTable;
			double localReach = (useInTableReach ? IN_TABLE_HIT_REACH : HIT_REACH) * radiusMul;
			double localCore = (useInTableReach ? IN_TABLE_CORE_DISTANCE : CORE_HIT_DISTANCE) * radiusMul;

			double reachDist = TableGeometry.pingPongReachDistance(
					eyePos, faceForward, paddlePos, chestCenter, waistCenter,
					inTableReachPos, useInTableReach, prevBallCenter, ballCenter, -0.45);
			boolean visible = hasLineOfSight(player, ballCenter)
					|| hasLineOfSight(player, ballCenter.add(0.0, 0.18, 0.0))
					|| hasLineOfSight(player, ballCenter.add(0.0, 0.42, 0.0));
			if (reachDist > localReach || !visible) {
				continue;
			}
			if (reachDist < bestHitDist) {
				bestHitDist = reachDist;
				target = ball;
				targetCoreLimit = localCore;
				targetReachLimit = localReach;
			}
		}

		// 未命中球时仍无条件播放挥拍动作，仅球实体不触发击球响应。
		state.badmintonHoldState = 0;
		state.badmintonHoldCharge = 0.0F;
		state.lastStroke = stroke;
		state.swingUntil = now + 8;
		state.swingDurationTicks = PINGPONG_SWING_TICKS;
		state.swingPower = 0.35F + 0.65F * power;
		player.swing(InteractionHand.MAIN_HAND);

		boolean hitConnected = false;
		if (target != null) {
			TableGeometry.SpatialContext ctx = TableGeometry.captureContext(player.level(), player, target);
			boolean wasServe = ctx.isServe;
			boolean useHiddenServe = wasServe && state.isHiddenServeReady(now);
			if (useHiddenServe) {
				state.hiddenServeUntil = -1000L;
				target.armHiddenServeForNextHit();
			}
			boolean useSmash = state.smashActive && !wasServe;
			double effectiveTilt = state.tilt;
			double effectiveSide = state.sideTilt;
			double effectivePower = power;
			if (state.autoHand && !wasServe && (effAutoTilt || effAutoSide || effAutoPower)) {
				TableGeometry.AutoAimResult aim = TableGeometry.solveAutoAim(
						ctx, stroke, power, state.tilt, state.sideTilt, strafeDir,
						effAutoTilt, effAutoSide, effAutoPower, 1.0);
				effectiveTilt = aim.tilt;
				effectiveSide = aim.sideTilt;
				effectivePower = aim.power;
				if (useSmash && effAutoTilt) {
					// 必杀模式自动模式下适当回拉过平倾角并配合强上旋压制，避免直接下网
					effectiveTilt = Math.max(-0.15, Math.min(0.30, effectiveTilt));
				}
			}
			if (bestHitDist <= targetCoreLimit || useSmash || (wasServe && state.serveMode)) {
				hitConnected = target.hitByPaddle(player, effectiveTilt, effectiveSide, effectivePower,
						hand, stroke, ctx, 1.0, state.serveMode, useSmash, effAutoTilt,
						forwardInput, sneaking, yawSwipeDeg);
			} else {
				// 超出精准区但在最大伸手范围内：仍有概率击中并兜底上台
				double tRatio = (bestHitDist - targetCoreLimit) / Math.max(0.1, targetReachLimit - targetCoreLimit);
				double hitProb = Math.max(0.55, 0.90 - 0.30 * tRatio);
				if (player.getRandom().nextDouble() < hitProb) {
					hitConnected = target.hitRandomOnTable(player, effectivePower, hand, stroke, ctx);
				}
			}
			if (hitConnected) {
				if (useSmash) {
					state.smashActive = false;
					state.smashMeter = 0.0F;
				} else {
					// 必杀累积速度提升为原 50% 档的两倍（单回合多拍即可充能满）
					float gain = wasServe ? 0.08F : (0.12F + 0.28F * (float) effectivePower);
					state.smashMeter = Math.min(1.0F, state.smashMeter + gain);
				}
			}
		}

		if (hitConnected) {
			state.lastPingPongWhiffTick = -1000L;
		} else {
			state.lastPingPongWhiffTick = now;
		}
		broadcastSwing(player, state);
		if (!hitConnected) {
			// 空挥：只有声音
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
					net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_WEAK,
					net.minecraft.sounds.SoundSource.PLAYERS, 0.25F, 1.8F);
		}
	}

	/** Swing power is a trigger. Stamina and equipment sync during recovery must not replay it. */
	private static void broadcastSwing(ServerPlayer player, PaddlePoseTracker.State state) {
		PaddlePoseTracker.broadcast(player.level().getServer(), player, true);
		state.swingPower = 0.0F;
	}

	private static float clampPose(float value) {
		if (Float.isNaN(value)) {
			return 0.0F;
		}
		return Math.max(-1.0F, Math.min(1.0F, value));
	}

	/**
	 * 眼睛到球心之间有没有被实心碰撞箱挡住（使用精确 VoxelShape 射线检测，
	 * 避免把球台上方的空气误判为球台方块碰撞箱）。
	 */
	private static boolean hasLineOfSight(ServerPlayer player, Vec3 ballCenter) {
		if (!LoadedArea.loaded(player.level(), new net.minecraft.world.phys.AABB(player.getEyePosition(), ballCenter).inflate(1.0E-6))) return false;
		net.minecraft.world.phys.BlockHitResult hit = player.level().clip(
				new net.minecraft.world.level.ClipContext(
						player.getEyePosition(), ballCenter,
						net.minecraft.world.level.ClipContext.Block.COLLIDER,
						net.minecraft.world.level.ClipContext.Fluid.NONE,
						player));
		return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
	}

	// ==================================================================
	// 客户端应用下行数据
	// ==================================================================

	private static void handleBadmintonSwing(ServerPlayer player, float charge, boolean rightButton, boolean airborne) {
		if (player.isRemoved() || player.isSpectator()) {
			return;
		}
		if (!(player.getMainHandItem().getItem() instanceof BadmintonRacketItem)
				|| !BallSportsServerConfig.isItemEnabled(player.getMainHandItem())) {
			return;
		}
		long now = player.level().getGameTime();
		Long last = LAST_SWING.get(player.getUUID());
		if (last != null && now - last < SWING_COOLDOWN_TICKS) {
			return;
		}
		LAST_SWING.put(player.getUUID(), now);

		PaddlePoseTracker.State state = PaddlePoseTracker.get(player);
		double power = Math.max(0.12, Math.min(1.0, Float.isFinite(charge) ? charge : 0.55F));
		boolean actualAirborne = airborne || !player.onGround();
		StrokeType animStroke = rightButton
				? StrokeType.PUSH_FOREHAND
				: ((actualAirborne && power >= 0.55) || power >= 0.88
				? StrokeType.CHOP_FOREHAND
				: (power >= 0.62 ? StrokeType.LOOP_FOREHAND : StrokeType.DRIVE_FOREHAND));

		Vec3 eyePos = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F).normalize();
		Vec3 flatLook = new Vec3(look.x, 0.0, look.z);
		if (flatLook.lengthSqr() < 1.0e-6) {
			double yawRad = Math.toRadians(player.getYRot());
			flatLook = new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
		} else {
			flatLook = flatLook.normalize();
		}
		Vec3 reachCenter = eyePos.add(look.scale(1.05));
		AABB searchBox = AABB.ofSize(reachCenter, 7.2, 6.8, 7.2);
		double maxReach = actualAirborne ? 3.25 : 2.65;

		ShuttlecockEntity target = null;
		double bestDist = Double.MAX_VALUE;
		for (ShuttlecockEntity shuttle : LoadedArea.entities(player.level(),
				ShuttlecockEntity.class, searchBox, ShuttlecockEntity::canBeHitNow)) {
			Vec3 prev = new Vec3(shuttle.xo, shuttle.yo, shuttle.zo).add(0.0, 0.12, 0.0);
			Vec3 cur = shuttle.position().add(0.0, 0.12, 0.0);
			Vec3 closestReach = TableGeometry.closestPointOnSegment(reachCenter, prev, cur);
			Vec3 closestEye = TableGeometry.closestPointOnSegment(eyePos, prev, cur);
			double dReach = reachCenter.distanceTo(closestReach);
			double dEye = eyePos.distanceTo(closestEye);
			double d = Math.min(dReach, dEye);
			Vec3 closest = dReach <= dEye ? closestReach : closestEye;
			double alongForward = (closest.x - eyePos.x) * flatLook.x + (closest.z - eyePos.z) * flatLook.z;
			double behindLimit = closest.y > eyePos.y + 0.30 ? -0.85 : -0.55;
			if (alongForward < behindLimit) {
				continue;
			}
			if (d <= maxReach && hasLineOfSight(player, cur) && d < bestDist) {
				bestDist = d;
				target = shuttle;
			}
		}

		state.hand = PlayerHand.FOREHAND;
		state.badmintonHoldState = 0;
		state.badmintonHoldCharge = 0.0F;
		state.lastStroke = animStroke;
		state.swingUntil = now + 8;
		state.swingDurationTicks = animStroke == StrokeType.CHOP_FOREHAND
				? BADMINTON_SMASH_ANIM_TICKS
				: (animStroke == StrokeType.PUSH_FOREHAND ? BADMINTON_SCOOP_ANIM_TICKS : BADMINTON_CLEAR_ANIM_TICKS);
		state.swingPower = 0.40F + 0.60F * (float) power;
		player.swing(InteractionHand.MAIN_HAND);

		boolean hitOk = false;
		if (target != null) {
			boolean wasServe = target.isAwaitingServe();
			boolean assist = state.prefAutoPower || state.prefAutoTilt;
			double stamMul = state.staminaActive ? MatchStamina.shotSpeedMultiplier(state.stamina) : 1.0;
			boolean smashBuff = state.smashActive && !wasServe;
			BadmintonCourtGeometry.SolvedShot solved = BadmintonCourtGeometry.solvePlayerShot(
					player.level(), target.position().add(0.0, 0.12, 0.0), player.position(), look,
					player.getYRot(), player.getXRot(),
					power, rightButton, actualAirborne, assist, smashBuff, stamMul);
			hitOk = target.hitByRacket(player, solved.velocity, power, solved.smash, solved.jumpSmash);
			if (hitOk) {
				if (smashBuff) {
					state.smashActive = false;
					state.smashMeter = 0.0F;
				} else {
					float gain = wasServe ? 0.08F : (0.12F + 0.25F * (float) power);
					state.smashMeter = Math.min(1.0F, state.smashMeter + gain);
				}
			}
		}
		if (hitOk) {
			state.lastBadmintonWhiffTick = -1000L;
		} else {
			state.lastBadmintonWhiffTick = now;
		}
		broadcastSwing(player, state);
		if (!hitOk) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
					net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_WEAK,
					net.minecraft.sounds.SoundSource.PLAYERS, 0.25F, 1.9F);
		}
	}

	/** 玩家双模式羽毛球发球（反手/正手 + 连续蓄力或档位）：先同步播放对应动作，约 4 tick 放球瞬间出球。 */
	private static void handleBadmintonServe(ServerPlayer player, boolean backhandStyle,
											 boolean useChargePower, float chargePower, int fallbackTier) {
		if (player.isRemoved() || player.isSpectator()) {
			return;
		}
		if (!(player.getMainHandItem().getItem() instanceof BadmintonRacketItem)
				|| !player.getOffhandItem().is(ModItems.SHUTTLECOCK)
				|| !BallSportsServerConfig.isItemEnabled(player.getMainHandItem())
				|| !BallSportsServerConfig.isItemEnabled(player.getOffhandItem())) {
			return;
		}
		if (io.github.hiroaaaa.ballsports.sport.badminton.item.ShuttlecockItem.hasLiveRallyShuttleNear(
				player.level(), player.position())) {
			return;
		}
		BadmintonCourtGeometry.CourtSpec spec = BadmintonCourtGeometry.findCourtSpec(player.level(), player.position());
		Vec3 ref = spec != null ? spec.center : player.position();
		if (!ScoreboardMatchRegistry.checkServeAllowed(player, ref)) {
			return;
		}
		io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity board =
				ScoreboardMatchRegistry.findActiveMatchNear(player.level(), ref);
		if (board != null && io.github.hiroaaaa.ballsports.sport.badminton.item.ShuttlecockItem.hasActiveMatchShuttle(
				player.level(), spec, player.position())) {
			return;
		}

		PaddlePoseTracker.State state = PaddlePoseTracker.get(player);
		if (state.pendingBadmintonServeTicks > 0) {
			return;
		}
		long now = player.level().getGameTime();
		int clampedTier = Mth.clamp(fallbackTier, 1, 9);
		float clampedPower = Mth.clamp(Float.isFinite(chargePower) ? chargePower : 0.5F, 0.05F, 1.0F);
		double visualPwr = useChargePower
				? clampedPower
				: io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonPhysics.powerForTier(clampedTier);
		state.hand = PlayerHand.FOREHAND;
		state.badmintonServeBackhand = backhandStyle;
		state.badmintonHoldState = 0;
		state.badmintonHoldCharge = 0.0F;
		state.lastStroke = backhandStyle
				? StrokeType.BADMINTON_SERVE_BACKHAND
				: StrokeType.BADMINTON_SERVE_FOREHAND;
		state.swingUntil = now + BADMINTON_SERVE_ANIM_TICKS;
		state.swingDurationTicks = BADMINTON_SERVE_ANIM_TICKS;
		state.swingPower = 0.40F + 0.60F * (float) visualPwr;
		state.pendingBadmintonServeTicks = 4;
		state.pendingBadmintonServeBackhand = backhandStyle;
		state.pendingBadmintonServeUseCharge = useChargePower;
		state.pendingBadmintonServePower = clampedPower;
		state.pendingBadmintonServeTier = clampedTier;
		broadcastSwing(player, state);
	}
}
