package io.github.hiroaaaa.ballsports.core.server;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig;
import io.github.hiroaaaa.ballsports.core.match.MatchRuleOption;
import io.github.hiroaaaa.ballsports.core.match.MatchRuleRegistry;
import io.github.hiroaaaa.ballsports.core.match.MatchRuleSettings;
import io.github.hiroaaaa.ballsports.core.match.SportType;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.sport.badminton.entity.ShuttlecockEntity;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;

/**
 * 拍片导演与赛事场地指令（/ballsports arena bind|spawn50v50|clear）。
 *
 * <p>女仆生成回调由可选 {@code compat-maid} 注册，未安装车万女仆时安全降级提示，绝不触发类加载错误。</p>
 */
public final class BallSportsCommands {

	/** 可选女仆生成/清理/换肤/诊断桥接回调。 */
	public interface ArenaMaidHandler {
		int spawnArenaTeams(ServerLevel world, ServerPlayer actor, TableGeometry.TableSpec table,
							ScoreboardBlockEntity board, int perSide, MaidPingPongDifficulty difficulty);

		int clearArenaMaids(ServerLevel world, TableGeometry.TableSpec table);

		int setArenaSkins(ServerLevel world, TableGeometry.TableSpec table, ScoreboardBlockEntity board,
						  String teamTarget, String modelId);

		String diagnoseArenaMaids(ServerLevel world, TableGeometry.TableSpec table, ScoreboardBlockEntity board);

		int spawnBadmintonTeams(ServerLevel world, ServerPlayer actor, BadmintonCourtGeometry.CourtSpec court,
								ScoreboardBlockEntity board, int perSide, MaidPingPongDifficulty difficulty);

		int clearBadmintonMaids(ServerLevel world, BadmintonCourtGeometry.CourtSpec court);

		int setBadmintonSkins(ServerLevel world, BadmintonCourtGeometry.CourtSpec court, ScoreboardBlockEntity board,
							  String teamTarget, String modelId);

		String diagnoseBadmintonMaids(ServerLevel world, BadmintonCourtGeometry.CourtSpec court, ScoreboardBlockEntity board);
	}

	private static volatile ArenaMaidHandler maidHandler;

	private BallSportsCommands() {
	}

	public static void registerArenaMaidHandler(ArenaMaidHandler handler) {
		maidHandler = handler;
	}

	public static void register() {
		BallSportsServices.PLATFORM.registerServerCommand(BallSportsCommands::registerToDispatcher);
	}

