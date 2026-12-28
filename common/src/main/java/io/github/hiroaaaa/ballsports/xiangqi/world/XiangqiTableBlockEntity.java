package io.github.hiroaaaa.ballsports.xiangqi.world;

import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.core.match.ParticipantNames;
import io.github.hiroaaaa.ballsports.core.util.GameData;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.core.UUIDUtil;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.SeatSpace;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.util.TableSeatPicker;
import io.github.hiroaaaa.ballsports.core.util.WagerItems;
import io.github.hiroaaaa.ballsports.xiangqi.ai.XiangqiAi;
import io.github.hiroaaaa.ballsports.xiangqi.ai.XiangqiSearch;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiMoveEvent;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPieceType;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiRules;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSelectionHelper;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoice;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoiceRouter;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoiceSubtitle;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeats.UndoReply;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

/**
 * Authoritative 2-seat Xiangqi table BlockEntity managing seats, host transfer,
 * anti-duplication item escrow, 5-tier AI moves, physical sounds, VFX, and TLM maid voices/subtitles.
 */
public class XiangqiTableBlockEntity extends BlockEntity {

    public static final Identifier ACTION = BallSportsMod.id("xiangqi_action");
    public static final Identifier SYNC = BallSportsMod.id("xiangqi_sync");
    public static final Identifier VOICE = BallSportsMod.id("xiangqi_voice");
    public static final Identifier VFX = BallSportsMod.id("xiangqi_vfx");
    public static final Identifier ROSTER = BallSportsMod.id("xiangqi_roster");
    public static final Identifier SEAT_VIEW = BallSportsMod.id("xiangqi_seat_view");

    public static final int ACT_JOIN = 0;
    public static final int ACT_LEAVE = 1;
    public static final int ACT_READY = 2;
    public static final int ACT_START = 3;
    public static final int ACT_MOVE = 4;
    public static final int ACT_UNDO = 5;
    public static final int ACT_DRAW = 6;
    public static final int ACT_RESIGN = 7;
    public static final int ACT_SWAP_SEATS = 8;
    public static final int ACT_REMOVE_SEAT = 9;
    public static final int ACT_SET_STAKE_BASE = 10; // 10..18 -> hotbar 0..8
    public static final int ACT_STOP = 19;
    public static final int ACT_CYCLE_DIFFICULTY = 20;
    public static final int ACT_CYCLE_SPEED = 21;
    public static final int ACT_TOGGLE_UNDO = 22;
    public static final int ACT_TOGGLE_NATURAL_LIMIT = 23;
    public static final int ACT_CYCLE_NATURAL_MOVES = 24;
    public static final int ACT_TOGGLE_PERPETUAL_CHECK = 25;
    public static final int ACT_CYCLE_TURN_TIME = 26;
    public static final int ACT_TOGGLE_SWAP_SIDES = 27;
    public static final int ACT_TOGGLE_WAGERING = 28;
    public static final int ACT_CYCLE_MULTIPLIER = 29;
    public static final int ACT_TOGGLE_SOUNDS = 30;
    public static final int ACT_TOGGLE_VOICES = 31;
    public static final int ACT_SCAN_MAIDS = 40;
    public static final int ACT_BIND_MAID = 41;
    public static final int ACT_UNBIND_MAID = 42;
    public static final int ACT_SET_DIFFICULTY = 43;
    public static final int ACT_SET_SPEED = 44;
    public static final int ACT_SELECT = 32;
    public static final int ACT_ACCEPT_UNDO = 33;
    public static final int ACT_DECLINE_UNDO = 34;
    public static final int ACT_WITHDRAW_UNDO = 35;

    public static final int MOVE_ANIM_TICKS = 7;
    public static final int SELECT_LIFT_TICKS = 4;
    public static final int GESTURE_TICKS = 9;
    public static final int MAID_LIFT_PREVIEW_TICKS = 8;

    /** Stage-2 UI hooks populated on client initialization. */
    public static Consumer<XiangqiTableBlockEntity> openGame;
    public static Consumer<XiangqiTableBlockEntity> openSettings;
    /** Stage-2 move event listener hook. */
    public static EventListener eventListener;

    public interface EventListener {
        void onMoveEvent(XiangqiTableBlockEntity table, XiangqiMoveEvent event);
    }

    public static final class MaidRosterEntry {
        public final UUID uuid;
        public final String name;
        public final int tier;

        public MaidRosterEntry(UUID uuid, String name, int tier) {
            this.uuid = uuid;
            this.name = name;
            this.tier = tier;
        }
    }

    /** Optional maid bridge (TLM 1.5.4 integration, zero hard dependency). */
    public interface MaidBridge {
        void onMaidRelease(ServerLevel world, UUID maidId);

        default void onMaidThink(ServerLevel world, UUID maidId, BlockPos tablePos) {
        }

        default void onMaidLiftPiece(ServerLevel world, UUID maidId, BlockPos tablePos, int col, int row) {
        }

        default void onMaidMoveArm(ServerLevel world, UUID maidId, BlockPos tablePos) {
        }

        default void onMaidMoveArm(ServerLevel world, UUID maidId, BlockPos tablePos, int col, int row) {
            onMaidMoveArm(world, maidId, tablePos);
        }

        default List<MaidRosterEntry> scanNearbyMaids(ServerLevel world, BlockPos tablePos, ServerPlayer requester) {
            return Collections.emptyList();
        }

        default boolean canBindMaid(ServerLevel world, UUID maidId, ServerPlayer requester) {
            return false;
        }

        default String bindMaidNoticeKey() {
            return "xiangqi.ballsports.maid_unavailable";
        }

        default boolean isMaidEntity(Entity entity) {
            return false;
        }

        default double getMaidSeatYOffset(Entity entity) {
            return 0.0D;
        }

        default void prepareMaidForSeat(ServerLevel world, UUID maidId) {
        }
    }

    public static MaidBridge maidBridge;

    private static final SecureRandom RANDOM = new SecureRandom();

    public final XiangqiRules rules = new XiangqiRules();
    private final XiangqiBoard board = new XiangqiBoard();
    private final XiangqiSeats seatState = new XiangqiSeats();
    private final XiangqiVault vault = new XiangqiVault();
    private final XiangqiVoice.Tracker voiceTracker = new XiangqiVoice.Tracker();
    private final XiangqiVoiceSubtitle voiceSubtitle = new XiangqiVoiceSubtitle();

    private final UUID[] owners = new UUID[2];
    private final String[] ownerNames = {"", ""};
    private final UUID[] maids = new UUID[2];
    private final String[] maidNames = {"", ""};
    /** Bitmask of seats currently managed by entity-free virtual AI during an active match. */
    private int virtualAiMask;

    private ItemStack stake = new ItemStack(Items.EMERALD);
    private boolean playing;
    private boolean vaultLockedClient;
    private boolean recover;
    private boolean firstTick = true;
    private int readyMask;
    private int absentMask;
    private int revision;
    private int lobbyRevision;
    private int voiceSeq;
    private long turnDeadlineTick;
    private long aiThinkAtTick;
    private int drawOfferMask;
    private int undoOfferMask;
    private int clientUndoMask;
    private UndoReply aiUndoReply = UndoReply.NONE;

    // Move animation, server-synced selection lift & player/maid arm gesture tracking
    private int moveSeq;
    private int lastMovedPiece = XiangqiPiece.EMPTY;
    private int lastCapturedPiece = XiangqiPiece.EMPTY;
    private boolean lastWasCannon;
    private int clientAnimMoveSeq;
    private long clientAnimStartTick = -100L;

    private int selectedSeat = -1;
    private int selectedCol = -1;
    private int selectedRow = -1;
    private int selectionSeq;
    private long lastSelectServerTick = -100L;
    private int clientSelSeq;
    private long clientSelStartTick = -100L;

    private int gestureSeat = -1;
    private int gestureCol = -1;
    private int gestureRow = -1;
    private boolean gesturePlacing;
    private int gestureSeq;
    private int clientGestureSeq;
    private long clientGestureStartTick = -100L;

    private XiangqiSearch search;
    private XiangqiAi.SearchResult pendingMaidMove;
    private long maidPlaceAtTick;

