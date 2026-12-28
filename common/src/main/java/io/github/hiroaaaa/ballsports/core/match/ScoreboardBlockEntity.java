package io.github.hiroaaaa.ballsports.core.match;
import io.github.hiroaaaa.ballsports.core.util.GameData;
import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.core.UUIDUtil;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.volleyball.*;
import io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic;

import io.github.hiroaaaa.ballsports.sport.badminton.entity.ShuttlecockEntity;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongTableBlock;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.PingPongTableBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 记分牌方块实体：权威保存并同步正式乒乓球赛状态，支持：
 * - 单打 / 双打（严格遵循 ITFF 11 分制、10 平后每球换发、双打发球对角线与轮流击球）；
 * - 无规则大乱斗模式（支持 A/B 队无限人数混编 50v50+、按半场批量绑定、可选 11/21/50 目标分、取消轮转限制）。
 */
public class ScoreboardBlockEntity extends BlockEntity implements MenuProvider {

	public static final int PHASE_WAITING = 0;
	public static final int PHASE_PLAYING = 1;
	public static final int PHASE_MATCH_OVER = 2;
	public static final int PHASE_INTERMISSION = 3;

	public static final int MODE_SINGLES = ScoreboardMatchMode.SINGLES;
	public static final int MODE_DOUBLES = ScoreboardMatchMode.DOUBLES;
	public static final int MODE_NO_RULES = ScoreboardMatchMode.NO_RULES;

	/** 记分牌 NBT 规则架构版本号（< 2 的旧存档若残留旧默认 30 秒，仅首次迁移回 10 秒，之后保留玩家手动修改）。 */
	public static final int CURRENT_RULE_SCHEMA_VERSION = 2;

	private UUID participantA;
	private String nameA = "";
	private boolean aIsMaid;
	private UUID participantA2;
	private String nameA2 = "";
	private boolean a2IsMaid;
	private boolean readyA;

	private UUID participantB;
	private String nameB = "";
	private boolean bIsMaid;
	private UUID participantB2;
	private String nameB2 = "";
	private boolean b2IsMaid;
	private boolean readyB;

	private boolean doublesMode = false;
	private int matchMode = MODE_SINGLES;
	private SportType sportType = SportType.PINGPONG;
	private BilliardsSeries.Rule billiardsRule = BilliardsSeries.Rule.EIGHT_BALL;
	private boolean billiardsWinnerBreaks;
	private BlockPos billiardsTablePos;
	private int targetPoints = 11;
	private final MatchRuleSettings ruleSettings = MatchRuleSettings.fromGlobalDefaults(SportType.PINGPONG);
	private boolean customRuleOverrides = false;
	private int lastPointWinnerIndex = -1;
	private UUID doublesServerUuid;
	private UUID doublesReceiverUuid;
	private UUID doublesExpectedHitterUuid;
	/** 羽毛球双打左右发球区成员快照（偶数分由 right 发/接，奇数分由 left 发/接；仅发球方得分对调，接发方得分不对调）。 */
	private UUID badmintonRightA;
	private UUID badmintonLeftA;
	private UUID badmintonRightB;
	private UUID badmintonLeftB;

	/** 无规则模式动态队伍成员列表与 O(1) 查找索引（支持 50v50+ 百人同台）。 */
	private final List<UUID> noRulesTeamA = new ArrayList<UUID>();
	private final List<UUID> noRulesTeamB = new ArrayList<UUID>();
	private final Set<UUID> noRulesSetA = new HashSet<UUID>();
	private final Set<UUID> noRulesSetB = new HashSet<UUID>();
	private final Map<UUID, Integer> noRulesIndexA = new HashMap<UUID, Integer>();
	private final Map<UUID, Integer> noRulesIndexB = new HashMap<UUID, Integer>();
	private final List<UUID> noRulesPlayersA = new ArrayList<UUID>();
	private final List<UUID> noRulesPlayersB = new ArrayList<UUID>();
	private final List<String> noRulesPreviewA = new ArrayList<String>();
	private final List<String> noRulesPreviewB = new ArrayList<String>();
	private int noRulesCountA;
	private int noRulesCountB;
	private int noRulesServeCursorA;
	private int noRulesServeCursorB;
	/** 当前回合锁定好的无规则模式唯一发球人 UUID（发球完成前不再随查询轮转切换）。 */
	private UUID noRulesLockedServerUuid;

	private int scoreA;
	private int scoreB;
	private int gamesA;
	private int gamesB;
	private int bestOf = 3;
	private int phase = PHASE_WAITING;
	private long maidAssemblyUntil;
	private MatchIntermissionReason intermissionReason = MatchIntermissionReason.NONE;
	private int intermissionTicksRemaining = 0;
	private int lastBroadcastWholeSecond = -1;
	private int gameInitialServer = 0;
	private int matchInitialServer = 0;
	/** A 方当前在本桌长轴上的站位符号（-1 或 +1），局间和决胜局 5 分自动翻转 */
	private int sideSignA = -1;
	private boolean switchedAtFive;

	private UUID winnerUuid;
	private String winnerName = "";
	private int winnerTeam = -1;
	private String statusNotice = "";
	private UUID lastScoredBallUuid;
	/**
	 * 最近一次判分的来龙去脉（写入 NBT，供客户端 `/ballsports diag` 排查）。
	 *
	 * <p>由于判分链路存在多道校验闸门（裁判记分牌查找 / 发球人合法性 / 比赛进行中状态），
	 * 记录最近一次判分或丢弃原因可用于定位被哪一步拦截。</p>
	 */
	private String lastJudgeText = "";
	/** 记分赛允许使用的自动模式功能开关由 {@link #ruleSettings} 统一承载 */
	/** 实时多拍数、球速统计（m/s）与必杀制胜分 */
	private int rallyHits;
	private int maxRallyHits;
	private float lastShotSpeedBps;
	private float maxShotSpeedBps;
	private int smashScoresA;
	private int smashScoresB;
	private UUID matchSession;
	private int matchBallSyncCooldown;
	private boolean pendingMigrationDirty = false;