	private static void registerToDispatcher(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("ballsports")
				.requires(src -> src.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
				.then(Commands.literal("arena")
						.then(Commands.literal("bind")
								.executes(ctx -> executeBind(ctx.getSource())))
						.then(Commands.literal("spawn10v10")
								.executes(ctx -> executeSpawn(ctx.getSource(), 10, "normal"))
								.then(Commands.argument("difficulty", StringArgumentType.word())
										.suggests((ctx, builder) -> {
											for (String name : new String[]{"easy", "normal", "hard", "lunatic", "godlike"}) {
												builder.suggest(name);
											}
											return builder.buildFuture();
										})
										.executes(ctx -> executeSpawn(
												ctx.getSource(), 10, StringArgumentType.getString(ctx, "difficulty")))))
						.then(Commands.literal("spawn")
								.executes(ctx -> executeSpawn(ctx.getSource(), 10, "normal"))
								.then(Commands.argument("perSide", IntegerArgumentType.integer(1, 50))
										.executes(ctx -> executeSpawn(
												ctx.getSource(), IntegerArgumentType.getInteger(ctx, "perSide"), "normal"))
										.then(Commands.argument("difficulty", StringArgumentType.word())
												.suggests((ctx, builder) -> {
													for (String name : new String[]{"easy", "normal", "hard", "lunatic", "godlike"}) {
														builder.suggest(name);
													}
													return builder.buildFuture();
												})
												.executes(ctx -> executeSpawn(
														ctx.getSource(),
														IntegerArgumentType.getInteger(ctx, "perSide"),
														StringArgumentType.getString(ctx, "difficulty"))))))
						.then(Commands.literal("spawn50v50")
								.executes(ctx -> executeSpawn(ctx.getSource(), 50, "normal"))
								.then(Commands.argument("difficulty", StringArgumentType.word())
										.suggests((ctx, builder) -> {
											for (String name : new String[]{"easy", "normal", "hard", "lunatic", "godlike"}) {
												builder.suggest(name);
											}
											return builder.buildFuture();
										})
										.executes(ctx -> executeSpawn(
												ctx.getSource(), 50, StringArgumentType.getString(ctx, "difficulty")))))
						.then(Commands.literal("skin")
								.then(Commands.argument("team", StringArgumentType.word())
										.suggests((ctx, builder) -> {
											for (String name : new String[]{"a", "b", "all"}) {
												builder.suggest(name);
											}
											return builder.buildFuture();
										})
										.then(Commands.argument("model_id", StringArgumentType.greedyString())
												.suggests((ctx, builder) -> {
													for (String name : new String[]{
															"wine_fox", "snow_fox",
															"geckolib:winefox", "geckolib:winefox_blue"
													}) {
														builder.suggest(name);
													}
													return builder.buildFuture();
												})
												.executes(ctx -> executeSkin(
														ctx.getSource(),
														StringArgumentType.getString(ctx, "team"),
														StringArgumentType.getString(ctx, "model_id"))))))
						.then(Commands.literal("diag")
								.executes(ctx -> executeDiag(ctx.getSource())))
						.then(Commands.literal("clear")
								.executes(ctx -> executeClear(ctx.getSource()))))
				.then(buildConfigLiteral("config", null)
						.then(buildConfigLiteral("pingpong", SportType.PINGPONG))
						.then(buildConfigLiteral("badminton", SportType.BADMINTON))));
	}

	private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> buildConfigLiteral(
			String rootLiteral, SportType explicitSport) {
		return Commands.literal(rootLiteral)
				.requires(src -> !(src.getEntity() instanceof net.minecraft.server.level.ServerPlayer)
						|| ModNetworking.mayConfigure((net.minecraft.server.level.ServerPlayer) src.getEntity()))
				.then(Commands.literal("switchtime")
						.then(Commands.argument("seconds", IntegerArgumentType.integer(
										MatchRuleSettings.MIN_SIDE_SWITCH_SECONDS,
										MatchRuleSettings.MAX_SIDE_SWITCH_SECONDS))
								.executes(ctx -> executeSwitchTime(
										ctx.getSource(), explicitSport, "both", IntegerArgumentType.getInteger(ctx, "seconds"))))
						.then(Commands.literal("game")
								.then(Commands.argument("seconds", IntegerArgumentType.integer(
												MatchRuleSettings.MIN_SIDE_SWITCH_SECONDS,
												MatchRuleSettings.MAX_SIDE_SWITCH_SECONDS))
										.executes(ctx -> executeSwitchTime(
												ctx.getSource(), explicitSport, "game", IntegerArgumentType.getInteger(ctx, "seconds")))))
						.then(Commands.literal("midgame")
								.then(Commands.argument("seconds", IntegerArgumentType.integer(
												MatchRuleSettings.MIN_SIDE_SWITCH_SECONDS,
												MatchRuleSettings.MAX_SIDE_SWITCH_SECONDS))
										.executes(ctx -> executeSwitchTime(
												ctx.getSource(), explicitSport, "midgame", IntegerArgumentType.getInteger(ctx, "seconds"))))))
				.then(buildSingleRuleSubcommand(explicitSport, "startprep",
						MatchRuleRegistry.MATCH_START_PREP_SECONDS, "message.ballsports.config.startprep"))
				.then(buildSingleRuleSubcommand(explicitSport, "staminarate",
						MatchRuleRegistry.STAMINA_DRAIN_PERCENT, "message.ballsports.config.staminarate"))
				.then(buildBoolRuleSubcommand(explicitSport, "stamina",
						MatchRuleRegistry.STAMINA_ENABLED, "message.ballsports.config.stamina"))
				.then(buildBoolRuleSubcommand(explicitSport, "refillbetween",
						MatchRuleRegistry.REFILL_STAMINA_BETWEEN_GAMES, "message.ballsports.config.refill_between"))
				.then(buildSingleRuleSubcommand(explicitSport, "bestof",
						MatchRuleRegistry.DEFAULT_BEST_OF, "message.ballsports.config.best_of"))
				.then(buildSingleRuleSubcommand(explicitSport, "targetpoints",
						MatchRuleRegistry.DEFAULT_TARGET_POINTS, "message.ballsports.config.target_points"));
	}

