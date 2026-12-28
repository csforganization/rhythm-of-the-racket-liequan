package io.github.hiroaaaa.ballsports.mahjong.world;

import io.github.hiroaaaa.ballsports.core.match.ParticipantNames;
import io.github.hiroaaaa.ballsports.core.util.GameData;
import io.github.hiroaaaa.ballsports.core.util.WagerItems;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.core.UUIDUtil;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongMode;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.*;
import io.github.hiroaaaa.ballsports.core.util.SeatSpace;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModEntities;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.AIDifficulty;
import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.core.match.MaidSpeech;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.HeuristicAI;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GameResult;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongSeatAccess;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.HongKongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.SichuanRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.MahjongWageringSession;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringFoldDistribution;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringLoanLedger;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringMatchSettlement;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringMode;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringSeatRole;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringStackSplitter;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringValidationResult;
import io.github.hiroaaaa.ballsports.mahjong.network.C2SMahjongActionPacket;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 麻将桌服务端 BlockEntity：
 * - 持有纯 Java 核心状态机 MahjongGame 与 4 座位（真人/女仆/虚拟 AI 补位）；
 * - 服务端 Tick 按 10..18 ticks 自然节奏推进 AI，并处理玩家掉线/离座防卡死；
 * - 所有状态变更后向周围 32 格玩家下发按座位严格裁剪的防透视同步包。
 */
public class MahjongTableBlockEntity extends BlockEntity {

    private static final int AI_MIN_THINK_TICKS = 10;
    private static final int AI_MAX_THINK_TICKS = 18;
    private static final int AI_SETUP_THINK_TICKS = 4;
    private static final int AUTO_DISCARD_DELAY_TICKS = 10;
    private static final int HUMAN_OFFLINE_FALLBACK_TICKS = 20 * 25;

    private static final Set<MahjongTableBlockEntity> SERVER_TABLES = ConcurrentHashMap.newKeySet();
    private boolean initializedFromNbt = false;

    private final HeuristicAI ai = new HeuristicAI();
    private final Random random = new Random();

    private final MahjongSkill[] chosenSkills = {MahjongSkill.RANDOM, MahjongSkill.RANDOM,
        MahjongSkill.RANDOM, MahjongSkill.RANDOM};
    private String ruleId = "sichuan";
    private MahjongRuleSettings ruleSettings = MahjongRuleSettings.defaults();
    private int hkMinFan = ruleSettings.getHkMinFan();
    private AIDifficulty aiDifficulty = ruleSettings.getAiDifficulty();
    private MahjongGame game;

    private final UUID[] seatOccupants = new UUID[4];
    private final String[] seatNames = new String[4];
    private final MaidNewVoice.Tracker spiritVoiceTracker = new MaidNewVoice.Tracker();
    private final boolean[] seatIsHuman = new boolean[4];
    private final int[] seatEntityIds = new int[]{-1, -1, -1, -1};
    /** Bitmask of empty seats temporarily piloted by entity-free virtual AI during an active match. */
    private int virtualAiMask = 0;
    private UUID hostUuid;
    private final List<UUID> humanJoinOrder = new ArrayList<UUID>();

    private static final int ANIM_SHUFFLE_EMPTY_TICKS = 16;
    private static final int ANIM_SHUFFLE_FULL_TICKS = 32;
    private static final int ANIM_WALL_TICKS = 34;
    private static final int ANIM_DICE_TICKS = 26;
    private static final int ANIM_DEAL_TICKS = 18;

    private int dealerSeat = 0;
    private int prevalentWind = 27;
    private int honba = 0;
    private int aiThinkCooldown = 0;
    private int idleWaitTicks = 0;
    private int syncDirtyTicks = 0;
    private int catchupCheckTicks = 9;
    private int syncStateVersion = 1;
    private final Map<UUID, Integer> syncedPlayerVersions = new HashMap<UUID, Integer>();

    private TableAnimState animState = TableAnimState.IDLE;
    private int animElapsedTicks = 0;
    private int animDurationTicks = 1;
    private int dice1 = 1;
    private int dice2 = 1;
    private int animTriggerSeat = -1;
    private int actionEventSeq = 0;
    private int lastEventTypeOrdinal = -1;
    private final int[] riichiDiscardIndices = new int[]{-1, -1, -1, -1};
    private final int[] hoveredHandIndices = new int[]{-1, -1, -1, -1};
    private final int[] autoDiscardDelayTicks = new int[4];
    private final boolean[] seatTenpai = new boolean[4];
    // 仅在服务端内存中用于判定“换听”，绝不序列化或写入任何网络包
    private final int[] seatWaitHash = new int[4];
    private int publicNoticeSeq = 0;
    private int publicNoticeKind = MahjongClientView.NOTICE_NONE;
    private int publicNoticeSeat = -1;
    private final int[] privateNoticeSeq = new int[4];
    private final int[] privateNoticeKind = new int[4];
    private PlayerAction plannedAiDiscard = null;
    private int plannedAiSeat = -1;
    private boolean preLiftTriggeredForTurn = false;
    private int postLoadMaidGraceTicks = 0;
    private int seatReconcileTicker = 0;

    private final MahjongWageringSession wageringSession = new MahjongWageringSession();
    @SuppressWarnings("unchecked")
    private final List<ItemStack>[] realSeatEscrow = new List[4];
    private final List<ItemStack> realSharedPot = new ArrayList<ItemStack>();
    private final UUID[] wageringSeatUuids = new UUID[4];
    private ItemStack benchmarkDisplayStack = ItemStack.EMPTY;
    private int wageringLastBroadcastSec = -1;
    private String lastWageringBanner = "";