	public ScoreboardBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlocks.SCOREBOARD_BLOCK_ENTITY, pos, state);
		this.bestOf = this.ruleSettings.getDefaultBestOf();
		this.targetPoints = this.ruleSettings.getDefaultTargetPoints();
	}

	@Override
	public void setLevel(Level world) {
		super.setLevel(world);
		if (this.pendingMigrationDirty && world != null && !world.isClientSide()) {
			this.pendingMigrationDirty = false;
			this.setChanged();
		}
		ScoreboardMatchRegistry.track(this);
	}

	@Override
	public void setRemoved() {
		if (this.level instanceof ServerLevel) {
			reclaimAllMatchBalls((ServerLevel) this.level, true);
		}
		ScoreboardMatchRegistry.untrack(this);
		super.setRemoved();
	}

	public void onBoardBroken(ServerLevel serverWorld) {
		releaseBilliardsVenue();
		this.phase = PHASE_WAITING;
		reclaimAllMatchBalls(serverWorld, false);
		this.matchSession = null;
	}

	public UUID getMatchSession() {
		return this.matchSession;
	}

	@Override
	public Component getDisplayName() {
		return Component.translatable("block.ballsports.scoreboard." + this.sportType.pathName);
	}

	@Override
	public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player player) {
		return new ScoreboardScreenHandler(syncId, inv, this.worldPosition);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this, (be, lookup) -> ((ScoreboardBlockEntity) be).createClientSyncNbt());
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registryLookup) {
		return this.createClientSyncNbt();
	}

	/** 供网络下发的精简同步包：无规则百人模式只发送人数、前 4 人摘要与玩家自查名单，避免 NBT 超长。 */
	public CompoundTag createClientSyncNbt() {
		CompoundTag nbt = new CompoundTag();
		writeSharedNbt(nbt, false);
		nbt.putBoolean("VolleyClient", true);
		return nbt;
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		HolderLookup.Provider registryLookup = level == null ? net.minecraft.core.RegistryAccess.EMPTY : level.registryAccess();
		CompoundTag nbt = new CompoundTag();
		writeSharedNbt(nbt, true);
		if (isVolley()) volley.save(nbt, registryLookup);
		GameData.write(output, nbt);
	}

	private void writeSharedNbt(CompoundTag nbt, boolean fullDiskSave) {
		if (this.participantA != null) {
			nbt.store("ParticipantA", UUIDUtil.CODEC, this.participantA);
		}
		nbt.putString("NameA", safeStr(this.nameA));
		nbt.putBoolean("AIsMaid", this.aIsMaid);
		if (this.participantA2 != null) {
			nbt.store("ParticipantA2", UUIDUtil.CODEC, this.participantA2);
		}
		nbt.putString("NameA2", safeStr(this.nameA2));
		nbt.putBoolean("A2IsMaid", this.a2IsMaid);
		nbt.putBoolean("ReadyA", this.readyA);
		if (this.participantB != null) {
			nbt.store("ParticipantB", UUIDUtil.CODEC, this.participantB);
		}
		nbt.putString("NameB", safeStr(this.nameB));
		nbt.putBoolean("BIsMaid", this.bIsMaid);
		if (this.participantB2 != null) {
			nbt.store("ParticipantB2", UUIDUtil.CODEC, this.participantB2);
		}
		nbt.putString("NameB2", safeStr(this.nameB2));
		nbt.putBoolean("B2IsMaid", this.b2IsMaid);
		nbt.putBoolean("ReadyB", this.readyB);
		nbt.putBoolean("DoublesMode", this.matchMode == MODE_DOUBLES);
		nbt.putInt("MatchMode", this.matchMode);
		nbt.putInt("SportType", this.sportType.id);
		if (isBilliardsMode()) {
			nbt.putInt("BilliardsRule", this.billiardsRule.ordinal());
			nbt.putBoolean("BilliardsWinnerBreaks", this.billiardsWinnerBreaks);
			if (this.billiardsTablePos != null) {
				nbt.putLong("BilliardsTable", this.billiardsTablePos.asLong());
			}
		}
		nbt.putBoolean("BeachVolley", volleyRule == VolleyCourt.BEACH);
		nbt.putInt("TargetPoints", this.targetPoints);
		this.ruleSettings.writeToNbt(nbt);
		nbt.putBoolean("CustomRules", this.customRuleOverrides);
		nbt.putInt("RuleSchemaVersion", CURRENT_RULE_SCHEMA_VERSION);
		nbt.putInt("LastPtWinner", this.lastPointWinnerIndex);
		if (this.doublesServerUuid != null) {
			nbt.store("DoublesSrv", UUIDUtil.CODEC, this.doublesServerUuid);
		}
		if (this.doublesReceiverUuid != null) {
			nbt.store("DoublesRcv", UUIDUtil.CODEC, this.doublesReceiverUuid);
		}
		if (this.doublesExpectedHitterUuid != null) {
			nbt.store("DoublesExp", UUIDUtil.CODEC, this.doublesExpectedHitterUuid);
		}
		if (this.badmintonRightA != null) {
			nbt.store("BadRightA", UUIDUtil.CODEC, this.badmintonRightA);
		}
		if (this.badmintonLeftA != null) {
			nbt.store("BadLeftA", UUIDUtil.CODEC, this.badmintonLeftA);
		}
		if (this.badmintonRightB != null) {
			nbt.store("BadRightB", UUIDUtil.CODEC, this.badmintonRightB);
		}
		if (this.badmintonLeftB != null) {
			nbt.store("BadLeftB", UUIDUtil.CODEC, this.badmintonLeftB);
		}
		nbt.putInt("ScoreA", this.scoreA);
		nbt.putInt("ScoreB", this.scoreB);
		nbt.putInt("GamesA", this.gamesA);
		nbt.putInt("GamesB", this.gamesB);
		nbt.putInt("BestOf", this.bestOf);
		nbt.putInt("Phase", this.phase);
		nbt.putInt("IntermissionReason", this.intermissionReason.id);
		nbt.putInt("IntermissionTicks", this.intermissionTicksRemaining);
		nbt.putInt("GameInitSrv", this.gameInitialServer);
		nbt.putInt("MatchInitSrv", this.matchInitialServer);
		nbt.putInt("SideSignA", this.sideSignA);
		nbt.putBoolean("SwitchedAtFive", this.switchedAtFive);
		if (this.winnerUuid != null) {
			nbt.store("WinnerUuid", UUIDUtil.CODEC, this.winnerUuid);
		}
		nbt.putString("WinnerName", safeStr(this.winnerName));
		nbt.putInt("WinnerTeam", this.winnerTeam);
		nbt.putString("StatusNotice", safeStr(this.statusNotice));
		nbt.putInt("RallyHits", this.rallyHits);
		nbt.putInt("MaxRallyHits", this.maxRallyHits);
		nbt.putFloat("LastShotSpd", this.lastShotSpeedBps);
		nbt.putFloat("MaxShotSpd", this.maxShotSpeedBps);
		nbt.putInt("SmashScoresA", this.smashScoresA);
		nbt.putInt("SmashScoresB", this.smashScoresB);
		if (this.matchSession != null) {
			nbt.store("MatchSession", UUIDUtil.CODEC, this.matchSession);
		}
		nbt.putString("LastJudge", safeStr(this.lastJudgeText));

		int countA = this.level != null && this.level.isClientSide() ? this.noRulesCountA : this.noRulesTeamA.size();
		int countB = this.level != null && this.level.isClientSide() ? this.noRulesCountB : this.noRulesTeamB.size();
		nbt.putInt("NoRulesCountA", countA);
		nbt.putInt("NoRulesCountB", countB);
		nbt.put("NoRulesPreviewA", writeStringList(this.noRulesPreviewA));
		nbt.put("NoRulesPreviewB", writeStringList(this.noRulesPreviewB));
		nbt.put("NoRulesPlayersA", writeUuidList(this.noRulesPlayersA));
		nbt.put("NoRulesPlayersB", writeUuidList(this.noRulesPlayersB));
		if (this.noRulesLockedServerUuid != null) {
			nbt.store("NoRulesLockedSrv", UUIDUtil.CODEC, this.noRulesLockedServerUuid);
		}
		if (fullDiskSave) {
			nbt.put("NoRulesTeamA", writeUuidList(this.noRulesTeamA));
			nbt.put("NoRulesTeamB", writeUuidList(this.noRulesTeamB));
		}
	}

	private static ListTag writeUuidList(List<UUID> list) {
		ListTag out = new ListTag();
		for (int i = 0; i < list.size(); i++) {
			out.add(StringTag.valueOf(list.get(i).toString()));
		}
		return out;
	}

	private static ListTag writeStringList(List<String> list) {
		ListTag out = new ListTag();
		int limit = Math.min(list.size(), 4);
		for (int i = 0; i < limit; i++) {
			out.add(StringTag.valueOf(list.get(i)));
		}
		return out;
	}

	@Override
	public void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		HolderLookup.Provider registryLookup = input.lookup();
		CompoundTag nbt = GameData.read(input);
		if (!nbt.contains("VolleyClient")) volley.load(nbt, registryLookup);
		this.participantA = nbt.read("ParticipantA", UUIDUtil.CODEC).orElse(null);
		this.nameA = nbt.getStringOr("NameA", "");
		this.aIsMaid = nbt.getBooleanOr("AIsMaid", false);
		this.participantA2 = nbt.read("ParticipantA2", UUIDUtil.CODEC).orElse(null);
		this.nameA2 = nbt.getStringOr("NameA2", "");
		this.a2IsMaid = nbt.getBooleanOr("A2IsMaid", false);
		this.readyA = nbt.getBooleanOr("ReadyA", false);
		this.participantB = nbt.read("ParticipantB", UUIDUtil.CODEC).orElse(null);
		this.nameB = nbt.getStringOr("NameB", "");
		this.bIsMaid = nbt.getBooleanOr("BIsMaid", false);
		this.participantB2 = nbt.read("ParticipantB2", UUIDUtil.CODEC).orElse(null);
		this.nameB2 = nbt.getStringOr("NameB2", "");
		this.b2IsMaid = nbt.getBooleanOr("B2IsMaid", false);
		this.readyB = nbt.getBooleanOr("ReadyB", false);
		boolean oldDoubles = nbt.getBooleanOr("DoublesMode", false);
		int storedMode = nbt.contains("MatchMode") ? nbt.getIntOr("MatchMode", 0) : (oldDoubles ? MODE_DOUBLES : MODE_SINGLES);
		this.sportType = nbt.contains("SportType") ? SportType.byId(nbt.getIntOr("SportType", 0)) : SportType.PINGPONG;
		this.matchMode = ScoreboardMatchMode.normalize(this.sportType, storedMode);
		this.doublesMode = (this.matchMode == MODE_DOUBLES);
		BilliardsSeries.Rule parsedRule = BilliardsSeries.Rule.byId(nbt.getIntOr("BilliardsRule", 0));
		this.billiardsRule = parsedRule == null ? BilliardsSeries.Rule.EIGHT_BALL : parsedRule;
		this.billiardsWinnerBreaks = nbt.getBooleanOr("BilliardsWinnerBreaks", false);
		this.billiardsTablePos = isBilliardsMode() && nbt.contains("BilliardsTable")
				? BlockPos.of(nbt.getLongOr("BilliardsTable", 0L)) : null;
		boolean invalidBilliardsMode = isBilliardsMode() && this.matchMode != storedMode;
		if (invalidBilliardsMode) {
			this.readyA = false;
			this.readyB = false;
		}
		volleyRule = nbt.getBooleanOr("BeachVolley", false) ? VolleyCourt.BEACH : VolleyCourt.RULE;
		int tp = nbt.getIntOr("TargetPoints", 0);
		this.targetPoints = (tp >= MatchRuleSettings.MIN_TARGET_POINTS && tp <= MatchRuleSettings.MAX_TARGET_POINTS)
				? tp : this.sportType.defaultTargetPoints;
		this.bestOf = Math.max(1, nbt.getIntOr("BestOf", 0));
		int ruleSchemaVersion = nbt.contains("RuleSchemaVersion") ? nbt.getIntOr("RuleSchemaVersion", 0) : 1;
		this.ruleSettings.readFromNbt(nbt, MatchRuleSettings.fromGlobalDefaults(this.sportType));
		if (ruleSchemaVersion < CURRENT_RULE_SCHEMA_VERSION) {
			boolean migratedLegacyTimer = false;
			if (this.ruleSettings.getGameBreakSwitchSeconds() == 30) {
				this.ruleSettings.setGameBreakSwitchSeconds(MatchRuleSettings.DEFAULT_SIDE_SWITCH_SECONDS);
				migratedLegacyTimer = true;
			}
			if (this.ruleSettings.getMidGameSwitchSeconds() == 30) {
				this.ruleSettings.setMidGameSwitchSeconds(MatchRuleSettings.DEFAULT_SIDE_SWITCH_SECONDS);
				migratedLegacyTimer = true;
			}
			if (migratedLegacyTimer) {
				if (this.level != null && !this.level.isClientSide()) {
					this.setChanged();
				} else {
					this.pendingMigrationDirty = true;
				}
			}
		}
		if (!nbt.contains(MatchRuleRegistry.DEFAULT_TARGET_POINTS.nbtKey)) {
			this.ruleSettings.setDefaultTargetPoints(this.targetPoints);
		}
		if (!nbt.contains(MatchRuleRegistry.DEFAULT_BEST_OF.nbtKey) && nbt.contains("BestOf")) {
			this.ruleSettings.setDefaultBestOf(this.bestOf);
		}
		if (isBilliardsMode()) {
			this.targetPoints = SportType.BILLIARDS.defaultTargetPoints;
		} else if (this.matchMode != MODE_NO_RULES) {
			this.targetPoints = this.ruleSettings.getDefaultTargetPoints();
		}
		this.bestOf = isBilliardsMode() ? BilliardsSeries.normalizeBestOf(nbt.getIntOr("BestOf", 0))
				: this.ruleSettings.getDefaultBestOf();
		if (isVolley()) {
			bestOf = bestOf == 5 ? 5 : 3;
			targetPoints = volleyRule.normalizeTarget(targetPoints);
			ruleSettings.setDefaultTargetPoints(targetPoints);
			ruleSettings.setDefaultBestOf(bestOf);
		}
		this.customRuleOverrides = nbt.getBooleanOr("CustomRules", false);
		this.lastPointWinnerIndex = nbt.contains("LastPtWinner") ? nbt.getIntOr("LastPtWinner", 0) : -1;
		this.doublesServerUuid = nbt.read("DoublesSrv", UUIDUtil.CODEC).orElse(null);
		this.doublesReceiverUuid = nbt.read("DoublesRcv", UUIDUtil.CODEC).orElse(null);
		this.doublesExpectedHitterUuid = nbt.read("DoublesExp", UUIDUtil.CODEC).orElse(null);
		this.badmintonRightA = nbt.read("BadRightA", UUIDUtil.CODEC).orElse(this.participantA);
		this.badmintonLeftA = nbt.read("BadLeftA", UUIDUtil.CODEC).orElse(this.participantA2);
		this.badmintonRightB = nbt.read("BadRightB", UUIDUtil.CODEC).orElse(this.participantB);
		this.badmintonLeftB = nbt.read("BadLeftB", UUIDUtil.CODEC).orElse(this.participantB2);
		this.scoreA = nbt.getIntOr("ScoreA", 0);
		this.scoreB = nbt.getIntOr("ScoreB", 0);
		this.gamesA = nbt.getIntOr("GamesA", 0);
		this.gamesB = nbt.getIntOr("GamesB", 0);
		this.phase = invalidBilliardsMode ? PHASE_WAITING : nbt.getIntOr("Phase", 0);
		this.intermissionReason = MatchIntermissionReason.byId(nbt.getIntOr("IntermissionReason", 0));
		this.intermissionTicksRemaining = Math.max(0, nbt.getIntOr("IntermissionTicks", 0));
		if (this.phase != PHASE_INTERMISSION) {
			this.intermissionReason = MatchIntermissionReason.NONE;
			this.intermissionTicksRemaining = 0;
		}
		this.gameInitialServer = nbt.getIntOr("GameInitSrv", 0);
		this.matchInitialServer = nbt.getIntOr("MatchInitSrv", 0);
		int s = nbt.getIntOr("SideSignA", 0);
		this.sideSignA = s == 0 ? -1 : s;
		this.switchedAtFive = nbt.getBooleanOr("SwitchedAtFive", false);
		this.winnerUuid = nbt.read("WinnerUuid", UUIDUtil.CODEC).orElse(null);
		this.winnerName = nbt.getStringOr("WinnerName", "");
		this.winnerTeam = nbt.getIntOr("WinnerTeam", -1);
		this.statusNotice = nbt.getStringOr("StatusNotice", "");
		this.rallyHits = nbt.getIntOr("RallyHits", 0);
		this.maxRallyHits = nbt.getIntOr("MaxRallyHits", 0);
		this.lastShotSpeedBps = nbt.getFloatOr("LastShotSpd", 0.0F);
		this.maxShotSpeedBps = nbt.getFloatOr("MaxShotSpd", 0.0F);
		this.smashScoresA = nbt.getIntOr("SmashScoresA", 0);
		this.smashScoresB = nbt.getIntOr("SmashScoresB", 0);
		this.matchSession = invalidBilliardsMode ? null : nbt.read("MatchSession", UUIDUtil.CODEC).orElse(null);
		this.lastJudgeText = nbt.getStringOr("LastJudge", "");

		this.noRulesCountA = Math.max(0, nbt.getIntOr("NoRulesCountA", 0));
		this.noRulesCountB = Math.max(0, nbt.getIntOr("NoRulesCountB", 0));
		readStringList(nbt, "NoRulesPreviewA", this.noRulesPreviewA);
		readStringList(nbt, "NoRulesPreviewB", this.noRulesPreviewB);
		readUuidList(nbt, "NoRulesPlayersA", this.noRulesPlayersA);
		readUuidList(nbt, "NoRulesPlayersB", this.noRulesPlayersB);
		this.noRulesLockedServerUuid = nbt.read("NoRulesLockedSrv", UUIDUtil.CODEC).orElse(null);
		if (nbt.contains("NoRulesTeamA")) {
			readUuidList(nbt, "NoRulesTeamA", this.noRulesTeamA);
			readUuidList(nbt, "NoRulesTeamB", this.noRulesTeamB);
			rebuildNoRulesIndices();
		} else {
			// 客户端更新包：用下发的玩家名单维持本机 Join/Leave 按钮状态
			this.noRulesTeamA.clear();
			this.noRulesTeamA.addAll(this.noRulesPlayersA);
			this.noRulesTeamB.clear();
			this.noRulesTeamB.addAll(this.noRulesPlayersB);
			rebuildNoRulesIndices();
		}
		ScoreboardMatchRegistry.track(this);
	}

	private static void readUuidList(CompoundTag nbt, String key, List<UUID> out) {
		out.clear();
		if (!nbt.getList(key).isPresent()) {
			return;
		}
		ListTag list = nbt.getListOrEmpty(key);
		for (int i = 0; i < list.size(); i++) {
			try {
				out.add(UUID.fromString(list.getStringOr(i, "")));
			} catch (IllegalArgumentException ignored) {
			}
		}
	}

	private static void readStringList(CompoundTag nbt, String key, List<String> out) {
		out.clear();
		if (!nbt.getList(key).isPresent()) {
			return;
		}
		ListTag list = nbt.getListOrEmpty(key);
		for (int i = 0; i < list.size(); i++) {
			out.add(list.getStringOr(i, ""));
		}
	}

	private void rebuildNoRulesIndices() {
		this.noRulesSetA.clear();
		this.noRulesIndexA.clear();
		for (int i = 0; i < this.noRulesTeamA.size(); i++) {
			UUID uid = this.noRulesTeamA.get(i);
			this.noRulesSetA.add(uid);
			this.noRulesIndexA.put(uid, i);
		}
		this.noRulesSetB.clear();
		this.noRulesIndexB.clear();
		for (int i = 0; i < this.noRulesTeamB.size(); i++) {
			UUID uid = this.noRulesTeamB.get(i);
			this.noRulesSetB.add(uid);
			this.noRulesIndexB.put(uid, i);
		}
		if (this.level == null || !this.level.isClientSide()) {
			this.noRulesCountA = this.noRulesTeamA.size();
			this.noRulesCountB = this.noRulesTeamB.size();
		}
	}

	public UUID getParticipantA() {
		return this.participantA;
	}

	public String getNameA() {
		return ParticipantNames.display(this.nameA);
	}

	public boolean isAIsMaid() {
		return this.aIsMaid;
	}

	public boolean isReadyA() {
		return this.readyA;
	}

	public UUID getParticipantB() {
		return this.participantB;
	}

	public String getNameB() {
		return ParticipantNames.display(this.nameB);
	}

	public boolean isBIsMaid() {
		return this.bIsMaid;
	}

	public boolean isReadyB() {
		return this.readyB;
	}

	public UUID getParticipantA2() {
		return this.participantA2;
	}

	public String getNameA2() {
		return ParticipantNames.display(this.nameA2);
	}

	public boolean isA2IsMaid() {
		return this.a2IsMaid;
	}

	public UUID getParticipantB2() {
		return this.participantB2;
	}

	public String getNameB2() {
		return ParticipantNames.display(this.nameB2);
	}

	public boolean isB2IsMaid() {
		return this.b2IsMaid;
	}

	public boolean isDoublesMode() {
		return this.matchMode == MODE_DOUBLES;
	}

	public boolean isNoRulesMode() {
		return !isBilliardsMode() && this.matchMode == MODE_NO_RULES;
	}

	/**
	 * 单一权威的羽毛球单打/双打边线宽度判定：
	 * - 1v1 单打（{@code MODE_SINGLES} 或无规则大乱斗双方各 <= 1 人）：使用单打内侧边线（5.5）；
	 * - 双打或每边 >= 2 人大乱斗（如 spawn 2 / spawn10v10）：使用双打外侧边线（6.5）。
	 */
	public boolean isEffectiveBadmintonDoubles() {
		if (this.matchMode == MODE_DOUBLES) {
			return true;
		}
		if (this.matchMode == MODE_NO_RULES) {
			return this.noRulesTeamA.size() >= 2 || this.noRulesTeamB.size() >= 2;
		}
		return false;
	}

	public boolean isSinglesBadminton() {
		return !isEffectiveBadmintonDoubles();
	}

	public int getMatchMode() {
		return this.matchMode;
	}

	public SportType getSportType() {
		return this.sportType;
	}

	public boolean isBilliardsMode() {
		return this.sportType == SportType.BILLIARDS;
	}

	public BilliardsSeries.Rule getBilliardsRule() {
		return this.billiardsRule;
	}

	public boolean usesBilliardsWinnerBreaks() {
		return this.billiardsWinnerBreaks;
	}

	public BlockPos getBilliardsTablePos() {
		return this.billiardsTablePos;
	}

	public Component getBilliardsShooter() {
		BilliardsMatchVenue venue = loadedBilliardsVenue();
		return this.phase == PHASE_INTERMISSION || venue == null
				? teamLabel(this.gameInitialServer == 0)
				: venue.activeShooterText();
	}

	private BilliardsMatchVenue loadedBilliardsVenue() {
		if (this.level == null || this.billiardsTablePos == null || !this.level.hasChunkAt(this.billiardsTablePos)) {
			return null;
		}
		BlockEntity block = this.level.getBlockEntity(this.billiardsTablePos);
		return block instanceof BilliardsMatchVenue ? (BilliardsMatchVenue) block : null;
	}

	private void bindNearestBilliardsVenue() {
		this.billiardsTablePos = ScoreboardMatchRegistry.findBilliardsVenuePos(this.level, this.worldPosition, this.billiardsRule);
	}

	private boolean startBilliardsRack(UUID session, int breaker) {
		BilliardsMatchVenue venue = loadedBilliardsVenue();
		return venue != null && venue.startSeriesRack(this.worldPosition, session, this.billiardsRule, this.doublesMode,
				new UUID[]{this.participantA, this.participantB, this.participantA2, this.participantB2},
				new boolean[]{this.aIsMaid, this.bIsMaid, this.a2IsMaid, this.b2IsMaid}, breaker);
	}

	private void releaseBilliardsVenue() {
		BilliardsMatchVenue venue = isBilliardsMode() ? loadedBilliardsVenue() : null;
		if (venue != null && this.matchSession != null && this.level instanceof ServerLevel) {
			venue.releaseSeries(this.worldPosition, this.matchSession);
		}
	}

	public boolean isBadmintonMode() {
		return this.sportType != null && this.sportType.isBadminton();
	}

	public boolean isStaminaEnabled() {
		return MatchStamina.isEnabledForSport(this.sportType, this.ruleSettings.isStaminaEnabled());
	}

	public boolean isRefillStaminaBetweenGames() {
		return this.ruleSettings.isRefillStaminaBetweenGames();
	}

	public MatchRuleSettings getRuleSettings() {
		return this.ruleSettings;
	}

	public int getGameBreakSwitchSeconds() {
		return this.ruleSettings.getGameBreakSwitchSeconds();
	}

	public int getMidGameSwitchSeconds() {
		return this.ruleSettings.getMidGameSwitchSeconds();
	}

	public int getMatchStartPrepSeconds() {
		return this.ruleSettings.getMatchStartPrepSeconds();
	}

	public int getStaminaDrainPercent() {
		return this.ruleSettings.getStaminaDrainPercent();
	}

	public boolean isIntermission() {
		return this.phase == PHASE_INTERMISSION;
	}

	public boolean isMatchActiveOrIntermission() {
		return this.phase == PHASE_PLAYING || this.phase == PHASE_INTERMISSION;
	}

	public MatchIntermissionReason getIntermissionReason() {
		return this.intermissionReason != null ? this.intermissionReason : MatchIntermissionReason.NONE;
	}

	public int getIntermissionTicksRemaining() {
		return Math.max(0, this.intermissionTicksRemaining);
	}

	public int getIntermissionSecondsRemaining() {
		if (this.phase != PHASE_INTERMISSION || this.intermissionTicksRemaining <= 0) {
			return 0;
		}
		return (this.intermissionTicksRemaining + 19) / 20;
	}

	private VolleyballRuleConfig volleyRule = VolleyCourt.RULE;
	public final VolleySession volley = new VolleySession(this);

	public boolean isVolley() { return sportType == SportType.VOLLEYBALL; }

	public void configureForVolleyball() { configureForSport(SportType.VOLLEYBALL); }

	public void configureForBadminton() {
		configureForSport(SportType.BADMINTON);
	}

	public void configureForPingPong() {
		configureForSport(SportType.PINGPONG);
	}

	public void configureForBilliards() {
		configureForSport(SportType.BILLIARDS);
	}

	private void configureForSport(SportType sport) {
		if (!BallSportsServerConfig.isSportEnabled(sport)) {
			return;
		}
		boolean resetMatch = isMatchActiveOrIntermission() || this.phase == PHASE_MATCH_OVER;
		if (resetMatch) {
			resetMatchState();
		}
		if (sport == SportType.BILLIARDS) {
			clearNoRulesRosters();
		} else if (!resetMatch && this.level instanceof ServerLevel) {
			reclaimAllMatchBalls((ServerLevel) this.level, false);
		}
		this.sportType = sport;
		this.matchMode = ScoreboardMatchMode.onSportSwitch(sport, this.matchMode);
		this.doublesMode = (this.matchMode == MODE_DOUBLES);
		this.readyA = false;
		this.readyB = false;
		this.billiardsTablePos = null;
		this.ruleSettings.copyFrom(BallSportsMatchConfig.defaultsCopy(sport));
		this.targetPoints = this.ruleSettings.getDefaultTargetPoints();
		this.bestOf = this.ruleSettings.getDefaultBestOf();
		this.customRuleOverrides = false;
		if (isVolley()) {
			VolleyCourt court = level == null ? null : VolleyCourt.find(level, Vec3.atCenterOf(getBlockPos()));
			volleyRule = court == null ? VolleyCourt.RULE : court.rule;
			if (volleyRule == VolleyCourt.BEACH) {
				this.matchMode = MODE_DOUBLES;
				this.doublesMode = true;
			}
			this.ruleSettings.setDefaultTargetPoints(this.targetPoints = volleyRule.points);
			this.ruleSettings.setDefaultBestOf(this.bestOf = 3);
		}
		if (isBilliardsMode()) {
			this.bestOf = 3;
			this.targetPoints = SportType.BILLIARDS.defaultTargetPoints;
			this.ruleSettings.setGameBreakSwitchSeconds(3);
			bindNearestBilliardsVenue();
			if (this.billiardsTablePos == null) {
				this.billiardsRule = BilliardsSeries.Rule.SNOOKER;
				bindNearestBilliardsVenue();
				if (this.billiardsTablePos == null) {
					this.billiardsRule = BilliardsSeries.Rule.EIGHT_BALL;
				}
			}
		}
		sync();
	}

	/** 当全局默认配置更新且当前记分牌尚未手动覆盖规则时，在等待状态下同步最新默认规则。 */
	public void applyGlobalDefaultsIfNotCustomized(SportType updatedSport) {
		if (isVolley() || isBilliardsMode() || updatedSport == null || this.sportType != updatedSport
				|| this.phase != PHASE_WAITING || this.customRuleOverrides) {
			return;
		}
		this.ruleSettings.copyFrom(BallSportsMatchConfig.defaultsCopy(updatedSport));
		if (this.matchMode != MODE_NO_RULES) {
			this.targetPoints = this.ruleSettings.getDefaultTargetPoints();
		}
		this.bestOf = this.ruleSettings.getDefaultBestOf();
		sync();
	}

	public int getTargetPoints() {
		if (isVolley()) return volleyRule.target(ruleSettings.getDefaultTargetPoints(), bestOf, gamesA, gamesB);
		if (isBilliardsMode()) {
			return SportType.BILLIARDS.defaultTargetPoints;
		}
		if (this.matchMode == MODE_NO_RULES) {
			return this.targetPoints;
		}
		return this.ruleSettings.getDefaultTargetPoints();
	}

	public int getTeamACount() {
		if (this.matchMode != MODE_NO_RULES) {
			int c = this.participantA != null ? 1 : 0;
			if (this.isDoublesMode() && this.participantA2 != null) {
				c++;
			}
			return c;
		}
		return (this.level != null && this.level.isClientSide()) ? this.noRulesCountA : this.noRulesTeamA.size();
	}

	public int getTeamBCount() {
		if (this.matchMode != MODE_NO_RULES) {
			int c = this.participantB != null ? 1 : 0;
			if (this.isDoublesMode() && this.participantB2 != null) {
				c++;
			}
			return c;
		}
		return (this.level != null && this.level.isClientSide()) ? this.noRulesCountB : this.noRulesTeamB.size();
	}

	/** 供 100 名女仆 O(1) 查询自己在本队阵型中的 [slotIndex, teamSize]，不在名单返回 null。 */
	public int[] getNoRulesSlotInfo(UUID uuid) {
		if (this.matchMode != MODE_NO_RULES || uuid == null) {
			return null;
		}
		Integer idxA = this.noRulesIndexA.get(uuid);
		if (idxA != null) {
			return new int[]{idxA.intValue(), this.noRulesTeamA.size()};
		}
		Integer idxB = this.noRulesIndexB.get(uuid);
		if (idxB != null) {
			return new int[]{idxB.intValue(), this.noRulesTeamB.size()};
		}
		return null;
	}

	public List<UUID> getNoRulesTeamCopy(int sideSign) {
		if (this.matchMode != MODE_NO_RULES || sideSign == 0) {
			return java.util.Collections.emptyList();
		}
		List<UUID> src = (sideSign == this.sideSignA) ? this.noRulesTeamA : this.noRulesTeamB;
		return new ArrayList<UUID>(src);
	}

	public UUID getDoublesServerUuid() {
		return this.doublesServerUuid;
	}

	public UUID getDoublesReceiverUuid() {
		return this.doublesReceiverUuid;
	}

	public UUID getDoublesExpectedHitterUuid() {
		return this.doublesExpectedHitterUuid;
	}

	/** 羽毛球单/双打通用：判断当前发球方分数奇偶以确定右区（true，偶数分）或左区（false，奇数分）。 */
	public boolean isCurrentBadmintonServeRightCourt() {
		int srvSide = getCurrentServerIndex();
		int srvScore = srvSide == 0 ? this.scoreA : this.scoreB;
		return (srvScore & 1) == 0;
	}

	/**
	 * 返回羽毛球双打选手当前所在的发球站位区：+1 = 右发球区，-1 = 左发球区，0 = 非双打或未就绪。
	 */
	public int getBadmintonDoublesBoxSign(UUID uuid) {
		if (!this.doublesMode || uuid == null) {
			return 0;
		}
		if (uuid.equals(this.badmintonRightA) || uuid.equals(this.badmintonRightB)) {
			return 1;
		}
		if (uuid.equals(this.badmintonLeftA) || uuid.equals(this.badmintonLeftB)) {
			return -1;
		}
		return isSlotOne(uuid) ? 1 : -1;
	}

	private void initBadmintonDoublesCourts() {
		this.badmintonRightA = this.participantA;
		this.badmintonLeftA = this.participantA2;
		this.badmintonRightB = this.participantB;
		this.badmintonLeftB = this.participantB2;
	}

	private void resolveDoublesServeAndReceiveForBadminton(int servingSideIdx) {
		if (this.badmintonRightA == null) {
			this.badmintonRightA = this.participantA;
		}
		if (this.badmintonLeftA == null) {
			this.badmintonLeftA = this.participantA2;
		}
		if (this.badmintonRightB == null) {
			this.badmintonRightB = this.participantB;
		}
		if (this.badmintonLeftB == null) {
			this.badmintonLeftB = this.participantB2;
		}
		int srvScore = servingSideIdx == 0 ? this.scoreA : this.scoreB;
		boolean even = (srvScore & 1) == 0;
		this.doublesServerUuid = servingSideIdx == 0
				? (even ? this.badmintonRightA : this.badmintonLeftA)
				: (even ? this.badmintonRightB : this.badmintonLeftB);
		this.doublesReceiverUuid = servingSideIdx == 0
				? (even ? this.badmintonRightB : this.badmintonLeftB)
				: (even ? this.badmintonRightA : this.badmintonLeftA);
		this.doublesExpectedHitterUuid = this.doublesServerUuid;
	}

	public String getDoublesReceiverName() {
		return nameOf(this.doublesReceiverUuid).getString();
	}

	public String getDoublesExpectedHitterName() {
		return nameOf(this.doublesExpectedHitterUuid).getString();
	}

	public String getTeamLabelA() {
		return teamLabel(true).getString();
	}

	public String getTeamLabelB() {
		return teamLabel(false).getString();
	}

	private Component teamLabel(boolean teamA) {
		if (isNoRulesMode()) {
			int count = teamA ? getTeamACount() : getTeamBCount();
			List<String> preview = teamA ? this.noRulesPreviewA : this.noRulesPreviewB;
			if (count == 0) return Component.empty();
			if (count == 1 && !preview.isEmpty()) return ParticipantNames.component(preview.get(0));
			return Component.translatable(teamA ? "gui.ballsports.scoreboard.team_a_count"
					: "gui.ballsports.scoreboard.team_b_count", count);
		}
		String first = safeStr(teamA ? this.nameA : this.nameB);
		String second = safeStr(teamA ? this.nameA2 : this.nameB2);
		if (!isDoublesMode() || first.isEmpty() && second.isEmpty()) return ParticipantNames.component(first);
		return ParticipantNames.component(first.isEmpty() ? "?" : first).append(" & ")
				.append(ParticipantNames.component(second.isEmpty() ? "?" : second));
	}

	public UUID getPartnerUuid(UUID uuid) {
		if (!this.doublesMode || uuid == null) {
			return null;
		}
		if (uuid.equals(this.participantA)) {
			return this.participantA2;
		}
		if (uuid.equals(this.participantA2)) {
			return this.participantA;
		}
		if (uuid.equals(this.participantB)) {
			return this.participantB2;
		}
		if (uuid.equals(this.participantB2)) {
			return this.participantB;
		}
		return null;
	}

	public boolean isSlotOne(UUID uuid) {
		return uuid != null && (uuid.equals(this.participantA) || uuid.equals(this.participantB));
	}

	private Component nameOf(UUID uuid) {
		if (uuid == null) {
			return Component.empty();
		}
		if (uuid.equals(this.participantA)) {
			return ParticipantNames.component(this.nameA);
		}
		if (uuid.equals(this.participantA2)) {
			return ParticipantNames.component(this.nameA2);
		}
		if (uuid.equals(this.participantB)) {
			return ParticipantNames.component(this.nameB);
		}
		if (uuid.equals(this.participantB2)) {
			return ParticipantNames.component(this.nameB2);
		}
		return Component.empty();
	}

	public int getScoreA() {
		return this.scoreA;
	}

	public int getScoreB() {
		return this.scoreB;
	}

	public int getGamesA() {
		return this.gamesA;
	}

	public int getGamesB() {
		return this.gamesB;
	}

	public int getBestOf() {
		return this.bestOf;
	}

	public int getPhase() {
		return this.phase;
	}

	public int getSideSignA() {
		return this.sideSignA;
	}

	public String getWinnerName() {
		if (this.winnerTeam == 0 || this.winnerTeam == 1) {
			String label = teamLabel(this.winnerTeam == 0).getString();
			if (!label.isEmpty()) return label;
		}
		return this.winnerName;
	}

	public String getStatusNotice() {
		return this.statusNotice;
	}

	/** 最近一次判分的来龙去脉（供 `/ballsports diag` 与日志排查）。 */
	public String getLastJudgeText() {
		return this.lastJudgeText;
	}

	/** 记一次判分痕迹：写进字段（随 NBT 同步到客户端）+ 打日志。 */
	public void noteJudge(String text) {
		this.lastJudgeText = text;
		io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.info("[judge] {}", text);
	}

	public boolean isAllowAutoHand() {
		return this.ruleSettings.isAllowAutoHand();
	}

	public boolean isAllowAutoTilt() {
		return this.ruleSettings.isAllowAutoTilt();
	}

	public boolean isAllowAutoSide() {
		return this.ruleSettings.isAllowAutoSide();
	}

	public boolean isAllowAutoPower() {
		return this.ruleSettings.isAllowAutoPower();
	}

	public int getRallyHits() {
		return this.rallyHits;
	}

	public int getMaxRallyHits() {
		return this.maxRallyHits;
	}

	public float getLastShotSpeedBps() {
		return this.lastShotSpeedBps;
	}

	public float getMaxShotSpeedBps() {
		return this.maxShotSpeedBps;
	}

	public int getSmashScoresA() {
		return this.smashScoresA;
	}

	public int getSmashScoresB() {
		return this.smashScoresB;
	}

	public boolean isDeuce() {
		return this.phase == PHASE_PLAYING && !isBilliardsMode()
				&& ServiceRotation.atDeuce(this.scoreA, this.scoreB, getTargetPoints());
	}

	/** 返回当前发球方队伍索引（0=A 红方，1=B 蓝方）。乒乓球平分前每 2 分轮换，羽毛球和排球由得分方发球。 */
	public int getCurrentServerIndex() {
		if (this.doublesMode && this.doublesServerUuid != null) {
			return (this.doublesServerUuid.equals(this.participantA) || this.doublesServerUuid.equals(this.participantA2)) ? 0 : 1;
		}
		if (isVolley() || this.isBadmintonMode()) {
			return this.lastPointWinnerIndex >= 0 ? this.lastPointWinnerIndex : (this.gameInitialServer & 1);
		}
		return ServiceRotation.pingPongServer(this.gameInitialServer, this.scoreA, this.scoreB, getTargetPoints());
	}

	/** 乒乓球到达当前赛制的平分线后，双方交替各发一球。 */
	public int getRemainingServes() {
		if (isVolley() || this.isBadmintonMode()) {
			return 1;
		}
		return ServiceRotation.pingPongRemaining(this.scoreA, this.scoreB, getTargetPoints());
	}

	public UUID getCurrentServerUuid() {
		if (this.isNoRulesMode()) {
			if (this.noRulesLockedServerUuid != null) {
				if (this.level instanceof ServerLevel) {
					LivingEntity locked = resolveLiving((ServerLevel) this.level, this.noRulesLockedServerUuid);
					if (locked != null && locked.isAlive()) {
						return this.noRulesLockedServerUuid;
					}
					lockNoRulesServer((ServerLevel) this.level, false);
					return this.noRulesLockedServerUuid;
				}
				return this.noRulesLockedServerUuid;
			}
			List<UUID> players = getCurrentServerIndex() == 0 ? this.noRulesPlayersA : this.noRulesPlayersB;
			if (!players.isEmpty()) {
				return players.get(0);
			}
			List<UUID> team = getCurrentServerIndex() == 0 ? this.noRulesTeamA : this.noRulesTeamB;
			if (team.isEmpty()) {
				return null;
			}
			int cursor = getCurrentServerIndex() == 0 ? this.noRulesServeCursorA : this.noRulesServeCursorB;
			return team.get(Math.floorMod(cursor, team.size()));
		}
		if (this.isDoublesMode() && this.doublesServerUuid != null) {
			return this.doublesServerUuid;
		}
		return getCurrentServerIndex() == 0 ? this.participantA : this.participantB;
	}

	public LivingEntity resolveCurrentServerEntity(ServerLevel world) {
		if (world == null) {
			return null;
		}
		if (!this.isNoRulesMode()) {
			UUID uid = getCurrentServerUuid();
			return resolveLiving(world, uid);
		}
		if (this.noRulesLockedServerUuid != null) {
			LivingEntity locked = resolveLiving(world, this.noRulesLockedServerUuid);
			if (locked != null && locked.isAlive()) {
				return locked;
			}
		}
		return lockNoRulesServer(world, false);
	}

	/**
	 * 一次性选定并锁定无规则模式下当前发球方的唯一发球实体，
	 * 避免每次轮询或还球 tick 递增游标导致发球权和乒乓球在多个女仆间乱飞。
	 */
	private LivingEntity lockNoRulesServer(ServerLevel world, boolean advanceCursor) {
		boolean srvA = getCurrentServerIndex() == 0;
		List<UUID> players = srvA ? this.noRulesPlayersA : this.noRulesPlayersB;
		if (world != null) {
			for (int i = 0; i < players.size(); i++) {
				LivingEntity e = resolveLiving(world, players.get(i));
				if (e != null && e.isAlive()) {
					this.noRulesLockedServerUuid = e.getUUID();
					return e;
				}
			}
		} else if (!players.isEmpty()) {
			this.noRulesLockedServerUuid = players.get(0);
			return null;
		}
		List<UUID> team = srvA ? this.noRulesTeamA : this.noRulesTeamB;
		if (team.isEmpty()) {
			this.noRulesLockedServerUuid = null;
			return null;
		}
		int start = srvA ? this.noRulesServeCursorA : this.noRulesServeCursorB;
		if (world == null) {
			int idx = Math.floorMod(start, team.size());
			this.noRulesLockedServerUuid = team.get(idx);
			if (advanceCursor) {
				if (srvA) {
					this.noRulesServeCursorA = (idx + 1) % team.size();
				} else {
					this.noRulesServeCursorB = (idx + 1) % team.size();
				}
			}
			return null;
		}
		for (int step = 0; step < team.size(); step++) {
			int idx = Math.floorMod(start + step, team.size());
			LivingEntity e = resolveLiving(world, team.get(idx));
			if (e != null && e.isAlive()) {
				this.noRulesLockedServerUuid = e.getUUID();
				if (advanceCursor) {
					if (srvA) {
						this.noRulesServeCursorA = (idx + 1) % team.size();
					} else {
						this.noRulesServeCursorB = (idx + 1) % team.size();
					}
				}
				return e;
			}
		}
		this.noRulesLockedServerUuid = null;
		return null;
	}

	public String getCurrentServerName() {
		return currentServerLabel().getString();
	}

	public Component currentServerLabel() {
		if (this.isNoRulesMode()) return teamLabel(getCurrentServerIndex() == 0);
		if (this.isDoublesMode() && this.doublesServerUuid != null) return nameOf(this.doublesServerUuid);
		return ParticipantNames.component(getCurrentServerIndex() == 0 ? this.nameA : this.nameB);
	}

	public boolean isParticipant(UUID uuid) {
		if (uuid == null) {
			return false;
		}
		if (this.isNoRulesMode()) {
			return this.noRulesSetA.contains(uuid) || this.noRulesSetB.contains(uuid);
		}
		if (uuid.equals(this.participantA) || uuid.equals(this.participantB)) {
			return true;
		}
		return this.isDoublesMode() && (uuid.equals(this.participantA2) || uuid.equals(this.participantB2));
	}

	/** 若实体参与比赛且比赛处于进行中或换边间歇，返回其当前半区符号（-1 或 +1），否则返回 0。 */
	public int assignedSideSign(UUID uuid) {
		if (!isMatchActiveOrIntermission() || uuid == null) {
			return 0;
		}
		if (this.isNoRulesMode()) {
			if (this.noRulesSetA.contains(uuid)) {
				return this.sideSignA;
			}
			if (this.noRulesSetB.contains(uuid)) {
				return -this.sideSignA;
			}
			return 0;
		}
		if (uuid.equals(this.participantA) || (this.isDoublesMode() && uuid.equals(this.participantA2))) {
			return this.sideSignA;
		}
		if (uuid.equals(this.participantB) || (this.isDoublesMode() && uuid.equals(this.participantB2))) {
			return -this.sideSignA;
		}
		return 0;
	}

	public int sideSignOfServer() {
		return getCurrentServerIndex() == 0 ? this.sideSignA : -this.sideSignA;
	}

	public void handleGuiAction(ServerPlayer actor, int action) {
		if (!(this.level instanceof ServerLevel)) {
			return;
		}
		ServerLevel serverWorld = (ServerLevel) this.level;
		if (action != 22 && action != 7 && !BallSportsServerConfig.isSportEnabled(this.sportType)) {
			return;
		}
		if (isBilliardsMode() && ((action >= 8 && action <= 11) || (action >= 17 && action <= 21))) {
			return;
		}
		switch (action) {
			case 0: // 准备/取消 A
				toggleReadySide(actor, true);
				break;
			case 1: // 准备/取消 B
				toggleReadySide(actor, false);
				break;
			case 2: // 玩家加入/退出 红1
				toggleJoinSide(actor, true, true);
				break;
			case 3: // 玩家加入/退出 蓝1
				toggleJoinSide(actor, false, true);
				break;
			case 4: // 绑定附近女仆到 红1
				bindNearbyMaid(serverWorld, actor, true, true);
				break;
			case 5: // 绑定附近女仆到 蓝1
				bindNearbyMaid(serverWorld, actor, false, true);
				break;
			case 6: // 切换赛制（1/3/5 局）
				if (this.phase == PHASE_MATCH_OVER) {
					resetMatch();
				}
				if (this.phase == PHASE_WAITING) {
					this.bestOf = isVolley() ? (this.bestOf == 3 ? 5 : 3) : isBilliardsMode() ? (this.bestOf == 7 ? 1 : this.bestOf + 2)
							: this.bestOf == 1 ? 3 : (this.bestOf == 3 ? 5 : 1);
					this.ruleSettings.setDefaultBestOf(this.bestOf);
					this.customRuleOverrides = true;
					sync();
				}
				break;
			case 7: // 重置比赛
				if (canManageMatch(actor)) {
					resetMatch();
				}
				break;
			case 8: // 允许/禁用自动切手
				if (!isMatchActiveOrIntermission()) {
					this.ruleSettings.stepOption(MatchRuleRegistry.ALLOW_AUTO_HAND.id, 1);
					this.customRuleOverrides = true;
					sync();
				}
				break;
			case 9: // 允许/禁用自动倾角
				if (!isMatchActiveOrIntermission()) {
					this.ruleSettings.stepOption(MatchRuleRegistry.ALLOW_AUTO_TILT.id, 1);
					this.customRuleOverrides = true;
					sync();
				}
				break;
			case 10: // 允许/禁用自动 A/D 变线
				if (!isMatchActiveOrIntermission()) {
					this.ruleSettings.stepOption(MatchRuleRegistry.ALLOW_AUTO_SIDE.id, 1);
					this.customRuleOverrides = true;
					sync();
				}
				break;
			case 11: // 允许/禁用自动调力度
				if (!isMatchActiveOrIntermission()) {
					this.ruleSettings.stepOption(MatchRuleRegistry.ALLOW_AUTO_POWER.id, 1);
					this.customRuleOverrides = true;
					sync();
				}
				break;
			case 12: // 切换 单打 -> 双打 -> 无规则 模式
				if (this.phase == PHASE_MATCH_OVER) {
					resetMatch();
				}
				if (this.phase == PHASE_WAITING) {
					this.matchMode = ScoreboardMatchMode.nextMode(this.sportType, this.matchMode);
					this.doublesMode = (this.matchMode == MODE_DOUBLES);
					if (this.matchMode != MODE_DOUBLES) {
						this.participantA2 = null;
						this.nameA2 = "";
						this.a2IsMaid = false;
						this.participantB2 = null;
						this.nameB2 = "";
						this.b2IsMaid = false;
						this.doublesServerUuid = null;
						this.doublesReceiverUuid = null;
						this.doublesExpectedHitterUuid = null;
						this.badmintonRightA = null;
						this.badmintonLeftA = null;
						this.badmintonRightB = null;
						this.badmintonLeftB = null;
					}
					this.readyA = false;
					this.readyB = false;
					sync();
				}
				break;
			case 13: // 玩家加入/退出 红2
				toggleJoinSide(actor, true, false);
				break;
			case 14: // 玩家加入/退出 蓝2
				toggleJoinSide(actor, false, false);
				break;
			case 15: // 绑定附近女仆到 红2
				bindNearbyMaid(serverWorld, actor, true, false);
				break;
			case 16: // 绑定附近女仆到 蓝2
				bindNearbyMaid(serverWorld, actor, false, false);
				break;
			case 17:
				if (isVolley() && this.phase == PHASE_WAITING) {
					targetPoints = volleyRule.nextTarget(targetPoints);
					ruleSettings.setDefaultTargetPoints(targetPoints);
					customRuleOverrides = true;
					sync();
					break;
				}
				// 无规则模式切换目标分 11 -> 21 -> 50
				if (this.phase == PHASE_MATCH_OVER) {
					resetMatch();
				}
				if (this.phase == PHASE_WAITING && this.matchMode == MODE_NO_RULES) {
					this.targetPoints = this.targetPoints == 11 ? 21 : (this.targetPoints == 21 ? 50 : 11);
					this.customRuleOverrides = true;
					sync();
				}
				break;
			case 18: // 无规则：按半场一键绑定红队
				batchBindHalfCourt(serverWorld, actor, true);
				break;
			case 19: // 无规则：按半场一键绑定蓝队
				batchBindHalfCourt(serverWorld, actor, false);
				break;
			case 20: // 无规则：清空双方动态名单
				if (!isMatchActiveOrIntermission() && this.matchMode == MODE_NO_RULES) {
					clearNoRulesRosters();
					sync();
				}
				break;
			case 21: // 规则开关：启用/关闭比赛体力机制
				if (!isMatchActiveOrIntermission()) {
					this.ruleSettings.stepOption(MatchRuleRegistry.STAMINA_ENABLED.id, 1);
					this.customRuleOverrides = true;
					sync();
				}
				break;
			case 22: // 切换比赛项目
				if (this.phase == PHASE_WAITING || this.phase == PHASE_MATCH_OVER) {
					SportType next = ScoreboardMatchMode.nextSport(this.sportType);
					if (next != this.sportType) configureForSport(next);
				}
				break;
			case 23: // 跳过当前换边间歇倒计时，立即继续比赛
				if (canManageMatch(actor)) {
					skipIntermission(serverWorld);
				}
				break;
			case 24:
			case 25:
			case 26:
				if (isBilliardsMode() && this.phase == PHASE_WAITING) {
					if (action == 24) {
						this.billiardsRule = this.billiardsRule.next();
					} else if (action == 25) {
						this.billiardsWinnerBreaks = !this.billiardsWinnerBreaks;
					}
					if (action != 25) {
						bindNearestBilliardsVenue();
					}
					this.readyA = false;
					this.readyB = false;
					sync();
				}
				break;
			default:
				break;
		}
	}

	/**
	 * 比赛进行中只允许参赛者或管理员操作会改变比赛流程的控制项。
	 * 等候或赛后阶段仍保持公开设置，方便多人在开赛前共同准备。
	 */
	public boolean canManageMatch(ServerPlayer actor) {
		if (actor == null) {
			return false;
		}
		if (actor.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) {
			return true;
		}
		return !isMatchActiveOrIntermission() || isParticipant(actor.getUUID());
	}

	/**
	 * 通用声明式比赛规则项设置入口（由记分牌面板步进、指令或配置同步统一调用，单场实时生效）。
	 */
	public boolean applyRuleOptionInt(String ruleId, int rawValue) {
		if (isBilliardsMode() && !MatchRuleRegistry.GAME_BREAK_SWITCH_SECONDS.id.equals(ruleId)) {
			return false;
		}
		MatchRuleOption opt = MatchRuleRegistry.byId(ruleId);
		if (isVolley() && (opt == MatchRuleRegistry.DEFAULT_TARGET_POINTS || opt == MatchRuleRegistry.DEFAULT_BEST_OF)) return false;
		if (opt == null) {
			return false;
		}
		if (opt.kind == MatchRuleOption.ValueKind.BOOLEAN && isMatchActiveOrIntermission()) {
			return false;
		}
		int prevInt = opt.getInt(this.ruleSettings);
		if (!this.ruleSettings.applyOptionInt(ruleId, rawValue)) {
			return false;
		}
		this.customRuleOverrides = true;
		syncDerivedRuleFields(opt);
		onRuleOptionChangedLive(opt, prevInt);
		sync();
		return true;
	}

	public boolean stepRuleOption(String ruleId, int direction) {
		if (isBilliardsMode() && !MatchRuleRegistry.GAME_BREAK_SWITCH_SECONDS.id.equals(ruleId)) {
			return false;
		}
		MatchRuleOption opt = MatchRuleRegistry.byId(ruleId);
		if (isVolley() && (opt == MatchRuleRegistry.DEFAULT_TARGET_POINTS || opt == MatchRuleRegistry.DEFAULT_BEST_OF)) return false;
		if (opt == null) {
			return false;
		}
		if (opt.kind == MatchRuleOption.ValueKind.BOOLEAN && isMatchActiveOrIntermission()) {
			return false;
		}
		int prevInt = opt.getInt(this.ruleSettings);
		this.ruleSettings.stepOption(ruleId, direction);
		this.customRuleOverrides = true;
		syncDerivedRuleFields(opt);
		onRuleOptionChangedLive(opt, prevInt);
		sync();
		return true;
	}

	private void syncDerivedRuleFields(MatchRuleOption opt) {
		if (opt == MatchRuleRegistry.DEFAULT_BEST_OF) {
			this.bestOf = this.ruleSettings.getDefaultBestOf();
		} else if (opt == MatchRuleRegistry.DEFAULT_TARGET_POINTS && this.matchMode != MODE_NO_RULES) {
			this.targetPoints = this.ruleSettings.getDefaultTargetPoints();
		}
	}

	private void onRuleOptionChangedLive(MatchRuleOption opt, int prevSec) {
		if (this.phase != PHASE_INTERMISSION || !(this.level instanceof ServerLevel)) {
			return;
		}
		boolean matchesActive = ((this.intermissionReason == MatchIntermissionReason.BETWEEN_GAMES_SIDE_SWITCH
				|| this.intermissionReason == MatchIntermissionReason.BETWEEN_BILLIARDS_RACKS)
				&& opt == MatchRuleRegistry.GAME_BREAK_SWITCH_SECONDS)
				|| (this.intermissionReason == MatchIntermissionReason.MID_GAME_SIDE_SWITCH
				&& opt == MatchRuleRegistry.MID_GAME_SWITCH_SECONDS)
				|| (this.intermissionReason == MatchIntermissionReason.MATCH_START_PREP
				&& opt == MatchRuleRegistry.MATCH_START_PREP_SECONDS);
		if (!matchesActive) {
			return;
		}
		int newSec = opt.getInt(this.ruleSettings);
		if (newSec <= 0) {
			finishIntermission((ServerLevel) this.level);
		} else {
			int deltaTicks = (newSec - prevSec) * 20;
			int updated = Math.max(1, Math.min(newSec * 20, this.intermissionTicksRemaining + deltaTicks));
			this.intermissionTicksRemaining = updated;
			this.lastBroadcastWholeSecond = (updated + 19) / 20;
		}
	}

	public void tickIntermissionServer(ServerLevel serverWorld) {
		if (this.phase != PHASE_INTERMISSION || serverWorld == null) {
			return;
		}
		this.intermissionTicksRemaining--;
		if (this.intermissionTicksRemaining <= 0) {
			finishIntermission(serverWorld);
			return;
		}
		int wholeSec = (this.intermissionTicksRemaining + 19) / 20;
		if (wholeSec != this.lastBroadcastWholeSecond) {
			this.lastBroadcastWholeSecond = wholeSec;
			if (wholeSec >= 1 && wholeSec <= 3) {
				playTableSound(SoundEvents.NOTE_BLOCK_HAT.value(), 1.15F + 0.14F * (4 - wholeSec));
			}
			sync();
		}
	}

	public void skipIntermission(ServerLevel serverWorld) {
		if (this.phase == PHASE_INTERMISSION && serverWorld != null) {
			finishIntermission(serverWorld);
		}
	}

	private void enterIntermission(ServerLevel serverWorld, MatchIntermissionReason reason, int seconds) {
		if (!isBilliardsMode()) {
			clearVenueLiveProjectiles(serverWorld);
		}
		if (seconds <= 0) {
			return;
		}
		this.phase = PHASE_INTERMISSION;
		this.intermissionReason = reason;
		this.intermissionTicksRemaining = seconds * 20;
		this.lastBroadcastWholeSecond = seconds;
		this.statusNotice = "message.ballsports.scoreboard.intermission_started";
		String msgKey;
		if (reason == MatchIntermissionReason.BETWEEN_GAMES_SIDE_SWITCH) {
			msgKey = "message.ballsports.scoreboard.intermission_game_break";
		} else if (reason == MatchIntermissionReason.MID_GAME_SIDE_SWITCH) {
			msgKey = "message.ballsports.scoreboard.intermission_mid_game";
		} else {
			msgKey = "message.ballsports.scoreboard.intermission_start_prep";
		}
		broadcastNearby(Component.translatable(msgKey, seconds).withStyle(ChatFormatting.AQUA));
		playTableSound(SoundEvents.NOTE_BLOCK_BELL.value(), 1.05F);
	}

	private void finishIntermission(ServerLevel serverWorld) {
		if (isBilliardsMode()) {
			if (this.billiardsTablePos != null && !serverWorld.hasChunkAt(this.billiardsTablePos)) {
				this.intermissionTicksRemaining = 20;
				return;
			}
			if (!startBilliardsRack(this.matchSession, this.gameInitialServer)) {
				resetMatch();
				return;
			}
		} else {
			clearVenueLiveProjectiles(serverWorld);
		}
		this.phase = PHASE_PLAYING;
		this.intermissionReason = MatchIntermissionReason.NONE;
		this.intermissionTicksRemaining = 0;
		this.lastBroadcastWholeSecond = -1;
		this.statusNotice = "message.ballsports.scoreboard.intermission_resumed";
		broadcastNearby(Component.translatable("message.ballsports.scoreboard.intermission_resumed").withStyle(ChatFormatting.GREEN));
		playTableSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.25F);
		syncMatchBallOwnership(serverWorld);
		sync();
	}

	private void clearVenueLiveProjectiles(ServerLevel serverWorld) {
		if (isVolley()) return;
		VenueBounds venue = findVenueBounds(serverWorld);
		Vec3 center = venue != null ? venue.center : Vec3.atCenterOf(this.worldPosition);
		double rx = venue != null ? venue.halfAlong + 28.0 : 28.0;
		double rz = venue != null ? venue.halfAcross + 24.0 : 24.0;
		AABB clearBox = AABB.ofSize(center, rx * 2.0, 96.0, rz * 2.0);
		List<ShuttlecockEntity> shuttles = LoadedArea.entities(serverWorld, ShuttlecockEntity.class, clearBox, s -> true);
		for (int i = 0; i < shuttles.size(); i++) {
			shuttles.get(i).discardFromMatchCleanup();
		}
		List<PingPongBallEntity> balls = LoadedArea.entities(serverWorld, PingPongBallEntity.class, clearBox, b -> true);
		for (int i = 0; i < balls.size(); i++) {
			balls.get(i).discardFromMatchCleanup();
		}
		List<ItemEntity> drops = LoadedArea.entities(serverWorld, ItemEntity.class, clearBox, d -> MatchBallHelper.isMatchBall(d.getItem()));
		for (int i = 0; i < drops.size(); i++) {
			MatchBallHelper.discardIfMatchBallItemEntity(drops.get(i));
		}
		List<ServerPlayer> players = LoadedArea.entities(serverWorld, ServerPlayer.class, clearBox, p -> !p.isSpectator());
		for (int i = 0; i < players.size(); i++) {
			io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker.get(players.get(i)).pendingBadmintonServeTicks = 0;
		}
	}

	private void clearNoRulesRosters() {
		if (this.level instanceof ServerLevel) {
			ScoreboardMatchRegistry.clearVictoryCelebrationForBoard((ServerLevel) this.level, this);
			reclaimAllMatchBalls((ServerLevel) this.level, false);
		}
		this.noRulesTeamA.clear();
		this.noRulesTeamB.clear();
		this.noRulesPlayersA.clear();
		this.noRulesPlayersB.clear();
		this.noRulesPreviewA.clear();
		this.noRulesPreviewB.clear();
		this.noRulesCountA = 0;
		this.noRulesCountB = 0;
		this.noRulesServeCursorA = 0;
		this.noRulesServeCursorB = 0;
		this.noRulesLockedServerUuid = null;
		this.readyA = false;
		this.readyB = false;
		rebuildNoRulesIndices();
	}

	private void pruneDeadNoRulesMembers(ServerLevel world) {
		if (world == null) {
			return;
		}
		pruneSideList(world, this.noRulesTeamA, this.noRulesPlayersA, this.noRulesPreviewA);
		pruneSideList(world, this.noRulesTeamB, this.noRulesPlayersB, this.noRulesPreviewB);
		rebuildNoRulesIndices();
	}

	private static void pruneSideList(ServerLevel world, List<UUID> team, List<UUID> players, List<String> preview) {
		team.removeIf(uid -> {
			net.minecraft.world.entity.Entity e = world.getEntity(uid);
			return !(e instanceof LivingEntity) || !e.isAlive();
		});
		players.removeIf(uid -> !team.contains(uid));
		preview.clear();
		if (!team.isEmpty()) {
			for (int i = 0; i < team.size() && preview.size() < 4; i++) {
				net.minecraft.world.entity.Entity e = world.getEntity(team.get(i));
				if (e != null) {
					preview.add(ParticipantNames.snapshot(e));
				}
			}
		}
	}

	private void addToNoRulesTeam(UUID uid, String name, boolean isPlayer, boolean isA) {
		if (uid == null) {
			return;
		}
		clearSlotIfMatch(uid);
		List<UUID> team = isA ? this.noRulesTeamA : this.noRulesTeamB;
		List<UUID> players = isA ? this.noRulesPlayersA : this.noRulesPlayersB;
		List<String> preview = isA ? this.noRulesPreviewA : this.noRulesPreviewB;
		team.add(uid);
		if (isPlayer && !players.contains(uid)) {
			players.add(uid);
		}
		if (preview.size() < 4 && name != null && !name.isEmpty()) {
			preview.add(name);
		}
		rebuildNoRulesIndices();
	}

	private void clearSlotIfMatch(UUID uid) {
		if (uid == null) {
			return;
		}
		if (this.level instanceof ServerLevel) {
			reclaimParticipantUidMatchBalls((ServerLevel) this.level, uid, 0);
		}
		if (this.noRulesSetA.contains(uid) || this.noRulesSetB.contains(uid)) {
			this.noRulesTeamA.remove(uid);
			this.noRulesTeamB.remove(uid);
			this.noRulesPlayersA.remove(uid);
			this.noRulesPlayersB.remove(uid);
			rebuildNoRulesIndices();
		}
		if (uid.equals(this.participantA)) {
			this.participantA = null;
			this.nameA = "";
			this.aIsMaid = false;
			this.readyA = false;
		}
		if (uid.equals(this.participantA2)) {
			this.participantA2 = null;
			this.nameA2 = "";
			this.a2IsMaid = false;
			this.readyA = false;
		}
		if (uid.equals(this.participantB)) {
			this.participantB = null;
			this.nameB = "";
			this.bIsMaid = false;
			this.readyB = false;
		}
		if (uid.equals(this.participantB2)) {
			this.participantB2 = null;
			this.nameB2 = "";
			this.b2IsMaid = false;
			this.readyB = false;
		}
	}

	private void toggleJoinSide(ServerPlayer player, boolean isA, boolean slotOne) {
		if (isMatchActiveOrIntermission()) {
			return;
		}
		UUID uid = player.getUUID();
		if (this.isNoRulesMode()) {
			boolean alreadyInSide = isA ? this.noRulesSetA.contains(uid) : this.noRulesSetB.contains(uid);
			if (alreadyInSide) {
				clearSlotIfMatch(uid);
			} else {
				addToNoRulesTeam(uid, player.getName().getString(), true, isA);
			}
			this.readyA = false;
			this.readyB = false;
			sync();
			return;
		}
		UUID current = isA ? (slotOne ? this.participantA : this.participantA2) : (slotOne ? this.participantB : this.participantB2);
		if (uid.equals(current)) {
			clearSlotIfMatch(uid);
		} else {
			clearSlotIfMatch(uid);
			String pname = player.getName().getString();
			if (isA) {
				if (slotOne) {
					this.participantA = uid;
					this.nameA = pname;
					this.aIsMaid = false;
				} else {
					this.participantA2 = uid;
					this.nameA2 = pname;
					this.a2IsMaid = false;
				}
				this.readyA = false;
			} else {
				if (slotOne) {
					this.participantB = uid;
					this.nameB = pname;
					this.bIsMaid = false;
				} else {
					this.participantB2 = uid;
					this.nameB2 = pname;
					this.b2IsMaid = false;
				}
				this.readyB = false;
			}
		}
		sync();
	}

	private void toggleReadySide(ServerPlayer actor, boolean isA) {
		if (this.phase == PHASE_MATCH_OVER) {
			resetMatch();
		}
		if (this.phase != PHASE_WAITING) {
			return;
		}
		if (this.isNoRulesMode()) {
			if (this.level instanceof ServerLevel) {
				pruneDeadNoRulesMembers((ServerLevel) this.level);
			}
			List<UUID> team = isA ? this.noRulesTeamA : this.noRulesTeamB;
			if (team.isEmpty()) {
				toggleJoinSide(actor, isA, true);
			}
			if (!team.isEmpty()) {
				if (isA) {
					this.readyA = !this.readyA;
				} else {
					this.readyB = !this.readyB;
				}
			}
			tryStartMatch();
			sync();
			return;
		}
		if (isA) {
			if (this.participantA == null && !actor.getUUID().equals(this.participantA2)) {
				toggleJoinSide(actor, true, true);
			} else if (this.doublesMode && this.participantA2 == null
					&& !actor.getUUID().equals(this.participantA)) {
				toggleJoinSide(actor, true, false);
			}
			if (this.doublesMode && (this.participantA == null || this.participantA2 == null)) {
				actor.sendOverlayMessage(Component.translatable("message.ballsports.scoreboard.need_two_players").withStyle(ChatFormatting.YELLOW));
				return;
			}
			if (actor.getUUID().equals(this.participantA) || actor.getUUID().equals(this.participantA2)
					|| this.aIsMaid || this.a2IsMaid) {
				this.readyA = !this.readyA;
			}
		} else {
			if (this.participantB == null && !actor.getUUID().equals(this.participantB2)) {
				toggleJoinSide(actor, false, true);
			} else if (this.doublesMode && this.participantB2 == null
					&& !actor.getUUID().equals(this.participantB)) {
				toggleJoinSide(actor, false, false);
			}
			if (this.doublesMode && (this.participantB == null || this.participantB2 == null)) {
				actor.sendOverlayMessage(Component.translatable("message.ballsports.scoreboard.need_two_players").withStyle(ChatFormatting.YELLOW));
				return;
			}
			if (actor.getUUID().equals(this.participantB) || actor.getUUID().equals(this.participantB2)
					|| this.bIsMaid || this.b2IsMaid) {
				this.readyB = !this.readyB;
			}
		}
		tryStartMatch();
		sync();
	}

	private static final class VenueBounds {
		final Vec3 center;
		final boolean alongX;
		final double halfAlong;
		final double halfAcross;
		final boolean isGiant;

		VenueBounds(Vec3 center, boolean alongX, double halfAlong, double halfAcross, boolean isGiant) {
			this.center = center;
			this.alongX = alongX;
			this.halfAlong = halfAlong;
			this.halfAcross = halfAcross;
			this.isGiant = isGiant;
		}
	}

	private VenueBounds findVenueBounds(ServerLevel world) {
		if (isVolley()) {
			VolleyCourt c = volley.court(world);
			return c == null ? null : new VenueBounds(c.center, c.x, c.rule.length * .5, c.rule.width * .5, false);
		}
		Vec3 boardPos = Vec3.atCenterOf(this.worldPosition);
		if (isBilliardsMode()) {
			return loadedBilliardsVenue() == null ? null
					: new VenueBounds(Vec3.atCenterOf(this.billiardsTablePos), true, 3.5, 2.5, false);
		}
		BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(world, boardPos);
		TableGeometry.TableSpec table = TableGeometry.findTableSpec(world, boardPos);
		if (this.isBadmintonMode()) {
			if (court != null) {
				return new VenueBounds(court.center, court.alongX, court.halfAlong, court.halfAcrossDoubles, false);
			}
		} else if (court != null && table == null && this.phase == PHASE_WAITING) {
			return new VenueBounds(court.center, court.alongX, court.halfAlong, court.halfAcrossDoubles, false);
		} else if (court != null && table != null && this.phase == PHASE_WAITING
				&& court.center.distanceToSqr(boardPos) < table.center.distanceToSqr(boardPos)) {
			return new VenueBounds(court.center, court.alongX, court.halfAlong, court.halfAcrossDoubles, false);
		}
		if (table != null) {
			return new VenueBounds(table.center, table.alongX, table.halfAlong, table.halfAcross, table.isGiant);
		}
		if (court != null) {
			return new VenueBounds(court.center, court.alongX, court.halfAlong, court.halfAcrossDoubles, false);
		}
		return null;
	}

	private void bindNearbyMaid(ServerLevel world, ServerPlayer actor, boolean isA, boolean slotOne) {
		if (isMatchActiveOrIntermission()) {
			return;
		}
		if (this.phase == PHASE_MATCH_OVER) {
			resetMatch();
		}
		VenueBounds venue = findVenueBounds(world);
		double rx = venue != null ? (venue.halfAlong + 18.0) * 2.0 : 36.0;
		double rz = venue != null ? (venue.halfAcross + 16.0) * 2.0 : 36.0;
		AABB search = AABB.ofSize(venue != null ? venue.center : Vec3.atCenterOf(this.worldPosition), rx, 12.0, rz);
		UUID targetCur = isA ? (slotOne ? this.participantA : this.participantA2) : (slotOne ? this.participantB : this.participantB2);
		List<Mob> candidates = LoadedArea.entities(world, Mob.class, search,
				e -> e.isAlive() && (isBilliardsMode() ? isBilliardsMaid(world, e) : isVolley() ? VolleySession.isMaid(e)
						: ScoreboardMatchRegistry.isMaidEntity(e) && isMobHoldingPaddle(e))
						&& (!isParticipant(e.getUUID()) || e.getUUID().equals(targetCur)));
		if (candidates.isEmpty()) {
			actor.sendOverlayMessage(Component.translatable("message.ballsports.scoreboard.no_maid").withStyle(ChatFormatting.YELLOW));
			return;
		}
		Mob best = candidates.get(0);
		double bestDist = best.distanceToSqr(Vec3.atCenterOf(this.worldPosition));
		for (Mob m : candidates) {
			if (m.getUUID().equals(targetCur)) {
				continue;
			}
			double d = m.distanceToSqr(Vec3.atCenterOf(this.worldPosition));
			if (best.getUUID().equals(targetCur) || d < bestDist) {
				bestDist = d;
				best = m;
			}
		}
		UUID uid = best.getUUID();
		String mname = ParticipantNames.snapshot(best);
		clearSlotIfMatch(uid);
		if (isA) {
			if (slotOne) {
				this.participantA = uid;
				this.nameA = mname;
				this.aIsMaid = true;
			} else {
				this.participantA2 = uid;
				this.nameA2 = mname;
				this.a2IsMaid = true;
			}
			this.readyA = false;
		} else {
			if (slotOne) {
				this.participantB = uid;
				this.nameB = mname;
				this.bIsMaid = true;
			} else {
				this.participantB2 = uid;
				this.nameB2 = mname;
				this.b2IsMaid = true;
			}
			this.readyB = false;
		}
		maidAssemblyUntil = world.getGameTime() + 20 * 30;
		actor.sendOverlayMessage(Component.translatable("message.ballsports.scoreboard.bound_maid", ParticipantNames.component(mname)).withStyle(ChatFormatting.GREEN));
		boolean wrongTask = !isBilliardsMode() && (this.isBadmintonMode()
				? !ScoreboardMatchRegistry.isMaidInBadmintonTask(best)
				: !ScoreboardMatchRegistry.isMaidInPingPongTask(best));
		if (wrongTask) {
			actor.sendSystemMessage(Component.translatable("message.ballsports.scoreboard.maid_wrong_task", ParticipantNames.component(mname)).withStyle(ChatFormatting.GOLD));
		}
		sync();
	}

	private static boolean isBilliardsMaid(ServerLevel world, Mob maid) {
		return !ScoreboardMatchRegistry.getBilliardsMaidName(world, maid.getUUID()).isEmpty()
				&& (maid.getMainHandItem().is(ModItems.BILLIARDS_CUE)
				|| maid.getOffhandItem().is(ModItems.BILLIARDS_CUE)
				|| maid.getMainHandItem().is(ModItems.BILLIARDS_REST_CUE)
				|| maid.getOffhandItem().is(ModItems.BILLIARDS_REST_CUE));
	}

	/** 按半场一键批量绑定：扫描当前球台/羽毛球场对应半区外延内所有持拍玩家与女仆，无上限全部绑定。 */
	public int batchBindHalfCourt(ServerLevel world, ServerPlayer actor, boolean isA) {
		if (world == null || isMatchActiveOrIntermission() || isBilliardsMode()) {
			return 0;
		}
		if (this.phase == PHASE_MATCH_OVER) {
			resetMatch();
		}
		if (this.matchMode != MODE_NO_RULES) {
			this.matchMode = MODE_NO_RULES;
			this.doublesMode = false;
		}
		pruneDeadNoRulesMembers(world);
		VenueBounds venue = findVenueBounds(world);
		Vec3 center = venue != null ? venue.center : Vec3.atCenterOf(this.worldPosition);
		boolean alongX = venue == null || venue.alongX;
		Vec3 uAxis = alongX ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 0.0, 1.0);
		double halfAlong = venue != null ? venue.halfAlong : 2.5;
		double halfAcross = venue != null ? venue.halfAcross : 1.5;
		double sideSign = isA ? this.sideSignA : -this.sideSignA;
		if (sideSign == 0) {
			sideSign = isA ? -1 : 1;
		}

		AABB search = AABB.ofSize(center, (halfAlong + 34.0) * 2.0, 12.0, (halfAcross + 26.0) * 2.0);
		List<LivingEntity> all = LoadedArea.entities(world, LivingEntity.class, search,
				e -> e.isAlive() && !e.isSpectator() && (e instanceof Player || ScoreboardMatchRegistry.isMaidEntity(e))
						&& isEntityHoldingAnyPaddle(e));
		int added = 0;
		for (int i = 0; i < all.size(); i++) {
			LivingEntity e = all.get(i);
			double relU = e.position().subtract(center).dot(uAxis);
			if (relU * sideSign > 0.20) {
				boolean isPlayer = e instanceof Player;
				addToNoRulesTeam(e.getUUID(), ParticipantNames.snapshot(e), isPlayer, isA);
				added++;
			}
		}
		if (isA) {
			this.readyA = false;
		} else {
			this.readyB = false;
		}
		if (actor != null) {
			actor.sendOverlayMessage(Component.translatable(
					isA ? "message.ballsports.scoreboard.batch_bound_red" : "message.ballsports.scoreboard.batch_bound_blue",
					added).withStyle(added > 0 ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
		}
		sync();
		return added;
	}

	/** 供指令绑定 1v1 单打选手并直接开赛（严格启用单打内线判界）。 */
	public void setSinglesPairAndStart(ServerLevel world, LivingEntity pA, LivingEntity pB,
									   int sideSignForA, boolean startImmediately) {
		resetMatch();
		this.matchMode = MODE_SINGLES;
		this.doublesMode = false;
		clearNoRulesRosters();
		if (sideSignForA != 0) {
			this.sideSignA = sideSignForA;
		}
		if (pA != null && pA.isAlive()) {
			this.participantA = pA.getUUID();
			this.nameA = ParticipantNames.snapshot(pA);
			this.aIsMaid = !(pA instanceof Player);
		}
		if (pB != null && pB.isAlive()) {
			this.participantB = pB.getUUID();
			this.nameB = ParticipantNames.snapshot(pB);
			this.bIsMaid = !(pB instanceof Player);
		}
		if (startImmediately && this.participantA != null && this.participantB != null) {
			this.readyA = true;
			this.readyB = true;
			tryStartMatch();
		}
		sync();
	}

	/** 供导演指令批量写入无规则 50v50 名单并直接准备开赛。 */
	public void setNoRulesRostersAndStart(ServerLevel world, List<LivingEntity> teamA, List<LivingEntity> teamB,
										   int sideSignForA, boolean startImmediately) {
		if (isBilliardsMode()) {
			return;
		}
		resetMatch();
		this.matchMode = MODE_NO_RULES;
		this.doublesMode = false;
		clearNoRulesRosters();
		if (sideSignForA != 0) {
			this.sideSignA = sideSignForA;
		}
		for (int i = 0; i < teamA.size(); i++) {
			LivingEntity e = teamA.get(i);
			if (e != null && e.isAlive()) {
				addToNoRulesTeam(e.getUUID(), ParticipantNames.snapshot(e), e instanceof Player, true);
			}
		}
		for (int i = 0; i < teamB.size(); i++) {
			LivingEntity e = teamB.get(i);
			if (e != null && e.isAlive()) {
				addToNoRulesTeam(e.getUUID(), ParticipantNames.snapshot(e), e instanceof Player, false);
			}
		}
		if (startImmediately && !this.noRulesTeamA.isEmpty() && !this.noRulesTeamB.isEmpty()) {
			this.readyA = true;
			this.readyB = true;
			tryStartMatch();
		}
		sync();
	}

	public void switchToNoRulesMode(int preferredTargetPoints) {
		if (isBilliardsMode()) {
			return;
		}
		this.matchMode = MODE_NO_RULES;
		this.doublesMode = false;
		if (preferredTargetPoints == 11 || preferredTargetPoints == 21 || preferredTargetPoints == 50) {
			this.targetPoints = preferredTargetPoints;
		}
		sync();
	}

	private static boolean isEntityHoldingAnyPaddle(LivingEntity entity) {
		return isPaddleStack(entity.getMainHandItem()) || isPaddleStack(entity.getOffhandItem());
	}

	private static boolean isMobHoldingPaddle(Mob entity) {
		return isPaddleStack(entity.getMainHandItem()) || isPaddleStack(entity.getOffhandItem());
	}

	private static boolean isPaddleStack(net.minecraft.world.item.ItemStack stack) {
		return !stack.isEmpty() && (PingPongPaddleItem.isPingPongPaddle(stack)
				|| BadmintonRacketItem.isAnyRacket(stack));
	}

	private void tryStartMatch() {
		if (this.isNoRulesMode()) {
			if (this.noRulesTeamA.isEmpty() || this.noRulesTeamB.isEmpty()) {
				return;
			}
		} else {
			if (this.participantA == null || this.participantB == null || this.participantA.equals(this.participantB)) {
				return;
			}
			if (this.isDoublesMode() && (this.participantA2 == null || this.participantB2 == null)) {
				return;
			}
		}
		if (!this.readyA || !this.readyB) {
			return;
		}
		if (isVolley() && level instanceof ServerLevel && !volley.canStart((ServerLevel)level)) {
			broadcastNearby(Component.translatable("volley.no_court"));
			return;
		}
		if (isBilliardsMode()) {
			tryStartBilliardsSeries();
			return;
		}
		if (this.level instanceof ServerLevel) {
			reclaimAllMatchBalls((ServerLevel) this.level, false);
		}
		this.matchSession = UUID.randomUUID();
		this.matchBallSyncCooldown = 0;
		this.phase = PHASE_PLAYING;
		this.intermissionReason = MatchIntermissionReason.NONE;
		this.intermissionTicksRemaining = 0;
		this.lastBroadcastWholeSecond = -1;
		this.scoreA = 0;
		this.scoreB = 0;
		this.gamesA = 0;
		this.gamesB = 0;
		this.matchInitialServer = 0;
		this.gameInitialServer = 0;
		this.lastPointWinnerIndex = -1;
		this.switchedAtFive = false;
		this.lastPointWinnerIndex = -1;
		this.winnerUuid = null;
		this.winnerName = "";
		this.winnerTeam = -1;
		this.lastScoredBallUuid = null;
		this.doublesServerUuid = isVolley() && doublesMode
				? volley.open((ServerLevel)level,true) : this.participantA;
		this.doublesReceiverUuid = this.participantB;
		this.doublesExpectedHitterUuid = this.participantA;
		initBadmintonDoublesCourts();
		this.rallyHits = 0;
		this.maxRallyHits = 0;
		this.lastShotSpeedBps = 0.0F;
		this.maxShotSpeedBps = 0.0F;
		this.smashScoresA = 0;
		this.smashScoresB = 0;
		calibrateInitialSideSign();
		if (this.isNoRulesMode() && this.level instanceof ServerLevel) {
			this.noRulesServeCursorA = 0;
			this.noRulesServeCursorB = 0;
			lockNoRulesServer((ServerLevel) this.level, true);
		}
		clearParticipantsSmash();
		if (this.level instanceof ServerLevel) {
			ScoreboardMatchRegistry.restoreParticipantsStaminaFull((ServerLevel) this.level, this);
		}
		this.statusNotice = "message.ballsports.scoreboard.started";
		broadcastNearby(Component.translatable("message.ballsports.scoreboard.started",
				teamLabel(true), teamLabel(false), this.bestOf).withStyle(ChatFormatting.GOLD));
		playTableSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.2F);
		if (this.level instanceof ServerLevel) {
			int prepSec = getMatchStartPrepSeconds();
			if (prepSec > 0) {
				enterIntermission((ServerLevel) this.level, MatchIntermissionReason.MATCH_START_PREP, prepSec);
			}
			syncMatchBallOwnership((ServerLevel) this.level);
		}
	}

	private void tryStartBilliardsSeries() {
		if (!(this.level instanceof ServerLevel) || !BilliardsSeries.acceptsMode(this.matchMode)) {
			return;
		}
		ServerLevel serverWorld = (ServerLevel) this.level;
		boolean[] maids = {this.aIsMaid, this.bIsMaid, this.a2IsMaid, this.b2IsMaid};
		UUID[] seats = {this.participantA, this.participantB, this.participantA2, this.participantB2};
		for (int i = 0; i < (this.doublesMode ? 4 : 2); i++) {
			LivingEntity entity = resolveLiving(serverWorld, seats[i]);
			boolean ready = entity != null && entity.isAlive() && (maids[i]
					? entity instanceof Mob && isBilliardsMaid(serverWorld, (Mob) entity)
							&& ScoreboardMatchRegistry.isMaidInPingPongTask((Mob) entity)
					: entity instanceof ServerPlayer && !entity.isSpectator());
			if (!ready) {
				this.readyA = false;
				this.readyB = false;
				this.statusNotice = "message.ballsports.scoreboard.billiards_roster_unavailable";
				broadcastNearby(Component.translatable(this.statusNotice).withStyle(ChatFormatting.YELLOW));
				return;
			}
		}
		if (loadedBilliardsVenue() == null) {
			bindNearestBilliardsVenue();
		}
		UUID session = UUID.randomUUID();
		int breaker = BilliardsSeries.firstBreakingSeat(maids, this.doublesMode);
		if (!startBilliardsRack(session, breaker)) {
			this.readyA = false;
			this.readyB = false;
			this.statusNotice = "message.ballsports.scoreboard.billiards_unavailable";
			broadcastNearby(Component.translatable(this.statusNotice).withStyle(ChatFormatting.YELLOW));
			return;
		}
		this.matchSession = session;
		this.phase = PHASE_PLAYING;
		this.gamesA = 0;
		this.gamesB = 0;
		this.scoreA = 0;
		this.scoreB = 0;
		this.winnerUuid = null;
		this.winnerName = "";
		this.winnerTeam = -1;
		this.sideSignA = -1;
		this.matchInitialServer = breaker % 2;
		this.gameInitialServer = breaker % 2;
		this.statusNotice = "message.ballsports.scoreboard.started";
		broadcastNearby(Component.translatable(this.statusNotice, teamLabel(true), teamLabel(false), this.bestOf)
				.withStyle(ChatFormatting.GOLD));
		playTableSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.2F);
		ScoreboardMatchRegistry.restoreParticipantsStaminaFull((ServerLevel) this.level, this);
		sync();
	}

	public void awardBilliardsRack(BlockPos table, UUID session, int winner) {
		if (!isBilliardsMode() || this.phase != PHASE_PLAYING || !(this.level instanceof ServerLevel)
				|| !table.equals(this.billiardsTablePos) || session == null || !session.equals(this.matchSession)
				|| winner < 0 || winner > 1) {
			return;
		}
		ServerLevel world = (ServerLevel) this.level;
		BilliardsSeries.Result result = BilliardsSeries.awardRack(this.gamesA, this.gamesB, this.bestOf,
				this.gameInitialServer, winner, this.billiardsWinnerBreaks);
		this.gamesA = result.a;
		this.gamesB = result.b;
		Component name = teamLabel(winner == 0);
		if (result.finished) {
			this.phase = PHASE_MATCH_OVER;
			this.winnerUuid = winner == 0 ? this.participantA : this.participantB;
			this.winnerName = name.getString();
			this.winnerTeam = winner;
			this.readyA = false;
			this.readyB = false;
			this.statusNotice = "message.ballsports.scoreboard.match_won";
			Component notice = Component.translatable(this.statusNotice, name, this.gamesA, this.gamesB).withStyle(ChatFormatting.GOLD);
			broadcastNearby(notice);
			broadcastChatNearby(notice);
			playTableSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.55F, 1.19F);
			playTableSound(SoundEvents.NOTE_BLOCK_HARP.value(), 0.48F, 1.50F);
			spawnCelebrationEffects(world, true);
			ScoreboardMatchRegistry.triggerVictoryCelebration(world, this, winner == 0, 140);
			grantMatchWinAdvancements(world, winner == 0);
			releaseBilliardsVenue();
			this.matchSession = null;
		} else {
			this.gameInitialServer = result.nextBreaker;
			this.statusNotice = "message.ballsports.scoreboard.billiards_rack_won";
			broadcastNearby(Component.translatable(this.statusNotice, name, this.gamesA, this.gamesB,
					teamLabel(this.gameInitialServer == 0)).withStyle(ChatFormatting.GREEN));
			playTableSound(SoundEvents.NOTE_BLOCK_BELL.value(), 1.1F);
			this.phase = PHASE_INTERMISSION;
			this.intermissionReason = MatchIntermissionReason.BETWEEN_BILLIARDS_RACKS;
			this.intermissionTicksRemaining = Math.max(1, getGameBreakSwitchSeconds() * 20);
			this.lastBroadcastWholeSecond = -1;
		}
		sync();
	}

	private void calibrateInitialSideSign() {
		if (!(this.level instanceof ServerLevel)) {
			return;
		}
		ServerLevel serverWorld = (ServerLevel) this.level;
		VenueBounds venue = findVenueBounds(serverWorld);
		if (venue == null) {
			this.sideSignA = -1;
			return;
		}
		Vec3 center = venue.center;
		Vec3 uAxis = venue.alongX ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 0.0, 1.0);
		UUID sampleA = this.isNoRulesMode()
				? (this.noRulesTeamA.isEmpty() ? null : this.noRulesTeamA.get(0))
				: this.participantA;
		UUID sampleB = this.isNoRulesMode()
				? (this.noRulesTeamB.isEmpty() ? null : this.noRulesTeamB.get(0))
				: this.participantB;
		LivingEntity entA = resolveLiving(serverWorld, sampleA);
		LivingEntity entB = resolveLiving(serverWorld, sampleB);
		if (entA != null) {
			double uA = entA.position().subtract(center).dot(uAxis);
			if (Math.abs(uA) > 0.25) {
				this.sideSignA = uA >= 0.0 ? 1 : -1;
				return;
			}
		}
		if (entB != null) {
			double uB = entB.position().subtract(center).dot(uAxis);
			if (Math.abs(uB) > 0.25) {
				this.sideSignA = uB >= 0.0 ? -1 : 1;
				return;
			}
		}
		this.sideSignA = -1;
	}

	private static LivingEntity resolveLiving(ServerLevel world, UUID uuid) {
		if (uuid == null) {
			return null;
		}
		net.minecraft.world.entity.Entity e = world.getEntity(uuid);
		return e instanceof LivingEntity ? (LivingEntity) e : null;
	}

	public void resetMatch() {
		resetMatchState();
		sync();
	}

	void onParticipantRecalled(UUID uuid) {
		if (isMatchActiveOrIntermission() || this.phase == PHASE_MATCH_OVER) {
			resetMatchState();
		}
		this.maidAssemblyUntil = 0;
		clearSlotIfMatch(uuid);
		this.readyA = false;
		this.readyB = false;
		sync();
	}

	boolean assemblingMaids(long now) {
		return phase == PHASE_WAITING && now < maidAssemblyUntil;
	}

	private void resetMatchState() {
		maidAssemblyUntil = 0;
		releaseBilliardsVenue();
		if (this.level instanceof ServerLevel) {
			ScoreboardMatchRegistry.clearVictoryCelebrationForBoard((ServerLevel) this.level, this);
			ScoreboardMatchRegistry.restoreParticipantsStaminaFull((ServerLevel) this.level, this);
			reclaimAllMatchBalls((ServerLevel) this.level, false);
		}
		this.matchSession = null;
		this.phase = PHASE_WAITING;
		this.intermissionReason = MatchIntermissionReason.NONE;
		this.intermissionTicksRemaining = 0;
		this.lastBroadcastWholeSecond = -1;
		this.readyA = false;
		this.readyB = false;
		this.scoreA = 0;
		this.scoreB = 0;
		this.gamesA = 0;
		this.gamesB = 0;
		this.switchedAtFive = false;
		this.lastPointWinnerIndex = -1;
		this.winnerUuid = null;
		this.winnerName = "";
		this.winnerTeam = -1;
		this.statusNotice = "";
		this.lastScoredBallUuid = null;
		this.doublesServerUuid = null;
		this.doublesReceiverUuid = null;
		this.doublesExpectedHitterUuid = null;
		this.badmintonRightA = null;
		this.badmintonLeftA = null;
		this.badmintonRightB = null;
		this.badmintonLeftB = null;
		this.noRulesLockedServerUuid = null;
		this.rallyHits = 0;
		this.maxRallyHits = 0;
		this.lastShotSpeedBps = 0.0F;
		this.maxShotSpeedBps = 0.0F;
		this.smashScoresA = 0;
		this.smashScoresB = 0;
		clearParticipantsSmash();
	}

	public void recordMatchHit(double speedBps) {
		if (this.phase != PHASE_PLAYING) {
			return;
		}
		this.rallyHits++;
		if (this.rallyHits > this.maxRallyHits) {
			this.maxRallyHits = this.rallyHits;
		}
		float spd = (float) Math.max(0.0, speedBps);
		this.lastShotSpeedBps = spd;
		if (spd > this.maxShotSpeedBps) {
			this.maxShotSpeedBps = spd;
		}
		sync();
	}

	public void notifyParticipantDisconnected(String playerName) {
		if (this.phase != PHASE_PLAYING) {
			return;
		}
		broadcastNearby(Component.translatable("message.ballsports.scoreboard.player_left", playerName).withStyle(ChatFormatting.RED));
		playTableSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.85F);
	}

	private void clearParticipantsSmash() {
		if (!(this.level instanceof ServerLevel)) {
			return;
		}
		ServerLevel serverWorld = (ServerLevel) this.level;
		if (this.isNoRulesMode()) {
			for (int i = 0; i < this.noRulesTeamA.size(); i++) {
				ScoreboardMatchRegistry.clearParticipantSmash(serverWorld, this.noRulesTeamA.get(i));
			}
			for (int i = 0; i < this.noRulesTeamB.size(); i++) {
				ScoreboardMatchRegistry.clearParticipantSmash(serverWorld, this.noRulesTeamB.get(i));
			}
			return;
		}
		ScoreboardMatchRegistry.clearParticipantSmash(serverWorld, this.participantA);
		ScoreboardMatchRegistry.clearParticipantSmash(serverWorld, this.participantB);
		if (this.isDoublesMode()) {
			ScoreboardMatchRegistry.clearParticipantSmash(serverWorld, this.participantA2);
			ScoreboardMatchRegistry.clearParticipantSmash(serverWorld, this.participantB2);
		}
	}

	/** 由球裁判触发：本回合无异议分出胜负。 */
	public void awardPointBySideSign(UUID ballUuid, int winnerTableSideSign, String reasonKey) {
		awardPointBySideSign(ballUuid, winnerTableSideSign, reasonKey, false);
	}

	public List<UUID> collectParticipantUuids() {
		List<UUID> ids = new ArrayList<UUID>();
		if (isNoRulesMode()) {
			for (UUID id : noRulesTeamA) if (id != null) ids.add(id);
			for (UUID id : noRulesTeamB) if (id != null) ids.add(id);
		} else {
			if (participantA != null) ids.add(participantA);
			if (participantB != null) ids.add(participantB);
			if (doublesMode && participantA2 != null) ids.add(participantA2);
			if (doublesMode && participantB2 != null) ids.add(participantB2);
		}
		return ids;
	}

	private void emitVolleyResultVoice(ServerLevel serverWorld, List<UUID> winners, List<UUID> losers, boolean finale) {
		Entity winMaid = findVolleyMaid(serverWorld, winners);
		Entity loseMaid = findVolleyMaid(serverWorld, losers);
		List<UUID> participants = new ArrayList<UUID>();
		if (winners != null) participants.addAll(winners);
		if (losers != null) participants.addAll(losers);
		if (finale) {
			if (winMaid != null) {
				MaidNewVoice.emit(serverWorld, winMaid, MaidNewVoice.VOLLEY_WIN, volley.voiceTracker, false, true, participants);
			} else if (loseMaid != null) {
				MaidNewVoice.emit(serverWorld, loseMaid, MaidNewVoice.VOLLEY_LOSE, volley.voiceTracker, false, true, participants);
			}
			return;
		}
		if (winMaid != null && serverWorld.getRandom().nextDouble() < 0.65) {
			MaidNewVoice.emit(serverWorld, winMaid, MaidNewVoice.VOLLEY_POINT, volley.voiceTracker, false, true, participants);
		} else if (loseMaid != null && serverWorld.getRandom().nextDouble() < 0.50) {
			MaidNewVoice.emit(serverWorld, loseMaid, MaidNewVoice.VOLLEY_MISS, volley.voiceTracker, false, true, participants);
		}
	}

	private static Entity findVolleyMaid(ServerLevel serverWorld, List<UUID> ids) {
		for (UUID id : ids) {
			if (id == null) continue;
			Entity e = serverWorld.getEntity(id);
			if (e instanceof LivingEntity && io.github.hiroaaaa.ballsports.sport.volleyball.VolleySession.isMaid((LivingEntity) e)) {
				return e;
			}
		}
		return null;
	}

	/** 由球裁判触发：本回合无异议分出胜负（可记录是否必杀得分并触发战报/成就/特效）。 */
	public void awardPointBySideSign(UUID ballUuid, int winnerTableSideSign, String reasonKey, boolean fromSmash) {
		if (isBilliardsMode()) {
			return;
		}
		if (isVolley() && (ballUuid == null || reasonKey == null || !reasonKey.startsWith("volley.") || !java.util.Objects.equals(volley.live, ballUuid))) return;
		if (this.phase != PHASE_PLAYING || !(this.level instanceof ServerLevel) || winnerTableSideSign == 0) {
			// 记录判分拦截原因（日志 + NBT），便于排查丢分条件。
			noteJudge("丢弃 " + reasonKey + " → phase=" + this.phase + " playing=" + PHASE_PLAYING
					+ " 胜方侧=" + winnerTableSideSign);
			return;
		}
		if (ballUuid != null && ballUuid.equals(this.lastScoredBallUuid)) {
			noteJudge("丢弃 " + reasonKey + " → 同一颗球已经判过分了");
			return;
		}
		this.lastScoredBallUuid = ballUuid;
		ServerLevel serverWorld = (ServerLevel) this.level;

		boolean pointToA = (winnerTableSideSign == this.sideSignA);
		if (isVolley()) {
			volley.live = null;
			boolean gain = getCurrentServerIndex() != (pointToA ? 0 : 1);
			if (doublesMode) doublesServerUuid = volley.server(pointToA,gain);
			volley.pauseUntil = serverWorld.getGameTime() + 16;
			broadcastNearby(Component.translatable(reasonKey));
		}
		this.lastPointWinnerIndex = pointToA ? 0 : 1;
		if (pointToA) {
			this.scoreA++;
			if (fromSmash) {
				this.smashScoresA++;
			}
		} else {
			this.scoreB++;
			if (fromSmash) {
				this.smashScoresB++;
			}
		}
		this.rallyHits = 0;
		if (fromSmash) {
			grantTeamAdvancement(serverWorld, pointToA, "smash_score");
		}
		Component scorerName = teamLabel(pointToA);
		this.statusNotice = "message.ballsports.scoreboard.point";
		noteJudge("判分 " + reasonKey + " 胜方侧=" + winnerTableSideSign
				+ " → " + scorerName.getString() + "（A 侧=" + this.sideSignA + "）"
				+ " 比分 " + this.scoreA + ":" + this.scoreB);
		playTableSound(SoundEvents.EXPERIENCE_ORB_PICKUP, pointToA ? 1.15F : 1.0F);

		int winPts = this.getTargetPoints();
		int targetGames = (this.bestOf + 1) / 2;
		boolean decidingGame = (this.gamesA == targetGames - 1 && this.gamesB == targetGames - 1);
		boolean wonByLead = isVolley() ? VolleyballMatchLogic.won(scoreA, scoreB, winPts) : (this.scoreA >= winPts || this.scoreB >= winPts) && Math.abs(this.scoreA - this.scoreB) >= 2;
		boolean wonByBadmintonCap = this.isBadmintonMode() && winPts <= 21
				&& (this.scoreA >= SportType.BADMINTON.winPointsCap || this.scoreB >= SportType.BADMINTON.winPointsCap)
				&& this.scoreA != this.scoreB;
		boolean finalPoint = (wonByLead || wonByBadmintonCap) && (pointToA ? gamesA : gamesB) + 1 >= targetGames;
		List<UUID> sideA = isNoRulesMode() ? noRulesTeamA : java.util.Arrays.asList(participantA, doublesMode ? participantA2 : null);
		List<UUID> sideB = isNoRulesMode() ? noRulesTeamB : java.util.Arrays.asList(participantB, doublesMode ? participantB2 : null);
		try {
			if (isVolley()) {
				emitVolleyResultVoice(serverWorld, pointToA ? sideA : sideB, pointToA ? sideB : sideA, finalPoint);
			} else {
				List<UUID> allMatchParticipants = new ArrayList<UUID>();
				allMatchParticipants.addAll(sideA);
				allMatchParticipants.addAll(sideB);
				MaidSpeech.result(serverWorld, this.worldPosition, isBadmintonMode() ? MaidVoiceRules.Game.BADMINTON : MaidVoiceRules.Game.PINGPONG,
						pointToA ? sideA : sideB, pointToA ? sideB : sideA, finalPoint, allMatchParticipants);
			}
		} catch (Throwable err) {
			io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.warn("[judge] 忽略女仆语音回调异常: {}", err.toString());
		}
		if (wonByLead || wonByBadmintonCap) {
			boolean aWonGame = this.scoreA > this.scoreB;
			if (aWonGame) {
				this.gamesA++;
			} else {
				this.gamesB++;
			}
			Component gameWinner = teamLabel(aWonGame);
			if (this.gamesA >= targetGames || this.gamesB >= targetGames) {
				this.phase = PHASE_MATCH_OVER;
				this.winnerUuid = aWonGame
						? (this.isNoRulesMode() && !this.noRulesTeamA.isEmpty() ? this.noRulesTeamA.get(0) : this.participantA)
						: (this.isNoRulesMode() && !this.noRulesTeamB.isEmpty() ? this.noRulesTeamB.get(0) : this.participantB);
				this.winnerName = gameWinner.getString();
				this.winnerTeam = aWonGame ? 0 : 1;
				this.readyA = false;
				this.readyB = false;
				this.statusNotice = "message.ballsports.scoreboard.match_won";
				clearParticipantsSmash();
				broadcastNearby(Component.translatable("message.ballsports.scoreboard.match_won",
						gameWinner, this.gamesA, this.gamesB).withStyle(ChatFormatting.GOLD));
				broadcastChatNearby(Component.translatable("message.ballsports.scoreboard.match_stats",
						this.maxRallyHits, String.format("%.1f", this.maxShotSpeedBps),
						this.smashScoresA + this.smashScoresB).withStyle(ChatFormatting.AQUA));
				playTableSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.55F, 1.19F);
				playTableSound(SoundEvents.NOTE_BLOCK_HARP.value(), 0.48F, 1.50F);
				spawnCelebrationEffects(serverWorld, true);
				ScoreboardMatchRegistry.triggerVictoryCelebration(serverWorld, this, aWonGame, 140);
				grantMatchWinAdvancements(serverWorld, aWonGame);
				reclaimAllMatchBalls(serverWorld, false);
				this.matchSession = null;
			} else {
				broadcastNearby(Component.translatable("message.ballsports.scoreboard.game_won",
						gameWinner, this.scoreA, this.scoreB, this.gamesA, this.gamesB).withStyle(ChatFormatting.GREEN));
				this.scoreA = 0;
				this.scoreB = 0;
				this.switchedAtFive = false;
				this.lastPointWinnerIndex = -1;
				this.sideSignA = -this.sideSignA;
				this.gameInitialServer = this.isBadmintonMode() ? (aWonGame ? 0 : 1)
						: VolleyballMatchLogic.openingTeam(matchInitialServer,gamesA+gamesB);
				if (isVolley() && doublesMode) doublesServerUuid = volley.open(serverWorld,gameInitialServer==0);
				if (isRefillStaminaBetweenGames()) {
					ScoreboardMatchRegistry.restoreParticipantsStaminaFull(serverWorld, this);
				}
				if (this.isBadmintonMode()) {
					broadcastNearby(Component.translatable("message.ballsports.scoreboard.badminton_switch_sides").withStyle(ChatFormatting.AQUA));
				}
				if (this.doublesMode && !isVolley()) {
					if (this.isBadmintonMode()) {
						initBadmintonDoublesCourts();
						resolveDoublesServeAndReceiveForBadminton(this.gameInitialServer);
					} else {
						this.doublesServerUuid = (this.gameInitialServer == 0) ? this.participantA : this.participantB;
						this.doublesReceiverUuid = (this.gameInitialServer == 0) ? this.participantB : this.participantA;
						this.doublesExpectedHitterUuid = this.doublesServerUuid;
					}
				}
				if (this.isNoRulesMode()) {
					lockNoRulesServer(serverWorld, true);
				}
				clearParticipantsSmash();
				this.statusNotice = "message.ballsports.scoreboard.game_won";
				playTableSound(SoundEvents.NOTE_BLOCK_BELL.value(), 1.1F);
				spawnCelebrationEffects(serverWorld, false);
				enterIntermission(serverWorld, MatchIntermissionReason.BETWEEN_GAMES_SIDE_SWITCH, getGameBreakSwitchSeconds());
			}
		} else {
			if (this.doublesMode && !isVolley()) {
				if (this.isBadmintonMode()) {
					int prevSrvSide = (this.doublesServerUuid != null
							&& (this.doublesServerUuid.equals(this.participantA) || this.doublesServerUuid.equals(this.participantA2))) ? 0 : 1;
					int winnerSideIdx = pointToA ? 0 : 1;
					if (winnerSideIdx == prevSrvSide) {
						// BWF 21 分制双打规则：仅原发球方得分时由发球方两人对调左右发球区（接发球方不动）
						if (winnerSideIdx == 0) {
							UUID tmp = this.badmintonRightA;
							this.badmintonRightA = this.badmintonLeftA;
							this.badmintonLeftA = tmp;
						} else {
							UUID tmp = this.badmintonRightB;
							this.badmintonRightB = this.badmintonLeftB;
							this.badmintonLeftB = tmp;
						}
					}
					resolveDoublesServeAndReceiveForBadminton(winnerSideIdx);
				} else {
					if (ServiceRotation.rotateDoublesAfterPoint(this.scoreA, this.scoreB, winPts)) {
						UUID oldServer = this.doublesServerUuid;
						this.doublesServerUuid = this.doublesReceiverUuid;
						this.doublesReceiverUuid = getPartnerUuid(oldServer);
					}
				}
			}
			int badSwitch = (winPts == 21) ? 11 : Math.max(1, (int) Math.ceil(winPts / 2.0));
			int ppSwitch = (winPts == 11) ? 5 : Math.max(1, (int) Math.ceil(winPts / 2.0));
			boolean doPingPongSwitch = !isVolley() && decidingGame && !this.switchedAtFive && !this.isBadmintonMode()
					&& (this.scoreA == ppSwitch || this.scoreB == ppSwitch);
			boolean doBadmintonSwitch = decidingGame && !this.switchedAtFive && this.isBadmintonMode()
					&& (this.scoreA == badSwitch || this.scoreB == badSwitch);
			boolean midGameSwitched = false;
			if (doPingPongSwitch || doBadmintonSwitch) {
				this.switchedAtFive = true;
				this.sideSignA = -this.sideSignA;
				midGameSwitched = true;
				if (this.isBadmintonMode()) {
					broadcastNearby(Component.translatable("message.ballsports.scoreboard.badminton_switch_sides").withStyle(ChatFormatting.AQUA));
				} else if (this.doublesMode) {
					// 国际乒联双打规则：决胜局先到换边分后，接发球方对调接发球次序
					UUID swappedRcv = getPartnerUuid(this.doublesReceiverUuid);
					if (swappedRcv != null) {
						this.doublesReceiverUuid = swappedRcv;
					}
					broadcastNearby(Component.translatable("message.ballsports.scoreboard.doubles_switch_at_five", ppSwitch).withStyle(ChatFormatting.AQUA));
				} else {
					broadcastNearby(Component.translatable("message.ballsports.scoreboard.switch_at_five", ppSwitch).withStyle(ChatFormatting.AQUA));
				}
			}
			if (this.doublesMode) {
				this.doublesExpectedHitterUuid = this.doublesServerUuid;
			}
			if (this.isNoRulesMode()) {
				lockNoRulesServer(serverWorld, true);
			}
			// 每一小局（每一分）结束都立即刷新双方必杀累计条
			clearParticipantsSmash();
			broadcastNearby(Component.translatable("message.ballsports.scoreboard.point",
					scorerName, this.scoreA, this.scoreB, currentServerLabel(), getRemainingServes())
					.withStyle(ChatFormatting.WHITE));
			if (midGameSwitched) {
				enterIntermission(serverWorld, MatchIntermissionReason.MID_GAME_SIDE_SWITCH, getMidGameSwitchSeconds());
			}
		}
		if (this.phase == PHASE_PLAYING || this.phase == PHASE_INTERMISSION) {
			syncMatchBallOwnership(serverWorld);
		}
		sync();
	}

	/** 擦网重发（Let）：发球擦网后仍落入对方半台，记重发不计分。 */
	public void reportLet(UUID ballUuid) {
		if (isVolley()) return;
		if (this.phase != PHASE_PLAYING || (ballUuid != null && ballUuid.equals(this.lastScoredBallUuid))) {
			return;
		}
		this.lastScoredBallUuid = ballUuid;
		if (this.doublesMode) {
			this.doublesExpectedHitterUuid = this.doublesServerUuid;
		}
		this.statusNotice = "message.ballsports.scoreboard.let";
		broadcastNearby(Component.translatable("message.ballsports.scoreboard.let").withStyle(ChatFormatting.YELLOW));
		playTableSound(SoundEvents.NOTE_BLOCK_PLING.value(), 1.35F);
		sync();
	}

	private void grantTeamAdvancement(ServerLevel world, boolean teamA, String advId) {
		if (this.isNoRulesMode()) {
			List<UUID> players = teamA ? this.noRulesPlayersA : this.noRulesPlayersB;
			for (int i = 0; i < players.size(); i++) {
				grantIfPlayer(world, players.get(i), advId);
			}
			return;
		}
		UUID u1 = teamA ? this.participantA : this.participantB;
		UUID u2 = teamA ? this.participantA2 : this.participantB2;
		grantIfPlayer(world, u1, advId);
		grantIfPlayer(world, u2, advId);
	}

	private static void grantIfPlayer(ServerLevel world, UUID uuid, String advId) {
		if (uuid == null || world.getServer() == null) {
			return;
		}
		ServerPlayer player = world.getServer().getPlayerList().getPlayer(uuid);
		if (player != null) {
			io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(player, advId);
		}
	}

	private void grantMatchWinAdvancements(ServerLevel world, boolean aWon) {
		grantTeamAdvancement(world, aWon, "win_match");
		if (this.doublesMode) {
			grantTeamAdvancement(world, aWon, "win_doubles");
		}
		if (this.isBadmintonMode()) {
			grantTeamAdvancement(world, aWon, "badminton_win");
		} else if (this.isVolley()) {
			grantTeamAdvancement(world, aWon, "volleyball_win");
			if (this.volleyRule != null
					&& this.volleyRule.variant == io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballCourtVariant.BEACH) {
				grantTeamAdvancement(world, aWon, "beach_volleyball_win");
			}
		} else if (this.isBilliardsMode()) {
			grantTeamAdvancement(world, aWon, "billiards_win");
		}
		UUID loser1 = aWon ? this.participantB : this.participantA;
		UUID loser2 = aWon ? this.participantB2 : this.participantA2;
		boolean beatLunatic = isLunaticEntity(world, loser1) || isLunaticEntity(world, loser2);
		if (beatLunatic) {
			grantTeamAdvancement(world, aWon, "defeat_lunatic_maid");
		}
		boolean beatGodlike = isGodlikeEntity(world, loser1) || isGodlikeEntity(world, loser2);
		if (beatGodlike) {
			grantTeamAdvancement(world, aWon, "defeat_godlike_maid");
		}
		if (hasMaidParticipant(world)) {
			grantTeamAdvancement(world, true, "maid_sparring");
			grantTeamAdvancement(world, false, "maid_sparring");
		}
	}

	private boolean hasMaidParticipant(ServerLevel world) {
		if (this.isNoRulesMode()) {
			for (int i = 0; i < this.noRulesTeamA.size(); i++) {
				if (isMaidUuid(world, this.noRulesTeamA.get(i))) return true;
			}
			for (int i = 0; i < this.noRulesTeamB.size(); i++) {
				if (isMaidUuid(world, this.noRulesTeamB.get(i))) return true;
			}
			return false;
		}
		return isMaidUuid(world, this.participantA) || isMaidUuid(world, this.participantA2)
				|| isMaidUuid(world, this.participantB) || isMaidUuid(world, this.participantB2);
	}

	private static boolean isMaidUuid(ServerLevel world, UUID uuid) {
		if (uuid == null) {
			return false;
		}
		return ScoreboardMatchRegistry.isMaidEntity(world.getEntity(uuid));
	}

	private static boolean isLunaticEntity(ServerLevel world, UUID uuid) {
		if (uuid == null) {
			return false;
		}
		net.minecraft.world.entity.Entity entity = world.getEntity(uuid);
		return entity instanceof Mob && ScoreboardMatchRegistry.isLunaticMaid((Mob) entity);
	}

	private static boolean isGodlikeEntity(ServerLevel world, UUID uuid) {
		if (uuid == null) {
			return false;
		}
		net.minecraft.world.entity.Entity entity = world.getEntity(uuid);
		return entity instanceof Mob && ScoreboardMatchRegistry.isGodlikeMaid((Mob) entity);
	}

	private void spawnCelebrationEffects(ServerLevel world, boolean matchOver) {
		VenueBounds venue = findVenueBounds(world);
		Vec3 center = venue != null
				? venue.center.add(0.0, venue.isGiant ? 2.2 : 1.1, 0.0)
				: Vec3.atCenterOf(this.worldPosition).add(0.0, 1.1, 0.0);
		double spread = venue != null && (venue.isGiant || this.isBadmintonMode()) ? 4.5 : 1.4;
		world.sendParticles(net.minecraft.core.particles.ParticleTypes.FIREWORK,
				center.x, center.y, center.z, matchOver ? 42 : 18, spread, 0.9, spread, 0.08);
		world.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,
				this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 1.1, this.worldPosition.getZ() + 0.5,
				matchOver ? 24 : 10, 0.6, 0.5, 0.6, 0.04);
	}

	private void broadcastChatNearby(Component message) {
		if (!(this.level instanceof ServerLevel)) {
			return;
		}
		AABB box = AABB.ofSize(Vec3.atCenterOf(this.worldPosition), 28.0, 14.0, 28.0);
		for (Player p : LoadedArea.entities(((ServerLevel) this.level), Player.class, box, e -> !e.isSpectator())) {
			p.sendSystemMessage(message);
		}
	}

	/**
	 * 双打回合击球顺序裁判（严格遵循 发球人 → 接发球人 → 发球人同伴 → 接发球人同伴 循环）。
	 * 返回 true 表示合法击球并推进轮次；返回 false 表示次序违例且已判对方得分。
	 */
	public boolean handleDoublesBallHit(io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity ball, UUID hitterUuid, boolean wasServe) {
		if (this.phase != PHASE_PLAYING || !this.doublesMode || hitterUuid == null || !isParticipant(hitterUuid)) {
			return true;
		}
		if (wasServe) {
			this.doublesExpectedHitterUuid = this.doublesReceiverUuid;
			sync();
			return true;
		}
		if (this.doublesExpectedHitterUuid != null && !hitterUuid.equals(this.doublesExpectedHitterUuid)) {
			int hitterSide = assignedSideSign(hitterUuid);
			broadcastNearby(Component.translatable("message.ballsports.scoreboard.doubles_order_fault",
					nameOf(hitterUuid), nameOf(this.doublesExpectedHitterUuid)).withStyle(ChatFormatting.RED));
			if (hitterSide != 0) {
				awardPointBySideSign(ball != null ? ball.getUUID() : null, -hitterSide, "doubles_order");
			}
			return false;
		}
		if (hitterUuid.equals(this.doublesServerUuid)) {
			this.doublesExpectedHitterUuid = this.doublesReceiverUuid;
		} else if (hitterUuid.equals(this.doublesReceiverUuid)) {
			this.doublesExpectedHitterUuid = getPartnerUuid(this.doublesServerUuid);
		} else if (hitterUuid.equals(getPartnerUuid(this.doublesServerUuid))) {
			this.doublesExpectedHitterUuid = getPartnerUuid(this.doublesReceiverUuid);
		} else {
			this.doublesExpectedHitterUuid = this.doublesServerUuid;
		}
		sync();
		return true;
	}

	private void broadcastNearby(Component message) {
		if (!(this.level instanceof ServerLevel)) {
			return;
		}
		AABB box = AABB.ofSize(Vec3.atCenterOf(this.worldPosition), 28.0, 14.0, 28.0);
		for (Player p : LoadedArea.entities(((ServerLevel) this.level), Player.class, box, e -> !e.isSpectator())) {
			p.sendOverlayMessage(message);
		}
	}

	private void playTableSound(net.minecraft.sounds.SoundEvent sound, float pitch) {
		playTableSound(sound, 0.75F, pitch);
	}

	private void playTableSound(net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
		if (this.level != null && sound != null && Float.isFinite(volume) && Float.isFinite(pitch)) {
			float safeVol = Math.max(0.0F, Math.min(2.0F, volume));
			float safePitch = Math.max(0.5F, Math.min(2.0F, pitch));
			this.level.playSound(null, this.worldPosition, sound, SoundSource.BLOCKS, safeVol, safePitch);
		}
	}

	private static String safeStr(String s) {
		return s == null ? "" : s;
	}

	public void tickMatchBallOwnership(ServerLevel serverWorld) {
		if (isMatchActiveOrIntermission() && (!BallSportsServerConfig.isSportEnabled(this.sportType)
				|| !BallSportsServerConfig.isBlockEnabled(getBlockState()))) {
			resetMatch();
			return;
		}
		if (isVolley() && isMatchActiveOrIntermission() && !volley.tick(serverWorld)) {
			resetMatch();
			return;
		}
		if (serverWorld == null || !isMatchActiveOrIntermission()) {
			return;
		}
		if (isBilliardsMode()) {
			if (this.billiardsTablePos == null || (serverWorld.hasChunkAt(this.billiardsTablePos)
					&& (loadedBilliardsVenue() == null
					|| !loadedBilliardsVenue().ownsSeries(this.worldPosition, this.matchSession)))) {
				resetMatch();
			}
			return;
		}
		if (this.matchBallSyncCooldown > 0) {
			this.matchBallSyncCooldown--;
			return;
		}
		this.matchBallSyncCooldown = 10;
		syncMatchBallOwnership(serverWorld);
	}

	/**
	 * 维护整场比赛单球配发上限与发球权切换防堆积：
	 * 1) 回收所有非当前发球手的多余/过期比赛专用球；
	 * 2) 当前发球手在无场上活球且未自带普通球时维持最多 1 颗带本场标记的比赛专用球。
	 */
	public void syncMatchBallOwnership(ServerLevel serverWorld) {
		if (isBilliardsMode() || serverWorld == null || !isMatchActiveOrIntermission() || this.matchSession == null) {
			return;
		}
		if (isVolley() && (phase!=PHASE_PLAYING || serverWorld.getGameTime() < volley.pauseUntil)) return;
		Item expectedItem = isVolley() ? ModItems.VOLLEYBALL : this.isBadmintonMode() ? ModItems.SHUTTLECOCK : ModItems.PINGPONG_BALL;
		AABB venueBox = buildVenueMatchCleanupBox(serverWorld);
		boolean liveMatchBallInVenue = isVolley() ? volley.live != null : hasLiveMatchProjectile(serverWorld, venueBox);
		LivingEntity currentServer = resolveCurrentServerEntity(serverWorld);
		UUID serverUuid = currentServer != null ? currentServer.getUUID() : null;
		int serverKeepCap = liveMatchBallInVenue ? 0 : 1;

		List<UUID> participants = new ArrayList<UUID>();
		collectParticipantUuids(participants);
		for (int i = 0; i < participants.size(); i++) {
			UUID uid = participants.get(i);
			Entity ent = resolveLoadedParticipantEntity(serverWorld, uid);
			if (ent instanceof LivingEntity) {
				int maxKeep = (serverUuid != null && serverUuid.equals(uid)) ? serverKeepCap : 0;
				try {
					ScoreboardMatchRegistry.reclaimEntityMatchBalls(
							(LivingEntity) ent, this.worldPosition, this.matchSession, false, maxKeep);
				} catch (Throwable err) {
					io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.warn("[judge] 忽略参赛者回收异常: {}", err.toString());
				}
			}
		}
		if (serverWorld.getServer() != null) {
			for (ServerPlayer p : serverWorld.getServer().getPlayerList().getPlayers()) {
				int maxKeep = (serverUuid != null && serverUuid.equals(p.getUUID())) ? serverKeepCap : 0;
				MatchBallHelper.reclaimPlayerMatchBalls(p, this.worldPosition, this.matchSession, false, maxKeep);
			}
		}
		try {
			ScoreboardMatchRegistry.reclaimNearbyMaidsInBox(
					serverWorld, venueBox, this.worldPosition, this.matchSession, false,
					liveMatchBallInVenue ? null : serverUuid);
		} catch (Throwable err) {
			io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.warn("[judge] 忽略场地女仆清理异常: {}", err.toString());
		}

		boolean shouldSupply = (this.phase == PHASE_PLAYING)
				|| (this.phase == PHASE_INTERMISSION && this.intermissionReason == MatchIntermissionReason.MATCH_START_PREP);
		if (shouldSupply && !liveMatchBallInVenue && currentServer != null && currentServer.isAlive()) {
			try {
				int curCount = ScoreboardMatchRegistry.countMatchBallsForSession(currentServer, this.worldPosition, this.matchSession);
				if (curCount == 0 && (isVolley()
						|| !ScoreboardMatchRegistry.hasAnyNormalBallInHandsOrMaid(currentServer, expectedItem))) {
					if (isVolley()) volley.reserve(currentServer);
					ItemStack matchBall = MatchBallHelper.createMatchBall(expectedItem, 1, this.worldPosition, this.matchSession);
					boolean given = ScoreboardMatchRegistry.giveMatchBallToParticipant(currentServer, matchBall);
					if (isVolley() && currentServer instanceof ServerPlayer) {
						((ServerPlayer)currentServer).sendOverlayMessage(Component.translatable(given ? "volley.turn" : "volley.clear_slot"));
					}
				}
			} catch (Throwable err) {
				io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.warn("[judge] 忽略配球异常: {}", err.toString());
			}
		}
	}

	/**
	 * 全退出路径主动回收本场发放的所有比赛专用球（玩家含指针、女仆含背包、场上活球、地面掉落物），
	 * 严格忽略不带比赛专用标记的玩家普通球。
	 */
	public void reclaimAllMatchBalls(ServerLevel serverWorld) {
		reclaimAllMatchBalls(serverWorld, false);
	}

	private void reclaimAllMatchBalls(ServerLevel serverWorld, boolean unloadingChunk) {
		if (isVolley() && !unloadingChunk) volley.close(serverWorld);
		if (serverWorld == null || isBilliardsMode()) {
			return;
		}
		if (serverWorld.getServer() != null) {
			for (ServerPlayer p : serverWorld.getServer().getPlayerList().getPlayers()) {
				MatchBallHelper.reclaimPlayerMatchBalls(p, this.worldPosition, this.matchSession, false, 0);
			}
		}
		List<UUID> participants = new ArrayList<UUID>();
		collectParticipantUuids(participants);
		for (int i = 0; i < participants.size(); i++) {
			UUID uid = participants.get(i);
			Entity ent = resolveLoadedParticipantEntity(serverWorld, uid);
			if (ent instanceof LivingEntity) {
				ScoreboardMatchRegistry.reclaimEntityMatchBalls(
						(LivingEntity) ent, this.worldPosition, this.matchSession, false, 0);
			}
		}
		if (unloadingChunk) {
			return;
		}
		AABB venueBox = buildVenueMatchCleanupBox(serverWorld);
		ScoreboardMatchRegistry.reclaimNearbyMaidsInBox(
				serverWorld, venueBox, this.worldPosition, this.matchSession, false, null);
		if (isVolley()) {
			for (ItemEntity drop : LoadedArea.entities(serverWorld, ItemEntity.class, venueBox,
					d -> MatchBallHelper.matchesSession(d.getItem(), worldPosition, matchSession))) drop.discard();
			return;
		}
		List<ShuttlecockEntity> shuttles = LoadedArea.entities(serverWorld,
				ShuttlecockEntity.class, venueBox,
				s -> s != null && !s.isRemoved() && (s.isMatchBall() || this.worldPosition.equals(s.getMatchBoardPos())));
		for (int i = 0; i < shuttles.size(); i++) {
			ShuttlecockEntity s = shuttles.get(i);
			if (s.isMatchBall()) {
				s.discard();
			}
		}
		List<PingPongBallEntity> balls = LoadedArea.entities(serverWorld,
				PingPongBallEntity.class, venueBox,
				b -> b != null && !b.isRemoved() && (b.isMatchBall() || this.worldPosition.equals(b.getMatchBoardPos())));
		for (int i = 0; i < balls.size(); i++) {
			PingPongBallEntity b = balls.get(i);
			if (b.isMatchBall()) {
				b.discard();
			}
		}
		List<ItemEntity> drops = LoadedArea.entities(serverWorld,
				ItemEntity.class, venueBox, d -> MatchBallHelper.isMatchBall(d.getItem()));
		for (int i = 0; i < drops.size(); i++) {
			MatchBallHelper.discardIfMatchBallItemEntity(drops.get(i));
		}
	}

	private void reclaimParticipantUidMatchBalls(ServerLevel serverWorld, UUID uid, int maxKeep) {
		if (isBilliardsMode()) {
			return;
		}
		Entity ent = resolveLoadedParticipantEntity(serverWorld, uid);
		if (ent instanceof LivingEntity) {
			ScoreboardMatchRegistry.reclaimEntityMatchBalls(
					(LivingEntity) ent, this.worldPosition, this.matchSession, false, maxKeep);
		}
	}

	private static Entity resolveLoadedParticipantEntity(ServerLevel serverWorld, UUID uid) {
		if (serverWorld == null || uid == null) {
			return null;
		}
		if (serverWorld.getServer() != null) {
			ServerPlayer p = serverWorld.getServer().getPlayerList().getPlayer(uid);
			if (p != null) {
				return p;
			}
		}
		return serverWorld.getEntity(uid);
	}

	private void collectParticipantUuids(List<UUID> out) {
		if (this.isNoRulesMode()) {
			out.addAll(this.noRulesTeamA);
			out.addAll(this.noRulesTeamB);
			return;
		}
		if (this.participantA != null) {
			out.add(this.participantA);
		}
		if (this.participantB != null) {
			out.add(this.participantB);
		}
		if (this.doublesMode) {
			if (this.participantA2 != null) {
				out.add(this.participantA2);
			}
			if (this.participantB2 != null) {
				out.add(this.participantB2);
			}
		}
	}

	private AABB buildVenueMatchCleanupBox(ServerLevel serverWorld) {
		VenueBounds venue = findVenueBounds(serverWorld);
		Vec3 center = venue != null ? venue.center : Vec3.atCenterOf(this.worldPosition);
		double rx = venue != null ? venue.halfAlong + 28.0 : 32.0;
		double rz = venue != null ? venue.halfAcross + 24.0 : 32.0;
		return AABB.ofSize(center, rx * 2.0, 96.0, rz * 2.0);
	}

	private boolean hasLiveMatchProjectile(ServerLevel serverWorld, AABB venueBox) {
		List<ShuttlecockEntity> shuttles = LoadedArea.entities(serverWorld,
				ShuttlecockEntity.class, venueBox,
				s -> s != null && !s.isRemoved()
						&& (s.isMatchBall() || (!s.isPointEnded() && !s.isReturning())));
		if (!shuttles.isEmpty()) {
			return true;
		}
		List<PingPongBallEntity> balls = LoadedArea.entities(serverWorld,
				PingPongBallEntity.class, venueBox,
				b -> b != null && !b.isRemoved()
						&& (b.isMatchBall() || (!b.isPointEnded() && !b.isReturning())));
		return !balls.isEmpty();
	}

	private void sync() {
		this.setChanged();
		if (this.level != null && !this.level.isClientSide() && this.level.hasChunkAt(this.worldPosition)) {
			io.github.hiroaaaa.ballsports.core.BlockEntitySync.send(this);
		}
	}

	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		if (level instanceof net.minecraft.server.level.ServerLevel) onBoardBroken((net.minecraft.server.level.ServerLevel) level);
		super.preRemoveSideEffects(pos, state);
	}
}