	private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> buildSingleRuleSubcommand(
			SportType sport, String literal, MatchRuleOption opt, String msgKey) {
		return Commands.literal(literal)
				.then(Commands.argument("value", IntegerArgumentType.integer(opt.minInt, opt.maxInt))
						.executes(ctx -> executeSingleRuleConfig(
								ctx.getSource(), sport, opt.id,
								IntegerArgumentType.getInteger(ctx, "value"), msgKey)));
	}

	private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> buildBoolRuleSubcommand(
			SportType sport, String literal, MatchRuleOption opt, String msgKey) {
		return Commands.literal(literal)
				.then(Commands.argument("enabled", BoolArgumentType.bool())
						.executes(ctx -> executeSingleRuleConfig(
								ctx.getSource(), sport, opt.id,
								BoolArgumentType.getBool(ctx, "enabled") ? 1 : 0, msgKey)));
	}

	private static int executeSingleRuleConfig(CommandSourceStack source, SportType explicitSport,
											   String ruleId, int rawValue, String msgKey) {
		MatchRuleOption opt = MatchRuleRegistry.byId(ruleId);
		if (opt == null) {
			return 0;
		}
		int clamped = opt.clampInt(rawValue);
		ServerLevel world = source.getLevel();
		ScoreboardBlockEntity nearby = ScoreboardMatchRegistry.findBoardNear(world, source.getPosition());
		SportType targetSport = explicitSport != null ? explicitSport : (nearby != null ? nearby.getSportType() : null);
		if (targetSport != null) {
			BallSportsMatchConfig.setDefaultRuleInt(targetSport, ruleId, clamped);
			ScoreboardMatchRegistry.propagateGlobalConfigToWaitingBoards(targetSport);
		} else {
			BallSportsMatchConfig.setDefaultRuleInt(ruleId, clamped);
			for (SportType st : SportType.values()) {
				ScoreboardMatchRegistry.propagateGlobalConfigToWaitingBoards(st);
			}
		}
		boolean appliedNearby = false;
		if (nearby != null && (explicitSport == null || nearby.getSportType() == explicitSport)) {
			appliedNearby = nearby.applyRuleOptionInt(ruleId, clamped);
		}
		ModNetworking.broadcastMatchConfigSync(source.getServer());
		final boolean updatedBoard = appliedNearby;
		if (opt.kind == MatchRuleOption.ValueKind.BOOLEAN) {
			Component stateTxt = Component.translatable(clamped != 0 ? "hud.ballsports.short.on" : "hud.ballsports.short.off");
			source.sendSuccess(() -> Component.translatable(msgKey, stateTxt, updatedBoard ? 1 : 0).withStyle(ChatFormatting.AQUA), true);
		} else {
			source.sendSuccess(() -> Component.translatable(msgKey, clamped, updatedBoard ? 1 : 0).withStyle(ChatFormatting.AQUA), true);
		}
		return 1;
	}