    public MahjongTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.MAHJONG_TABLE_BLOCK_ENTITY, pos, state);
        for (int s = 0; s < 4; s++) {
            realSeatEscrow[s] = new ArrayList<ItemStack>();
        }
        rebuildGame();
    }

    @Override
    public void setLevel(Level world) {
        super.setLevel(world);
        if (world != null && !world.isClientSide()) {
            SERVER_TABLES.add(this);
            if (!initializedFromNbt) {
                ruleSettings = new MahjongRuleSettings(
                    ruleSettings.getDealerRule(),
                    ruleSettings.isAllowTenpaiChange(),
                    ruleSettings.getHkMinFan(),
                    ruleSettings.isSichuanExchangeTiles(),
                    ruleSettings.getAiDifficulty(),
                    io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongDefaultMuteMaidVoice(),
                    io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongDefaultHideSpectatorHands(),
                    io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.getMahjongAiActionSpeedPercent(),
                    io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongWageringEnabled(),
                    io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.getMahjongScoreMultiplierPercent(),
                    io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongMcrEightFanMin()
                );
                if (this.game != null) {
                    this.game.setRuleSettings(ruleSettings);
                }
            }
        }
    }

    @Override
    public void setRemoved() {
        if (level != null && level.isClientSide()) {
            MahjongNetwork.forgetClientTable(worldPosition);
        } else {
            SERVER_TABLES.remove(this);
        }
        super.setRemoved();
    }

    public static void unloadWorld(ServerLevel world) {
        SERVER_TABLES.removeIf(table -> table.getLevel() == world);
    }

    public static void propagateGlobalDefaultsToAll(net.minecraft.server.MinecraftServer server, String changedRuleId) {
        if (server == null || changedRuleId == null) {
            return;
        }
        int globalSpeed = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.getMahjongAiActionSpeedPercent();
        boolean globalMute = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongDefaultMuteMaidVoice();
        boolean globalHide = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongDefaultHideSpectatorHands();
        boolean globalWager = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongWageringEnabled();
        int globalScoreMult = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.getMahjongScoreMultiplierPercent();
        boolean globalMcrEight = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongMcrEightFanMin();
        boolean updateSpeed = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_AI_SPEED_PERCENT.equals(changedRuleId);
        boolean updateMute = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_MUTE_MAID_VOICE.equals(changedRuleId);
        boolean updateHide = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_HIDE_SPECTATOR_HANDS.equals(changedRuleId);
        boolean updateWager = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_WAGERING_ENABLED.equals(changedRuleId);
        boolean updateScoreMult = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_SCORE_MULTIPLIER_PERCENT.equals(changedRuleId);
        boolean updateMcrEight = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_MCR_EIGHT_FAN_MIN.equals(changedRuleId);
        if (!updateSpeed && !updateMute && !updateHide && !updateWager && !updateScoreMult && !updateMcrEight) {
            return;
        }
        for (MahjongTableBlockEntity table : SERVER_TABLES) {
            if (table.isRemoved() || !(table.getLevel() instanceof ServerLevel) || table.getLevel().getServer() != server) {
                continue;
            }
            boolean idleOrBetween = table.game == null || table.game.getPhase() == GamePhase.INIT || table.game.isRoundOver();
            MahjongRuleSettings next = table.ruleSettings;
            if (updateSpeed) {
                next = next.withAiActionSpeedPercent(globalSpeed);
            }
            if (updateMute) {
                next = next.withMuteMaidVoice(globalMute);
            }
            if (updateHide) {
                next = next.withHideHandsFromSpectators(globalHide);
            }
            if (updateWager && !table.wageringSession.isMatchActive()) {
                next = next.withWageringEnabled(globalWager);
            }
            if (updateScoreMult && idleOrBetween) {
                next = next.withScoreMultiplierPercent(globalScoreMult);
            }
            if (updateMcrEight && idleOrBetween) {
                next = next.withMcrEightFanMinimum(globalMcrEight);
            }
            table.ruleSettings = next;
            if (table.game != null) {
                table.game.setRuleSettings(next);
            }
            if (updateMute) {
                table.applyMaidVoiceMuteStates();
            }
            table.markDirtyAndSync(false, null);
        }
    }

    private MahjongRule createRule() {
        if (MahjongMode.isRiichi(ruleId)) {
            return new RiichiRule("spirit_riichi".equals(ruleId));
        }
        if ("guobiao".equals(ruleId)) {
            return new McrRule();
        }
        if ("hk".equals(ruleId)) {
            return new HongKongRule(hkMinFan, 8);
        }
        return new SichuanRule();
    }

    private void rebuildGame() {
        long prevSeq = this.game != null ? this.game.getNextVfxSeq() : 1L;
        this.hkMinFan = ruleSettings.getHkMinFan();
        this.aiDifficulty = ruleSettings.getAiDifficulty();
        this.game = new MahjongGame(createRule(), ruleSettings);
        this.game.setNextVfxSeq(prevSeq);
        if (game.skills() != null) {
            for (int s = 0; s < 4; s++) game.skills().select(s, chosenSkills[s]);
        }
    }

    public MahjongRuleSettings getRuleSettings() {
        return ruleSettings;
    }

    public MahjongGame getGame() {
        return game;
    }

    public String getRuleId() {
        return ruleId;
    }

    public int getHkMinFan() {
        return hkMinFan;
    }

    public AIDifficulty getAiDifficulty() {
        return aiDifficulty;
    }

    public TableAnimState getAnimState() {
        return animState;
    }

    public int getAnimElapsedTicks() {
        return animElapsedTicks;
    }

    public int getAnimDurationTicks() {
        return animDurationTicks;
    }

    public int getDice1() {
        return dice1;
    }

    public int getDice2() {
        return dice2;
    }

    public int getAnimTriggerSeat() {
        return animTriggerSeat;
    }

    public int getActionEventSeq() {
        return actionEventSeq;
    }

    public int getLastEventTypeOrdinal() {
        return lastEventTypeOrdinal;
    }

    public int[] getRiichiDiscardIndices() {
        return riichiDiscardIndices;
    }

    public int[] getHoveredHandIndices() {
        return hoveredHandIndices;
    }

    public int getSyncStateVersion() {
        return syncStateVersion;
    }

    public void markPlayerSynced(UUID uuid, int version) {
        if (uuid != null) {
            syncedPlayerVersions.put(uuid, Integer.valueOf(version));
        }
    }

    public boolean[] getSeatTenpaiFlags() {
        return seatTenpai;
    }

    public int getPublicNoticeSeq() {
        return publicNoticeSeq;
    }

    public int getPublicNoticeKind() {
        return publicNoticeKind;
    }

    public int getPublicNoticeSeat() {
        return publicNoticeSeat;
    }

    public int getPrivateNoticeSeqFor(int viewerSeat) {
        return (viewerSeat >= 0 && viewerSeat < 4) ? privateNoticeSeq[viewerSeat] : 0;
    }

    public int getPrivateNoticeKindFor(int viewerSeat) {
        return (viewerSeat >= 0 && viewerSeat < 4) ? privateNoticeKind[viewerSeat] : MahjongClientView.NOTICE_NONE;
    }

    public MahjongWageringSession getWageringSession() {
        return wageringSession;
    }

    public String getLastWageringBanner() {
        return lastWageringBanner;
    }

    public boolean isWageringMatchActive() {
        return wageringSession.isMatchActive();
    }

    public boolean isWageringWindowActive() {
        return wageringSession.isWindowActive();
    }

    public boolean needsWagerConfirmation(int seat) {
        return wageringSession.needsConfirmation(seat);
    }

    public boolean isSeatHuman(int seat) {
        return seat >= 0 && seat < 4 && seatIsHuman[seat];
    }

    private boolean[] seatOccupiedMask() {
        boolean[] m = new boolean[4];
        for (int s = 0; s < 4; s++) m[s] = seatOccupants[s] != null;
        return m;
    }

    private boolean[] seatHumanMask() {
        boolean[] m = new boolean[4];
        for (int s = 0; s < 4; s++) m[s] = seatOccupants[s] != null && seatIsHuman[s];
        return m;
    }

    public int seatedHumanCount() {
        return MahjongSeatAccess.countSeatedHumans(seatOccupiedMask(), seatHumanMask());
    }

    public int seatedMaidCount() {
        return MahjongSeatAccess.countSeatedMaids(seatOccupiedMask(), seatHumanMask());
    }

    public boolean isAllFourMaids() {
        return MahjongSeatAccess.isAllFourMaids(seatOccupiedMask(), seatHumanMask());
    }

    public boolean canStartMatch() {
        return MahjongSeatAccess.canStart(seatOccupiedMask(), seatHumanMask(), animState.isAnimatingStart(), game.getPhase());
    }

    private void reconcileHost() {
        List<UUID> activeHumans = new ArrayList<UUID>(4);
        for (int s = 0; s < 4; s++) {
            if (seatOccupants[s] != null && seatIsHuman[s]) {
                activeHumans.add(seatOccupants[s]);
            }
        }
        humanJoinOrder.retainAll(activeHumans);
        for (int i = 0; i < activeHumans.size(); i++) {
            UUID id = activeHumans.get(i);
            if (!humanJoinOrder.contains(id)) {
                humanJoinOrder.add(id);
            }
        }
        if (hostUuid == null || !activeHumans.contains(hostUuid)) {
            hostUuid = humanJoinOrder.isEmpty() ? null : humanJoinOrder.get(0);
        }
    }

    public UUID getHostUuid() {
        return hostUuid;
    }

    public boolean canControlTable(ServerPlayer player) {
        if (player == null) return false;
        boolean admin = player.isCreative() || player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
        boolean near = player.distanceToSqr(this.worldPosition.getX() + 0.5D, this.worldPosition.getY() + 0.5D, this.worldPosition.getZ() + 0.5D) <= 64.0D;
        return MahjongSeatAccess.canControlTable(player.getUUID(), findSeatOf(player.getUUID()), this.hostUuid, admin, near,
            seatOccupiedMask(), seatHumanMask());
    }

    public boolean guardControl(ServerPlayer player) {
        if (canControlTable(player)) return true;
        player.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.host_only").withStyle(ChatFormatting.RED));
        return false;
    }

    public boolean isVirtualAiSeat(int seat) {
        return seat >= 0 && seat < 4 && (virtualAiMask & (1 << seat)) != 0 && seatOccupants[seat] == null;
    }

    public int getVirtualAiMask() {
        return virtualAiMask;
    }

    private void fillEmptySeatsWithVirtualAi() {
        int mask = 0;
        for (int s = 0; s < 4; s++) {
            if (seatOccupants[s] == null) {
                mask |= (1 << s);
            }
        }
        virtualAiMask = mask;
    }

    private void clearVirtualAi() {
        virtualAiMask = 0;
    }

    public boolean guardStart(ServerPlayer player) {
        return guardControl(player);
    }

    public String getSeatDisplayName(int seat) {
        if (seat < 0 || seat >= 4) {
            return "";
        }
        if (seatOccupants[seat] != null && seatNames[seat] != null && !seatNames[seat].isEmpty()) {
            return seatNames[seat];
        }
        return "AI-" + windLabel(seat);
    }

    private static String windLabel(int seat) {
        switch (seat & 3) {
            case 0: return "东";
            case 1: return "南";
            case 2: return "西";
            default: return "北";
        }
    }

    public int findSeatOf(UUID uuid) {
        if (uuid == null) {
            return -1;
        }
        for (int s = 0; s < 4; s++) {
            if (uuid.equals(seatOccupants[s])) {
                return s;
            }
        }
        return -1;
    }

    /** 检查指定座位（0..3）是否已被真人玩家或车万女仆占用。 */
    public boolean isSeatOccupied(int seat) {
        if (seat < 0 || seat >= 4) {
            return false;
        }
        if (seatOccupants[seat] != null) {
            return true;
        }
        if (seatEntityIds[seat] >= 0 && this.level != null) {
            Entity seatEnt = this.level.getEntity(seatEntityIds[seat]);
            if (seatEnt instanceof MahjongSeatEntity && seatEnt.isAlive() && seatEnt.isVehicle()) {
                return true;
            }
        }
        return false;
    }

    /** 尝试让实体坐入指定的单个沙发位（occupied 时严禁抢座或顺延到空位，直接返回 -1）。 */
    public int trySeatAtSpecificSeat(LivingEntity entity, int targetSeat) {
        if (entity == null || this.level == null || this.level.isClientSide()) {
            return -1;
        }
        int existing = findSeatOf(entity.getUUID());
        if (existing >= 0) {
            if (!LoadedArea.seat(level, entity, MahjongSeatEntity.seatWorldPos(worldPosition, existing))) return -1;
            if (!(entity instanceof Player) && !SeatSpace.clear(entity, worldPosition, MahjongSeatEntity.seatWorldPos(worldPosition, existing))) {
                leaveSeat(entity);
                return -1;
            }
            ensureMountedOnSeatEntity(entity, existing);
            if (isMountedOnSeatEntity(entity, existing)) return existing;
            leaveSeat(entity);
            return -1;
        }
        if (targetSeat < 0 || targetSeat >= 4 || isSeatOccupied(targetSeat)) {
            return -1;
        }
        return bindEntityToSeat(entity, targetSeat);
    }

    /**
     * 通用实体入座接口（按坐标匹配最近空位，用于控制面板“入座”与一键邀请附近女仆）。
     */
    public int trySeatLivingEntity(LivingEntity entity, Vec3 hitPos) {
        if (entity == null || this.level == null || this.level.isClientSide()) {
            return -1;
        }
        int existing = findSeatOf(entity.getUUID());
        if (existing >= 0) {
            if (!LoadedArea.seat(level, entity, MahjongSeatEntity.seatWorldPos(worldPosition, existing))) return -1;
            if (!(entity instanceof Player) && !SeatSpace.clear(entity, worldPosition, MahjongSeatEntity.seatWorldPos(worldPosition, existing))) {
                leaveSeat(entity);
                return -1;
            }
            ensureMountedOnSeatEntity(entity, existing);
            if (isMountedOnSeatEntity(entity, existing)) return existing;
            leaveSeat(entity);
            return -1;
        }
        int bestSeat = findClosestEmptySeat(hitPos != null ? hitPos : entity.position());
        if (bestSeat < 0) {
            return -1;
        }
        return bindEntityToSeat(entity, bestSeat);
    }

    private int bindEntityToSeat(LivingEntity entity, int seat) {
        if (game.getPhase() == GamePhase.SKILL_SELECT) return -1;
        if (!LoadedArea.seat(level, entity, MahjongSeatEntity.seatWorldPos(worldPosition, seat))) return -1;
        if (!(entity instanceof Player) && !SeatSpace.clear(entity, worldPosition, MahjongSeatEntity.seatWorldPos(worldPosition, seat))) return -1;
        seatOccupants[seat] = entity.getUUID();
        seatIsHuman[seat] = (entity instanceof Player);
        virtualAiMask &= ~(1 << seat);
        seatNames[seat] = seatIsHuman[seat]
            ? entity.getName().getString()
            : MahjongMaidBridge.tryGetDisplayName(entity);
        ensureMountedOnSeatEntity(entity, seat);
        if (!isMountedOnSeatEntity(entity, seat)) {
            leaveSeat(entity);
            return -1;
        }
        if (!seatIsHuman[seat]) {
            MahjongMaidBridge.notifySeated(entity, this.worldPosition, seat);
            MahjongMaidBridge.trySetMaidVoiceMuted(entity, ruleSettings.isMuteMaidVoice());
        } else {
            humanJoinOrder.remove(entity.getUUID());
            humanJoinOrder.add(entity.getUUID());
        }
        reconcileHost();
        markDirtyAndSync(false, null);
        return seat;
    }

    private int findClosestEmptySeat(Vec3 refPos) {
        int best = -1;
        double bestDist = Double.MAX_VALUE;
        for (int s = 0; s < 4; s++) {
            if (isSeatOccupied(s)) {
                continue;
            }
            Vec3 sp = MahjongSeatEntity.seatWorldPos(this.worldPosition, s);
            double d = sp.distanceToSqr(refPos);
            if (d < bestDist) {
                bestDist = d;
                best = s;
            }
        }
        return best;
    }

    private boolean isMountedOnSeatEntity(Entity entity, int seat) {
        if (!(entity != null && entity.getVehicle() instanceof MahjongSeatEntity)) {
            return false;
        }
        MahjongSeatEntity cur = (MahjongSeatEntity) entity.getVehicle();
        return this.worldPosition.equals(cur.getTablePos()) && cur.getSeatIndex() == seat;
    }

    private void ensureMountedOnSeatEntity(LivingEntity entity, int seat) {
        if (!(this.level instanceof ServerLevel) || ModEntities.MAHJONG_SEAT == null) {
            return;
        }
        if (!LoadedArea.seat(level, entity, MahjongSeatEntity.seatWorldPos(worldPosition, seat))) return;
        if (isMountedOnSeatEntity(entity, seat)) {
            MahjongSeatEntity cur = (MahjongSeatEntity) entity.getVehicle();
            seatEntityIds[seat] = cur.getId();
            return;
        }
        if (entity.isPassenger()) {
            if (!(entity instanceof Player)) return;
            entity.stopRiding();
        }
        Entity old = seatEntityIds[seat] >= 0 ? this.level.getEntity(seatEntityIds[seat]) : null;
        if (old instanceof MahjongSeatEntity) {
            old.discard();
        }
        MahjongSeatEntity seatEntity = MahjongSeatEntity.create(ModEntities.MAHJONG_SEAT, this.level, this.worldPosition, seat);
        if (!level.addFreshEntity(seatEntity)) return;
        if (!(entity instanceof Player))
            io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge.tryPrepareMaidForSeat((ServerLevel) level, entity.getUUID());
        if (!entity.startRiding(seatEntity, true, false)) {
            seatEntity.discard();
            return;
        }
        seatEntityIds[seat] = seatEntity.getId();
    }

    void onSeatEntityEmpty(int seat, int entityId) {
        if (seat < 0 || seat >= 4) {
            return;
        }
        if (seatEntityIds[seat] == entityId) {
            seatEntityIds[seat] = -1;
        }
    }

    void onOccupantDismounted(int seat, UUID uuid) {
        if (seat < 0 || seat >= 4) {
            return;
        }
        if (uuid != null && uuid.equals(seatOccupants[seat])) {
            game.cancelSkillSelect();
            boolean wasHuman = seatIsHuman[seat];
            if (!wasHuman && this.level instanceof ServerLevel) {
                Entity ent = ((ServerLevel) this.level).getEntity(uuid);
                MahjongMaidBridge.notifyDismounted(ent);
            }
            if (wasHuman && wageringSession.needsConfirmation(seat)) {
                executeSeatFold(seat, false);
            }
            seatOccupants[seat] = null;
            seatNames[seat] = null;
            seatIsHuman[seat] = false;
            seatEntityIds[seat] = -1;
            hoveredHandIndices[seat] = -1;
            autoDiscardDelayTicks[seat] = 0;
            game.clearAutoDiscard(seat);
            reconcileHost();
            markDirtyAndSync(false, null);
        }
    }

    public void leaveSeat(LivingEntity entity) {
        if (entity == null) {
            return;
        }
        int s = findSeatOf(entity.getUUID());
        if (s >= 0) {
            game.cancelSkillSelect();
            boolean wasHuman = seatIsHuman[s];
            if (wasHuman && wageringSession.needsConfirmation(s)) {
                executeSeatFold(s, false);
            }
            if (entity.getVehicle() instanceof MahjongSeatEntity) {
                entity.stopRiding();
            }
            if (!wasHuman) {
                MahjongMaidBridge.notifyDismounted(entity);
            }
            seatOccupants[s] = null;
            seatNames[s] = null;
            seatIsHuman[s] = false;
            seatEntityIds[s] = -1;
            hoveredHandIndices[s] = -1;
            autoDiscardDelayTicks[s] = 0;
            game.clearAutoDiscard(s);
            reconcileHost();
            markDirtyAndSync(false, null);
        }
    }

    public void dismountAllSeats() {
        dismountAllSeats(false);
    }

    public void dismountAllSeats(boolean safeStayInPlace) {
        if (this.level == null || this.level.isClientSide()) {
            return;
        }
        game.cancelSkillSelect();
        ServerLevel sw = this.level instanceof ServerLevel ? (ServerLevel) this.level : null;
        for (int s = 0; s < 4; s++) {
            boolean wasHuman = seatIsHuman[s];
            UUID occupantUuid = seatOccupants[s];
            Entity seatEnt = seatEntityIds[s] >= 0 ? this.level.getEntity(seatEntityIds[s]) : null;
            Entity rider = seatEnt != null ? seatEnt.getFirstPassenger() : null;
            if (rider == null && occupantUuid != null && sw != null) {
                rider = sw.getEntity(occupantUuid);
            }

            if (safeStayInPlace) {
                Vec3 safePos = findSafeDismountPos(s);
                if (seatEnt instanceof MahjongSeatEntity) {
                    ((MahjongSeatEntity) seatEnt).suppressDismountCallback();
                }
                if (rider != null && rider.isPassenger()) {
                    rider.stopRiding();
                }
                if (seatEnt != null) {
                    seatEnt.ejectPassengers();
                    seatEnt.discard();
                }
                if (rider != null) {
                    rider.setDeltaMovement(Vec3.ZERO);
                    rider.fallDistance = 0.0F;
                    if (rider instanceof LivingEntity) {
                        ((LivingEntity) rider).teleportTo(safePos.x, safePos.y, safePos.z);
                    } else {
                        rider.snapTo(safePos.x, safePos.y, safePos.z, rider.getYRot(), rider.getXRot());
                    }
                    if (!wasHuman) {
                        MahjongMaidBridge.notifyTableBrokenLeave(rider, BlockPos.containing(safePos));
                    }
                }
            } else {
                if (!wasHuman && rider != null) {
                    MahjongMaidBridge.notifyDismounted(rider);
                }
                if (seatEnt != null) {
                    seatEnt.ejectPassengers();
                    seatEnt.discard();
                }
            }

            seatEntityIds[s] = -1;
            seatOccupants[s] = null;
            seatNames[s] = null;
            seatIsHuman[s] = false;
            hoveredHandIndices[s] = -1;
            autoDiscardDelayTicks[s] = 0;
            game.clearAutoDiscard(s);
        }
        clearVirtualAi();
        reconcileHost();
    }

    private Vec3 findSafeDismountPos(int seat) {
        int dx = 0;
        int dz = 0;
        int s = seat & 3;
        if (s == 0) {
            dz = 1;
        } else if (s == 1) {
            dx = 1;
        } else if (s == 2) {
            dz = -1;
        } else {
            dx = -1;
        }
        if (this.level != null) {
            BlockPos[] candidates = new BlockPos[] {
                this.worldPosition.offset(dx * 2, 0, dz * 2),
                this.worldPosition.offset(dx * 2, 1, dz * 2),
                this.worldPosition.offset(dx * 2, -1, dz * 2),
                this.worldPosition.offset(dx, 0, dz)
            };
            for (int i = 0; i < candidates.length; i++) {
                BlockPos c = candidates[i];
                if (this.level.hasChunkAt(c) && !this.level.getBlockState(c.below()).getCollisionShape(this.level, c.below()).isEmpty()
                    && this.level.getBlockState(c).getCollisionShape(this.level, c).isEmpty()
                    && this.level.getBlockState(c.above()).getCollisionShape(this.level, c.above()).isEmpty()) {
                    return new Vec3(c.getX() + 0.5D, c.getY() + 0.05D, c.getZ() + 0.5D);
                }
            }
        }
        Vec3 seatPos = MahjongSeatEntity.seatWorldPos(this.worldPosition, s);
        return new Vec3(seatPos.x, this.worldPosition.getY() + 0.05D, seatPos.z);
    }

    public void openControlScreen(ServerPlayer player) {
        MahjongNetwork.sendSyncToPlayer(this, player, true);
    }

    public void handleClientAction(ServerPlayer player, C2SMahjongActionPacket packet) {
        if (this.level == null || this.level.isClientSide()) {
            return;
        }
        int op = packet.getOperation();
        if (game.getPhase() == GamePhase.SKILL_SELECT && op != C2SMahjongActionPacket.OP_SELECT_SKILL
                && op != C2SMahjongActionPacket.OP_LEAVE && op != C2SMahjongActionPacket.OP_FORCE_END_ROUND) return;
        switch (packet.getOperation()) {
            case C2SMahjongActionPacket.OP_SELECT_SKILL:
            case C2SMahjongActionPacket.OP_USE_SKILL:
                handleSkill(player, packet);
                break;
            case C2SMahjongActionPacket.OP_SIT:
                int sat = trySeatLivingEntity(player, player.position());
                if (sat < 0) {
                    player.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.table_full").withStyle(ChatFormatting.RED));
                }
                MahjongNetwork.sendSyncToPlayer(this, player, true);
                break;
            case C2SMahjongActionPacket.OP_LEAVE:
                leaveSeat(player);
                break;
            case C2SMahjongActionPacket.OP_SET_RULE:
                if (guardControl(player)) {
                    setRuleConfig(packet);
                }
                break;
            case C2SMahjongActionPacket.OP_START_GAME:
                if (!guardStart(player)) {
                    break;
                }
                if (game.getPhase() == GamePhase.INIT || game.isRoundOver()) {
                    triggerDiceStart(findSeatOf(player.getUUID()));
                }
                break;
            case C2SMahjongActionPacket.OP_RESTART_GAME:
                if (!guardStart(player)) {
                    break;
                }
                if (game.isRoundOver()) {
                    if (ruleSettings.isWageringEnabled() && !wageringSession.isMatchActive()) {
                        triggerDiceStart(findSeatOf(player.getUUID()));
                    } else {
                        triggerNextRoundWithAnim(findSeatOf(player.getUUID()));
                    }
                }
                break;
            case C2SMahjongActionPacket.OP_GAME_ACTION:
                handleGameAction(player, packet);
                break;
            case C2SMahjongActionPacket.OP_HOVER_TILE:
                handleHoverTile(player, packet.getHoverSlot());
                break;
            case C2SMahjongActionPacket.OP_INVITE_MAIDS:
                if (guardControl(player)) {
                    inviteNearbyMaids(player);
                }
                break;
            case C2SMahjongActionPacket.OP_DISMISS_MAIDS:
                if (guardControl(player)) {
                    dismissSeatedMaids(player);
                }
                break;
            case C2SMahjongActionPacket.OP_DECLARE_TENPAI:
                handleDeclareTenpai(player, packet.getDeclaredTenpaiTile());
                break;
            case C2SMahjongActionPacket.OP_FORCE_END_ROUND:
                if (guardControl(player)) {
                    forceEndRound(player);
                }
                break;
            case C2SMahjongActionPacket.OP_WAGER_CONFIRM:
                handleWagerConfirm(player, packet);
                break;
            case C2SMahjongActionPacket.OP_WAGER_FOLD:
                handleWagerFold(player);
                break;
            case C2SMahjongActionPacket.OP_OPEN_WAGER_SCREEN:
                handleOpenWagerScreen(player);
                break;
            case C2SMahjongActionPacket.OP_TOGGLE_AUTO_DISCARD:
                handleToggleAutoDiscard(player);
                break;
            default:
                break;
        }
    }

    private void inviteNearbyMaids(ServerPlayer requester) {
        if (!(this.level instanceof ServerLevel)) {
            return;
        }
        if (!MahjongMaidBridge.isMaidSupportAvailable()) {
            requester.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.maid_unavailable").withStyle(ChatFormatting.YELLOW));
            return;
        }
        ServerLevel sw = (ServerLevel) this.level;
        AABB area = new AABB(this.worldPosition).inflate(12.0D);
        List<LivingEntity> candidates = LoadedArea.entities(sw,
            LivingEntity.class, area, e -> MahjongMaidBridge.tryCanInvite(e, requester));
        final double tx = this.worldPosition.getX() + 0.5D;
        final double ty = this.worldPosition.getY();
        final double tz = this.worldPosition.getZ() + 0.5D;
        candidates.sort(Comparator.comparingDouble(e -> e.distanceToSqr(tx, ty, tz)));

        int invited = 0;
        for (LivingEntity maid : candidates) {
            if (trySeatLivingEntity(maid, maid.position()) >= 0) {
                invited++;
            } else {
                if (findClosestEmptySeat(maid.position()) >= 0)
                    requester.sendOverlayMessage(Component.translatable(SeatSpace.BLOCKED));
                break;
            }
        }
        if (invited > 0) {
            requester.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.maids_invited", invited).withStyle(ChatFormatting.GREEN));
        } else if (candidates.isEmpty()) {
            requester.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.no_nearby_maids").withStyle(ChatFormatting.YELLOW));
        } else {
            requester.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.table_full").withStyle(ChatFormatting.RED));
        }
    }

    private void dismissSeatedMaids(ServerPlayer requester) {
        if (!(this.level instanceof ServerLevel)) {
            return;
        }
        ServerLevel sw = (ServerLevel) this.level;
        int removed = 0;
        for (int s = 0; s < 4; s++) {
            if (seatOccupants[s] != null && !seatIsHuman[s]) {
                Entity ent = sw.getEntity(seatOccupants[s]);
                if (ent instanceof LivingEntity) {
                    leaveSeat((LivingEntity) ent);
                } else {
                    seatOccupants[s] = null;
                    seatNames[s] = null;
                    seatEntityIds[s] = -1;
                    hoveredHandIndices[s] = -1;
                    markDirtyAndSync(false, null);
                }
                removed++;
            }
        }
        if (removed > 0) {
            requester.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.maids_dismissed", removed).withStyle(ChatFormatting.AQUA));
        }
    }

    private void handleHoverTile(ServerPlayer player, int slotIndex) {
        int seat = findSeatOf(player.getUUID());
        if (seat < 0 || slotIndex < -1 || slotIndex > 13) {
            return;
        }
        if (hoveredHandIndices[seat] != slotIndex) {
            hoveredHandIndices[seat] = slotIndex;
            syncStateVersion++;
            MahjongNetwork.broadcastTableSync(this);
        }
    }

    private void setRuleConfig(C2SMahjongActionPacket packet) {
        boolean wagerActive = wageringSession.isMatchActive();
        if (game.getPhase() == GamePhase.INIT && wagerActive) {
            abortWageringMatch();
            wagerActive = false;
        }
        boolean idleOrBetween = (game.getPhase() == GamePhase.INIT || game.isRoundOver());
        boolean allowMatchRuleChange = idleOrBetween && !wagerActive;
        AIDifficulty nextDiff = this.aiDifficulty;
        try {
            if (packet.getAiDifficulty() != null && !packet.getAiDifficulty().isEmpty()) {
                nextDiff = AIDifficulty.valueOf(packet.getAiDifficulty());
            }
        } catch (IllegalArgumentException ignored) {
        }
        boolean nextWagering = wagerActive
            ? ruleSettings.isWageringEnabled()
            : packet.isWageringEnabled();
        MahjongRuleSettings nextSettings = new MahjongRuleSettings(
            MahjongRuleSettings.DealerRule.fromOrdinal(packet.getDealerRuleOrdinal()),
            packet.isAllowTenpaiChange(),
            allowMatchRuleChange ? packet.getHkMinFan() : ruleSettings.getHkMinFan(),
            allowMatchRuleChange ? packet.isSichuanExchangeTiles() : ruleSettings.isSichuanExchangeTiles(),
            nextDiff,
            packet.isMuteMaidVoice(),
            packet.isHideHandsFromSpectators(),
            packet.getAiActionSpeedPercent(),
            nextWagering,
            allowMatchRuleChange ? packet.getScoreMultiplierPercent() : ruleSettings.getScoreMultiplierPercent(),
            allowMatchRuleChange ? packet.isMcrEightFanMinimum() : ruleSettings.isMcrEightFanMinimum()
        );
        this.ruleSettings = nextSettings;
        this.aiDifficulty = nextSettings.getAiDifficulty();
        this.hkMinFan = nextSettings.getHkMinFan();
        if (allowMatchRuleChange) {
            String nextRuleId = packet.getRuleId();
            if ("sichuan".equals(nextRuleId) || MahjongMode.isRiichi(nextRuleId)
                || "guobiao".equals(nextRuleId) || "hk".equals(nextRuleId)) {
                this.ruleId = nextRuleId;
            }
            rebuildGame();
        } else {
            this.game.setRuleSettings(nextSettings);
        }
        applyMaidVoiceMuteStates();
        markDirtyAndSync(false, null);
    }

    /**
     * 强制安全中止当前牌局（用于卡局或重开），清空桌面手牌/牌河与动画计时器，
     * 严格保留全部已入座玩家与车万女仆的沙发座位绑定。
     */
    public void forceEndRound(ServerPlayer requester) {
        if (this.level == null || this.level.isClientSide()) {
            return;
        }
        if (requester != null) {
            boolean allowed = canControlTable(requester);
            if (!allowed) {
                return;
            }
            if (wageringSession.isMatchActive() && !requester.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) {
                requester.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.wager_no_force_end").withStyle(ChatFormatting.RED));
                return;
            }
        }
        if (wageringSession.isMatchActive()) {
            abortWageringMatch();
        }
        if (game.getPhase() == GamePhase.INIT) {
            if (requester != null) {
                MahjongNetwork.sendSyncToPlayer(this, requester, false);
            }
            return;
        }
        game.cancelSkillSelect();
        dealerSeat = 0;
        prevalentWind = 27;
        honba = 0;
        plannedAiDiscard = null;
        plannedAiSeat = -1;
        preLiftTriggeredForTurn = false;
        aiThinkCooldown = 0;
        idleWaitTicks = 0;
        for (int i = 0; i < 4; i++) {
            riichiDiscardIndices[i] = -1;
            hoveredHandIndices[i] = -1;
            autoDiscardDelayTicks[i] = 0;
            seatTenpai[i] = false;
            seatWaitHash[i] = 0;
            privateNoticeKind[i] = MahjongClientView.NOTICE_NONE;
        }
        publicNoticeKind = MahjongClientView.NOTICE_NONE;
        publicNoticeSeat = -1;
        animState = TableAnimState.IDLE;
        animElapsedTicks = 0;
        animDurationTicks = 1;
        actionEventSeq++;
        lastEventTypeOrdinal = -1;
        clearVirtualAi();
        rebuildGame();
        applyMaidVoiceMuteStates();
        markDirtyAndSync(false, null);

        if (this.level instanceof ServerLevel) {
            Component msg = Component.translatable("message.ballsports.mahjong.force_ended").withStyle(ChatFormatting.GOLD);
            ServerLevel sw = (ServerLevel) this.level;
            double cx = this.worldPosition.getX() + 0.5D;
            double cz = this.worldPosition.getZ() + 0.5D;
            for (ServerPlayer sp : sw.players()) {
                boolean isSeated = findSeatOf(sp.getUUID()) >= 0;
                double dSq = sp.distanceToSqr(cx, this.worldPosition.getY() + 0.5D, cz);
                if (isSeated || dSq <= 576.0D) {
                    sp.sendOverlayMessage(msg);
                }
            }
        }
    }

    private void applyMaidVoiceMuteStates() {
        if (!(this.level instanceof ServerLevel) || !MahjongMaidBridge.isMaidSupportAvailable()) {
            return;
        }
        boolean mute = ruleSettings.isMuteMaidVoice();
        for (int s = 0; s < 4; s++) {
            Entity maid = findSeatedNonHumanEntity(s);
            if (maid != null) {
                MahjongMaidBridge.trySetMaidVoiceMuted(maid, mute);
            }
        }
    }

    private void handleDeclareTenpai(ServerPlayer player, int tile) {
        if (animState.isAnimatingStart()) {
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        if (wageringSession.isWindowActive()) {
            player.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.wager_wait_window").withStyle(ChatFormatting.YELLOW));
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        int seat = findSeatOf(player.getUUID());
        if (seat < 0) {
            player.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.not_seated").withStyle(ChatFormatting.RED));
            return;
        }
        if (wageringSession.isSeatFolded(seat)) {
            player.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.wager_folded_spectating").withStyle(ChatFormatting.RED));
            return;
        }
        boolean wasRiichi = game.isRiichi(seat);
        boolean wasOver = game.isRoundOver();
        MahjongGame.ActionResult res = game.applyLockedTenpaiDiscard(seat, tile);
        if (!res.isAccepted()) {
            if (res.getError() != null) {
                player.sendOverlayMessage(Component.literal(res.getError()).withStyle(ChatFormatting.RED));
            }
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        hoveredHandIndices[seat] = -1;
        if (seat == plannedAiSeat) {
            plannedAiDiscard = null;
            plannedAiSeat = -1;
        }
        updateTenpaiAndWaitTracking(seat, wasRiichi);
        triggerMaidActionReactions(seat, ActionType.DISCARD);
        actionEventSeq++;
        lastEventTypeOrdinal = ActionType.DISCARD.ordinal();
        playActionSound(ActionType.DISCARD);
        idleWaitTicks = 0;
        aiThinkCooldown = randomThinkDelay();
        if (!wasOver && game.isRoundOver()) {
            onRoundFinished();
        }
        markDirtyAndSync(false, null);
    }

    private boolean maidsMounted() {
        if (!(level instanceof ServerLevel)) return false;
        for (int i = 0; i < 4; i++) {
            if (!seatIsHuman[i] && seatOccupants[i] != null
                    && !isMountedOnSeatEntity(((ServerLevel) level).getEntity(seatOccupants[i]), i)) return false;
        }
        return true;
    }

    public void triggerDiceStart(int triggerSeat) {
        if (!maidsMounted()) return;
        if (animState.isAnimatingStart()) {
            return;
        }
        this.animTriggerSeat = triggerSeat;
        startNewRound();
    }

    public void triggerNextRoundWithAnim(int triggerSeat) {
        if (!maidsMounted()) return;
        if (animState.isAnimatingStart()) {
            return;
        }
        this.animTriggerSeat = triggerSeat;
        startNextRound();
    }

    private void beginOpeningMechanicalSequence(boolean hadPreviousTiles, boolean rollFreshDice) {
        if (rollFreshDice) {
            this.dice1 = 1 + random.nextInt(6);
            this.dice2 = 1 + random.nextInt(6);
        }
        this.plannedAiDiscard = null;
        this.plannedAiSeat = -1;
        this.preLiftTriggeredForTurn = false;
        for (int i = 0; i < 4; i++) {
            this.riichiDiscardIndices[i] = -1;
            this.hoveredHandIndices[i] = -1;
            this.autoDiscardDelayTicks[i] = 0;
            this.seatTenpai[i] = false;
            this.seatWaitHash[i] = 0;
            this.privateNoticeKind[i] = MahjongClientView.NOTICE_NONE;
        }
        this.publicNoticeKind = MahjongClientView.NOTICE_NONE;
        this.publicNoticeSeat = -1;
        this.animState = TableAnimState.SHUFFLING;
        this.animElapsedTicks = 0;
        this.animDurationTicks = hadPreviousTiles ? ANIM_SHUFFLE_FULL_TICKS : ANIM_SHUFFLE_EMPTY_TICKS;
        this.actionEventSeq++;
        this.lastEventTypeOrdinal = -1;
        playTableSound(SoundEvents.PISTON_EXTEND, 0.72F, 1.15F);
    }

    private boolean selectionSeatsValid() {
        if (!maidsMounted()) return false;
        for (int s = 0; s < 4; s++) {
            if (seatIsHuman[s] && !isMountedOnSeatEntity(((ServerLevel) level).getServer()
                    .getPlayerList().getPlayer(seatOccupants[s]), s)) return false;
        }
        return true;
    }

    private List<UUID> collectHumanParticipantIds() {
        List<UUID> ids = new ArrayList<UUID>();
        for (int s = 0; s < 4; s++) {
            if (seatIsHuman[s] && seatOccupants[s] != null) {
                ids.add(seatOccupants[s]);
            }
        }
        return ids;
    }

    private void emitSpiritVoice(int seat, MaidNewVoice voice) {
        if (game.skills() == null || voice == null
                || !(level instanceof ServerLevel) || isVirtualAiSeat(seat)) {
            return;
        }
        Entity actor = findSeatedNonHumanEntity(seat);
        if (actor == null) return;
        MaidNewVoice.emit((ServerLevel) level, actor, voice, spiritVoiceTracker, false, true, true,
                collectHumanParticipantIds());
    }

    private void finishSelection(boolean hadPrev) {
        if (!selectionSeatsValid()) {
            game.cancelSkillSelect();
            markDirtyAndSync(false, null);
            return;
        }
        dealFirstHand(hadPrev, false);
        for (int s = 0; s < 4; s++) chosenSkills[s] = game.skills().skill(s);
        for (int s = 0; s < 4; s++) {
            if (!isVirtualAiSeat(s) && findSeatedNonHumanEntity(s) != null) {
                emitSpiritVoice(s, MaidNewVoice.SPIRIT_READY);
                break;
            }
        }
        setChanged();
    }

    public void startNewRound() {
        if (game.getPhase() == GamePhase.SKILL_SELECT) return;
        boolean hadPrev = (game.getPhase() != GamePhase.INIT);
        this.dice1 = 1 + random.nextInt(6);
        this.dice2 = 1 + random.nextInt(6);
        dealerSeat = ruleSettings.resolveNextDealerSeat(true, 0, this.dice1 + this.dice2, null);
        prevalentWind = 27;
        honba = 0;
        boolean resumingWager = wageringSession.isMatchActive();
        spiritVoiceTracker.reset();
        int[] preservedScores = resumingWager ? game.getScoresCopy() : null;
        int preservedPot = resumingWager && game.skills() != null ? game.getPot() : 0;
        rebuildGame();
        if (resumingWager && preservedScores != null) {
            game.setScoresForRestore(preservedScores);
            game.addToPot(preservedPot);
        }
        if (game.skills() != null && !resumingWager) {
            wageringSession.reset();
            Arrays.fill(chosenSkills, MahjongSkill.RANDOM);
            animState = TableAnimState.IDLE;
            fillEmptySeatsWithVirtualAi();
            game.beginSkillSelect(seatHumanMask(), () -> finishSelection(hadPrev));
            markDirtyAndSync(false, null);
            return;
        }
        dealFirstHand(hadPrev, resumingWager);
    }

    private void dealFirstHand(boolean hadPrev, boolean resumingWager) {
        if (ruleSettings.isWageringEnabled() && !resumingWager) {
            beginWageringMatch();
        } else if (!ruleSettings.isWageringEnabled() && !resumingWager) {
            lastWageringBanner = "";
        }
        game.clearAllAutoDiscard();
        Arrays.fill(autoDiscardDelayTicks, 0);
        fillEmptySeatsWithVirtualAi();
        game.startRound(random, dealerSeat, prevalentWind, honba);
        updateSpiritWorld(true);
        idleWaitTicks = 0;
        aiThinkCooldown = setupThinkDelay();
        beginOpeningMechanicalSequence(hadPrev, false);
        markDirtyAndSync(false, null);
    }

    public void startNextRound() {
        if (game.getPhase() == GamePhase.SKILL_SELECT) return;
        if ((game.skills() != null && game.getPhase() == GamePhase.INIT)
                || (ruleSettings.isWageringEnabled() && !wageringSession.isMatchActive())) {
            startNewRound();
            return;
        }
        this.dice1 = 1 + random.nextInt(6);
        this.dice2 = 1 + random.nextInt(6);
        GameResult prevResult = game.getResult();
        int nextDealer = ruleSettings.resolveNextDealerSeat(false, dealerSeat, this.dice1 + this.dice2, prevResult);
        honba = ruleSettings.resolveNextHonba(false, dealerSeat, nextDealer, honba, prevResult);
        if (nextDealer != dealerSeat && (nextDealer == 0 || nextDealer < dealerSeat)) {
            prevalentWind = 27 + ((prevalentWind - 27 + 1) % 4);
        }
        dealerSeat = nextDealer;
        game.setRuleSettings(ruleSettings);
        game.clearAllAutoDiscard();
        Arrays.fill(autoDiscardDelayTicks, 0);
        fillEmptySeatsWithVirtualAi();
        game.startRound(random, dealerSeat, prevalentWind, honba);
        updateSpiritWorld(true);
        idleWaitTicks = 0;
        aiThinkCooldown = setupThinkDelay();
        beginOpeningMechanicalSequence(true, false);
        markDirtyAndSync(false, null);
    }

    private MahjongGame.ActionResult applyActionTracked(PlayerAction act) {
        int s = act.getSeat();
        boolean wasRiichi = s >= 0 && s < 4 && game.isRiichi(s);
        boolean[] wasRiichiAll = new boolean[4];
        for (int i = 0; i < 4; i++) {
            wasRiichiAll[i] = game.isRiichi(i);
        }
        int prevWinCount = game.getResult() == null ? 0 : game.getResult().getWinRecords().size();
        boolean wasOver = game.isRoundOver();
        MahjongGame.ActionResult res = game.applyAction(act);
        if (res.isAccepted()) {
            if (s >= 0 && s < 4) {
                hoveredHandIndices[s] = -1;
                autoDiscardDelayTicks[s] = 0;
                if (s == plannedAiSeat) {
                    plannedAiDiscard = null;
                    plannedAiSeat = -1;
                }
                preLiftTriggeredForTurn = false;
            }
            if (s >= 0 && s < 4 && !wasRiichi && game.isRiichi(s)) {
                int riverSz = game.getRiver(s).size();
                if (riverSz > 0) {
                    riichiDiscardIndices[s] = riverSz - 1;
                }
            }
            for (int i = 0; i < 4; i++) {
                if (!wasRiichiAll[i] && game.isRiichi(i)) {
                    grantMahjongSeat(i, "mahjong_riichi_or_win");
                }
            }
            if (game.getResult() != null) {
                List<GameResult.WinRecord> records = game.getResult().getWinRecords();
                for (int i = prevWinCount; i < records.size(); i++) {
                    grantMahjongSeat(records.get(i).getWinnerSeat(), "mahjong_riichi_or_win");
                }
            }
            updateTenpaiAndWaitTracking(s, wasRiichi);
            flushSkills();
            triggerMaidActionReactions(s, act.getType());
            actionEventSeq++;
            lastEventTypeOrdinal = act.getType().ordinal();
            playActionSound(act.getType());
            if (!wasOver && game.isRoundOver()) {
                onRoundFinished();
            } else if (game.getPhase() == GamePhase.DISCARD) {
                int curSeat = game.getCurrentSeat();
                if (curSeat >= 0 && curSeat < 4 && game.getHand(curSeat).getDrawnTile() >= 0) {
                    autoDiscardDelayTicks[curSeat] = AUTO_DISCARD_DELAY_TICKS;
                }
            }
        }
        return res;
    }

    private void triggerMaidActionReactions(int actorSeat, ActionType type) {
        if (!(this.level instanceof ServerLevel) || !MahjongMaidBridge.isMaidSupportAvailable()) {
            return;
        }
        Entity actor = findSeatedNonHumanEntity(actorSeat);
        if (actor != null) {
            MahjongMaidBridge.MahjongMaidEvent ev = null;
            if (type == ActionType.DRAW) ev = MahjongMaidBridge.MahjongMaidEvent.DRAW;
            else if (type == ActionType.DISCARD) ev = MahjongMaidBridge.MahjongMaidEvent.DISCARD;
            else if (type == ActionType.CHI) ev = MahjongMaidBridge.MahjongMaidEvent.CHI;
            else if (type == ActionType.PENG) ev = MahjongMaidBridge.MahjongMaidEvent.PENG;
            else if (type == ActionType.GANG || type == ActionType.AN_GANG || type == ActionType.JIA_GANG) {
                ev = MahjongMaidBridge.MahjongMaidEvent.GANG;
            } else if (type == ActionType.RIICHI) {
                ev = MahjongMaidBridge.MahjongMaidEvent.RIICHI;
            }
            if (ev != null) {
                MahjongMaidBridge.notifyReaction(actor, ev, "");
            }
        }
        if ((game.getPhase() == GamePhase.AGARI || game.isRoundOver()) && game.getResult() != null) {
            List<UUID> winners = new ArrayList<UUID>();
            List<UUID> losers = new ArrayList<UUID>();
            for (GameResult.WinRecord wr : game.getResult().getWinRecords()) {
                UUID winId = seatOccupants[wr.getWinnerSeat()];
                if (winId != null) winners.add(winId);
                Entity winnerEnt = findSeatedNonHumanEntity(wr.getWinnerSeat());
                if (winnerEnt != null) {
                    MahjongMaidBridge.notifyReaction(winnerEnt, MahjongMaidBridge.MahjongMaidEvent.HU, "");
                }
                if (!wr.isTsumo() && wr.getLoserSeat() >= 0 && wr.getLoserSeat() < 4) {
                    UUID loseId = seatOccupants[wr.getLoserSeat()];
                    if (loseId != null) losers.add(loseId);
                    Entity loserEnt = findSeatedNonHumanEntity(wr.getLoserSeat());
                    if (loserEnt != null) {
                        MahjongMaidBridge.notifyReaction(loserEnt, MahjongMaidBridge.MahjongMaidEvent.DEAL_IN, "");
                    }
                }
            }
            if (!winners.isEmpty()) {
                // Prefer the discarder over other losing seats. Blood battle can have multiple winners.
                for (UUID id : seatOccupants) if (id != null && !losers.contains(id)) losers.add(id);
                losers.removeAll(winners);
                boolean spiritVoiced = false;
                if (game.skills() != null) {
                    for (GameResult.WinRecord wr : game.getResult().getWinRecords()) {
                        int ws = wr.getWinnerSeat();
                        if (!isVirtualAiSeat(ws) && findSeatedNonHumanEntity(ws) != null) {
                            emitSpiritVoice(ws, MaidNewVoice.SPIRIT_WIN);
                            spiritVoiced = true;
                            break;
                        }
                    }
                }
                if (!spiritVoiced) {
                    MaidSpeech.result((ServerLevel) level, worldPosition, MaidVoiceRules.Game.MAHJONG, winners, losers, true,
                            collectHumanParticipantIds());
                }
            }
        }
    }

    private Entity findSeatedNonHumanEntity(int seat) {
        if (seat < 0 || seat >= 4 || seatIsHuman[seat] || seatOccupants[seat] == null
            || !(this.level instanceof ServerLevel)) {
            return null;
        }
        return ((ServerLevel) this.level).getEntity(seatOccupants[seat]);
    }

    private void updateTenpaiAndWaitTracking(int triggerSeat, boolean wasRiichi) {
        GamePhase p = game.getPhase();
        if (p == GamePhase.INIT || p == GamePhase.EXCHANGE || p == GamePhase.LACK_SELECTION
            || p == GamePhase.AGARI || p == GamePhase.RYUKYOKU) {
            if (p == GamePhase.AGARI || p == GamePhase.RYUKYOKU) {
                for (int i = 0; i < 4; i++) {
                    if (game.isWon(i)) {
                        seatTenpai[i] = false;
                        seatWaitHash[i] = 0;
                    }
                }
            }
            return;
        }
        boolean isRiichiRule = MahjongMode.isRiichi(game.getRule().getRuleId());
        if (triggerSeat >= 0 && triggerSeat < 4 && !wasRiichi && game.isRiichi(triggerSeat)) {
            seatTenpai[triggerSeat] = true;
            List<Integer> waits = game.getRule().getValidTenpaiWaits(game, triggerSeat, game.getHand(triggerSeat));
            int rawHash = waits.hashCode();
            seatWaitHash[triggerSeat] = waits.isEmpty() ? 1 : (rawHash == 0 ? 1 : rawHash);
            publicNoticeSeq++;
            publicNoticeKind = MahjongClientView.NOTICE_RIICHI;
            publicNoticeSeat = triggerSeat;
            return;
        }
        for (int s = 0; s < 4; s++) {
            if (game.isWon(s)) {
                seatTenpai[s] = false;
                seatWaitHash[s] = 0;
                continue;
            }
            PlayerHand hand = game.getHand(s);
            if (hand.getDrawnTile() >= 0 || hand.getClosedTileCount() % 3 != 1) {
                continue;
            }
            List<Integer> waits = game.getRule().getValidTenpaiWaits(game, s, hand);
            boolean nowTenpai = !waits.isEmpty();
            int rawHash = nowTenpai ? waits.hashCode() : 0;
            int newHash = nowTenpai ? (rawHash == 0 ? 1 : rawHash) : 0;
            boolean prevWasTenpai = (seatWaitHash[s] != 0);
            int prevHash = seatWaitHash[s];

            if (isRiichiRule) {
                if (game.isRiichi(s)) {
                    seatTenpai[s] = true;
                    seatWaitHash[s] = newHash;
                } else {
                    // 日麻默听严禁对外广播或亮灯，仅在本家进入默听/换听时私密提醒本家
                    seatTenpai[s] = false;
                    if (nowTenpai && !prevWasTenpai && s == triggerSeat) {
                        privateNoticeSeq[s]++;
                        privateNoticeKind[s] = MahjongClientView.NOTICE_DAMATEN;
                    } else if (nowTenpai && prevWasTenpai && newHash != prevHash && s == triggerSeat) {
                        privateNoticeSeq[s]++;
                        privateNoticeKind[s] = MahjongClientView.NOTICE_WAIT_SWITCH;
                    }
                    seatWaitHash[s] = newHash;
                }
            } else {
                // 国标 / 四川 / 香港：允许摸牌后自由换听；首次听牌公开非剧透播报，换听仅本家私密提示
                if (nowTenpai && !prevWasTenpai) {
                    seatTenpai[s] = true;
                    seatWaitHash[s] = newHash;
                    publicNoticeSeq++;
                    publicNoticeKind = MahjongClientView.NOTICE_TENPAI_FIRST;
                    publicNoticeSeat = s;
                    Entity maid = findSeatedNonHumanEntity(s);
                    if (maid != null) {
                        MahjongMaidBridge.notifyReaction(maid, MahjongMaidBridge.MahjongMaidEvent.TENPAI, "");
                    }
                } else if (nowTenpai && prevWasTenpai) {
                    seatTenpai[s] = true;
                    if (newHash != prevHash && s == triggerSeat) {
                        privateNoticeSeq[s]++;
                        privateNoticeKind[s] = MahjongClientView.NOTICE_WAIT_SWITCH;
                    }
                    seatWaitHash[s] = newHash;
                } else {
                    seatTenpai[s] = false;
                    seatWaitHash[s] = 0;
                }
            }
        }
    }

    private void playActionSound(ActionType type) {
        if (type == null) {
            return;
        }
        switch (type) {
            case DISCARD:
                playTableSound(SoundEvents.BAMBOO_PLACE, 0.80F, 1.18F);
                break;
            case RIICHI:
                playTableSound(SoundEvents.BAMBOO_PLACE, 0.90F, 1.40F);
                break;
            case CHI:
            case PENG:
            case GANG:
            case AN_GANG:
            case JIA_GANG:
                playTableSound(SoundEvents.WOOD_PLACE, 0.95F, 0.92F);
                break;
            case HU:
                playTableSound(SoundEvents.PLAYER_LEVELUP, 0.85F, 1.15F);
                break;
            default:
                break;
        }
    }

    private void playTableSound(net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        if (this.level instanceof ServerLevel) {
            this.level.playSound(null, this.worldPosition, sound, SoundSource.BLOCKS, volume, pitch);
        }
    }

    private void handleSkill(ServerPlayer player, C2SMahjongActionPacket packet) {
        if (game.skills() == null || animState.isAnimatingStart() || wageringSession.isWindowActive()) return;
        int s = findSeatOf(player.getUUID());
        int slot = packet.skillSlot();
        List<Integer> args = packet.skillArgs();
        if (packet.getOperation() == C2SMahjongActionPacket.OP_SELECT_SKILL) {
            if (game.getPhase() != GamePhase.SKILL_SELECT || args.size() != 1 || slot != s
                    || s < 0 || !seatIsHuman[s] || !game.skills().chooseSkill(s, args.get(0))) return;
            if (game.getPhase() != GamePhase.SKILL_SELECT) return;
        } else {
            if (s < 0 || !isHumanControlled(s) || args.size() != 2) return;
            if (!game.tryActivateSkill(s, slot, args.get(0), args.get(1))) {
                String key = game.skills().skill(s) == MahjongSkill.SEAL_RECLAIM && game.getScore(s) < 1000
                    ? "points" : "missing";
                player.sendOverlayMessage(Component.translatable("skill.ballsports.mahjong." + key));
                return;
            }
            hoveredHandIndices[s] = -1;
            autoDiscardDelayTicks[s] = 0;
            actionEventSeq++;
            lastEventTypeOrdinal = -1;
            updateTenpaiAndWaitTracking(s, false);
            flushSkills();
        }
        markDirtyAndSync(false, null);
    }

    private void announceSkill(Component text) {
        if (!(level instanceof ServerLevel)) return;
        for (ServerPlayer player : ((ServerLevel) level).players()) {
            if (findSeatOf(player.getUUID()) >= 0 || player.distanceToSqr(worldPosition.getX() + 0.5,
                worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= 100) player.sendSystemMessage(text);
        }
    }

    private void updateSpiritWorld(boolean opening) {
        MahjongSkillState state = game.skills();
        if (state == null || !(level instanceof ServerLevel)) return;
        int old = state.environment();
        state.environment(level.isThundering() ? MahjongSkillState.Weather.THUNDER
            : level.isRaining() ? MahjongSkillState.Weather.RAIN : MahjongSkillState.Weather.CLEAR,
            level.isDarkOutside(), level.environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.MOON_PHASE, worldPosition).ordinal());
        if (opening) {
            net.minecraft.network.chat.MutableComponent names = Component.translatable("screen.ballsports.mahjong.rule.spirit_riichi");
            for (int s = 0; s < 4; s++) names.append("  " + (s + 1) + " ").append(Component.translatable(state.skill(s).key()));
            announceSkill(names);
        }
        if (opening || old != state.environment()) {
            if (level.isThundering() && state.has(MahjongSkill.WEATHERCALLER))
                spiritEffect(SoundEvents.LIGHTNING_BOLT_THUNDER, net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, 1.6F);
            if (level.isDarkOutside() && level.environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.MOON_PHASE, worldPosition).ordinal() == 0 && state.has(MahjongSkill.LUNAR_NOCTURNE))
                spiritEffect(SoundEvents.AMETHYST_BLOCK_CHIME, net.minecraft.core.particles.ParticleTypes.END_ROD, 0.75F);
            syncStateVersion++;
        }
    }

    private void spiritEffect(net.minecraft.sounds.SoundEvent sound, net.minecraft.core.particles.ParticleOptions particle, float pitch) {
        playTableSound(sound, 0.32F, pitch);
        ((ServerLevel) level).sendParticles(particle, worldPosition.getX() + 0.5, worldPosition.getY() + 1.2, worldPosition.getZ() + 0.5,
            12, 0.45, 0.12, 0.45, 0.035);
    }

    private void flushSkills() {
        if (game.skills() == null || !(level instanceof ServerLevel)) return;
        for (int[] ev : game.skills().drainEventDetails()) {
            int seat = ev[0], kind = ev[1], target = ev[2];
            grantMahjongSeat(seat, "spirit_skill_cast");
            MahjongSkill k = game.skills().skill(seat);
            if (kind == MahjongSkillState.EVT_SAFEGUARD_WARN) {
                emitSpiritVoice(seat, MaidNewVoice.SPIRIT_WARN);
                continue;
            }
            if (kind == MahjongSkillState.EVT_SAFEGUARD_BLOCKED) {
                emitSpiritVoice(seat, MaidNewVoice.SPIRIT_SAFEGUARD);
                announceSkill(Component.translatable("skill.ballsports.mahjong.safeguard_blocked", seat + 1));
                spiritEffect(SoundEvents.SHIELD_BLOCK.value(), net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, 1.1F);
                playTableSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.35F, 1.4F);
                continue;
            }
            if (kind == MahjongSkillState.EVT_GLIMPSE && target >= 0) {
                emitSpiritVoice(seat, MaidNewVoice.SPIRIT_GLIMPSE);
                announceSkill(Component.translatable("skill.ballsports.mahjong.glimpse_announce", seat + 1, target + 1));
                spiritEffect(SoundEvents.AMETHYST_BLOCK_CHIME, net.minecraft.core.particles.ParticleTypes.END_ROD, 1.35F);
                continue;
            }
            emitSpiritVoice(seat, MaidNewVoice.SPIRIT_CAST);
            announceSkill(Component.translatable(k == MahjongSkill.CRIMSON_HOARD
                ? "skill.ballsports.mahjong.extinguished" : "skill.ballsports.mahjong.used",
                seat + 1, Component.translatable(k.key())));
            switch (k) {
                case ANVIL_REFORGE: spiritEffect(SoundEvents.ANVIL_USE, net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, 1.3F); break;
                case RIVER_EXCHANGE: spiritEffect(SoundEvents.PLAYER_SPLASH, net.minecraft.core.particles.ParticleTypes.SPLASH, 0.65F); break;
                case SEAL_RECLAIM: spiritEffect(SoundEvents.BELL_BLOCK, net.minecraft.core.particles.ParticleTypes.ENCHANT, 1.5F); break;
                case RINSHAN_BLOOM: spiritEffect(SoundEvents.PHANTOM_FLAP, net.minecraft.core.particles.ParticleTypes.CHERRY_LEAVES, 1.2F); break;
                case CRIMSON_HOARD: spiritEffect(SoundEvents.FIRE_EXTINGUISH, net.minecraft.core.particles.ParticleTypes.SMOKE, 1.1F); break;
                case SPIRIT_SAFEGUARD: spiritEffect(SoundEvents.SHIELD_BLOCK.value(), net.minecraft.core.particles.ParticleTypes.END_ROD, 1.35F); break;
                case CELESTIAL_GLIMPSE: spiritEffect(SoundEvents.AMETHYST_BLOCK_CHIME, net.minecraft.core.particles.ParticleTypes.END_ROD, 1.35F); break;
                case RANK_ASCEND:
                    playTableSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.25F, 1.0F);
                    spiritEffect(SoundEvents.AMETHYST_BLOCK_CHIME, net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, 1.6F);
                    break;
                default: spiritEffect(SoundEvents.AMETHYST_BLOCK_CHIME, net.minecraft.core.particles.ParticleTypes.END_ROD, 1.15F);
            }
        }
    }

    private void handleGameAction(ServerPlayer player, C2SMahjongActionPacket packet) {
        if (animState.isAnimatingStart()) {
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        if (wageringSession.isWindowActive()) {
            player.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.wager_wait_window").withStyle(ChatFormatting.YELLOW));
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        int seat = findSeatOf(player.getUUID());
        if (seat < 0) {
            player.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.not_seated").withStyle(ChatFormatting.RED));
            return;
        }
        if (wageringSession.isSeatFolded(seat)) {
            player.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.wager_folded_spectating").withStyle(ChatFormatting.RED));
            return;
        }
        PlayerAction pa = packet.toPlayerAction(seat);
        if (pa == null) {
            return;
        }
        MahjongGame.ActionResult res = applyActionTracked(pa);
        if (!res.isAccepted()) {
            if (res.getError() != null) {
                player.sendOverlayMessage(Component.literal(res.getError()).withStyle(ChatFormatting.RED));
            }
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        idleWaitTicks = 0;
        aiThinkCooldown = randomThinkDelay();
        markDirtyAndSync(false, null);
    }

    private void handleToggleAutoDiscard(ServerPlayer player) {
        if (animState.isAnimatingStart()) {
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        if (wageringSession.isWindowActive()) {
            player.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.wager_wait_window").withStyle(ChatFormatting.YELLOW));
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        int seat = findSeatOf(player.getUUID());
        if (seat < 0) {
            player.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.not_seated").withStyle(ChatFormatting.RED));
            return;
        }
        if (wageringSession.isSeatFolded(seat)) {
            player.sendOverlayMessage(Component.translatable("message.ballsports.mahjong.wager_folded_spectating").withStyle(ChatFormatting.RED));
            return;
        }
        boolean next = !game.isAutoDiscard(seat);
        MahjongGame.ActionResult res = game.setAutoDiscard(seat, next);
        if (!res.isAccepted()) {
            if (res.getError() != null) {
                player.sendOverlayMessage(Component.literal(res.getError()).withStyle(ChatFormatting.RED));
            }
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        autoDiscardDelayTicks[seat] = (next && game.getPhase() == GamePhase.DISCARD && game.getCurrentSeat() == seat)
            ? AUTO_DISCARD_DELAY_TICKS : 0;
        player.sendOverlayMessage(Component.translatable(next
            ? "message.ballsports.mahjong.auto_discard_on"
            : "message.ballsports.mahjong.auto_discard_off").withStyle(next ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        markDirtyAndSync(false, null);
    }

    private int randomThinkDelay() {
        int base = AI_MIN_THINK_TICKS + random.nextInt(AI_MAX_THINK_TICKS - AI_MIN_THINK_TICKS + 1);
        return MahjongRuleSettings.scaleAiDelayTicks(base, ruleSettings.getAiActionSpeedPercent());
    }

    private int setupThinkDelay() {
        return MahjongRuleSettings.scaleAiDelayTicks(AI_SETUP_THINK_TICKS, ruleSettings.getAiActionSpeedPercent());
    }

    public static void serverTick(Level world, BlockPos pos, BlockState state, MahjongTableBlockEntity be) {
        if (!(world instanceof ServerLevel)) {
            return;
        }
        if (world.hasChunkAt(pos)) be.tickServer((ServerLevel) world);
    }

    private void tickServer(ServerLevel serverWorld) {
        if (game.skills() != null && game.getPhase() != GamePhase.INIT
                && game.getPhase() != GamePhase.SKILL_SELECT && !game.isRoundOver()) updateSpiritWorld(false);
        // 清理离线真人或被传送/离座/死亡的女仆占用；世界重载或区块重加载后自动自愈重绑定女仆坐姿与动作桥接
        boolean seatChanged = false;
        seatReconcileTicker++;
        if (postLoadMaidGraceTicks > 0 || seatReconcileTicker >= 20) {
            seatReconcileTicker = 0;
            AABB tableSeatBox = new AABB(this.worldPosition).inflate(2.5D, 1.5D, 2.5D);
            List<MahjongSeatEntity> nearbySeats = LoadedArea.entities(serverWorld,
                MahjongSeatEntity.class, tableSeatBox, se -> se != null && se.isAlive() && this.worldPosition.equals(se.getTablePos()));
            for (int i = 0; i < nearbySeats.size(); i++) {
                MahjongSeatEntity se = nearbySeats.get(i);
                int seatIdx = se.getSeatIndex();
                if (seatIdx < 0 || seatIdx >= 4 || !se.isVehicle()) {
                    continue;
                }
                Entity rider = se.getFirstPassenger();
                if (!(rider instanceof LivingEntity) || !rider.isAlive()) {
                    continue;
                }
                if (seatOccupants[seatIdx] == null) {
                    seatOccupants[seatIdx] = rider.getUUID();
                    seatIsHuman[seatIdx] = (rider instanceof Player);
                    seatNames[seatIdx] = seatIsHuman[seatIdx]
                        ? rider.getName().getString()
                        : MahjongMaidBridge.tryGetDisplayName(rider);
                    seatEntityIds[seatIdx] = se.getId();
                    seatChanged = true;
                } else if (seatOccupants[seatIdx].equals(rider.getUUID())) {
                    seatEntityIds[seatIdx] = se.getId();
                }
            }
        }
        for (int s = 0; s < 4; s++) {
            if (seatOccupants[s] == null) {
                continue;
            }
            if (seatIsHuman[s]) {
                ServerPlayer sp = serverWorld.getServer().getPlayerList().getPlayer(seatOccupants[s]);
                if (sp == null || sp.isRemoved() || (game.getPhase() == GamePhase.SKILL_SELECT
                        && !isMountedOnSeatEntity(sp, s))) {
                    if (wageringSession.needsConfirmation(s)) {
                        executeSeatFold(s, false);
                    }
                    seatOccupants[s] = null;
                    seatNames[s] = null;
                    seatIsHuman[s] = false;
                    seatEntityIds[s] = -1;
                    hoveredHandIndices[s] = -1;
                    autoDiscardDelayTicks[s] = 0;
                    game.clearAutoDiscard(s);
                    seatChanged = true;
                }
            } else {
                Entity maid = serverWorld.getEntity(seatOccupants[s]);
                if (!LoadedArea.seat(serverWorld, maid, MahjongSeatEntity.seatWorldPos(worldPosition, s))) continue;
                if (maid instanceof LivingEntity && maid.isAlive()) {
                    boolean clear = SeatSpace.clear(maid, worldPosition, MahjongSeatEntity.seatWorldPos(worldPosition, s));
                    boolean wasMounted = isMountedOnSeatEntity(maid, s);
                    if (clear && !wasMounted) ensureMountedOnSeatEntity((LivingEntity) maid, s);
                    if (!io.github.hiroaaaa.ballsports.core.util.SeatGeometry.canSeat(!clear, isMountedOnSeatEntity(maid, s))) {
                        leaveSeat((LivingEntity) maid);
                        SeatSpace.blocked(serverWorld, worldPosition, maid);
                        continue;
                    }
                    if (!wasMounted) {
                        MahjongMaidBridge.notifySeated(maid, this.worldPosition, s);
                        MahjongMaidBridge.trySetMaidVoiceMuted(maid, ruleSettings.isMuteMaidVoice());
                        seatChanged = true;
                    } else if (!MahjongMaidBridge.tryIsBoundAtTable(maid, this.worldPosition)) {
                        MahjongMaidBridge.notifySeated(maid, this.worldPosition, s);
                        MahjongMaidBridge.trySetMaidVoiceMuted(maid, ruleSettings.isMuteMaidVoice());
                    }
                } else if (postLoadMaidGraceTicks <= 0) {
                    MahjongMaidBridge.notifyDismounted(maid);
                    seatOccupants[s] = null;
                    seatNames[s] = null;
                    seatEntityIds[s] = -1;
                    hoveredHandIndices[s] = -1;
                    seatChanged = true;
                }
            }
        }
        if (postLoadMaidGraceTicks > 0) {
            postLoadMaidGraceTicks--;
        }
        if (seatChanged) {
            game.cancelSkillSelect();
            reconcileHost();
            markDirtyAndSync(false, null);
        }

        // 所有阶段（含 INIT 未开局、进行中、结算摊牌）统一向 48 格内新近靠近或刚加载区块的玩家补发完整视图（未入座亦可实时观看）
        catchupCheckTicks++;
        if (catchupCheckTicks >= 10) {
            catchupCheckTicks = 0;
            double maxSq = MahjongNetwork.SYNC_RANGE * MahjongNetwork.SYNC_RANGE;
            double pruneSq = 56.0D * 56.0D;
            double cx = this.worldPosition.getX() + 0.5D;
            double cz = this.worldPosition.getZ() + 0.5D;
            for (ServerPlayer sp : serverWorld.players()) {
                double dx = sp.getX() - cx;
                double dz = sp.getZ() - cz;
                double dSq = dx * dx + dz * dz;
                if (dSq <= maxSq) {
                    Integer ver = syncedPlayerVersions.get(sp.getUUID());
                    if (ver == null || ver.intValue() != syncStateVersion) {
                        MahjongNetwork.sendSyncToPlayer(this, sp, false);
                    }
                } else if (dSq > pruneSq) {
                    syncedPlayerVersions.remove(sp.getUUID());
                }
            }
            if (syncedPlayerVersions.size() > 64) {
                Iterator<Map.Entry<UUID, Integer>> it = syncedPlayerVersions.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<UUID, Integer> e = it.next();
                    if (serverWorld.getServer().getPlayerList().getPlayer(e.getKey()) == null) {
                        it.remove();
                    }
                }
            }
        }

        GamePhase phase = game.getPhase();
        if (phase == GamePhase.SKILL_SELECT) {
            MahjongSkillState skills = game.skills();
            int before = skills.readyMask();
            skills.tickSelection(random);
            if (game.getPhase() != GamePhase.SKILL_SELECT) return;
            if (before != skills.readyMask() || skills.selectionTicks() % 20 == 0) markDirtyAndSync(false, null);
            return;
        }
        if (phase == GamePhase.INIT) {
            animState = TableAnimState.IDLE;
            return;
        }

        if (animState.isAnimatingStart()) {
            tickOpeningAnimation();
            return;
        }

        if (wageringSession.isWindowActive()) {
            List<Integer> timedOut = wageringSession.tickWindow();
            int sec = (wageringSession.getWindowTicksRemaining() + 19) / 20;
            if (sec != wageringLastBroadcastSec) {
                wageringLastBroadcastSec = sec;
                markDirtyAndSync(false, null);
            }
            if (!timedOut.isEmpty()) {
                for (int i = 0; i < timedOut.size(); i++) {
                    executeSeatFold(timedOut.get(i).intValue(), true);
                }
            }
            return;
        }

        if (game.isRoundOver()) {
            return;
        }

        // 检查当前需要行动的座位
        boolean stepped = false;
        if (phase == GamePhase.EXCHANGE || phase == GamePhase.LACK_SELECTION) {
            if (aiThinkCooldown > 0) {
                aiThinkCooldown--;
                return;
            }
            for (int s = 0; s < 4; s++) {
                if (!game.getLegalActionsForSeat(s).isEmpty() && !isHumanControlled(s)) {
                    PlayerAction act = ai.decideAction(game, s, aiDifficulty);
                    if (applyActionTracked(act).isAccepted()) {
                        stepped = true;
                        break;
                    }
                }
            }
            if (stepped) {
                aiThinkCooldown = setupThinkDelay();
                idleWaitTicks = 0;
                markDirtyAndSync(false, null);
            }
            return;
        }

        if (phase == GamePhase.WAIT_ACTION) {
            for (int s = 0; s < 4; s++) {
                if (isHumanControlled(s) && game.isWaitingForAction(s) && game.isAutoDiscard(s)) {
                    PlayerAction autoAct = game.decideAutoDiscardAction(s);
                    if (autoAct != null) {
                        if (applyActionTracked(autoAct).isAccepted()) {
                            idleWaitTicks = 0;
                            aiThinkCooldown = randomThinkDelay();
                            markDirtyAndSync(false, null);
                            return;
                        }
                    }
                    game.clearAutoDiscard(s);
                    autoDiscardDelayTicks[s] = 0;
                }
            }
            boolean anyAiWaiting = false;
            boolean anyHumanWaiting = false;
            for (int s = 0; s < 4; s++) {
                if (!game.isWaitingForAction(s)) {
                    continue;
                }
                if (isHumanControlled(s)) {
                    anyHumanWaiting = true;
                } else {
                    anyAiWaiting = true;
                }
            }
            if (anyAiWaiting) {
                if (aiThinkCooldown > 0) {
                    aiThinkCooldown--;
                    return;
                }
                for (int s = 0; s < 4; s++) {
                    if (game.isWaitingForAction(s) && !isHumanControlled(s)) {
                        PlayerAction act = ai.decideAction(game, s, aiDifficulty);
                        if (applyActionTracked(act).isAccepted()) {
                            stepped = true;
                            break;
                        }
                    }
                }
                if (stepped) {
                    aiThinkCooldown = randomThinkDelay();
                    idleWaitTicks = 0;
                    markDirtyAndSync(false, null);
                }
                return;
            }
            if (anyHumanWaiting) {
                idleWaitTicks++;
                if (idleWaitTicks >= HUMAN_OFFLINE_FALLBACK_TICKS) {
                    // 真人超时兜底托管，绝不卡死整桌
                    for (int s = 0; s < 4; s++) {
                        if (game.isWaitingForAction(s) && !hasHumanWinChoice(s)) {
                            applyActionTracked(ai.decideAction(game, s, aiDifficulty));
                            idleWaitTicks = 0;
                            markDirtyAndSync(false, null);
                            break;
                        }
                    }
                }
            }
            return;
        }

        // DRAW 或 DISCARD 阶段
        if (!maidsMounted()) return;
        int activeSeat = game.getCurrentSeat();
        if (activeSeat < 0 || activeSeat >= 4) {
            return;
        }
        // 真人玩家进入摸牌阶段时自动摸牌，直接切入出牌操作态（无需手点摸牌）
        if (phase == GamePhase.DRAW && isHumanControlled(activeSeat)) {
            if (applyActionTracked(PlayerAction.draw(activeSeat)).isAccepted()) {
                idleWaitTicks = 0;
                markDirtyAndSync(false, null);
            }
            return;
        }
        if (!isHumanControlled(activeSeat)) {
            if (aiThinkCooldown > 0) {
                int preLiftTrigger = Math.min(6, Math.max(1, randomThinkDelay() - 1));
                if (shouldTriggerAiPreLift(phase, aiThinkCooldown, preLiftTrigger,
                        preLiftTriggeredForTurn && plannedAiSeat == activeSeat)) {
                    // AI 出牌前先拟真抬起即将打出的牌槽位（绝不泄露牌面，基于布尔状态位+阈值在任意倍速下必触发一次）
                    preLiftTriggeredForTurn = true;
                    plannedAiSeat = activeSeat;
                    plannedAiDiscard = ai.decideAction(game, activeSeat, aiDifficulty);
                    int preSlot = resolveSlotIndexForAction(activeSeat, plannedAiDiscard);
                    if (preSlot >= 0 && hoveredHandIndices[activeSeat] != preSlot) {
                        hoveredHandIndices[activeSeat] = preSlot;
                        MahjongNetwork.broadcastTableSync(this);
                    }
                    Entity preMaid = findSeatedNonHumanEntity(activeSeat);
                    if (preMaid != null) {
                        MahjongMaidBridge.notifyReaction(preMaid, MahjongMaidBridge.MahjongMaidEvent.PRE_DISCARD, "");
                    }
                }
                aiThinkCooldown--;
                return;
            }
            if (phase == GamePhase.DISCARD && HeuristicAI.trySkill(game, activeSeat)) {
                plannedAiDiscard = null;
                flushSkills();
                updateTenpaiAndWaitTracking(activeSeat, false);
            }
            PlayerAction act = (plannedAiSeat == activeSeat && plannedAiDiscard != null)
                ? plannedAiDiscard
                : ai.decideAction(game, activeSeat, aiDifficulty);
            plannedAiDiscard = null;
            plannedAiSeat = -1;
            preLiftTriggeredForTurn = false;
            if (applyActionTracked(act).isAccepted()) {
                idleWaitTicks = 0;
                // 摸牌后立刻或极短延迟后出牌，保持流畅节奏
                aiThinkCooldown = (game.getPhase() == GamePhase.DISCARD && !isHumanControlled(game.getCurrentSeat()))
                    ? randomThinkDelay()
                    : setupThinkDelay();
                markDirtyAndSync(false, null);
            }
        } else {
            if (game.isAutoDiscard(activeSeat)) {
                PlayerAction autoAct = game.decideAutoDiscardAction(activeSeat);
                if (autoAct == null) {
                    game.clearAutoDiscard(activeSeat);
                    autoDiscardDelayTicks[activeSeat] = 0;
                    idleWaitTicks++;
                } else if (autoAct.getType() == ActionType.HU) {
                    if (applyActionTracked(autoAct).isAccepted()) {
                        idleWaitTicks = 0;
                        aiThinkCooldown = randomThinkDelay();
                        markDirtyAndSync(false, null);
                    } else {
                        game.clearAutoDiscard(activeSeat);
                        autoDiscardDelayTicks[activeSeat] = 0;
                    }
                    return;
                } else {
                    idleWaitTicks = 0;
                    if (autoDiscardDelayTicks[activeSeat] > 0) {
                        autoDiscardDelayTicks[activeSeat]--;
                    } else if (applyActionTracked(autoAct).isAccepted()) {
                        aiThinkCooldown = randomThinkDelay();
                        markDirtyAndSync(false, null);
                    } else {
                        game.clearAutoDiscard(activeSeat);
                        autoDiscardDelayTicks[activeSeat] = 0;
                    }
                    return;
                }
            } else {
                idleWaitTicks++;
                if (idleWaitTicks >= HUMAN_OFFLINE_FALLBACK_TICKS && !hasHumanWinChoice(activeSeat)) {
                    PlayerAction act = ai.decideAction(game, activeSeat, aiDifficulty);
                    if (applyActionTracked(act).isAccepted()) {
                        idleWaitTicks = 0;
                        aiThinkCooldown = randomThinkDelay();
                        markDirtyAndSync(false, null);
                    }
                }
            }
        }

        syncDirtyTicks++;
        if (syncDirtyTicks >= 40) {
            syncDirtyTicks = 0;
            MahjongNetwork.broadcastTableSync(this);
        }
    }

    private void tickOpeningAnimation() {
        animElapsedTicks++;
        if (animState == TableAnimState.SHUFFLING) {
            if (animElapsedTicks % 6 == 0) {
                playTableSound(SoundEvents.BAMBOO_WOOD_STEP, 0.65F, 0.90F + random.nextFloat() * 0.30F);
            }
            if (animElapsedTicks >= animDurationTicks) {
                animState = TableAnimState.WALL_RISING;
                animElapsedTicks = 0;
                animDurationTicks = ANIM_WALL_TICKS;
                playTableSound(SoundEvents.PISTON_EXTEND, 0.80F, 1.0F);
                markDirtyAndSync(false, null);
            }
        } else if (animState == TableAnimState.WALL_RISING) {
            if (animElapsedTicks == 9) {
                playTableSound(SoundEvents.PISTON_EXTEND, 0.80F, 0.96F);
            }
            if (animElapsedTicks >= animDurationTicks) {
                animState = TableAnimState.DICE_ROLLING;
                animElapsedTicks = 0;
                animDurationTicks = ANIM_DICE_TICKS;
                playTableSound(SoundEvents.BAMBOO_PLACE, 0.65F, 1.35F);
                playTableSound(SoundEvents.WOOD_PLACE, 0.70F, 1.45F);
                markDirtyAndSync(false, null);
            }
        } else if (animState == TableAnimState.DICE_ROLLING) {
            if (animElapsedTicks < 18 && animElapsedTicks % 5 == 0) {
                playTableSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.45F, 1.35F + random.nextFloat() * 0.25F);
            }
            if (animElapsedTicks >= animDurationTicks) {
                animState = TableAnimState.DEALING;
                animElapsedTicks = 0;
                animDurationTicks = ANIM_DEAL_TICKS;
                playTableSound(SoundEvents.BAMBOO_PLACE, 0.75F, 1.25F);
                markDirtyAndSync(false, null);
            }
        } else if (animState == TableAnimState.DEALING) {
            if (animElapsedTicks % 4 == 0) {
                playTableSound(SoundEvents.BAMBOO_PLACE, 0.65F, 1.10F + random.nextFloat() * 0.25F);
            }
            if (animElapsedTicks >= animDurationTicks) {
                animState = TableAnimState.PLAYING;
                animElapsedTicks = 1;
                animDurationTicks = 1;
                aiThinkCooldown = setupThinkDelay();
                if (wageringSession.isMatchActive() && wageringSession.getActiveHumanCount() > 0) {
                    if (game.getPhase() == GamePhase.DRAW) {
                        int cur = game.getCurrentSeat();
                        if (cur >= 0 && cur < 4) {
                            applyActionTracked(PlayerAction.draw(cur));
                        }
                    }
                    beginWageringWindow();
                }
                markDirtyAndSync(false, null);
            }
        }
    }

    private int resolveSlotIndexForAction(int seat, PlayerAction act) {
        if (act == null || (act.getType() != ActionType.DISCARD && act.getType() != ActionType.RIICHI)) {
            return -1;
        }
        int target = act.getTile();
        io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand hand = game.getHand(seat);
        java.util.List<Integer> closed = hand.toSortedClosedList();
        if (hand.getDrawnTile() == target) {
            return closed.size();
        }
        for (int i = 0; i < closed.size(); i++) {
            if (closed.get(i) == target) {
                return i;
            }
        }
        return -1;
    }

    private boolean hasHumanWinChoice(int seat) {
        if (!isHumanControlled(seat) || !(level instanceof ServerLevel)
            || ((ServerLevel) level).getServer().getPlayerList().getPlayer(seatOccupants[seat]) == null) return false;
        for (PlayerAction action : game.getLegalActionsForSeat(seat)) {
            if (action.getType() == ActionType.HU) return true;
        }
        return false;
    }
    private boolean isHumanControlled(int seat) {
        return seatOccupants[seat] != null && seatIsHuman[seat] && !wageringSession.isSeatFolded(seat);
    }

    public void markDirtyAndSync(boolean openScreenForTarget, ServerPlayer target) {
        this.syncStateVersion++;
        this.setChanged();
        if (this.level instanceof ServerLevel) {
            if (target != null && openScreenForTarget) {
                MahjongNetwork.sendSyncToPlayer(this, target, true);
            }
            MahjongNetwork.broadcastTableSync(this);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registryLookup) {
        CompoundTag data = saveWithoutMetadata(registryLookup);
        // The table packet already carries the public pot. Keep real stacks and loans server-side.
        data.remove("WageringState");
        // Only the per-viewer table packet may expose concealed kong faces.
        for (int s = 0; s < 4; s++) {
            data.remove("Melds" + s);
            if (!seatIsHuman[s] && seatOccupants[s] != null && level instanceof ServerLevel
                    && !isMountedOnSeatEntity(((ServerLevel) level).getEntity(seatOccupants[s]), s)) {
                data.remove("SeatOcc" + s);
                data.remove("SeatName" + s);
            }
        }
        return data;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        HolderLookup.Provider registryLookup = level == null ? net.minecraft.core.RegistryAccess.EMPTY : level.registryAccess();
        CompoundTag nbt = new CompoundTag();
        nbt.putString("RuleId", ruleId);
        if (game.skills() != null) {
            for (int i = 0; i < 4; i++) nbt.putInt("SpiritSkill" + i, chosenSkills[i].ordinal());
        }
        nbt.putInt("HkMinFan", hkMinFan);
        nbt.putString("AiDiff", aiDifficulty.name());
        nbt.putInt("DealerRule", ruleSettings.getDealerRule().ordinal());
        nbt.putBoolean("AllowTenpaiChange", ruleSettings.isAllowTenpaiChange());
        nbt.putBoolean("ScExchange", ruleSettings.isSichuanExchangeTiles());
        nbt.putBoolean("MuteMaidVoice", ruleSettings.isMuteMaidVoice());
        nbt.putBoolean("HideSpectatorHands", ruleSettings.isHideHandsFromSpectators());
        nbt.putInt("AiSpeedPct", ruleSettings.getAiActionSpeedPercent());
        nbt.putBoolean("WageringEnabled", ruleSettings.isWageringEnabled());
        nbt.putInt("ScoreMultPct", ruleSettings.getScoreMultiplierPercent());
        nbt.putBoolean("McrEightFanMin", ruleSettings.isMcrEightFanMinimum());
        nbt.putInt("Dealer", dealerSeat);
        nbt.putInt("PrevWind", prevalentWind);
        nbt.putInt("Honba", honba);
        nbt.putInt("VirtualAiMask", virtualAiMask);
        if (hostUuid != null) {
            nbt.store("HostUuid", UUIDUtil.CODEC, hostUuid);
        }
        for (int s = 0; s < 4; s++) {
            if (seatOccupants[s] != null) {
                nbt.store("SeatOcc" + s, UUIDUtil.CODEC, seatOccupants[s]);
                nbt.putBoolean("SeatHum" + s, seatIsHuman[s]);
                if (seatNames[s] != null) {
                    nbt.putString("SeatName" + s, seatNames[s]);
                }
            }
        }
        for (int s = 0; s < 4; s++) {
            ListTag records = new ListTag();
            for (Meld meld : game.getHand(s).getMelds()) {
                CompoundTag record = new CompoundTag();
                record.putString("Type", meld.getType().name());
                record.putIntArray("Data", meld.saveData());
                records.add(record);
            }
            if (!records.isEmpty()) nbt.put("Melds" + s, records);
        }
        writeWageringNbt(nbt, registryLookup);
        GameData.write(output, nbt);
    }

    public static boolean shouldTriggerAiPreLift(GamePhase phase,
                                                 int aiThinkCooldown,
                                                 int triggerThreshold,
                                                 boolean alreadyTriggered) {
        return phase == GamePhase.DISCARD
            && aiThinkCooldown > 0
            && aiThinkCooldown <= Math.max(1, triggerThreshold)
            && !alreadyTriggered;
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        HolderLookup.Provider registryLookup = input.lookup();
        CompoundTag nbt = GameData.read(input);
        if (nbt.contains("RuleId")) {
            ruleId = nbt.getStringOr("RuleId", "");
            for (int i = 0; i < 4; i++) {
                int id = nbt.getIntOr("SpiritSkill" + i, 0);
                chosenSkills[i] = id >= 0 && id < MahjongSkill.values().length ? MahjongSkill.values()[id] : MahjongSkill.RANDOM;
            }
        }
        int loadedHk = nbt.contains("HkMinFan") ? nbt.getIntOr("HkMinFan", 0) : hkMinFan;
        AIDifficulty loadedDiff = aiDifficulty;
        if (nbt.contains("AiDiff")) {
            try {
                loadedDiff = AIDifficulty.valueOf(nbt.getStringOr("AiDiff", ""));
            } catch (IllegalArgumentException ignored) {
                loadedDiff = AIDifficulty.NORMAL;
            }
        }
        MahjongRuleSettings.DealerRule loadedDealerRule = nbt.contains("DealerRule")
            ? MahjongRuleSettings.DealerRule.fromOrdinal(nbt.getIntOr("DealerRule", 0))
            : MahjongRuleSettings.DealerRule.WINNER_DEALER;
        boolean loadedTenpaiChg = !nbt.contains("AllowTenpaiChange") || nbt.getBooleanOr("AllowTenpaiChange", false);
        boolean loadedScEx = !nbt.contains("ScExchange") || nbt.getBooleanOr("ScExchange", false);
        boolean loadedMuteMaid = nbt.contains("MuteMaidVoice")
            ? nbt.getBooleanOr("MuteMaidVoice", false)
            : io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongDefaultMuteMaidVoice();
        boolean loadedHideSpectators = nbt.contains("HideSpectatorHands")
            ? nbt.getBooleanOr("HideSpectatorHands", false)
            : io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongDefaultHideSpectatorHands();
        int loadedAiSpeed = nbt.contains("AiSpeedPct")
            ? nbt.getIntOr("AiSpeedPct", 0)
            : io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.getMahjongAiActionSpeedPercent();
        boolean loadedWagering = nbt.contains("WageringEnabled")
            ? nbt.getBooleanOr("WageringEnabled", false)
            : io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongWageringEnabled();
        int loadedScoreMult = nbt.contains("ScoreMultPct")
            ? nbt.getIntOr("ScoreMultPct", 0)
            : io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.getMahjongScoreMultiplierPercent();
        boolean loadedMcrEight = nbt.contains("McrEightFanMin")
            ? nbt.getBooleanOr("McrEightFanMin", false)
            : io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongMcrEightFanMin();
        ruleSettings = new MahjongRuleSettings(loadedDealerRule, loadedTenpaiChg, loadedHk, loadedScEx,
            loadedDiff, loadedMuteMaid, loadedHideSpectators, loadedAiSpeed, loadedWagering,
            loadedScoreMult, loadedMcrEight);
        initializedFromNbt = true;
        hkMinFan = ruleSettings.getHkMinFan();
        aiDifficulty = ruleSettings.getAiDifficulty();
        if (nbt.contains("Dealer")) {
            dealerSeat = nbt.getIntOr("Dealer", 0) & 3;
        }
        if (nbt.contains("PrevWind")) {
            prevalentWind = nbt.getIntOr("PrevWind", 0);
        }
        honba = nbt.contains("Honba") ? nbt.getIntOr("Honba", 0) : honba;
        virtualAiMask = nbt.getIntOr("VirtualAiMask", 0);
        hostUuid = nbt.read("HostUuid", UUIDUtil.CODEC).orElse(null);
        for (int s = 0; s < 4; s++) {
            if (nbt.read("SeatOcc" + s, UUIDUtil.CODEC).isPresent()) {
                seatOccupants[s] = nbt.read("SeatOcc" + s, UUIDUtil.CODEC).orElse(null);
                seatIsHuman[s] = nbt.getBooleanOr("SeatHum" + s, false);
                seatNames[s] = nbt.contains("SeatName" + s) ? nbt.getStringOr("SeatName" + s, "") : null;
            }
        }
        reconcileHost();
        postLoadMaidGraceTicks = 40;
        syncStateVersion++;
        rebuildGame();
        // INIT displays the saved table only. startRound clears all hands before dealing.
        for (int s = 0; s < 4; s++) {
            ListTag records = nbt.getListOrEmpty("Melds" + s);
            for (int i = 0; i < Math.min(4, records.size()); i++) {
                CompoundTag record = records.getCompoundOrEmpty(i);
                Meld meld = Meld.restore(record.getStringOr("Type", ""), record.getIntArray("Data").orElseGet(() -> new int[0]));
                if (meld != null) game.getHand(s).addMeld(meld);
            }
        }
        readWageringNbt(nbt, registryLookup);
    }

    // ---------------- 下注系统托管、结算、防刷与 NBT 序列化 ----------------

    private static final class StackBucket {
        final ItemStack template;
        int totalCount;

        StackBucket(ItemStack template, int totalCount) {
            this.template = template;
            this.totalCount = totalCount;
        }
    }

    private void beginWageringMatch() {
        boolean[] humans = new boolean[4];
        for (int s = 0; s < 4; s++) {
            humans[s] = seatOccupants[s] != null && seatIsHuman[s];
            wageringSeatUuids[s] = humans[s] ? seatOccupants[s] : null;
            realSeatEscrow[s].clear();
        }
        realSharedPot.clear();
        benchmarkDisplayStack = ItemStack.EMPTY;
        lastWageringBanner = "";
        wageringLastBroadcastSec = -1;
        wageringSession.beginMatch(humans, MahjongWageringSession.DEFAULT_TARGET_HANDS);
    }

    private void beginWageringWindow() {
        wageringSession.openWageringWindowForDealtHand();
        wageringLastBroadcastSec = (wageringSession.getWindowTicksRemaining() + 19) / 20;
        markDirtyAndSync(false, null);
        if (!(this.level instanceof ServerLevel)) {
            return;
        }
        ServerLevel sw = (ServerLevel) this.level;
        for (int s = 0; s < 4; s++) {
            if (wageringSession.needsConfirmation(s) && seatOccupants[s] != null) {
                ServerPlayer sp = sw.getServer().getPlayerList().getPlayer(seatOccupants[s]);
                if (sp != null) {
                    openWageringScreenForPlayer(sp);
                }
            }
        }
    }

    public void openWageringScreenForPlayer(ServerPlayer player) {
        if (player == null || this.level == null || this.level.isClientSide()) {
            return;
        }
        int seat = findSeatOf(player.getUUID());
        if (!wageringSession.needsConfirmation(seat)) {
            return;
        }
        MahjongNetwork.sendSyncToPlayer(this, player, false);
        BallSportsServices.PLATFORM.openExtendedScreen(
            player,
            new SimpleMenuProvider(
                (syncId, inv, p) -> new MahjongWageringScreenHandler(syncId, inv, this.worldPosition),
                Component.translatable("container.ballsports.mahjong_wagering")
            ),
            buf -> buf.writeBlockPos(this.worldPosition)
        );
    }

    private void handleOpenWagerScreen(ServerPlayer player) {
        openWageringScreenForPlayer(player);
    }

    private void handleWagerConfirm(ServerPlayer player, C2SMahjongActionPacket packet) {
        int seat = findSeatOf(player.getUUID());
        if (seat < 0 || !wageringSession.needsConfirmation(seat)) {
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        if (!(player.containerMenu instanceof MahjongWageringScreenHandler)) {
            return;
        }
        MahjongWageringScreenHandler handler = (MahjongWageringScreenHandler) player.containerMenu;
        if (!this.worldPosition.equals(handler.getTablePos())) {
            return;
        }
        List<ItemStack> peeked = handler.peekNonEmptyStacks();
        for (ItemStack item : peeked) {
            if (BuiltInRegistries.ITEM.getKey(item.getItem()).toString().length() > 128
                    || !WagerItems.canSelect(item, this.level.registryAccess())) {
                player.sendSystemMessage(Component.translatable("card.ballsports.unsafe").withStyle(ChatFormatting.RED));
                return;
            }
        }
        List<WageringItemEntry> realEntries = toWageringEntries(peeked);

        int rawLoanCount = packet != null ? packet.getLoanCount() : 0;
        int loanCount = Math.max(0, Math.min(WageringLoanLedger.MAX_SAFE_COUNT, rawLoanCount));
        List<WageringItemEntry> loanEntries = new ArrayList<WageringItemEntry>();
        String effectiveLoanItemId = "";
        if (loanCount > 0) {
            if (wageringSession.getMode() == WageringMode.MULTIPLAYER
                && !wageringSession.getBenchmarkItemId().isEmpty()) {
                effectiveLoanItemId = wageringSession.getBenchmarkItemId();
            } else if (!peeked.isEmpty()) {
                ItemStack sample = peeked.get(0);
                if (!MahjongLoanManager.isStackEligibleForLoanTemplate(sample)) {
                    player.sendSystemMessage(Component.translatable("message.ballsports.mahjong.loan_err_forbidden_item").withStyle(ChatFormatting.RED));
                    return;
                }
                effectiveLoanItemId = BuiltInRegistries.ITEM.getKey(sample.getItem()).toString();
            } else {
                effectiveLoanItemId = packet != null ? packet.getLoanItemId() : "";
            }
            if (!MahjongLoanManager.isItemIdEligibleForLoan(effectiveLoanItemId)) {
                player.sendSystemMessage(Component.translatable("message.ballsports.mahjong.loan_err_forbidden_item").withStyle(ChatFormatting.RED));
                return;
            }
            loanEntries.add(new WageringItemEntry(effectiveLoanItemId, loanCount));
        }

        WageringValidationResult check = wageringSession.validateBetWithLoan(seat, realEntries, loanEntries);
        if (!check.isAccepted()) {
            sendValidationError(player, check);
            return;
        }
        List<ItemStack> extracted = handler.extractAllNonEmptyStacks();
        WageringValidationResult commit = wageringSession.submitBetWithLoan(seat, realEntries, loanEntries);
        if (!commit.isAccepted()) {
            giveOrDropItems(this.level, player, extracted, this.worldPosition);
            sendValidationError(player, commit);
            return;
        }
        if (wageringSession.getMode() == WageringMode.MULTIPLAYER && benchmarkDisplayStack.isEmpty()) {
            if (!extracted.isEmpty()) {
                benchmarkDisplayStack = extracted.get(0).copyWithCount(1);
            } else if (!effectiveLoanItemId.isEmpty()) {
                benchmarkDisplayStack = resolveStandardStack(effectiveLoanItemId, 1);
            }
        }
        for (int i = 0; i < extracted.size(); i++) {
            addNormalizedStack(realSeatEscrow[seat], extracted.get(i));
        }
        player.closeContainer();
        playTableSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.75F, 1.20F);
        if (loanCount > 0) {
            broadcastTableMessage(Component.translatable("message.ballsports.mahjong.wager_confirmed_loan_chat",
                ParticipantNames.component(getSeatDisplayName(seat)), MahjongLoanManager.itemName(effectiveLoanItemId), loanCount).withStyle(ChatFormatting.GREEN));
        } else {
            broadcastTableMessage(Component.translatable("message.ballsports.mahjong.wager_confirmed_chat",
                ParticipantNames.component(getSeatDisplayName(seat))).withStyle(ChatFormatting.GREEN));
        }
        markDirtyAndSync(false, null);
    }

    private void handleWagerFold(ServerPlayer player) {
        int seat = findSeatOf(player.getUUID());
        if (seat < 0 || !wageringSession.needsConfirmation(seat)) {
            player.closeContainer();
            return;
        }
        player.closeContainer();
        executeSeatFold(seat, false);
    }

    private void executeSeatFold(int seat, boolean timedOut) {
        if (seat < 0 || seat >= 4 || !wageringSession.isMatchActive()) {
            return;
        }
        closeWageringScreenForSeat(seat);
        List<ItemStack> foldedReal = new ArrayList<ItemStack>(realSeatEscrow[seat]);
        realSeatEscrow[seat].clear();
        List<WageringItemEntry> foldedLoans = wageringSession.drainSeatLoanEscrow(seat);

        MahjongLoanState loanState = (this.level instanceof ServerLevel)
            ? MahjongLoanState.get(((ServerLevel) this.level).getServer())
            : null;
        if (!foldedLoans.isEmpty() && loanState != null && wageringSeatUuids[seat] != null) {
            loanState.addDebts(wageringSeatUuids[seat], foldedLoans);
            notifyRecordedDebt(seat, foldedLoans);
        }

        WageringFoldDistribution dist = wageringSession.foldSeat(seat);
        Component actorName = ParticipantNames.component(getSeatDisplayName(seat));

        if (wageringSession.getMode() == WageringMode.SOLO_VS_AI || dist.getActiveHumanCount() == 0) {
            wageringSession.clearAllLoanEscrows();
            clearAllEscrowsAndCloseScreens();
            lastWageringBanner = timedOut
                ? "超时未下注 · 押注物品已没收"
                : "弃注判负 · 押注物品已没收";
            broadcastTableMessage(Component.translatable(
                timedOut ? "message.ballsports.mahjong.wager_solo_timeout" : "message.ballsports.mahjong.wager_solo_fold",
                actorName).withStyle(ChatFormatting.RED));
            playTableSound(SoundEvents.ITEM_BREAK.value(), 0.80F, 0.85F);
            for (int s = 0; s < 4; s++) {
                wageringSeatUuids[s] = null;
            }
            resetGameAfterWageringMatchEnded();
            markDirtyAndSync(false, null);
            return;
        }

        List<StackBucket> foldedBuckets = mergeEquivalentStacks(foldedReal);
        for (Map.Entry<Integer, List<WageringItemEntry>> e : dist.getHumanPayouts().entrySet()) {
            int targetSeat = e.getKey().intValue();
            List<ItemStack> targetRealPortion = consumeMatchingRealStacks(foldedBuckets, e.getValue());
            deliverStandardAndRealPayout(targetSeat, e.getValue(), targetRealPortion,
                java.util.Collections.<WageringItemEntry>emptyList(), loanState);
        }
        if (!dist.getRolledToPot().isEmpty()) {
            List<ItemStack> remReal = consumeMatchingRealStacks(foldedBuckets, dist.getRolledToPot());
            List<ItemStack> toPot = materializeEntriesWithRealFirst(dist.getRolledToPot(), remReal);
            for (int i = 0; i < toPot.size(); i++) {
                addNormalizedStack(realSharedPot, toPot.get(i));
            }
        }

        if (dist.isMatchEnded() && dist.getForfeitWinnerSeat() >= 0) {
            int winner = dist.getForfeitWinnerSeat();
            List<ItemStack> allRemaining = drainAllRealEscrows();
            List<WageringItemEntry> winnerMatchLoans = wageringSession.drainSeatLoanEscrow(winner);
            wageringSession.clearAllLoanEscrows();
            closeAllWageringScreens();
            deliverStandardAndRealPayout(winner, dist.getForfeitWinnerPayout(), allRemaining, winnerMatchLoans, loanState);
            grantMahjongMatchWinAdvancements(winner);
            for (int s = 0; s < 4; s++) {
                wageringSeatUuids[s] = null;
            }
            Component winName = ParticipantNames.component(getSeatDisplayName(winner));
            lastWageringBanner = "对手弃注 · " + winName.getString() + " 获胜通吃";
            broadcastTableMessage(Component.translatable("message.ballsports.mahjong.wager_forfeit_win",
                actorName, winName).withStyle(ChatFormatting.GOLD));
            playTableSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.55F, 1.19F);
            playTableSound(SoundEvents.NOTE_BLOCK_HARP.value(), 0.48F, 1.50F);
            resetGameAfterWageringMatchEnded();
            markDirtyAndSync(false, null);
            return;
        }

        broadcastTableMessage(Component.translatable(
            timedOut ? "message.ballsports.mahjong.wager_mp_timeout" : "message.ballsports.mahjong.wager_mp_fold",
            actorName, dist.getActiveHumanCount(), dist.getAiCount()).withStyle(ChatFormatting.YELLOW));
        playTableSound(SoundEvents.WOOD_PLACE, 0.85F, 0.80F);
        markDirtyAndSync(false, null);
    }

    private void onRoundFinished() {
        game.clearAllAutoDiscard();
        Arrays.fill(autoDiscardDelayTicks, 0);
        clearVirtualAi();
        if (!wageringSession.isMatchActive()) {
            if (hasSeatedMaid()) {
                for (int s = 0; s < 4; s++) {
                    grantMahjongSeat(s, "maid_sparring");
                }
            }
            if (game.getResult() != null) {
                boolean spirit = game.skills() != null;
                for (GameResult.WinRecord wr : game.getResult().getWinRecords()) {
                    grantMahjongSeat(wr.getWinnerSeat(), "mahjong_win_match");
                    if (spirit) {
                        grantMahjongSeat(wr.getWinnerSeat(), "spirit_riichi_win");
                    }
                }
            }
            return;
        }
        if (game.getPhase() == GamePhase.RYUKYOKU) {
            wageringSession.onHandDraw();
            lastWageringBanner = "流局滚存 · 第" + wageringSession.getHandNumber() + "局奖池保留";
            broadcastTableMessage(Component.translatable("message.ballsports.mahjong.wager_draw_rollover").withStyle(ChatFormatting.AQUA));
            return;
        }
        if (game.getPhase() == GamePhase.AGARI) {
            boolean matchDone = wageringSession.onHandAgari();
            if (matchDone) {
                settleFinalMatch();
            } else {
                lastWageringBanner = "已完成 " + wageringSession.getCompletedAgariHands() + "/"
                    + wageringSession.getTargetHands() + " 局 · 奖池滚存下一局";
            }
        }
    }

    private void settleFinalMatch() {
        if (!wageringSession.isReadyForNaturalSettlement()) {
            abortWageringMatch();
            return;
        }
        boolean[] wasActiveHuman = new boolean[4];
        @SuppressWarnings("unchecked")
        List<ItemStack>[] seatCopy = new List[4];
        @SuppressWarnings("unchecked")
        List<WageringItemEntry>[] seatLoanCopy = new List[4];
        for (int s = 0; s < 4; s++) {
            wasActiveHuman[s] = (wageringSession.getSeatRole(s) == WageringSeatRole.HUMAN_ACTIVE);
            seatCopy[s] = new ArrayList<ItemStack>(realSeatEscrow[s]);
            realSeatEscrow[s].clear();
            seatLoanCopy[s] = wageringSession.drainSeatLoanEscrow(s);
        }
        List<ItemStack> sharedCopy = new ArrayList<ItemStack>(realSharedPot);
        realSharedPot.clear();
        benchmarkDisplayStack = ItemStack.EMPTY;

        MahjongLoanState loanState = (this.level instanceof ServerLevel)
            ? MahjongLoanState.get(((ServerLevel) this.level).getServer())
            : null;
        WageringMatchSettlement settlement = wageringSession.settleMatchIfCompleted(game.getScoresCopy());
        WageringMatchSettlement.Outcome outcome = settlement.getOutcome();

        if (outcome == WageringMatchSettlement.Outcome.ABORTED_REFUND) {
            for (int s = 0; s < 4; s++) {
                if (wasActiveHuman[s] && !seatCopy[s].isEmpty()) {
                    deliverItemsToSeat(s, seatCopy[s]);
                }
                wageringSeatUuids[s] = null;
            }
            lastWageringBanner = "对局已强制结束 · 已原样退还真实下注";
            broadcastTableMessage(Component.translatable("message.ballsports.mahjong.wager_force_ended_refund").withStyle(ChatFormatting.YELLOW));
            playTableSound(SoundEvents.WOOD_PLACE, 0.80F, 0.95F);
            return;
        }

        if (outcome == WageringMatchSettlement.Outcome.SOLO_WIN_DOUBLE
            || outcome == WageringMatchSettlement.Outcome.MULTIPLAYER_WIN_ALL) {
            int winner = settlement.getWinnerSeat();
            grantMahjongMatchWinAdvancements(winner);
            for (int s = 0; s < 4; s++) {
                if (s != winner && !seatLoanCopy[s].isEmpty() && loanState != null && wageringSeatUuids[s] != null) {
                    loanState.addDebts(wageringSeatUuids[s], seatLoanCopy[s]);
                    notifyRecordedDebt(s, seatLoanCopy[s]);
                }
            }
            List<ItemStack> combinedReal = new ArrayList<ItemStack>();
            for (int s = 0; s < 4; s++) {
                combinedReal.addAll(seatCopy[s]);
            }
            combinedReal.addAll(sharedCopy);

            List<ItemStack> finalPayouts = new ArrayList<ItemStack>();
            List<StackBucket> nonStandardBuckets = new ArrayList<StackBucket>();
            List<StackBucket> standardRealBuckets = new ArrayList<StackBucket>();
            List<StackBucket> mergedReal = mergeEquivalentStacks(combinedReal);
            int soloFactor = (outcome == WageringMatchSettlement.Outcome.SOLO_WIN_DOUBLE) ? 2 : 1;
            for (int i = 0; i < mergedReal.size(); i++) {
                StackBucket b = mergedReal.get(i);
                if (MahjongLoanManager.isStackEligibleForLoanTemplate(b.template)) {
                    int scaledCnt = WageringLoanLedger.saturatedMultiply(b.totalCount, soloFactor);
                    standardRealBuckets.add(new StackBucket(b.template, scaledCnt));
                } else {
                    int scaledCnt = WageringLoanLedger.saturatedMultiply(b.totalCount, soloFactor);
                    nonStandardBuckets.add(new StackBucket(b.template, scaledCnt));
                }
            }
            for (int i = 0; i < nonStandardBuckets.size(); i++) {
                StackBucket b = nonStandardBuckets.get(i);
                appendSplitCount(finalPayouts, b.template, b.totalCount);
            }

            List<WageringItemEntry> grossWinnerEntries = settlement.getPayoutsBySeat().get(Integer.valueOf(winner));
            List<WageringItemEntry> standardGross = filterOutNonStandardGross(grossWinnerEntries, nonStandardBuckets);
            List<ItemStack> materializedReal = new ArrayList<ItemStack>();
            for (int i = 0; i < standardRealBuckets.size(); i++) {
                StackBucket b = standardRealBuckets.get(i);
                appendSplitCount(materializedReal, b.template, b.totalCount);
            }
            if (loanState != null && wageringSeatUuids[winner] != null) {
                WageringLoanLedger.WinOffsetResult offset = loanState.settleWinnerAndOffsetDebts(
                    wageringSeatUuids[winner], standardGross, seatLoanCopy[winner]);
                finalPayouts.addAll(materializeEntriesWithRealFirst(offset.getNetPayouts(), materializedReal));
                notifyWinLoanOffset(winner, offset);
            } else {
                finalPayouts.addAll(materializeEntriesWithRealFirst(standardGross, materializedReal));
            }
            deliverItemsToSeat(winner, finalPayouts);
            Component winName = ParticipantNames.component(getSeatDisplayName(winner));
            if (outcome == WageringMatchSettlement.Outcome.SOLO_WIN_DOUBLE) {
                lastWageringBanner = "大局完结 · " + winName.getString() + " 双倍(2x)领奖！";
                broadcastTableMessage(Component.translatable("message.ballsports.mahjong.wager_solo_win", winName).withStyle(ChatFormatting.GOLD));
                playTableSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.58F, 1.26F);
                playTableSound(SoundEvents.NOTE_BLOCK_HARP.value(), 0.50F, 1.59F);
            } else {
                lastWageringBanner = "大局完结 · " + winName.getString() + " 胜者通吃全部奖池！";
                broadcastTableMessage(Component.translatable("message.ballsports.mahjong.wager_mp_win", winName).withStyle(ChatFormatting.GOLD));
                playTableSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.56F, 1.19F);
                playTableSound(SoundEvents.NOTE_BLOCK_HARP.value(), 0.48F, 1.50F);
            }
        } else if (outcome == WageringMatchSettlement.Outcome.TIE_REFUND) {
            int activeHumanCount = 0;
            int aiCount = 0;
            @SuppressWarnings("unchecked")
            List<ItemStack>[] refundLists = new List[4];
            for (int s = 0; s < 4; s++) {
                refundLists[s] = new ArrayList<ItemStack>();
                if (wasActiveHuman[s]) {
                    activeHumanCount++;
                    refundLists[s].addAll(seatCopy[s]);
                } else if (wageringSeatUuids[s] == null) {
                    aiCount++;
                }
            }
            int n = Math.max(1, activeHumanCount + aiCount);
            if (!sharedCopy.isEmpty() && activeHumanCount > 0) {
                List<StackBucket> mergedShared = mergeEquivalentStacks(sharedCopy);
                for (int i = 0; i < mergedShared.size(); i++) {
                    StackBucket b = mergedShared.get(i);
                    int per = b.totalCount / n;
                    if (per > 0) {
                        for (int s = 0; s < 4; s++) {
                            if (wasActiveHuman[s]) {
                                appendSplitCount(refundLists[s], b.template, per);
                            }
                        }
                    }
                }
            }
            for (int s = 0; s < 4; s++) {
                if (!refundLists[s].isEmpty()) {
                    deliverItemsToSeat(s, refundLists[s]);
                }
            }
            lastWageringBanner = "绝对平分 · 下注物品已原路退回";
            broadcastTableMessage(Component.translatable("message.ballsports.mahjong.wager_tie_refund").withStyle(ChatFormatting.AQUA));
            playTableSound(SoundEvents.PLAYER_LEVELUP, 0.80F, 1.0F);
        } else {
            for (int s = 0; s < 4; s++) {
                if (!seatLoanCopy[s].isEmpty() && loanState != null && wageringSeatUuids[s] != null) {
                    loanState.addDebts(wageringSeatUuids[s], seatLoanCopy[s]);
                    notifyRecordedDebt(s, seatLoanCopy[s]);
                }
            }
            lastWageringBanner = "大局完结 · AI 获胜，奖池物品已没收";
            broadcastTableMessage(Component.translatable("message.ballsports.mahjong.wager_ai_win_confiscated").withStyle(ChatFormatting.RED));
            playTableSound(SoundEvents.ITEM_BREAK.value(), 0.80F, 0.85F);
        }
        for (int s = 0; s < 4; s++) {
            wageringSeatUuids[s] = null;
        }
    }

    private ServerPlayer advPlayer(int seat) {
        if (seat < 0 || seat >= 4 || !(this.level instanceof ServerLevel)) {
            return null;
        }
        UUID id = wageringSeatUuids[seat] != null
                ? wageringSeatUuids[seat]
                : (seatIsHuman[seat] ? seatOccupants[seat] : null);
        if (id == null) {
            return null;
        }
        ServerLevel sw = (ServerLevel) this.level;
        return sw.getServer() == null ? null : sw.getServer().getPlayerList().getPlayer(id);
    }

    private void grantMahjongSeat(int seat, String advId) {
        ServerPlayer player = advPlayer(seat);
        if (player != null) {
            io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(player, advId);
        }
    }

    private boolean hasSeatedMaid() {
        if (!MahjongMaidBridge.isMaidSupportAvailable()) {
            return false;
        }
        for (int s = 0; s < 4; s++) {
            if (findSeatedNonHumanEntity(s) != null) {
                return true;
            }
        }
        return false;
    }

    private void grantMahjongMatchWinAdvancements(int winnerSeat) {
        grantMahjongSeat(winnerSeat, "mahjong_win_match");
        if (game.skills() != null) {
            grantMahjongSeat(winnerSeat, "spirit_riichi_win");
        }
        if (hasSeatedMaid()) {
            for (int s = 0; s < 4; s++) {
                grantMahjongSeat(s, "maid_sparring");
            }
        }
    }

    private void resetGameAfterWageringMatchEnded() {
        dealerSeat = 0;
        prevalentWind = 27;
        honba = 0;
        plannedAiDiscard = null;
        plannedAiSeat = -1;
        preLiftTriggeredForTurn = false;
        aiThinkCooldown = 0;
        idleWaitTicks = 0;
        for (int i = 0; i < 4; i++) {
            riichiDiscardIndices[i] = -1;
            hoveredHandIndices[i] = -1;
            autoDiscardDelayTicks[i] = 0;
            seatTenpai[i] = false;
            seatWaitHash[i] = 0;
            privateNoticeKind[i] = MahjongClientView.NOTICE_NONE;
        }
        publicNoticeKind = MahjongClientView.NOTICE_NONE;
        publicNoticeSeat = -1;
        animState = TableAnimState.IDLE;
        animElapsedTicks = 0;
        animDurationTicks = 1;
        actionEventSeq++;
        lastEventTypeOrdinal = -1;
        clearVirtualAi();
        rebuildGame();
    }

    private void abortWageringMatch() {
        closeAllWageringScreens();
        boolean[] activeHuman = new boolean[4];
        @SuppressWarnings("unchecked")
        List<ItemStack>[] realCopy = new List[4];
        for (int s = 0; s < 4; s++) {
            activeHuman[s] = (wageringSession.getSeatRole(s) == WageringSeatRole.HUMAN_ACTIVE);
            realCopy[s] = new ArrayList<ItemStack>(realSeatEscrow[s]);
            realSeatEscrow[s].clear();
        }
        realSharedPot.clear();
        benchmarkDisplayStack = ItemStack.EMPTY;
        wageringSession.abortMatch();

        for (int s = 0; s < 4; s++) {
            if (activeHuman[s] && !realCopy[s].isEmpty()) {
                deliverItemsToSeat(s, realCopy[s]);
            }
            wageringSeatUuids[s] = null;
        }
        lastWageringBanner = "对局已强制结束 · 已原样退还真实下注";
        broadcastTableMessage(Component.translatable("message.ballsports.mahjong.wager_force_ended_refund").withStyle(ChatFormatting.YELLOW));
        playTableSound(SoundEvents.WOOD_PLACE, 0.80F, 0.95F);
        markDirtyAndSync(false, null);
    }

    public void dropWageringPotOnBreak() {
        if (this.level == null || this.level.isClientSide()) {
            return;
        }
        closeAllWageringScreens();
        List<ItemStack> toDrop = drainAllRealEscrows();
        wageringSession.abortMatch();
        for (int s = 0; s < 4; s++) {
            wageringSeatUuids[s] = null;
        }
        lastWageringBanner = "";
        for (int i = 0; i < toDrop.size(); i++) {
            ItemStack st = toDrop.get(i);
            if (!st.isEmpty()) {
                Block.popResource(this.level, this.worldPosition, st);
            }
        }
    }

    private List<ItemStack> drainAllRealEscrows() {
        List<ItemStack> out = new ArrayList<ItemStack>();
        for (int s = 0; s < 4; s++) {
            out.addAll(realSeatEscrow[s]);
            realSeatEscrow[s].clear();
        }
        out.addAll(realSharedPot);
        realSharedPot.clear();
        benchmarkDisplayStack = ItemStack.EMPTY;
        return out;
    }

    private void clearAllEscrowsAndCloseScreens() {
        closeAllWageringScreens();
        for (int s = 0; s < 4; s++) {
            realSeatEscrow[s].clear();
        }
        realSharedPot.clear();
        benchmarkDisplayStack = ItemStack.EMPTY;
    }

    private void closeWageringScreenForSeat(int seat) {
        if (!(this.level instanceof ServerLevel) || seat < 0 || seat >= 4) {
            return;
        }
        UUID uuid = seatOccupants[seat] != null ? seatOccupants[seat] : wageringSeatUuids[seat];
        if (uuid == null) {
            return;
        }
        ServerPlayer sp = ((ServerLevel) this.level).getServer().getPlayerList().getPlayer(uuid);
        if (sp != null && sp.containerMenu instanceof MahjongWageringScreenHandler) {
            MahjongWageringScreenHandler h = (MahjongWageringScreenHandler) sp.containerMenu;
            if (this.worldPosition.equals(h.getTablePos())) {
                sp.closeContainer();
            }
        }
    }

    private void closeAllWageringScreens() {
        if (!(this.level instanceof ServerLevel)) {
            return;
        }
        ServerLevel sw = (ServerLevel) this.level;
        for (ServerPlayer sp : sw.players()) {
            if (sp.containerMenu instanceof MahjongWageringScreenHandler) {
                MahjongWageringScreenHandler h = (MahjongWageringScreenHandler) sp.containerMenu;
                if (this.worldPosition.equals(h.getTablePos())) {
                    sp.closeContainer();
                }
            }
        }
    }

    private void sendValidationError(ServerPlayer player, WageringValidationResult check) {
        if (check.getExpectedCount() > 0 && !check.getExpectedItemId().isEmpty()) {
            Component itemName = MahjongLoanManager.itemName(check.getExpectedItemId());
            player.sendSystemMessage(Component.translatable(check.getErrorKey(), itemName, check.getExpectedCount()).withStyle(ChatFormatting.RED));
        } else {
            player.sendSystemMessage(Component.translatable(check.getErrorKey()).withStyle(ChatFormatting.RED));
        }
    }

    private void broadcastTableMessage(Component msg) {
        if (!(this.level instanceof ServerLevel)) {
            return;
        }
        ServerLevel sw = (ServerLevel) this.level;
        double cx = this.worldPosition.getX() + 0.5D;
        double cz = this.worldPosition.getZ() + 0.5D;
        for (ServerPlayer sp : sw.players()) {
            if (findSeatOf(sp.getUUID()) >= 0 || sp.distanceToSqr(cx, this.worldPosition.getY() + 0.5D, cz) <= 576.0D) {
                sp.sendSystemMessage(msg);
            }
        }
    }

    private static void appendSplitCount(List<ItemStack> target, ItemStack template, int count) {
        if (target == null || template == null || template.isEmpty() || count <= 0) {
            return;
        }
        int rem = Math.min(count, WageringLoanLedger.MAX_SAFE_COUNT);
        int maxStack = Math.max(1, template.getMaxStackSize());
        int guardChunks = Math.max(256, target.size() + 256);
        while (rem > 0 && target.size() < guardChunks) {
            int take = Math.min(rem, maxStack);
            target.add(template.copyWithCount(take));
            rem -= take;
        }
        if (rem > 0) {
            // Preserve huge standard counts on one virtual stack template for streaming delivery
            ItemStack tail = template.copyWithCount(rem);
            target.add(tail);
        }
    }

    private void deliverStandardAndRealPayout(int seat,
                                              List<WageringItemEntry> grossEntries,
                                              List<ItemStack> realStacks,
                                              List<WageringItemEntry> matchLoans,
                                              MahjongLoanState loanState) {
        UUID uuid = (seat >= 0 && seat < 4)
            ? (wageringSeatUuids[seat] != null ? wageringSeatUuids[seat] : seatOccupants[seat])
            : null;
        if (loanState != null && uuid != null) {
            WageringLoanLedger.WinOffsetResult offset = loanState.settleWinnerAndOffsetDebts(
                uuid, grossEntries, matchLoans);
            List<ItemStack> netStacks = materializeEntriesWithRealFirst(offset.getNetPayouts(), realStacks);
            notifyWinLoanOffset(seat, offset);
            deliverItemsToSeat(seat, netStacks);
        } else {
            deliverItemsToSeat(seat, materializeEntriesWithRealFirst(grossEntries, realStacks));
        }
    }

    private void notifyWinLoanOffset(int seat, WageringLoanLedger.WinOffsetResult offset) {
        if (offset == null || (!offset.hasAnyOffset() && offset.getUnpaidMatchLoans().isEmpty())) {
            return;
        }
        if (!(this.level instanceof ServerLevel) || seat < 0 || seat >= 4) {
            return;
        }
        UUID uuid = wageringSeatUuids[seat] != null ? wageringSeatUuids[seat] : seatOccupants[seat];
        ServerPlayer sp = uuid != null ? ((ServerLevel) this.level).getServer().getPlayerList().getPlayer(uuid) : null;
        if (sp == null) {
            return;
        }
        List<WageringItemEntry> totalOffset = new ArrayList<WageringItemEntry>();
        totalOffset.addAll(offset.getOffsetMatchLoans());
        totalOffset.addAll(offset.getOffsetPriorDebts());
        List<WageringItemEntry> mergedOffset = WageringItemEntry.mergeByItemId(totalOffset);
        if (!mergedOffset.isEmpty()) {
            sp.sendSystemMessage(Component.translatable("message.ballsports.mahjong.loan_win_offset",
                formatEntryListSummary(mergedOffset)).withStyle(ChatFormatting.AQUA));
        }
        if (!offset.getUnpaidMatchLoans().isEmpty()) {
            sp.sendSystemMessage(Component.translatable("message.ballsports.mahjong.loan_recorded_debt",
                formatEntryListSummary(offset.getUnpaidMatchLoans())).withStyle(ChatFormatting.YELLOW));
        }
    }

    private void notifyRecordedDebt(int seat, List<WageringItemEntry> addedDebts) {
        if (addedDebts == null || addedDebts.isEmpty() || !(this.level instanceof ServerLevel) || seat < 0 || seat >= 4) {
            return;
        }
        UUID uuid = wageringSeatUuids[seat] != null ? wageringSeatUuids[seat] : seatOccupants[seat];
        ServerPlayer sp = uuid != null ? ((ServerLevel) this.level).getServer().getPlayerList().getPlayer(uuid) : null;
        if (sp != null) {
            sp.sendSystemMessage(Component.translatable("message.ballsports.mahjong.loan_recorded_debt",
                formatEntryListSummary(addedDebts)).withStyle(ChatFormatting.YELLOW));
        }
    }

    private static Component formatEntryListSummary(List<WageringItemEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return Component.empty();
        }
        MutableComponent summary = Component.empty();
        for (int i = 0; i < entries.size(); i++) {
            WageringItemEntry e = entries.get(i);
            if (i > 0) summary.append(", ");
            summary.append(MahjongLoanManager.itemName(e.getItemId())).append(" ×" + e.getCount());
        }
        return summary;
    }

    private static List<WageringItemEntry> filterOutNonStandardGross(List<WageringItemEntry> gross,
                                                                     List<StackBucket> nonStandardBuckets) {
        if (gross == null || gross.isEmpty() || nonStandardBuckets == null || nonStandardBuckets.isEmpty()) {
            return gross == null ? java.util.Collections.<WageringItemEntry>emptyList() : gross;
        }
        Map<String, Integer> nonStdCounts = new HashMap<String, Integer>();
        for (int i = 0; i < nonStandardBuckets.size(); i++) {
            StackBucket b = nonStandardBuckets.get(i);
            String id = BuiltInRegistries.ITEM.getKey(b.template.getItem()).toString();
            Integer prev = nonStdCounts.get(id);
            nonStdCounts.put(id, Integer.valueOf(WageringLoanLedger.saturatedAdd(prev == null ? 0 : prev.intValue(), b.totalCount)));
        }
        List<WageringItemEntry> out = new ArrayList<WageringItemEntry>();
        for (int i = 0; i < gross.size(); i++) {
            WageringItemEntry e = gross.get(i);
            Integer deduct = nonStdCounts.get(e.getItemId());
            int rem = e.getCount();
            if (deduct != null && deduct.intValue() > 0) {
                int take = Math.min(rem, deduct.intValue());
                rem -= take;
                nonStdCounts.put(e.getItemId(), Integer.valueOf(deduct.intValue() - take));
            }
            if (rem > 0) {
                out.add(e.withCount(rem));
            }
        }
        return out;
    }

    private static List<ItemStack> consumeMatchingRealStacks(List<StackBucket> sourceBuckets,
                                                             List<WageringItemEntry> targetEntries) {
        List<ItemStack> consumed = new ArrayList<ItemStack>();
        if (sourceBuckets == null || sourceBuckets.isEmpty() || targetEntries == null || targetEntries.isEmpty()) {
            return consumed;
        }
        for (int i = 0; i < targetEntries.size(); i++) {
            WageringItemEntry req = targetEntries.get(i);
            int rem = req.getCount();
            for (int b = 0; b < sourceBuckets.size() && rem > 0; b++) {
                StackBucket bucket = sourceBuckets.get(b);
                if (bucket.totalCount <= 0) {
                    continue;
                }
                String bId = BuiltInRegistries.ITEM.getKey(bucket.template.getItem()).toString();
                if (!req.getItemId().equals(bId)) {
                    continue;
                }
                int take = Math.min(rem, bucket.totalCount);
                bucket.totalCount -= take;
                rem -= take;
                consumed.add(bucket.template.copyWithCount(take));
            }
        }
        return consumed;
    }

    private static List<ItemStack> materializeEntriesWithRealFirst(List<WageringItemEntry> entries,
                                                                   List<ItemStack> realStacks) {
        List<ItemStack> out = new ArrayList<ItemStack>();
        if (entries == null || entries.isEmpty()) {
            return out;
        }
        List<StackBucket> realBuckets = mergeEquivalentStacks(realStacks);
        for (int i = 0; i < entries.size(); i++) {
            WageringItemEntry e = entries.get(i);
            int rem = e.getCount();
            for (int b = 0; b < realBuckets.size() && rem > 0; b++) {
                StackBucket bucket = realBuckets.get(b);
                if (bucket.totalCount <= 0) {
                    continue;
                }
                String bId = BuiltInRegistries.ITEM.getKey(bucket.template.getItem()).toString();
                if (!e.getItemId().equals(bId)) {
                    continue;
                }
                int take = Math.min(rem, bucket.totalCount);
                bucket.totalCount -= take;
                rem -= take;
                out.add(bucket.template.copyWithCount(take));
            }
            if (rem > 0) {
                ItemStack std = resolveStandardStack(e.getItemId(), rem);
                if (!std.isEmpty()) {
                    out.add(std);
                }
            }
        }
        return out;
    }

    private static ItemStack resolveStandardStack(String itemId, int count) {
        if (itemId == null || itemId.isEmpty() || count <= 0) {
            return ItemStack.EMPTY;
        }
        net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.tryParse(itemId);
        if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
            return new ItemStack(BuiltInRegistries.ITEM.getValue(id), count);
        }
        return ItemStack.EMPTY;
    }

    private void deliverItemsToSeat(int seat, List<ItemStack> stacks) {
        if (stacks == null || stacks.isEmpty() || this.level == null || this.level.isClientSide()) {
            return;
        }
        UUID uuid = (seat >= 0 && seat < 4)
            ? (wageringSeatUuids[seat] != null ? wageringSeatUuids[seat] : seatOccupants[seat])
            : null;
        ServerPlayer sp = (uuid != null && this.level instanceof ServerLevel)
            ? ((ServerLevel) this.level).getServer().getPlayerList().getPlayer(uuid)
            : null;
        giveOrDropItems(this.level, sp, stacks, this.worldPosition, uuid);
    }

    /**
     * Safely delivers wagering rewards or refunds using streaming inventory insertion and capped immediate
     * ground drops (enqueuing huge standard overflows into {@link MahjongLoanState} to avoid entity spam).
     */
    public static void giveOrDropItems(Level world,
                                       ServerPlayer player,
                                       List<ItemStack> stacks,
                                       BlockPos fallbackTablePos) {
        giveOrDropItems(world, player, stacks, fallbackTablePos, player == null ? null : player.getUUID());
    }

    private static void giveOrDropItems(Level world, ServerPlayer player, List<ItemStack> stacks,
                                        BlockPos fallbackTablePos, UUID owner) {
        if (stacks == null || stacks.isEmpty()) {
            return;
        }
        List<StackBucket> buckets = mergeEquivalentStacks(stacks);
        if (buckets.isEmpty()) {
            return;
        }

        if (WagerItems.canReceive(player)) {
            boolean overflowDropped = false;
            boolean batchedOverflow = false;
            for (int i = 0; i < buckets.size(); i++) {
                StackBucket bucket = buckets.get(i);
                int maxStack = Math.max(1, bucket.template.getMaxStackSize());
                while (bucket.totalCount > 0) {
                    int take = Math.min(bucket.totalCount, maxStack);
                    ItemStack chunk = bucket.template.copyWithCount(take);
                    int before = chunk.getCount();
                    WagerItems.insert(player.getInventory(), chunk);
                    int inserted = before - chunk.getCount();
                    bucket.totalCount -= inserted;
                    if (!chunk.isEmpty()) {
                        break;
                    }
                }
            }
            int immediateDropsLeft = 32;
            for (int i = 0; i < buckets.size(); i++) {
                StackBucket bucket = buckets.get(i);
                int maxStack = Math.max(1, bucket.template.getMaxStackSize());
                while (bucket.totalCount > 0 && immediateDropsLeft > 0) {
                    int take = Math.min(bucket.totalCount, maxStack);
                    WagerItems.dropOverflow(player, bucket.template.copyWithCount(take));
                    bucket.totalCount -= take;
                    immediateDropsLeft--;
                    overflowDropped = true;
                }
                if (bucket.totalCount > 0) {
                    if (world instanceof ServerLevel && MahjongLoanManager.isStackEligibleForLoanTemplate(bucket.template)) {
                        String itemId = BuiltInRegistries.ITEM.getKey(bucket.template.getItem()).toString();
                        MahjongLoanState.get(((ServerLevel) world).getServer())
                            .addPendingDelivery(player.getUUID(), itemId, bucket.totalCount);
                        bucket.totalCount = 0;
                        batchedOverflow = true;
                    } else {
                        while (bucket.totalCount > 0) {
                            int take = Math.min(bucket.totalCount, maxStack);
                            WagerItems.dropOverflow(player, bucket.template.copyWithCount(take));
                            bucket.totalCount -= take;
                            overflowDropped = true;
                        }
                    }
                }
            }
            if (overflowDropped) {
                player.sendSystemMessage(Component.translatable("message.ballsports.mahjong.wager_inventory_overflow").withStyle(ChatFormatting.YELLOW));
            }
            if (batchedOverflow) {
                player.sendSystemMessage(Component.translatable("message.ballsports.mahjong.wager_overflow_batched").withStyle(ChatFormatting.AQUA));
            }
            return;
        }

        if (owner != null && world instanceof ServerLevel) {
            MahjongLoanState loanState = MahjongLoanState.get(((ServerLevel) world).getServer());
            for (StackBucket bucket : buckets) {
                if (MahjongLoanManager.isStackEligibleForLoanTemplate(bucket.template)) {
                    String itemId = BuiltInRegistries.ITEM.getKey(bucket.template.getItem()).toString();
                    loanState.addPendingDelivery(owner, itemId, bucket.totalCount);
                } else {
                    // An ID-only delivery cannot preserve equipment, names or container contents.
                    WagerItems.deliver(world, fallbackTablePos, bucket.template,
                        java.util.Collections.singletonMap(owner, bucket.totalCount));
                }
            }
            return;
        }
        if (world != null && !world.isClientSide()) {
            BlockPos dropPos = (fallbackTablePos != null ? fallbackTablePos : BlockPos.ZERO).above();
            int dropsLeft = 64;
            for (int i = 0; i < buckets.size() && dropsLeft > 0; i++) {
                StackBucket bucket = buckets.get(i);
                int maxStack = Math.max(1, bucket.template.getMaxStackSize());
                while (bucket.totalCount > 0 && dropsLeft > 0) {
                    int take = Math.min(bucket.totalCount, maxStack);
                    Block.popResource(world, dropPos, bucket.template.copyWithCount(take));
                    bucket.totalCount -= take;
                    dropsLeft--;
                }
            }
        }
    }

    private static List<WageringItemEntry> toWageringEntries(List<ItemStack> stacks) {
        List<WageringItemEntry> list = new ArrayList<WageringItemEntry>();
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack st = stacks.get(i);
            if (!st.isEmpty()) {
                String id = BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
                list.add(new WageringItemEntry(id, st.getCount()));
            }
        }
        return list;
    }

    private static List<StackBucket> mergeEquivalentStacks(List<ItemStack> source) {
        List<StackBucket> buckets = new ArrayList<StackBucket>();
        for (int i = 0; i < source.size(); i++) {
            ItemStack st = source.get(i);
            if (st == null || st.isEmpty()) {
                continue;
            }
            StackBucket found = null;
            for (int b = 0; b < buckets.size(); b++) {
                if (ItemStack.isSameItemSameComponents(buckets.get(b).template, st)) {
                    found = buckets.get(b);
                    break;
                }
            }
            if (found != null) {
                found.totalCount = WageringLoanLedger.saturatedAdd(found.totalCount, st.getCount());
            } else {
                buckets.add(new StackBucket(st.copyWithCount(1), Math.min(st.getCount(), WageringLoanLedger.MAX_SAFE_COUNT)));
            }
        }
        return buckets;
    }

    private static void addNormalizedStack(List<ItemStack> target, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        addNormalizedCount(target, stack, stack.getCount());
    }

    private static void addNormalizedCount(List<ItemStack> target, ItemStack template, int count) {
        if (template == null || template.isEmpty() || count <= 0) {
            return;
        }
        int maxStack = Math.max(1, template.getMaxStackSize());
        int rem = count;
        for (int i = 0; i < target.size() && rem > 0; i++) {
            ItemStack existing = target.get(i);
            if (ItemStack.isSameItemSameComponents(existing, template) && existing.getCount() < maxStack) {
                int space = maxStack - existing.getCount();
                int add = Math.min(space, rem);
                existing.grow(add);
                rem -= add;
            }
        }
        while (rem > 0) {
            int take = Math.min(rem, maxStack);
            target.add(template.copyWithCount(take));
            rem -= take;
        }
    }

    private void writeWageringNbt(CompoundTag nbt, HolderLookup.Provider registryLookup) {
        if (!wageringSession.isMatchActive()) {
            return;
        }
        CompoundTag ws = new CompoundTag();
        ws.putBoolean("Active", wageringSession.isMatchActive());
        ws.putInt("Mode", wageringSession.getMode().ordinal());
        ws.putInt("HandNum", wageringSession.getHandNumber());
        ws.putInt("AgariHands", wageringSession.getCompletedAgariHands());
        ws.putInt("DrawRoll", wageringSession.getDrawRolloverCount());
        ws.putInt("TargetHands", wageringSession.getTargetHands());
        ws.putBoolean("WinActive", wageringSession.isWindowActive());
        ws.putInt("WinTicks", wageringSession.getWindowTicksRemaining());
        ws.putString("BenchId", wageringSession.getBenchmarkItemId());
        ws.putInt("BenchCnt", wageringSession.getBenchmarkCount());
        ws.putString("Banner", lastWageringBanner);
        if (!benchmarkDisplayStack.isEmpty()) {
            ws.store("BenchStack", ItemStack.OPTIONAL_CODEC, registryLookup.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), benchmarkDisplayStack.copyWithCount(1));
        }
        int[] scores = game.getScoresCopy();
        ws.putIntArray("MatchScores", scores);
        if (game.skills() != null) ws.putInt("SpiritPot", game.getPot());
        for (int s = 0; s < 4; s++) {
            ws.putInt("Role" + s, wageringSession.getSeatRole(s).ordinal());
            ws.putBoolean("Conf" + s, wageringSession.isSeatConfirmed(s));
            if (wageringSeatUuids[s] != null) {
                ws.store("Uuid" + s, UUIDUtil.CODEC, wageringSeatUuids[s]);
            }
            ws.put("Escrow" + s, writeStackListNbt(realSeatEscrow[s], registryLookup));
            ws.put("SeatLoans" + s, writeLoanEntryListNbt(wageringSession.getSeatLoanEscrow(s)));
        }
        ws.put("SharedPot", writeStackListNbt(realSharedPot, registryLookup));
        nbt.put("WageringState", ws);
    }

    private void readWageringNbt(CompoundTag nbt, HolderLookup.Provider registryLookup) {
        wageringSession.reset();
        for (int s = 0; s < 4; s++) {
            realSeatEscrow[s].clear();
            wageringSeatUuids[s] = null;
        }
        realSharedPot.clear();
        benchmarkDisplayStack = ItemStack.EMPTY;
        lastWageringBanner = "";

        if (!nbt.getCompound("WageringState").isPresent()) {
            return;
        }
        CompoundTag ws = nbt.getCompoundOrEmpty("WageringState");
        if (!ws.getBooleanOr("Active", false)) {
            return;
        }
        WageringMode mode = WageringMode.fromOrdinal(ws.getIntOr("Mode", 0));
        int handNum = ws.getIntOr("HandNum", 0);
        int agariHands = ws.getIntOr("AgariHands", 0);
        int drawRoll = ws.getIntOr("DrawRoll", 0);
        int targetHands = ws.contains("TargetHands") ? ws.getIntOr("TargetHands", 0) : MahjongWageringSession.DEFAULT_TARGET_HANDS;
        boolean winActive = ws.getBooleanOr("WinActive", false);
        int winTicks = ws.getIntOr("WinTicks", 0);
        String benchId = ws.getStringOr("BenchId", "");
        int benchCnt = ws.getIntOr("BenchCnt", 0);
        lastWageringBanner = ws.getStringOr("Banner", "");
        if (ws.getCompound("BenchStack").isPresent()) {
            benchmarkDisplayStack = ws.read("BenchStack", ItemStack.OPTIONAL_CODEC, registryLookup.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE)).orElse(ItemStack.EMPTY);
        }
        if (ws.getIntArray("MatchScores").isPresent()) {
            game.setScoresForRestore(ws.getIntArray("MatchScores").orElseGet(() -> new int[0]));
            if (game.skills() != null) game.addToPot(ws.getIntOr("SpiritPot", 0));
        }

        WageringSeatRole[] roles = new WageringSeatRole[4];
        boolean[] conf = new boolean[4];
        @SuppressWarnings("unchecked")
        List<WageringItemEntry>[] escrows = new List[4];
        @SuppressWarnings("unchecked")
        List<WageringItemEntry>[] seatLoans = new List[4];
        for (int s = 0; s < 4; s++) {
            roles[s] = WageringSeatRole.fromOrdinal(ws.getIntOr("Role" + s, 0));
            conf[s] = ws.getBooleanOr("Conf" + s, false);
            if (ws.read("Uuid" + s, UUIDUtil.CODEC).isPresent()) {
                wageringSeatUuids[s] = ws.read("Uuid" + s, UUIDUtil.CODEC).orElse(null);
            }
            readStackListNbt(ws.getListOrEmpty("Escrow" + s), realSeatEscrow[s], registryLookup);
            seatLoans[s] = readLoanEntryListNbt(ws.getListOrEmpty("SeatLoans" + s));
            List<WageringItemEntry> combinedEntries = new ArrayList<WageringItemEntry>(toWageringEntries(realSeatEscrow[s]));
            combinedEntries.addAll(seatLoans[s]);
            escrows[s] = WageringItemEntry.mergeByItemId(combinedEntries);
        }
        readStackListNbt(ws.getListOrEmpty("SharedPot"), realSharedPot, registryLookup);
        List<WageringItemEntry> sharedEntries = toWageringEntries(realSharedPot);

        wageringSession.restoreState(
            true, mode, handNum, agariHands, drawRoll, targetHands,
            winActive, winTicks, benchId, benchCnt,
            roles, conf, escrows, seatLoans, sharedEntries
        );
    }

    private static ListTag writeLoanEntryListNbt(List<WageringItemEntry> entries) {
        ListTag list = new ListTag();
        if (entries == null) {
            return list;
        }
        for (int i = 0; i < entries.size(); i++) {
            WageringItemEntry e = entries.get(i);
            CompoundTag c = new CompoundTag();
            c.putString("Item", e.getItemId());
            c.putInt("Count", e.getCount());
            list.add(c);
        }
        return list;
    }

    private static List<WageringItemEntry> readLoanEntryListNbt(ListTag list) {
        if (list == null || list.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        List<WageringItemEntry> out = new ArrayList<WageringItemEntry>(list.size());
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompoundOrEmpty(i);
            String item = c.getStringOr("Item", "");
            int cnt = c.getIntOr("Count", 0);
            if (!item.isEmpty() && cnt > 0) {
                out.add(new WageringItemEntry(item, Math.min(cnt, WageringLoanLedger.MAX_SAFE_COUNT)));
            }
        }
        return WageringItemEntry.mergeByItemId(out);
    }

    private static ListTag writeStackListNbt(List<ItemStack> stacks, HolderLookup.Provider registryLookup) {
        ListTag list = new ListTag();
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack st = stacks.get(i);
            if (st == null || st.isEmpty()) {
                continue;
            }
            CompoundTag entry = new CompoundTag();
            entry.store("Item", ItemStack.OPTIONAL_CODEC, registryLookup.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), st.copyWithCount(1));
            entry.putInt("Count", st.getCount());
            list.add(entry);
        }
        return list;
    }

    private static void readStackListNbt(ListTag list, List<ItemStack> target, HolderLookup.Provider registryLookup) {
        target.clear();
        if (list == null) {
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompoundOrEmpty(i);
            ItemStack base = entry.read("Item", ItemStack.OPTIONAL_CODEC, registryLookup.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE)).orElse(ItemStack.EMPTY);
            if (!base.isEmpty()) {
                int cnt = Math.max(1, entry.getIntOr("Count", 0));
                addNormalizedCount(target, base, cnt);
            }
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        dropWageringPotOnBreak();
        dismountAllSeats(true);
        super.preRemoveSideEffects(pos, state);
    }
}