    public XiangqiTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.XIANGQI_TABLE_BLOCK_ENTITY, pos, state);
    }

    public static void register() {
        BallSportsServices.PLATFORM.registerC2S(ACTION, (server, player, buf) -> {
            BlockPos pos = buf.readBlockPos();
            int version = buf.readInt();
            int action = buf.readUnsignedByte();
            int a = buf.isReadable() ? buf.readInt() : 0;
            int b = buf.isReadable() ? buf.readInt() : 0;
            int c = buf.isReadable() ? buf.readInt() : 0;
            int d = buf.isReadable() ? buf.readInt() : 0;
            UUID targetId = buf.isReadable() ? buf.readUUID() : null;
            return () -> {
                Level w = player.level();
                if (!player.isAlive() || player.isSpectator() || !w.hasChunkAt(pos)
                        || player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 64.0D) {
                    return;
                }
                BlockEntity be = w.getBlockEntity(pos);
                if (be instanceof XiangqiTableBlockEntity && BallSportsServerConfig.isBlockEnabled(be.getBlockState())) {
                    ((XiangqiTableBlockEntity) be).handleAction(player, version, action, a, b, c, d, targetId);
                }
            };
        });
    }

    public XiangqiBoard board() {
        return board;
    }

    public boolean playing() {
        return playing;
    }

    public boolean locked() {
        return level != null && level.isClientSide() ? vaultLockedClient : vault.locked();
    }

    public int revision() {
        return revision;
    }

    public UUID occupant(int seat) {
        if (seat < 0 || seat >= 2) return null;
        return maids[seat] != null ? maids[seat] : owners[seat];
    }

    public UUID owner(int seat) {
        return seat >= 0 && seat < 2 ? owners[seat] : null;
    }

    public UUID maidId(int seat) {
        return seat >= 0 && seat < 2 ? maids[seat] : null;
    }

    public boolean isMaidSeat(int seat) {
        return seat >= 0 && seat < 2 && maids[seat] != null;
    }

    public boolean isVirtualAiSeat(int seat) {
        return seat >= 0 && seat < 2 && (virtualAiMask & (1 << seat)) != 0 && owners[seat] == null && maids[seat] == null;
    }

    public boolean isAiSeat(int seat) {
        return isMaidSeat(seat) || isVirtualAiSeat(seat);
    }

    public int virtualAiMask() {
        return virtualAiMask;
    }

    public boolean allMaids() {
        return canStartAllMaids();
    }

    public int seatedHumanCount() {
        return XiangqiSeats.countSeatedHumans(owners);
    }

    public boolean canStartAllMaids() {
        return XiangqiSeats.canStartAllMaids(owners, maids);
    }

    public boolean canManageAsSpectator(UUID id) {
        return id != null && seatOf(id) < 0 && seatState.canSpectatorControl(id, -1, owners);
    }

    public boolean hasAnyMaid() {
        return maids[0] != null || maids[1] != null;
    }

    public String seatDisplayName(int seat) {
        if (seat < 0 || seat >= 2) return "";
        if (maids[seat] != null) {
            return maidNames[seat] != null && !maidNames[seat].isEmpty() ? ParticipantNames.display(maidNames[seat]) : "Maid";
        }
        if (owners[seat] != null) {
            return ownerNames[seat] != null && !ownerNames[seat].isEmpty() ? ownerNames[seat] : "Player";
        }
        if (isVirtualAiSeat(seat)) {
            return "AI-" + (seat == 0 ? "R" : "B");
        }
        return "";
    }

    public String maidName(int seat) {
        return seat >= 0 && seat < 2 && maidNames[seat] != null ? ParticipantNames.display(maidNames[seat]) : "";
    }

    public int seatOf(UUID id) {
        if (id == null) return -1;
        for (int i = 0; i < 2; i++) {
            if (id.equals(owners[i]) || id.equals(maids[i])) {
                return i;
            }
        }
        return -1;
    }

    public boolean isHost(UUID id) {
        return seatState.isHost(id);
    }

    public UUID host() {
        return seatState.host();
    }

    public boolean isReady(int seat) {
        return seat >= 0 && seat < 2 && (readyMask & (1 << seat)) != 0;
    }

    public ItemStack stakeItem() {
        return stake;
    }

    public long turnDeadlineTick() {
        return turnDeadlineTick;
    }

    public int turnRemainingSeconds(long nowTick) {
        if (!playing || turnDeadlineTick <= 0L) {
            return -1;
        }
        long rem = Math.max(0L, turnDeadlineTick - nowTick);
        return (int) ((rem + 19L) / 20L);
    }

    public int drawOfferMask() {
        return drawOfferMask;
    }

    public int undoOfferMask() {
        return undoOfferMask;
    }

    public UndoReply aiUndoReply() {
        return aiUndoReply;
    }

    public boolean canRequestUndo(int seat) {
        if (seat < 0 || seat > 1 || !playing || !rules.isUndoEnabled()
                || undoOfferMask != 0 || aiUndoReply != UndoReply.NONE) return false;
        if (level != null && level.isClientSide()) return (clientUndoMask & (1 << seat)) != 0;
        return owners[seat] != null && absentMask == 0 && board.undoDepth(XiangqiSide.byId(seat)) > 0;
    }

    public int lastMovedPiece() {
        return lastMovedPiece;
    }

    public int lastCapturedPiece() {
        return lastCapturedPiece;
    }

    public boolean lastWasCannon() {
        return lastWasCannon;
    }

    /** Returns 0.0 -> 1.0 interpolation progress of the most recent move animation on the client. */
    public float moveAnimProgress(long worldTime, float tickDelta) {
        if (moveSeq <= 0 || clientAnimStartTick < 0L || board.lastToCol() < 0) {
            return 1.0F;
        }
        float elapsed = (worldTime - clientAnimStartTick) + tickDelta;
        if (elapsed <= 0.0F) {
            return 0.0F;
        }
        if (elapsed >= MOVE_ANIM_TICKS) {
            return 1.0F;
        }
        return elapsed / (float) MOVE_ANIM_TICKS;
    }

    public int selectedSeat() {
        return selectedSeat;
    }

    public int selectedCol() {
        return selectedCol;
    }

    public int selectedRow() {
        return selectedRow;
    }

    public float selectLiftProgress(long worldTime, float tickDelta) {
        if (selectedSeat < 0 || selectedCol < 0 || selectedRow < 0) {
            return 0.0F;
        }
        if (clientSelStartTick < 0L) {
            return 1.0F;
        }
        float elapsed = (worldTime - clientSelStartTick) + tickDelta;
        if (elapsed <= 0.0F) {
            return 0.0F;
        }
        return Math.min(1.0F, elapsed / (float) SELECT_LIFT_TICKS);
    }

    public int gestureSeat() {
        return gestureSeat;
    }

    public int gestureCol() {
        return gestureCol;
    }

    public int gestureRow() {
        return gestureRow;
    }

    public boolean gesturePlacing() {
        return gesturePlacing;
    }

    public float gestureProgress(long worldTime, float tickDelta) {
        if (gestureSeat < 0 || clientGestureStartTick < 0L) {
            return 1.0F;
        }
        float elapsed = (worldTime - clientGestureStartTick) + tickDelta;
        if (elapsed <= 0.0F) {
            return 0.0F;
        }
        return elapsed >= GESTURE_TICKS ? 1.0F : elapsed / (float) GESTURE_TICKS;
    }

    public static void sendSeatView(ServerPlayer player, BlockPos pos, int seatIndex, float yaw, float pitch) {
        if (player == null || pos == null) {
            return;
        }
        BallSportsServices.PLATFORM.sendToPlayer(player, SEAT_VIEW, buf -> {
            buf.writeBlockPos(pos);
            buf.writeByte(seatIndex & 1);
            buf.writeFloat(yaw);
            buf.writeFloat(pitch);
        });
    }

    private void cancelSearch() {
        if (search != null) {
            search.cancel();
            search = null;
        }
    }

    private XiangqiAi.SearchResult pollMaidMove(long now) {
        MaidPingPongDifficulty tier = rules.maidDifficulty();
        if (search != null && !search.matches(board, tier)) cancelSearch();
        if (search == null) search = XiangqiSearch.submit(board, tier);
        if (now < aiThinkAtTick) return null;
        if (search != null && search.done()) {
            XiangqiAi.SearchResult result = search.poll();
            search = null;
            if (result != null) return result;
        } else if (now - aiThinkAtTick < 20L) {
            return null;
        }

        // A saturated queue must not stall a game even when turn clocks are off.
        cancelSearch();
        int[] legal = new int[XiangqiBoard.MAX_LEGAL_MOVES];
        return board.generateLegalMovesPacked(legal) == 0 ? null
                : new XiangqiAi.SearchResult(legal[0], 0, 0, 0, 0L, false);
    }

    private void clearSelectionAndPending() {
        cancelSearch();
        selectedSeat = -1;
        selectedCol = -1;
        selectedRow = -1;
        lastSelectServerTick = -100L;
        pendingMaidMove = null;
        maidPlaceAtTick = 0L;
    }

    private void selectPiece(int seat, int col, int row) {
        selectedSeat = seat;
        selectedCol = col;
        selectedRow = row;
        selectionSeq++;
        lastSelectServerTick = level != null ? level.getGameTime() : 0L;
        gestureSeat = seat;
        gestureCol = col;
        gestureRow = row;
        gesturePlacing = false;
        gestureSeq++;
    }

    private void recordPlaceGesture(int seat, int col, int row) {
        gestureSeat = seat;
        gestureCol = col;
        gestureRow = row;
        gesturePlacing = true;
        gestureSeq++;
    }

    public XiangqiVoiceSubtitle voiceSubtitle() {
        return voiceSubtitle;
    }

    public void receiveVoiceSubtitle(int seq, int seat, String speaker, XiangqiVoice voice, long nowTick) {
        if (!rules.isVoices() || voice == null) {
            return;
        }
        voiceSubtitle.push(seq, seat, speaker, voice, nowTick);
    }

    public int capturedPieceCount(XiangqiSide loserSide) {
        if (loserSide == null) return 0;
        int alive = 0;
        for (int r = 0; r < XiangqiBoard.ROWS; r++) {
            for (int c = 0; c < XiangqiBoard.COLS; c++) {
                if (XiangqiPiece.isSide(board.pieceAt(c, r), loserSide)) {
                    alive++;
                }
            }
        }
        return Math.max(0, 16 - alive);
    }

    private Direction facing() {
        return getBlockState().hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING)
                : Direction.SOUTH;
    }

    public Vec3 chairPos(int seat) {
        return XiangqiSeatEntity.seatWorldPos(worldPosition, facing(), seat);
    }

    private XiangqiBindings bindings() {
        return XiangqiBindings.get((ServerLevel) level);
    }

    private ServerPlayer online(int seat) {
        if (owners[seat] == null || level == null || level.getServer() == null) {
            return null;
        }
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(owners[seat]);
        return p != null && !p.hasDisconnected() && p.isAlive() && !p.isSpectator() && p.level() == level
                && p.distanceToSqr(worldPosition.getX() + 0.5D, worldPosition.getY() + 0.5D, worldPosition.getZ() + 0.5D) <= 36.0D
                ? p : null;
    }

    private boolean mounted(Entity rider) {
        return rider != null && rider.getVehicle() instanceof XiangqiSeatEntity
                && ((XiangqiSeatEntity) rider.getVehicle()).getTablePos().equals(worldPosition);
    }

    private void releaseSeat(int seat) {
        UUID id = occupant(seat);
        if (id == null || !(level instanceof ServerLevel)) {
            return;
        }
        Entity rider = ((ServerLevel) level).getEntity(id);
        if (rider != null && mounted(rider)) {
            if (rider.getVehicle() instanceof XiangqiSeatEntity) {
                ((XiangqiSeatEntity) rider.getVehicle()).suppressDismountCallback();
            }
            rider.stopRiding();
        }
    }

    public void broken() {
        if (level instanceof ServerLevel) {
            ServerLevel sw = (ServerLevel) level;
            for (int i = 0; i < 2; i++) {
                UUID maid = maids[i];
                releaseSeat(i);
                if (maid != null && maidBridge != null) {
                    maidBridge.onMaidRelease(sw, maid);
                }
            }
            bindings().clearTable(worldPosition);
            deliver(vault.refund());
        }
        seatState.clear();
        owners[0] = owners[1] = null;
        ownerNames[0] = ownerNames[1] = "";
        maids[0] = maids[1] = null;
        maidNames[0] = maidNames[1] = "";
        playing = false;
        virtualAiMask = 0;
        readyMask = absentMask = drawOfferMask = undoOfferMask = 0;
        turnDeadlineTick = 0L;
        aiThinkAtTick = 0L;
        clearSelectionAndPending();
        voiceSubtitle.clear();
    }

    void join(ServerPlayer player, Vec3 hitPos) {
        join(player, hitPos, -1);
    }

    void join(ServerPlayer player, Vec3 hitPos, int clickedSeat) {
        if (recover || player.isSpectator() || !player.isAlive() || !(level instanceof ServerLevel)) {
            return;
        }
        int existing = seatOf(player.getUUID());
        if (existing >= 0) {
            if (XiangqiSeatEntity.mount(this, existing, player)) {
                absentMask &= ~(1 << existing);
                ownerNames[existing] = player.getName().getString();
                seatState.reconcile(owners, playing ? absentMask : 0);
                sync();
            }
            return;
        }
        if (playing) {
            return;
        }
        boolean[] occupied = new boolean[]{occupant(0) != null, occupant(1) != null};
        Vec3 c0 = chairPos(0);
        Vec3 c1 = chairPos(1);
        double[] seatX = new double[]{c0.x, c1.x};
        double[] seatZ = new double[]{c0.z, c1.z};
        Vec3 refHit = hitPos != null ? hitPos : player.position();
        TableSeatPicker.Result pick = clickedSeat >= 0
                ? TableSeatPicker.pickExplicitSeat(clickedSeat, occupied)
                : TableSeatPicker.pickByHitPosition(
                        refHit.x, refHit.z,
                        worldPosition.getX() + 0.5D, worldPosition.getZ() + 0.5D,
                        player.getX(), player.getZ(),
                        seatX, seatZ, occupied, 0.28D);
        if (pick.status == TableSeatPicker.Status.SIT && pick.seatIndex >= 0
                && XiangqiSeatEntity.mount(this, pick.seatIndex, player)) {
            int chosen = pick.seatIndex;
            owners[chosen] = player.getUUID();
            ownerNames[chosen] = player.getName().getString();
            seatState.recordJoin(chosen, player.getUUID());
            seatState.reconcile(owners, 0);
            sync();
        } else if (pick.status == TableSeatPicker.Status.OCCUPIED) {
            player.sendOverlayMessage(Component.translatable("xiangqi.ballsports.seat_occupied"));
        } else {
            player.sendOverlayMessage(Component.translatable("xiangqi.ballsports.full"));
        }
    }

    void onSeatEmpty(int seat) {
        if (seat < 0 || seat >= 2) return;
        if (owners[seat] != null) {
            onOccupantDismounted(seat, owners[seat]);
        }
    }

    void onOccupantDismounted(int seat, UUID id) {
        if (seat < 0 || seat >= 2 || id == null || !(level instanceof ServerLevel)) {
            return;
        }
        if (id.equals(owners[seat])) {
            if (playing) {
                absentMask |= (1 << seat);
                undoOfferMask = drawOfferMask = 0;
                seatState.reconcile(owners, absentMask);
                sync();
            } else {
                owners[seat] = null;
                ownerNames[seat] = "";
                readyMask &= ~(1 << seat);
                int refunded = vault.refundOne(id);
                seatState.reconcile(owners, 0);
                if (refunded > 0) {
                    deliver(Collections.singletonMap(id, Integer.valueOf(refunded)));
                } else {
                    sync();
                }
            }
        }
    }

    public boolean bindMaid(int seat, UUID maidId, String name, UUID keeper) {
        if (playing || seat < 0 || seat >= 2 || maidId == null || owners[seat] != null
                || maids[seat] != null || !(level instanceof ServerLevel)) {
            return false;
        }
        Entity candidate = ((ServerLevel) level).getEntity(maidId);
        if (candidate == null || candidate.isPassenger() || !seatClear(candidate, seat)) return false;
        if (!bindings().bind(worldPosition, seat, maidId, keeper)) {
            return false;
        }
        maids[seat] = maidId;
        maidNames[seat] = name == null ? "" : name;
        readyMask &= ~(1 << seat);
        ServerLevel sw = (ServerLevel) level;
        Entity maidEnt = sw.getEntity(maidId);
        if (!XiangqiSeatEntity.mount(this, seat, maidEnt)) {
            unbindMaid(seat);
            return false;
        }
        sync();
        return true;
    }

    public boolean unbindMaid(int seat) {
        if (playing || seat < 0 || seat >= 2 || maids[seat] == null || !(level instanceof ServerLevel)) {
            return false;
        }
        UUID maidId = maids[seat];
        releaseSeat(seat);
        maids[seat] = null;
        maidNames[seat] = "";
        readyMask &= ~(1 << seat);
        bindings().remove(worldPosition, maidId);
        if (maidBridge != null) {
            maidBridge.onMaidRelease((ServerLevel) level, maidId);
        }
        sync();
        return true;
    }

    private void handleAction(ServerPlayer player, int version, int action, int a, int b, int c, int d, UUID targetId) {
        if (recover || !(level instanceof ServerLevel)) {
            return;
        }
        ServerLevel sw = (ServerLevel) level;
        if (action == ACT_JOIN) {
            join(player, player.position());
            return;
        }
        if (action == ACT_SCAN_MAIDS) {
            List<MaidRosterEntry> list = maidBridge != null
                    ? maidBridge.scanNearbyMaids(sw, worldPosition, player)
                    : Collections.<MaidRosterEntry>emptyList();
            BallSportsServices.PLATFORM.sendToPlayer(player, ROSTER, buf -> {
                buf.writeBlockPos(worldPosition);
                int count = Math.min(list.size(), 64);
                buf.writeVarInt(count);
                for (int i = 0; i < count; i++) {
                    MaidRosterEntry e = list.get(i);
                    buf.writeUUID(e.uuid);
                    buf.writeUtf(e.name);
                    buf.writeByte(e.tier);
                }
            });
            return;
        }
        int seat = seatOf(player.getUUID());
        if (action == WagerItems.CHECK_HOTBAR) {
            if (version == revision && !playing && rules.isWagering() && seat >= 0) {
                WagerItems.sendMatches(player, stake, a);
            }
            return;
        }
        // Accept simultaneous first confirmations, never replay a toggle or accept changed terms.
        boolean concurrentReady = action == ACT_READY && !playing && seat >= 0 && !isReady(seat)
                && version >= lobbyRevision && version < revision;
        if (version != revision && action != ACT_LEAVE && action != ACT_STOP && !concurrentReady) {
            if (action == ACT_READY || action == ACT_START) {
                player.sendSystemMessage(Component.translatable("message.ballsports.wager.changed"));
            } else player.sendOverlayMessage(Component.translatable("xiangqi.ballsports.stale"));
            return;
        }

        if (action == ACT_LEAVE && seat >= 0) {
            releaseSeat(seat);
            onOccupantDismounted(seat, player.getUUID());
            return;
        }
        if (action == ACT_STOP && (playing || vault.locked() || virtualAiMask != 0)) {
            if (seatState.canStop(player.getUUID(), seat, true, owners,
                    player.isCreative() || player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))) {
                abortAndRefund();
            } else {
                player.sendOverlayMessage(Component.translatable("xiangqi.ballsports.host_only"));
            }
            return;
        }
        if (action == ACT_BIND_MAID && !playing && !vault.locked() && targetId != null) {
            if (a >= 0 && a < 2 && maidBridge != null && maidBridge.canBindMaid(sw, targetId, player)) {
                Entity maidEnt = sw.getEntity(targetId);
                String name = maidEnt != null ? ParticipantNames.snapshot(maidEnt) : "Maid";
                if (maidEnt != null && !seatClear(maidEnt, a)) {
                    player.sendOverlayMessage(Component.translatable(SeatSpace.BLOCKED));
                } else if (!bindMaid(a, targetId, name, player.getUUID())) {
                    player.sendOverlayMessage(Component.translatable("xiangqi.ballsports.full"));
                }
            } else if (maidBridge != null) {
                player.sendOverlayMessage(Component.translatable(maidBridge.bindMaidNoticeKey()));
            }
            return;
        }
        if (action == ACT_UNBIND_MAID && !playing && !vault.locked()) {
            if (a >= 0 && a < 2 && maids[a] != null) {
                if (player.isCreative() || isHost(player.getUUID()) || canManageAsSpectator(player.getUUID())
                        || bindings().mayRelease(maids[a], player.getUUID())
                        || (maidBridge != null && maidBridge.canBindMaid(sw, maids[a], player))) {
                    unbindMaid(a);
                }
            }
            return;
        }
        if (action == ACT_SWAP_SEATS && !playing) {
            int from = a;
            int to = b;
            XiangqiSeats.OpResult op = seatState.validateSwap(
                    player.getUUID(), seat, playing, from, to, owners, maids);
            if (op == XiangqiSeats.OpResult.MOVED || op == XiangqiSeats.OpResult.SWAPPED) {
                XiangqiSeats.swap(owners, from, to);
                XiangqiSeats.swapStrings(ownerNames, from, to);
                XiangqiSeats.swap(maids, from, to);
                XiangqiSeats.swapStrings(maidNames, from, to);
                readyMask = XiangqiSeats.swapBits(readyMask, from, to);
                bindings().swapSeats(worldPosition, from, to);
                if (occupant(from) != null) XiangqiSeatEntity.relocate(this, from, sw.getEntity(occupant(from)));
                if (occupant(to) != null) XiangqiSeatEntity.relocate(this, to, sw.getEntity(occupant(to)));
                seatState.reconcile(owners, 0);
                sync();
            }
            return;
        }
        if (action == ACT_REMOVE_SEAT && !playing) {
            int target = a;
            if (seatState.validateRemove(player.getUUID(), seat, playing, target, owners, maids)
                    == XiangqiSeats.RemoveResult.REMOVED) {
                removeOccupant(target);
            }
            return;
        }
        if (!playing && action >= ACT_SET_STAKE_BASE && action <= ACT_SET_STAKE_BASE + 8) {
            if (vault.locked()) return;
            ItemStack item = player.getInventory().getItem(action - ACT_SET_STAKE_BASE);
            if (WagerItems.canSelect(item, level.registryAccess())) {
                if (rules.isWagering() && ItemStack.isSameItemSameComponents(stake, item)) return;
                stake = item.copyWithCount(1);
                if (rules.getStakeMultiplier() > stake.getMaxStackSize()) rules.setStakeMultiplier(1);
                if (!rules.isWagering()) handleRuleAction(ACT_TOGGLE_WAGERING, 0);
                sync();
            } else player.sendSystemMessage(Component.translatable("card.ballsports.unsafe"));
            return;
        }
        if (action == ACT_TOGGLE_SOUNDS || action == ACT_TOGGLE_VOICES) {
            if (handleRuleAction(action, a)) {
                sync();
            }
            return;
        }
        if ((action == ACT_SET_DIFFICULTY || action == ACT_CYCLE_DIFFICULTY
                || action == ACT_SET_SPEED || action == ACT_CYCLE_SPEED) && canAdjustAi(player)) {
            if (handleRuleAction(action, a)) {
                sync();
            }
            return;
        }
        if (!playing && !vault.locked() && handleRuleAction(action, a)) {
            sync();
            return;
        }

        if (!playing) {
            if (action == ACT_READY && seat >= 0) {
                if (isReady(seat)) {
                    readyMask &= ~(1 << seat);
                    int ref = vault.refundOne(player.getUUID());
                    if (ref > 0) {
                        deliver(Collections.singletonMap(player.getUUID(), Integer.valueOf(ref)));
                        return;
                    }
                } else {
                    if (!seated(player, seat) || rules.isWagering() && !secureWager(player)) return;
                    readyMask |= (1 << seat);
                    sync(true);
                    return;
                }
                sync();
                return;
            }
            if (action == ACT_START) {
                if (seatedHumanCount() == 0) {
                    tryStartMatch(player);
                } else if (seat >= 0 && (isHost(player.getUUID()) || host() == null)) {
                    tryStartMatch(player);
                } else {
                    player.sendSystemMessage(Component.translatable("xiangqi.ballsports.host_only"));
                }
            }
            return;
        }

        // In-match actions
        if (seat < 0 || !mounted(player)) {
            return;
        }
        XiangqiSide playerSide = XiangqiSide.byId(seat);
        if (action == ACT_SELECT) {
            if (!board.isOngoing() || board.turn() != playerSide) {
                if (selectedSeat == seat) {
                    clearSelectionAndPending();
                    sync();
                }
                return;
            }
            if (a < 0 || a >= XiangqiBoard.COLS || b < 0 || b >= XiangqiBoard.ROWS) {
                if (selectedSeat == seat) {
                    clearSelectionAndPending();
                    emitSound(SoundEvents.WOODEN_BUTTON_CLICK_OFF, 0.35F, 1.15F);
                    sync();
                }
                return;
            }
            if (selectedSeat == seat && selectedCol == a && selectedRow == b) {
                long nowTick = level != null ? level.getGameTime() : 0L;
                if (XiangqiSelectionHelper.shouldIgnoreDuplicateDeselect(
                        selectedSeat, selectedCol, selectedRow, seat, a, b, lastSelectServerTick, nowTick)) {
                    return;
                }
                clearSelectionAndPending();
                emitSound(SoundEvents.WOODEN_BUTTON_CLICK_OFF, 0.35F, 1.15F);
                sync();
                return;
            }
            int p = board.pieceAt(a, b);
            if (!XiangqiPiece.isEmpty(p) && XiangqiPiece.sideOf(p) == playerSide) {
                selectPiece(seat, a, b);
                player.swing(InteractionHand.MAIN_HAND, true);
                emitSound(SoundEvents.WOODEN_BUTTON_CLICK_ON, 0.38F, 1.35F);
                sync();
            } else if (selectedSeat == seat) {
                clearSelectionAndPending();
                emitSound(SoundEvents.WOODEN_BUTTON_CLICK_OFF, 0.35F, 1.15F);
                sync();
            }
        } else if (action == ACT_MOVE) {
            if (board.turn() != playerSide) return;
            clearSelectionAndPending();
            XiangqiMoveEvent ev = board.applyMove(a, b, c, d, false, rules);
            if (ev != null) {
                player.swing(InteractionHand.MAIN_HAND, true);
                recordPlaceGesture(seat, c, d);
                afterMoveApplied(ev);
            } else {
                sync();
            }
        } else if (action == ACT_RESIGN) {
            XiangqiMoveEvent ev = board.resign(playerSide);
            if (ev != null) {
                afterMoveApplied(ev);
            }
        } else if (action == ACT_DRAW) {
            if (isAiSeat(seat ^ 1)) {
                XiangqiMoveEvent ev = board.agreeDraw(playerSide);
                if (ev != null) afterMoveApplied(ev);
            } else {
                drawOfferMask |= (1 << seat);
                if (drawOfferMask == 3) {
                    XiangqiMoveEvent ev = board.agreeDraw(playerSide);
                    if (ev != null) afterMoveApplied(ev);
                } else {
                    sync();
                }
            }
        } else if (action == ACT_UNDO || action == ACT_ACCEPT_UNDO
                || action == ACT_DECLINE_UNDO || action == ACT_WITHDRAW_UNDO) {
            if (!rules.isUndoEnabled() || !board.isOngoing() || !seated(player, seat)
                    || (turnDeadlineTick > 0L && sw.getGameTime() >= turnDeadlineTick)) return;
            int other = seat ^ 1;
            if (action == ACT_UNDO) {
                if (!canRequestUndo(seat)) return;
                if (isAiSeat(other)) {
                    aiUndoReply = aiUndoReply.answer(RANDOM);
                    boolean accepted = aiUndoReply == UndoReply.ACCEPTED;
                    player.sendSystemMessage(Component.translatable(accepted
                            ? "xiangqi.ballsports.undo.ai_accept" : "xiangqi.ballsports.undo.ai_decline",
                            seatDisplayName(other)));
                    if (accepted) applyUndo(playerSide);
                    else sync();
                } else if (seated(online(other), other)) {
                    undoOfferMask = 1 << seat;
                    sync();
                }
                return;
            }
            // Only a response from the opposite seat can approve a live request.
            boolean withdraw = action == ACT_WITHDRAW_UNDO;
            if (undoOfferMask != (1 << (withdraw ? seat : other))) return;
            ServerPlayer opponent = online(other);
            if (action == ACT_ACCEPT_UNDO && seated(opponent, other)) {
                applyUndo(XiangqiSide.byId(other));
                opponent.sendSystemMessage(Component.translatable("xiangqi.ballsports.undo.accepted"));
            } else {
                undoOfferMask = 0;
                if (opponent != null && action != ACT_ACCEPT_UNDO) {
                    opponent.sendSystemMessage(Component.translatable(withdraw
                            ? "xiangqi.ballsports.undo.withdrawn" : "xiangqi.ballsports.undo.declined"));
                }
                sync();
            }
        }
    }

    private boolean canAdjustAi(ServerPlayer player) {
        return !playing || seatOf(player.getUUID()) >= 0 || allMaids() || player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }

    private void removeOccupant(int target) {
        ServerLevel server = (ServerLevel) level;
        releaseSeat(target);
        if (owners[target] != null) {
            UUID kicked = owners[target];
            owners[target] = null;
            ownerNames[target] = "";
            readyMask &= ~(1 << target);
            int ref = vault.refundOne(kicked);
            seatState.reconcile(owners, 0);
            if (ref > 0) deliver(Collections.singletonMap(kicked, Integer.valueOf(ref)));
            else sync();
        } else if (maids[target] != null) {
            unbindMaid(target);
        }
    }

    private boolean secureWager(ServerPlayer player) {
        if (stake.isEmpty() || !BallSportsServerConfig.isItemEnabled(stake)) {
            player.sendSystemMessage(Component.translatable("card.ballsports.unsafe"));
            return false;
        }
        int wanted = XiangqiVault.stakeAmount(rules.getStakeMultiplier());
        int totalOwned = WagerItems.count(player, stake);
        if (totalOwned < wanted) {
            WagerItems.shortfall(player, stake, wanted, totalOwned);
            return false;
        }
        if (!vault.deposit(player.getUUID(), wanted)) {
            player.sendSystemMessage(Component.translatable("xiangqi.ballsports.deposit_failed"));
            return false;
        }
        WagerItems.take(player, stake, wanted);
        setChanged();
        return true;
    }

    private boolean handleRuleAction(int action, int arg) {
        switch (action) {
            case ACT_CYCLE_DIFFICULTY: rules.cycleMaidDifficulty(); return true;
            case ACT_SET_DIFFICULTY:
                rules.setMaidDifficulty(MaidPingPongDifficulty.byId(arg));
                return true;
            case ACT_CYCLE_SPEED: rules.cycleMaidSpeed(); return true;
            case ACT_SET_SPEED:
                rules.setMaidSpeed(XiangqiRules.MaidSpeed.byOrdinal(arg));
                return true;
            case ACT_TOGGLE_UNDO: rules.setUndoEnabled(!rules.isUndoEnabled()); return true;
            case ACT_TOGGLE_NATURAL_LIMIT: rules.setNaturalLimitEnabled(!rules.isNaturalLimitEnabled()); return true;
            case ACT_CYCLE_NATURAL_MOVES: rules.cycleNaturalLimitMoves(); return true;
            case ACT_TOGGLE_PERPETUAL_CHECK: rules.setPerpetualCheckLoss(!rules.isPerpetualCheckLoss()); return true;
            case ACT_CYCLE_TURN_TIME: rules.cycleTurnTimeSeconds(); return true;
            case ACT_TOGGLE_SWAP_SIDES: rules.setSwapSides(!rules.isSwapSides()); return true;
            case ACT_TOGGLE_WAGERING:
                rules.setWagering(!rules.isWagering());
                // Readiness for a free game is not consent to a paid stake.
                readyMask = 0;
                return true;
            case ACT_CYCLE_MULTIPLIER:
                rules.cycleStakeMultiplier();
                if (rules.getStakeMultiplier() > stake.getMaxStackSize()) rules.setStakeMultiplier(1);
                return true;
            case ACT_TOGGLE_SOUNDS: rules.setSounds(!rules.isSounds()); return true;
            case ACT_TOGGLE_VOICES:
                rules.setVoices(!rules.isVoices());
                if (!rules.isVoices()) voiceSubtitle.clear();
                return true;
            default: return false;
        }
    }

    private boolean seatClear(Entity ent, int i) {
        return SeatSpace.clear(ent, worldPosition, XiangqiSeatEntity.seatWorldPos(worldPosition,
                getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING), i));
    }

    private boolean seated(Entity ent, int i) {
        return mounted(ent) && ((XiangqiSeatEntity) ent.getVehicle()).getSeatIndex() == i;
    }

    private final int[] missingMaidChecks = new int[2];

    private void reconcileMaidSeats(ServerLevel sw) {
        if (sw == null) return;
        Vec3 center = Vec3.atCenterOf(worldPosition);
        for (int i = 0; i < 2; i++) {
            if (maids[i] == null || owners[i] != null) continue;
            Entity ent = sw.getEntity(maids[i]);
            if (!LoadedArea.seat(sw, ent, XiangqiSeatEntity.seatWorldPos(worldPosition,
                    getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING), i))) continue;
            boolean missing = ent == null || !ent.isAlive() || ent.isRemoved();
            if (missing && ++missingMaidChecks[i] < 20) continue;
            missingMaidChecks[i] = 0;
            boolean alreadySeated = !missing && seated(ent, i);
            if (missing || !seatClear(ent, i) || (!seated(ent, i) && (ent.distanceToSqr(center) > 144.0D
                    || !XiangqiSeatEntity.mount(this, i, ent)))) {
                if (playing) abortAndRefund();
                unbindMaid(i);
                SeatSpace.blocked(sw, worldPosition, ent);
            } else if (!alreadySeated) sync();
        }
    }

    private void tryStartMatch(ServerPlayer requester) {
        if (level instanceof ServerLevel) {
            reconcileMaidSeats((ServerLevel) level);
        }
        int humanCount = 0;
        for (int i = 0; i < 2; i++) {
            if (maids[i] != null && !seated(((ServerLevel) level).getEntity(maids[i]), i)) {
                requester.sendSystemMessage(Component.translatable("xiangqi.ballsports.waiting"));
                return;
            }
            if (owners[i] != null) {
                if (!isReady(i) || !mounted(online(i))) {
                    requester.sendSystemMessage(Component.translatable("xiangqi.ballsports.waiting"));
                    return;
                }
                humanCount++;
            }
        }
        int pendingVirtualAi = XiangqiSeats.planVirtualAiFill(owners, maids);
        if (rules.isWagering() && humanCount > 0 && !vault.matches(owners, rules.getStakeMultiplier())) {
            readyMask = 0;
            deliver(vault.refund());
            requester.sendSystemMessage(Component.translatable("xiangqi.ballsports.deposit_failed"));
            return;
        }
        if (rules.isSwapSides()) {
            for (int i = 0; i < 2; i++) {
                if (maids[i] != null && !seatClear(((ServerLevel) level).getEntity(maids[i]), 1-i)) {
                    requester.sendOverlayMessage(Component.translatable(SeatSpace.BLOCKED));
                    return;
                }
            }
            XiangqiSeats.swap(owners, 0, 1);
            XiangqiSeats.swapStrings(ownerNames, 0, 1);
            XiangqiSeats.swap(maids, 0, 1);
            XiangqiSeats.swapStrings(maidNames, 0, 1);
            pendingVirtualAi = XiangqiSeats.swapBits(pendingVirtualAi, 0, 1);
            bindings().swapSeats(worldPosition, 0, 1);
            ServerLevel sw = (ServerLevel) level;
            if (occupant(0) != null) XiangqiSeatEntity.relocate(this, 0, sw.getEntity(occupant(0)));
            if (occupant(1) != null) XiangqiSeatEntity.relocate(this, 1, sw.getEntity(occupant(1)));
            rules.setSwapSides(false);
        }
        if (rules.isWagering() && humanCount > 0 && !vault.start(humanCount)) {
            requester.sendSystemMessage(Component.translatable("xiangqi.ballsports.deposit_failed"));
            return;
        }
        virtualAiMask = pendingVirtualAi;
        board.resetStandard();
        playing = true;
        aiUndoReply = UndoReply.NONE;
        readyMask = absentMask = drawOfferMask = undoOfferMask = 0;
        clearSelectionAndPending();
        gestureSeat = -1;
        lastMovedPiece = XiangqiPiece.EMPTY;
        lastCapturedPiece = XiangqiPiece.EMPTY;
        lastWasCannon = false;
        voiceTracker.reset();
        resetTurnClocks();
        XiangqiMoveEvent startEv = XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.START, XiangqiSide.RED, null, "start");
        emitSound(SoundEvents.WOODEN_BUTTON_CLICK_ON, 0.72F, 1.15F);
        emitVoice(startEv);
        dispatchEvent(startEv);
        sync();
    }

    private void applyUndo(XiangqiSide requester) {
        XiangqiMoveEvent ev = board.undoPlies(board.undoDepth(requester), requester);
        if (ev == null) return;
        undoOfferMask = drawOfferMask = 0;
        clearSelectionAndPending();
        gestureSeat = -1;
        lastMovedPiece = XiangqiPiece.EMPTY;
        lastCapturedPiece = XiangqiPiece.EMPTY;
        lastWasCannon = false;
        resetTurnClocks();
        emitSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.60F, 1.18F);
        emitVoice(ev);
        dispatchEvent(ev);
        sync();
    }

    private void afterMoveApplied(XiangqiMoveEvent ev) {
        clearSelectionAndPending();
        drawOfferMask = 0;
        undoOfferMask = 0;
        if (ev.movedPiece != XiangqiPiece.EMPTY) {
            aiUndoReply = aiUndoReply.afterMove(owners[ev.actor.id] != null);
            moveSeq++;
            lastMovedPiece = ev.movedPiece;
            lastCapturedPiece = ev.capturedPiece;
            lastWasCannon = ev.hasTag(XiangqiMoveEvent.Type.CANNON_CAPTURE);
        }
        emitMoveSounds(ev);
        emitVfx(ev);
        emitVoice(ev);
        dispatchEvent(ev);
        grantXiangqiAdvancements(ev);
        if (!board.isOngoing()) {
            playing = false;
            virtualAiMask = 0;
            turnDeadlineTick = 0L;
            aiThinkAtTick = 0L;
            if (vault.isPlaying()) {
                deliver(vault.finish(owners, board.winner()));
                return;
            }
        } else {
            resetTurnClocks();
        }
        sync();
    }

    private ServerPlayer advPlayer(int seat) {
        if (seat < 0 || seat >= 2 || owners[seat] == null || !(level instanceof ServerLevel)) {
            return null;
        }
        ServerLevel sw = (ServerLevel) level;
        return sw.getServer() == null ? null : sw.getServer().getPlayerList().getPlayer(owners[seat]);
    }

    private void grantXiangqiAdvancements(XiangqiMoveEvent ev) {
        if (!(level instanceof ServerLevel)) {
            return;
        }
        if (ev.hasTag(XiangqiMoveEvent.Type.CHECK) && ev.actor != null) {
            ServerPlayer actor = advPlayer(ev.actor.id);
            if (actor != null) {
                io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(actor, "xiangqi_check");
            }
        }
        if (!board.isOngoing()) {
            if (board.winner() != null) {
                ServerPlayer winner = advPlayer(board.winner().id);
                if (winner != null) {
                    io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(winner, "xiangqi_win");
                }
            }
            if (isMaidSeat(0) || isMaidSeat(1)) {
                for (int s = 0; s < 2; s++) {
                    ServerPlayer player = advPlayer(s);
                    if (player != null) {
                        io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(player, "maid_sparring");
                    }
                }
            }
        }
    }

    private void emitMoveSounds(XiangqiMoveEvent ev) {
        if (!rules.isSounds() || level == null) {
            return;
        }
        if (ev.hasTag(XiangqiMoveEvent.Type.CHECKMATE) || ev.hasTag(XiangqiMoveEvent.Type.STALEMATE)
                || ev.winner != null) {
            emitSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.56F, 1.19F);
            emitSound(SoundEvents.NOTE_BLOCK_HARP.value(), 0.48F, 1.50F);
        } else if (ev.primaryType == XiangqiMoveEvent.Type.DRAW || ev.primaryType == XiangqiMoveEvent.Type.UNDO) {
            emitSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.60F, 1.18F);
        } else if (ev.hasTag(XiangqiMoveEvent.Type.CHECK)) {
            emitSound(SoundEvents.WOOD_PLACE, 0.80F, 0.96F);
            emitSound(SoundEvents.NOTE_BLOCK_BELL.value(), 0.80F, 1.45F);
        } else if (ev.hasTag(XiangqiMoveEvent.Type.CAPTURE)) {
            emitSound(SoundEvents.WOOD_PLACE, 0.86F, 0.84F);
            emitSound(SoundEvents.WOODEN_TRAPDOOR_CLOSE, 0.35F, 1.55F);
        } else {
            emitSound(SoundEvents.BAMBOO_WOOD_PLACE, 0.72F, 1.10F);
        }
    }

    private void emitSound(SoundEvent sound, float volume, float pitch) {
        if (!rules.isSounds() || level == null || sound == null) {
            return;
        }
        level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, volume, pitch);
    }

    private void emitVfx(XiangqiMoveEvent ev) {
        if (!(level instanceof ServerLevel)) {
            return;
        }
        XiangqiVfx.Event vfx = XiangqiVfx.route(ev, board);
        if (vfx == null) {
            return;
        }
        ServerLevel sw = (ServerLevel) level;
        double limitSq = XiangqiVfx.SYNC_RADIUS * XiangqiVfx.SYNC_RADIUS;
        BallSportsServices.PLATFORM.sendNearby(sw, Vec3.atCenterOf(worldPosition), limitSq, VFX, buf -> {
            buf.writeBlockPos(worldPosition);
            buf.writeByte(vfx.preset.ordinal());
            buf.writeByte(vfx.fromCol);
            buf.writeByte(vfx.fromRow);
            buf.writeByte(vfx.toCol);
            buf.writeByte(vfx.toRow);
            buf.writeByte(vfx.checkCol);
            buf.writeByte(vfx.checkRow);
        });
    }

    private void emitVoice(XiangqiMoveEvent ev) {
        if (!rules.isVoices() || !(level instanceof ServerLevel) || !hasAnyMaid()) {
            return;
        }
        XiangqiVoiceRouter.Selection sel = XiangqiVoiceRouter.route(ev, isMaidSeat(0), isMaidSeat(1));
        if (sel == null || isVirtualAiSeat(sel.seat)) {
            return;
        }
        ServerLevel sw = (ServerLevel) level;
        UUID maidUuid = maids[sel.seat];
        Entity maidEnt = maidUuid == null ? null : sw.getEntity(maidUuid);
        if (maidEnt == null || !maidEnt.isAlive()) {
            return;
        }
        long now = sw.getGameTime();
        if (!voiceTracker.tryAcquire(sel.voice, now)) {
            return;
        }
        String speaker = maidNames[sel.seat] != null && !maidNames[sel.seat].isEmpty()
                ? maidNames[sel.seat]
                : io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter.maidDisplayName(maidEnt);
        XiangqiVoice.playNative(sw, maidEnt, sel.voice, XiangqiVoice.HEARING_RADIUS);

        final int seq = ++voiceSeq;
        voiceSubtitle.push(seq, sel.seat, speaker, sel.voice, now);

        // Seated players see only the HUD subtitle strip; nearby non-seated spectators see formatted chat lines
        for (int i = 0; i < 2; i++) {
            ServerPlayer seatedPlayer = online(i);
            if (seatedPlayer != null) {
                BallSportsServices.PLATFORM.sendToPlayer(seatedPlayer, VOICE, buf -> {
                    buf.writeBlockPos(worldPosition);
                    buf.writeInt(seq);
                    buf.writeByte(sel.seat);
                    buf.writeUtf(speaker);
                    buf.writeByte(sel.voice.ordinal());
                });
            }
        }

        Map<UUID, Double> distMap = new HashMap<UUID, Double>();
        for (ServerPlayer p : sw.players()) {
            distMap.put(p.getUUID(), Double.valueOf(
                    p.distanceToSqr(worldPosition.getX() + 0.5D, worldPosition.getY() + 0.5D, worldPosition.getZ() + 0.5D)));
        }
        List<UUID> spectators = XiangqiVoice.selectSpectatorRecipients(distMap, owners, XiangqiVoice.HEARING_RADIUS);
        if (!spectators.isEmpty()) {
            Component chat = XiangqiVoice.spectatorChat(speaker, sel.voice);
            for (UUID sid : spectators) {
                ServerPlayer sp = sw.getServer().getPlayerList().getPlayer(sid);
                if (sp != null) {
                    sp.sendSystemMessage(chat);
                }
            }
        }
    }

    private void resetTurnClocks() {
        if (level == null) return;
        long now = level.getGameTime();
        int sec = rules.getTurnTimeSeconds();
        turnDeadlineTick = sec > 0 ? now + sec * 20L : 0L;
        int activeSeat = board.turn().id;
        aiThinkAtTick = isAiSeat(activeSeat) ? now + rules.maidSpeed().delayTicks(RANDOM) : 0L;
    }

    private void dispatchEvent(XiangqiMoveEvent ev) {
        if (eventListener != null && ev != null) {
            eventListener.onMoveEvent(this, ev);
        }
    }

    private void abortAndRefund() {
        playing = false;
        virtualAiMask = 0;
        readyMask = absentMask = drawOfferMask = undoOfferMask = 0;
        clearSelectionAndPending();
        gestureSeat = -1;
        lastMovedPiece = XiangqiPiece.EMPTY;
        lastCapturedPiece = XiangqiPiece.EMPTY;
        lastWasCannon = false;
        turnDeadlineTick = 0L;
        aiThinkAtTick = 0L;
        voiceTracker.reset();
        voiceSubtitle.clear();
        board.resetStandard();
        deliver(vault.refund());
    }

    private void deliver(Map<UUID, Integer> claims) {
        setChanged();
        WagerItems.deliver(level, worldPosition, stake, claims);
        sync();
    }

    public static void serverTick(Level world, BlockPos pos, BlockState state, XiangqiTableBlockEntity table) {
        if (!(world instanceof ServerLevel)) {
            return;
        }
        ServerLevel sw = (ServerLevel) world;
        if (!world.hasChunkAt(pos)) return;
        if (table.firstTick && LoadedArea.loaded(world, new net.minecraft.world.phys.AABB(pos).inflate(1,0,1))) {
            XiangqiTableBlock.placeParts(world, pos);
            XiangqiTableBlock.syncPartFacings(world, pos, state);
            table.firstTick = false;
        }
        if (sw.getGameTime() % 20 == 0) {
            XiangqiTableBlock.syncPartFacings(world, pos, state);
        }
        if (table.recover) {
            table.recover = false;
            table.abortAndRefund();
            return;
        }
        if (XiangqiIdle.canSleep(table.playing, table.maids, table.owners)) return;
        // Keep bound maids mounted cleanly onto their seat
        if (sw.getGameTime() % 5 == 0) {
            boolean dirty = false;
            for (int i = 0; i < 2; i++) {
                if (table.maids[i] == null) continue;
                Entity ent = sw.getEntity(table.maids[i]);
                if (ent == null || !ent.isAlive() || ent.isRemoved()) continue;
                String liveName = ParticipantNames.snapshot(ent);
                if (!liveName.equals(table.maidNames[i])) {
                    table.maidNames[i] = liveName;
                    dirty = true;
                }
            }
            table.reconcileMaidSeats(sw);
            if (dirty) {
                table.sync();
            }
        }
        if (!table.playing || !table.board.isOngoing()) {
            if (!table.playing && sw.getGameTime() % 10 == 0) {
                boolean removed = false;
                for (int i = 0; i < 2; i++) {
                    if (table.owners[i] != null && !table.mounted(table.online(i))) {
                        table.onOccupantDismounted(i, table.owners[i]);
                        removed = true;
                    }
                }
                if (removed) {
                    table.sync();
                }
            }
            return;
        }
        long now = sw.getGameTime();
        if (table.turnDeadlineTick > 0L && now >= table.turnDeadlineTick) {
            XiangqiMoveEvent ev = table.board.timeout(table.board.turn());
            if (ev != null) {
                table.afterMoveApplied(ev);
            }
            return;
        }
        int activeSeat = table.board.turn().id;
        if (table.maids[activeSeat] != null && !table.seated(sw.getEntity(table.maids[activeSeat]), activeSeat)) return;
        if (table.isAiSeat(activeSeat)) {
            if (table.maids[activeSeat] != null && maidBridge != null && now % 8 == 0) {
                maidBridge.onMaidThink(sw, table.maids[activeSeat], pos);
            }
            if (table.pendingMaidMove == null && table.aiThinkAtTick > 0L) {
                XiangqiAi.SearchResult res = table.pollMaidMove(now);
                if (res != null) {
                    table.pendingMaidMove = res;
                    table.maidPlaceAtTick = now + MAID_LIFT_PREVIEW_TICKS;
                    table.selectPiece(activeSeat, res.fromCol, res.fromRow);
                    if (table.maids[activeSeat] != null && maidBridge != null) {
                        maidBridge.onMaidLiftPiece(sw, table.maids[activeSeat], pos, res.fromCol, res.fromRow);
                    }
                    table.emitSound(SoundEvents.WOODEN_BUTTON_CLICK_ON, 0.38F, 1.35F);
                    table.sync();
                    return;
                }
            }
            if (table.pendingMaidMove != null && now >= table.maidPlaceAtTick) {
                XiangqiAi.SearchResult res = table.pendingMaidMove;
                table.clearSelectionAndPending();
                XiangqiMoveEvent ev = table.board.applyMove(
                        res.fromCol, res.fromRow, res.toCol, res.toRow, res.goodMove, table.rules);
                if (ev != null) {
                    table.recordPlaceGesture(activeSeat, res.toCol, res.toRow);
                    if (table.maids[activeSeat] != null && maidBridge != null) {
                        maidBridge.onMaidMoveArm(sw, table.maids[activeSeat], pos, res.toCol, res.toRow);
                    }
                    table.afterMoveApplied(ev);
                    return;
                }
                table.sync();
            }
        } else if (table.pendingMaidMove != null || table.search != null) {
            table.clearSelectionAndPending();
        }
    }

    private void sync() {
        sync(false);
    }

    private void sync(boolean addedReady) {
        revision++;
        if (!addedReady) lobbyRevision = revision;
        setChanged();
        if (level != null) {
            io.github.hiroaaaa.ballsports.core.BlockEntitySync.send(this);
        }
    }


    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        HolderLookup.Provider lookup = level == null ? net.minecraft.core.RegistryAccess.EMPTY : level.registryAccess();
        CompoundTag tag = new CompoundTag();
        rules.write(tag);
        board.writeNbt(tag);
        vault.write(tag);
        tag.putLong("xqVaultPos", worldPosition.asLong());
        tag.store("xqStake", ItemStack.OPTIONAL_CODEC, lookup.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), stake);
        tag.putBoolean("xqPlaying", playing);
        tag.putInt("xqReady", readyMask);
        tag.putInt("xqVirtualAi", virtualAiMask);
        for (int i = 0; i < 2; i++) {
            if (owners[i] != null) tag.store("xqOwner" + i, UUIDUtil.CODEC, owners[i]);
            if (ownerNames[i] != null && !ownerNames[i].isEmpty()) tag.putString("xqOwnerName" + i, ownerNames[i]);
            if (maids[i] != null) tag.store("xqMaid" + i, UUIDUtil.CODEC, maids[i]);
            if (maidNames[i] != null && !maidNames[i].isEmpty()) tag.putString("xqMaidName" + i, maidNames[i]);
        }
        if (seatState.host() != null) tag.store("xqHost", UUIDUtil.CODEC, seatState.host());
        GameData.write(output, tag);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        clearSelectionAndPending();
        HolderLookup.Provider lookup = input.lookup();
        CompoundTag tag = GameData.read(input);
        rules.read(tag);
        if (!rules.isVoices()) {
            voiceSubtitle.clear();
        }
        board.readNbt(tag);
        if (tag.contains("xqStake")) {
            ItemStack parsed = tag.read("xqStake", ItemStack.OPTIONAL_CODEC, lookup.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE)).orElse(ItemStack.EMPTY);
            if (!parsed.isEmpty()) {
                stake = parsed;
            }
        }
        boolean hasVaultSave = tag.contains("xqVault") && tag.getLongOr("xqVaultPos", 0L) == worldPosition.asLong();
        if (hasVaultSave) {
            vault.read(tag);
            boolean wasPlaying = tag.getBooleanOr("xqPlaying", false);
            playing = false;
            recover = wasPlaying || vault.locked();
            owners[0] = owners[1] = null;
            ownerNames[0] = ownerNames[1] = "";
            seatState.clear();
        } else {
            playing = tag.getBooleanOr("xqPlaying", false);
            vaultLockedClient = tag.getBooleanOr("xqVaultLocked", false);
            for (int i = 0; i < 2; i++) {
                owners[i] = tag.read("xqOwner" + i, UUIDUtil.CODEC).orElse(null);
                ownerNames[i] = tag.contains("xqOwnerName" + i) ? tag.getStringOr("xqOwnerName" + i, "") : "";
            }
            seatState.setHost(tag.read("xqHost", UUIDUtil.CODEC).orElse(null));
        }
        readyMask = hasVaultSave ? 0 : tag.getIntOr("xqReady", 0);
        virtualAiMask = tag.getIntOr("xqVirtualAi", 0);
        drawOfferMask = tag.getIntOr("xqDrawOffer", 0);
        undoOfferMask = tag.getIntOr("xqUndoOffer", 0);
        clientUndoMask = tag.getByteOr("xqUndoMask", (byte) 0);
        aiUndoReply = !tag.contains("xqUndoAccepted") ? UndoReply.NONE
                : tag.getBooleanOr("xqUndoAccepted", false) ? UndoReply.ACCEPTED : UndoReply.DECLINED;
        turnDeadlineTick = tag.getLongOr("xqDeadline", 0L);
        if (tag.contains("xqRevision")) {
            revision = tag.getIntOr("xqRevision", 0);
        }
        int incomingMoveSeq = tag.getIntOr("xqMoveSeq", 0);
        lastMovedPiece = tag.contains("xqLastMoved") ? tag.getIntOr("xqLastMoved", 0) : XiangqiPiece.EMPTY;
        lastCapturedPiece = tag.contains("xqLastCaptured") ? tag.getIntOr("xqLastCaptured", 0) : XiangqiPiece.EMPTY;
        lastWasCannon = tag.getBooleanOr("xqLastCannon", false);
        if (level != null && level.isClientSide() && incomingMoveSeq != clientAnimMoveSeq) {
            clientAnimMoveSeq = incomingMoveSeq;
            moveSeq = incomingMoveSeq;
            clientAnimStartTick = incomingMoveSeq > 0 ? level.getGameTime() : -100L;
        }
        selectedSeat = tag.contains("xqSelSeat") ? tag.getIntOr("xqSelSeat", 0) : -1;
        selectedCol = tag.contains("xqSelCol") ? tag.getIntOr("xqSelCol", 0) : -1;
        selectedRow = tag.contains("xqSelRow") ? tag.getIntOr("xqSelRow", 0) : -1;
        int incomingSelSeq = tag.getIntOr("xqSelSeq", 0);
        if (level != null && level.isClientSide() && incomingSelSeq != clientSelSeq) {
            clientSelSeq = incomingSelSeq;
            selectionSeq = incomingSelSeq;
            clientSelStartTick = selectedSeat >= 0 ? level.getGameTime() : -100L;
        }
        gestureSeat = tag.contains("xqGestSeat") ? tag.getIntOr("xqGestSeat", 0) : -1;
        gestureCol = tag.contains("xqGestCol") ? tag.getIntOr("xqGestCol", 0) : -1;
        gestureRow = tag.contains("xqGestRow") ? tag.getIntOr("xqGestRow", 0) : -1;
        gesturePlacing = tag.getBooleanOr("xqGestPlace", false);
        int incomingGestSeq = tag.getIntOr("xqGestSeq", 0);
        if (level != null && level.isClientSide() && incomingGestSeq != clientGestureSeq) {
            clientGestureSeq = incomingGestSeq;
            gestureSeq = incomingGestSeq;
            clientGestureStartTick = gestureSeat >= 0 ? level.getGameTime() : -100L;
        }
        for (int i = 0; i < 2; i++) {
            maids[i] = tag.read("xqMaid" + i, UUIDUtil.CODEC).orElse(null);
            maidNames[i] = tag.contains("xqMaidName" + i) ? tag.getStringOr("xqMaidName" + i, "") : "";
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        CompoundTag tag = new CompoundTag();
        rules.write(tag);
        board.writeNbt(tag);
        tag.store("xqStake", ItemStack.OPTIONAL_CODEC, lookup.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), WagerItems.preview(stake));
        tag.putBoolean("xqPlaying", playing);
        tag.putBoolean("xqVaultLocked", vault.locked());
        tag.putInt("xqReady", readyMask);
        tag.putInt("xqVirtualAi", virtualAiMask);
        tag.putInt("xqDrawOffer", drawOfferMask);
        tag.putInt("xqUndoOffer", undoOfferMask);
        // Move history stays server-side. A two-bit mask also works immediately after a capture.
        int undoMask = (canRequestUndo(0) ? 1 : 0) | (canRequestUndo(1) ? 2 : 0);
        if (undoMask != 0) tag.putByte("xqUndoMask", (byte) undoMask);
        if (playing && aiUndoReply != UndoReply.NONE) {
            tag.putBoolean("xqUndoAccepted", aiUndoReply == UndoReply.ACCEPTED);
        }
        tag.putLong("xqDeadline", turnDeadlineTick);
        tag.putInt("xqRevision", revision);
        tag.putInt("xqMoveSeq", moveSeq);
        tag.putInt("xqLastMoved", lastMovedPiece);
        tag.putInt("xqLastCaptured", lastCapturedPiece);
        tag.putBoolean("xqLastCannon", lastWasCannon);
        tag.putInt("xqSelSeat", selectedSeat);
        tag.putInt("xqSelCol", selectedCol);
        tag.putInt("xqSelRow", selectedRow);
        tag.putInt("xqSelSeq", selectionSeq);
        tag.putInt("xqGestSeat", gestureSeat);
        tag.putInt("xqGestCol", gestureCol);
        tag.putInt("xqGestRow", gestureRow);
        tag.putBoolean("xqGestPlace", gesturePlacing);
        tag.putInt("xqGestSeq", gestureSeq);
        for (int i = 0; i < 2; i++) {
            if (owners[i] != null) tag.store("xqOwner" + i, UUIDUtil.CODEC, owners[i]);
            if (ownerNames[i] != null && !ownerNames[i].isEmpty()) tag.putString("xqOwnerName" + i, ownerNames[i]);
            if (maids[i] != null && level instanceof ServerLevel
                    && !seated(((ServerLevel) level).getEntity(maids[i]), i)) continue;
            if (maids[i] != null) tag.store("xqMaid" + i, UUIDUtil.CODEC, maids[i]);
            if (maidNames[i] != null && !maidNames[i].isEmpty()) tag.putString("xqMaidName" + i, maidNames[i]);
        }
        if (seatState.host() != null) tag.store("xqHost", UUIDUtil.CODEC, seatState.host());
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void setRemoved() {
        cancelSearch();
        super.setRemoved();
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        broken();
        super.preRemoveSideEffects(pos, state);
    }
}