	private static int executeSwitchTime(CommandSourceStack source, SportType explicitSport, String target, int rawSeconds) {
		int clamped = Math.max(MatchRuleSettings.MIN_SIDE_SWITCH_SECONDS,
				Math.min(MatchRuleSettings.MAX_SIDE_SWITCH_SECONDS, rawSeconds));
		boolean setGame = "both".equals(target) || "game".equals(target);
		boolean setMid = "both".equals(target) || "midgame".equals(target);
		ServerLevel world = source.getLevel();
		ScoreboardBlockEntity nearby = ScoreboardMatchRegistry.findBoardNear(world, source.getPosition());
		SportType targetSport = explicitSport != null ? explicitSport : (nearby != null ? nearby.getSportType() : null);
		if (targetSport != null) {
			if (setGame) {
				BallSportsMatchConfig.setDefaultRuleInt(targetSport, MatchRuleRegistry.GAME_BREAK_SWITCH_SECONDS.id, clamped);
			}
			if (setMid) {
				BallSportsMatchConfig.setDefaultRuleInt(targetSport, MatchRuleRegistry.MID_GAME_SWITCH_SECONDS.id, clamped);
			}
			ScoreboardMatchRegistry.propagateGlobalConfigToWaitingBoards(targetSport);
		} else {
			if (setGame) {
				BallSportsMatchConfig.setDefaultRuleInt(MatchRuleRegistry.GAME_BREAK_SWITCH_SECONDS.id, clamped);
			}
			if (setMid) {
				BallSportsMatchConfig.setDefaultRuleInt(MatchRuleRegistry.MID_GAME_SWITCH_SECONDS.id, clamped);
			}
			for (SportType st : SportType.values()) {
				ScoreboardMatchRegistry.propagateGlobalConfigToWaitingBoards(st);
			}
		}
		boolean appliedNearby = false;
		if (nearby != null && (explicitSport == null || nearby.getSportType() == explicitSport)) {
			if (setGame) {
				appliedNearby |= nearby.applyRuleOptionInt(MatchRuleRegistry.GAME_BREAK_SWITCH_SECONDS.id, clamped);
			}
			if (setMid) {
				appliedNearby |= nearby.applyRuleOptionInt(MatchRuleRegistry.MID_GAME_SWITCH_SECONDS.id, clamped);
			}
		}
		ModNetworking.broadcastMatchConfigSync(source.getServer());
		final boolean updatedBoard = appliedNearby;
		String key = "both".equals(target)
				? "message.ballsports.config.switchtime_both"
				: ("game".equals(target)
				? "message.ballsports.config.switchtime_game"
				: "message.ballsports.config.switchtime_midgame");
		source.sendSuccess(() -> Component.translatable(key, clamped,
				updatedBoard ? 1 : 0).withStyle(ChatFormatting.AQUA), true);
		return 1;
	}

	private static boolean preferBadmintonVenue(Vec3 origin, TableGeometry.TableSpec table, BadmintonCourtGeometry.CourtSpec court) {
		if (court == null) {
			return false;
		}
		if (table == null) {
			return true;
		}
		return court.center.distanceToSqr(origin) < table.center.distanceToSqr(origin);
	}

	private static int executeBind(CommandSourceStack source) {
		ServerLevel world = source.getLevel();
		Vec3 origin = source.getPosition();
		TableGeometry.TableSpec table = TableGeometry.findTableSpec(world, origin);
		BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(world, origin);
		boolean useBadminton = preferBadmintonVenue(origin, table, court);
		Vec3 ref = useBadminton ? court.center : (table != null ? table.center : origin);
		ScoreboardBlockEntity board = ScoreboardMatchRegistry.findBoardNear(world, ref);
		if (board == null) {
			source.sendFailure(Component.translatable("message.ballsports.arena.no_scoreboard"));
			return 0;
		}
		ServerPlayer actor = source.getEntity() instanceof ServerPlayer
				? (ServerPlayer) source.getEntity() : null;
		if (useBadminton && !board.isBadmintonMode()) {
			board.configureForBadminton();
		}
		board.switchToNoRulesMode(board.isBadmintonMode() ? 21 : board.getTargetPoints());
		int countA = board.batchBindHalfCourt(world, actor, true);
		int countB = board.batchBindHalfCourt(world, actor, false);
		source.sendSuccess(() -> Component.translatable("message.ballsports.arena.bound", countA, countB)
				.withStyle(ChatFormatting.GREEN), true);
		return 1;
	}

	private static int executeSpawn(CommandSourceStack source, int perSide, String diffArg) {
		ArenaMaidHandler handler = maidHandler;
		if (handler == null) {
			source.sendFailure(Component.translatable("message.ballsports.arena.maid_required"));
			return 0;
		}
		ServerPlayer actor = source.getEntity() instanceof ServerPlayer
				? (ServerPlayer) source.getEntity() : null;
		if (actor == null) {
			source.sendFailure(Component.translatable("message.ballsports.arena.player_only"));
			return 0;
		}
		ServerLevel world = source.getLevel();
		Vec3 origin = source.getPosition();
		TableGeometry.TableSpec table = TableGeometry.findTableSpec(world, origin);
		BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(world, origin);
		boolean useBadminton = preferBadmintonVenue(origin, table, court);
		if (!useBadminton && table == null) {
			source.sendFailure(Component.translatable("message.ballsports.arena.no_table"));
			return 0;
		}
		MaidPingPongDifficulty diff = parseDifficulty(diffArg);
		int spawned;
		if (useBadminton) {
			ScoreboardBlockEntity board = ScoreboardMatchRegistry.findBoardNear(world, court.center);
			if (board != null && !board.isBadmintonMode()) {
				board.configureForBadminton();
			}
			spawned = handler.spawnBadmintonTeams(world, actor, court, board, perSide, diff);
		} else {
			ScoreboardBlockEntity board = ScoreboardMatchRegistry.findBoardNear(world, table.center);
			spawned = handler.spawnArenaTeams(world, actor, table, board, perSide, diff);
		}
		final MaidPingPongDifficulty usedDiff = diff;
		source.sendSuccess(() -> Component.translatable("message.ballsports.arena.spawned",
				spawned, usedDiff.label()).withStyle(ChatFormatting.GOLD), true);
		return spawned > 0 ? 1 : 0;
	}

	private static int executeClear(CommandSourceStack source) {
		ServerLevel world = source.getLevel();
		Vec3 origin = source.getPosition();
		TableGeometry.TableSpec table = TableGeometry.findTableSpec(world, origin);
		BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(world, origin);
		boolean useBadminton = preferBadmintonVenue(origin, table, court);
		Vec3 center = useBadminton ? court.center : (table != null ? table.center : origin);
		int removedMaids = 0;
		ArenaMaidHandler handler = maidHandler;
		if (handler != null) {
			removedMaids = useBadminton
					? handler.clearBadmintonMaids(world, court)
					: handler.clearArenaMaids(world, table);
		}
		double radius = useBadminton ? 38.0 : ((table != null && table.isGiant) ? 72.0 : 20.0);
		AABB box = AABB.ofSize(center, radius * 2.0, 24.0, radius * 2.0);
		if (useBadminton) {
			List<ShuttlecockEntity> shuttles = LoadedArea.entities(world, ShuttlecockEntity.class, box, s -> true);
			for (int i = 0; i < shuttles.size(); i++) {
				shuttles.get(i).discard();
			}
		} else {
			List<PingPongBallEntity> balls = LoadedArea.entities(world, PingPongBallEntity.class, box, b -> true);
			for (int i = 0; i < balls.size(); i++) {
				balls.get(i).discard();
			}
		}
		ScoreboardBlockEntity board = ScoreboardMatchRegistry.findBoardNear(world, center);
		if (board != null) {
			board.resetMatch();
			if (board.isNoRulesMode()) {
				board.handleGuiAction(null, 20);
			}
		}
		final int finalCount = removedMaids;
		source.sendSuccess(() -> Component.translatable("message.ballsports.arena.cleared", finalCount)
				.withStyle(ChatFormatting.AQUA), true);
		return 1;
	}

	private static int executeSkin(CommandSourceStack source, String teamRaw, String modelRaw) {
		ArenaMaidHandler handler = maidHandler;
		if (handler == null) {
			source.sendFailure(Component.translatable("message.ballsports.arena.maid_required"));
			return 0;
		}
		String team = teamRaw == null ? "" : teamRaw.trim().toLowerCase(Locale.ROOT);
		if (!"a".equals(team) && !"b".equals(team) && !"all".equals(team)) {
			source.sendFailure(Component.translatable("message.ballsports.arena.skin_invalid_team", teamRaw));
			return 0;
		}
		ServerLevel world = source.getLevel();
		Vec3 origin = source.getPosition();
		TableGeometry.TableSpec table = TableGeometry.findTableSpec(world, origin);
		BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(world, origin);
		boolean useBadminton = preferBadmintonVenue(origin, table, court);
		Vec3 ref = useBadminton ? court.center : (table != null ? table.center : origin);
		ScoreboardBlockEntity board = ScoreboardMatchRegistry.findBoardNear(world, ref);
		int updated = useBadminton
				? handler.setBadmintonSkins(world, court, board, team, modelRaw)
				: handler.setArenaSkins(world, table, board, team, modelRaw);
		if (updated <= 0) {
			source.sendFailure(Component.translatable("message.ballsports.arena.skin_none"));
			return 0;
		}
		final String shownModel = modelRaw == null ? "" : modelRaw.trim();
		final int finalUpdated = updated;
		source.sendSuccess(() -> Component.translatable("message.ballsports.arena.skin_updated",
				finalUpdated, team.toUpperCase(Locale.ROOT), shownModel).withStyle(ChatFormatting.LIGHT_PURPLE), true);
		return 1;
	}

	private static int executeDiag(CommandSourceStack source) {
		ServerLevel world = source.getLevel();
		Vec3 origin = source.getPosition();
		TableGeometry.TableSpec table = TableGeometry.findTableSpec(world, origin);
		BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(world, origin);
		boolean useBadminton = preferBadmintonVenue(origin, table, court);
		Vec3 ref = useBadminton ? court.center : (table != null ? table.center : origin);
		ScoreboardBlockEntity board = ScoreboardMatchRegistry.findBoardNear(world, ref);
		StringBuilder sb = new StringBuilder();
		if (useBadminton) {
			sb.append("[ArenaDiag] court=badminton(").append(court.anchor.toShortString()).append(")");
		} else {
			sb.append("[ArenaDiag] table=").append(table == null ? "none"
					: (table.isGiant ? "giant(" + table.anchor.toShortString() + ")" : "std(" + table.anchor.toShortString() + ")"));
		}
		sb.append(" board=").append(board == null ? "none"
				: ("sport=" + (board.isBadmintonMode() ? "BADMINTON" : "PINGPONG")
				+ ",mode=" + (board.isNoRulesMode() ? "NO_RULES" : (board.isDoublesMode() ? "DOUBLES" : "SINGLES"))
				+ ",phase=" + board.getPhase()
				+ ",stamina=" + board.isStaminaEnabled()
				+ ",A=" + board.getNoRulesTeamCopy(-1).size()
				+ ",B=" + board.getNoRulesTeamCopy(1).size()
				+ ",srv=" + board.getCurrentServerUuid()));
		ArenaMaidHandler handler = maidHandler;
		if (handler != null) {
			sb.append('\n').append(useBadminton
					? handler.diagnoseBadmintonMaids(world, court, board)
					: handler.diagnoseArenaMaids(world, table, board));
		} else {
			sb.append("\nmaidHandler=null");
		}
		final String report = sb.toString();
		source.sendSuccess(() -> Component.literal(report).withStyle(ChatFormatting.YELLOW), false);
		return 1;
	}

	private static MaidPingPongDifficulty parseDifficulty(String raw) {
		if (raw == null) {
			return MaidPingPongDifficulty.NORMAL;
		}
		String key = raw.trim().toLowerCase(Locale.ROOT);
		if ("easy".equals(key)) {
			return MaidPingPongDifficulty.EASY;
		}
		if ("hard".equals(key)) {
			return MaidPingPongDifficulty.HARD;
		}
		if ("lunatic".equals(key)) {
			return MaidPingPongDifficulty.LUNATIC;
		}
		if ("godlike".equals(key)) {
			return MaidPingPongDifficulty.GODLIKE;
		}
		return MaidPingPongDifficulty.NORMAL;
	}
}
