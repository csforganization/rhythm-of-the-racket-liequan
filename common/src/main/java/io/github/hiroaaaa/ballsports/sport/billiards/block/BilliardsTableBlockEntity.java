package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMotionPayload;
import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;

import io.github.hiroaaaa.ballsports.core.match.ParticipantNames;
import io.github.hiroaaaa.ballsports.core.util.GameData;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.core.UUIDUtil;
import io.github.hiroaaaa.ballsports.core.match.BilliardsMatchVenue;
import io.github.hiroaaaa.ballsports.core.match.BilliardsSeries;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.MaidSpeech;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModSounds;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsImpactAudio;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsTablePlay;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.DoublesTurnTracker;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.BallGroup;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine.SnookerTargetPhase;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative BlockEntity hosting multi-mode billiards (8-Ball / 9-Ball / Snooker),
 * 1v1 & 2v2 doubles rotation, explicit maid seat bindings, tick-by-tick physics, sound triggers,
 * ordered pocketed-tray tracking, and NBT/client sync.
 */
public class BilliardsTableBlockEntity extends BlockEntity implements BilliardsMatchVenue {

	public static final int RACK_ANIM_TICKS = 28;
	public static final int MAX_SEATS = 4;
	private static final Map<UUID, BilliardsTableBlockEntity> SERIES_MAIDS = new ConcurrentHashMap<UUID, BilliardsTableBlockEntity>();
	private static final Map<UUID, BilliardsTableBlockEntity> BOUND_TABLES = new ConcurrentHashMap<UUID, BilliardsTableBlockEntity>();

	private boolean snookerTable;
	private TableDimensions dims;
	private BilliardsGameMode gameMode;
	private BilliardsMatchFormat matchFormat = BilliardsMatchFormat.SINGLES;
	private BilliardsMatchEngine matchEngine;
	private final List<BallId> pocketedTrayOrder = new ArrayList<BallId>();
	private final List<BallId> trayView = Collections.unmodifiableList(pocketedTrayOrder);

	private boolean shotInProgress;
	private BlockPos seriesBoard;
	private UUID seriesSession;
	private BilliardsMatchEngine.PreShotSnapshot activeShotSnap;
	private List<BallId> activeTraySnap;
	private List<BallId> pendingTraySnap;
	private double shotElapsedSeconds;
	private long lastCueNudgeTick = Long.MIN_VALUE;
	private BallId traceFirstHit;
	private final List<BallId> tracePocketed = new ArrayList<BallId>();
	private boolean traceAnyRailAfterFirst;
	private final Set<BallId> traceObjHitRail = new LinkedHashSet<BallId>();
	private int traceBallCols;
	private int traceRailCols;
	private final BilliardsImpactAudio impacts = new BilliardsImpactAudio();
	private final Set<BallId> traceOffTable = new LinkedHashSet<BallId>();
	private int tickRailHits;
	private double tickMaxRailSpeed;
	private int tickPocketHits;
	private int shotClockSeconds;
	private long shotDeadline;
	private int maidClockSequence = -1;
	private int rackAnimTicksRemaining;
	private int rackAnimSeq;
	// Explicitly removed opponents must not immediately reclaim the open seat.
	private final java.util.Set<UUID> dismissedMaids = new java.util.HashSet<UUID>();
	private int shotSequence;
	private int sampleSequence;
	private long humanRackGraceUntilTick;
	private int maidDifficulty = -1;
	private UUID lastShooterUuid;
	private UUID consecutivePotOwner;
	private int consecutivePotShots;

	private final UUID[] seatUuids = new UUID[MAX_SEATS];
	private final BilliardsMaidStateLogic.SeatKind[] seatKinds = new BilliardsMaidStateLogic.SeatKind[MAX_SEATS];
	private final UUID[] boundMaidUuids = new UUID[MAX_SEATS];
	private final String[] boundMaidNames = new String[MAX_SEATS];
	private final boolean[] boundMaidObservedSportsTask = new boolean[MAX_SEATS];
	private int bindingAuditCooldown;

	private final BilliardsPhysics.TraceRecorder activeRecorder = new BilliardsPhysics.TraceRecorder() {
		@Override
		public void onBallImpact(double normalSpeed) {
			impacts.record(normalSpeed);
		}

		@Override
		public void onBallOffTable(BallState ball) {
			traceOffTable.add(ball.id());
		}

		@Override
		public void onBallCollision(BallState a, BallState b) {
			traceBallCols++;
			if (traceFirstHit == null) {
				if (a.id().isCueBall() && b.id().isObjectBall()) {
					traceFirstHit = b.id();
				} else if (b.id().isCueBall() && a.id().isObjectBall()) {
					traceFirstHit = a.id();
				}
			}
		}

		@Override
		public void onRailCollision(BallState ball) {
			traceRailCols++;
			tickRailHits++;
			double spd = ball.speed();
			if (spd > tickMaxRailSpeed) {
				tickMaxRailSpeed = spd;
			}
			if (traceFirstHit != null) {
				traceAnyRailAfterFirst = true;
			}
			if (ball.id().isObjectBall()) {
				traceObjHitRail.add(ball.id());
			}
		}

		@Override
		public void onBallPocketed(BallState ball, PocketZone pocket) {
			tracePocketed.add(ball.id());
			tickPocketHits++;
			if (ball.id().isObjectBall() && !pocketedTrayOrder.contains(ball.id())) {
				pocketedTrayOrder.add(ball.id());
			}
		}
	};

	public BilliardsTableBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlocks.BILLIARDS_TABLE_BLOCK_ENTITY, pos, state);
		this.snookerTable = state != null && state.getBlock() instanceof SnookerTableBlock;
		this.dims = this.snookerTable ? TableDimensions.snooker() : TableDimensions.STANDARD_CHINESE_EIGHT_BALL;
		this.gameMode = this.snookerTable ? BilliardsGameMode.SNOOKER : BilliardsGameMode.EIGHT_BALL;
		for (int i = 0; i < MAX_SEATS; i++) {
			this.seatKinds[i] = BilliardsMaidStateLogic.SeatKind.OPEN;
			this.boundMaidNames[i] = "";
		}
		this.matchEngine = new BilliardsMatchEngine(this.gameMode, this.matchFormat, this.dims);
	}

	public static BilliardsTableBlockEntity findBoundTable(Level world, UUID maidUuid) {
		if (!(world instanceof ServerLevel) || maidUuid == null) {
			return null;
		}
		BilliardsTableBlockEntity series = SERIES_MAIDS.get(maidUuid);
		if (series != null && series.level == world) {
			if (!series.isRemoved() && series.isSeriesActuallyActive()) {
				return series;
			}
			SERIES_MAIDS.remove(maidUuid, series);
		}
		BilliardsTableBlockEntity bound = BOUND_TABLES.get(maidUuid);
		if (bound != null && bound.level == world) {
			if (!bound.isRemoved() && bound.isMaidBoundHere(maidUuid)) {
				return bound;
			}
			BOUND_TABLES.remove(maidUuid, bound);
		}
		return null;
	}

	public static void unloadWorld(ServerLevel world) {
		SERIES_MAIDS.values().removeIf(table -> table.level == world);
		BOUND_TABLES.values().removeIf(table -> table.level == world);
	}

	private boolean loadedOnSameServer(BilliardsTableBlockEntity other) {
		return !other.isRemoved() && (other.level == this.level || (other.level instanceof ServerLevel
				&& this.level instanceof ServerLevel && other.level.getServer() == this.level.getServer()));
	}

	@Override
	public void setLevel(Level world) {
		super.setLevel(world);
		if (world instanceof ServerLevel && !isRemoved()) {
			indexBoundMaids();
			if (this.seriesSession != null) {
				indexSeriesMaids();
			}
		}
	}

	private void indexBoundMaids() {
		if (!(this.level instanceof ServerLevel) || isRemoved()) {
			return;
		}
		for (int i = 0; i < MAX_SEATS; i++) {
			UUID bound = this.boundMaidUuids[i];
			if (bound != null) {
				BOUND_TABLES.put(bound, this);
			}
		}
	}

	private void unindexBoundMaids() {
		for (int i = 0; i < MAX_SEATS; i++) {
			UUID bound = this.boundMaidUuids[i];
			if (bound != null) {
				BOUND_TABLES.remove(bound, this);
			}
		}
	}

	public void onTableBroken() {
		if (!(this.level instanceof ServerLevel)) {
			return;
		}
		ServerLevel sw = (ServerLevel) this.level;
		unindexSeriesMaids();
		for (int i = 0; i < MAX_SEATS; i++) {
			UUID bound = this.boundMaidUuids[i];
			if (bound != null) {
				BOUND_TABLES.remove(bound, this);
				BilliardsMaidBridge.tryReleaseMaidMovement(sw, bound);
			}
			if (this.seatKinds[i] == BilliardsMaidStateLogic.SeatKind.MAID && this.seatUuids[i] != null) {
				BilliardsMaidBridge.tryReleaseMaidMovement(sw, this.seatUuids[i]);
			}
			this.boundMaidUuids[i] = null;
			this.boundMaidNames[i] = "";
			this.boundMaidObservedSportsTask[i] = false;
		}
	}

	@Override
	public void setRemoved() {
		super.setRemoved();
		// Singleplayer shares static maps across client/server threads; never purge server indices from client unload.
		if (this.level instanceof ServerLevel) {
			unindexSeriesMaids();
			unindexBoundMaids();
		}
	}

	public static void serverTick(Level world, BlockPos pos, BlockState state, BilliardsTableBlockEntity be) {
		if (!(world instanceof ServerLevel)) {
			return;
		}
		ServerLevel serverWorld = (ServerLevel) world;
		// Parts carry the table facing on their own state; repair saves written before that.
		if (world.getGameTime() % 20 == 0) {
			BilliardsTableBlock.syncPartFacings(world, pos, state);
		}
		if (be.bindingAuditCooldown == 0) be.indexBoundMaids();
		if (be.seriesSession != null) {
			be.indexSeriesMaids();
			if (!world.hasChunkAt(be.seriesBoard)) {
				return;
			}
			if (ScoreboardMatchRegistry.getLoadedActiveBoard(world, be.seriesBoard, be.seriesSession) == null) {
				be.releaseSeries(be.seriesBoard, be.seriesSession);
			}
		}
		be.auditLoadedMaidBindings(serverWorld);
		// Sitting maids may not tick their work task, so wake assigned players from the table.
		if (be.controlsMaidMovement() && BallSportsServerConfig.isBlockEnabled(state)) {
			for (int i = 0; i < be.matchFormat.seatCount(); i++) {
				if (be.seatKinds[i] == BilliardsMaidStateLogic.SeatKind.MAID && be.seatUuids[i] != null) {
					BilliardsMaidBridge.tryControlBilliards(serverWorld, be.seatUuids[i], pos);
				}
			}
		}
		if (be.rackAnimTicksRemaining > 0) {
			be.rackAnimTicksRemaining--;
			if (be.rackAnimTicksRemaining == 0) {
				be.markDirtyAndSync();
			}
			return;
		}
		if (!be.shotInProgress) {
			be.tickShotClock(world.getGameTime());
			return;
		}

		be.impacts.clear();
		be.tickRailHits = 0;
		be.tickMaxRailSpeed = 0.0;
		be.tickPocketHits = 0;
		BilliardsPhysics.step(be.matchEngine.balls(), be.dims, BilliardsPhysics.TABLE_TICK_SECONDS,
				BilliardsPhysics.BALL_RESTITUTION, be.activeRecorder);
		be.shotElapsedSeconds += BilliardsPhysics.TABLE_TICK_SECONDS;

		if (be.impacts.size() > 0) {
			SoundEvent clackSfx = ModSounds.BILLIARDS_BALL_CLACK != null
					? ModSounds.BILLIARDS_BALL_CLACK
					: SoundEvents.STONE_HIT;
			for (int i = 0; i < be.impacts.size(); i++) {
				float vol = be.impacts.volume(i);
				float pitch = BilliardsImpactAudio.pitch(be.impacts.speed(i)) + (world.getRandom().nextFloat() - 0.5F) * 0.04F;
				world.playSound(null, pos, clackSfx, SoundSource.BLOCKS, vol, pitch);
			}
		}
		if (be.tickRailHits > 0) {
			float rIntensity = (float) Math.max(0.15, Math.min(1.0, be.tickMaxRailSpeed / 6.0));
			SoundEvent cushionSfx = ModSounds.BILLIARDS_CUSHION != null
					? ModSounds.BILLIARDS_CUSHION
					: SoundEvents.WOOL_HIT;
			world.playSound(null, pos, cushionSfx, SoundSource.BLOCKS,
					0.25F + 0.65F * rIntensity, 0.88F + 0.16F * rIntensity);
		}
		if (be.tickPocketHits > 0) {
			SoundEvent pocketSfx = ModSounds.BILLIARDS_POCKET != null
					? ModSounds.BILLIARDS_POCKET
					: SoundEvents.WOODEN_BUTTON_CLICK_ON;
			world.playSound(null, pos, pocketSfx, SoundSource.BLOCKS, 0.85F, 0.94F);
		}

		boolean settled = BilliardsPhysics.isTableAtRest(be.matchEngine.balls(), be.dims);
		if (settled || be.shotElapsedSeconds >= BilliardsPhysics.MAX_SIM_SECONDS) {
			BilliardsPhysics.ShotTrace trace = new BilliardsPhysics.ShotTrace(
					be.traceFirstHit,
					be.tracePocketed,
					be.traceAnyRailAfterFirst,
					be.traceObjHitRail,
					be.traceBallCols,
					be.traceRailCols,
					be.shotElapsedSeconds,
					settled, be.traceOffTable);
			BallState cue = be.matchEngine.findBall(BallId.CUE_BALL);
			boolean cueDisplaced = cue != null && cue.isPocketed();
			EightBallRuleEngine.ShotOutcome outcome = be.matchEngine.evaluateShotTrace(trace, be.activeShotSnap);
			if (be.matchEngine.isSnookerMissDecisionPending()) {
				be.pendingTraySnap = be.activeTraySnap != null ? new ArrayList<BallId>(be.activeTraySnap) : new ArrayList<BallId>(be.pocketedTrayOrder);
			} else {
				be.pendingTraySnap = null;
			}
			be.activeTraySnap = null;
			reconcileTray(be.matchEngine.balls(), be.pocketedTrayOrder);
			be.shotInProgress = false;
			be.shotDeadline = 0L;
			be.maidClockSequence = -1;
			be.activeShotSnap = null;
			be.clearTrace();
			if (be.isPractice()) {
				if (cueDisplaced) {
					be.notifyNearby(cue.isPocketed() ? "message.ballsports.billiards.practice.cue_in_hand"
							: "message.ballsports.billiards.practice.cue_returned", false);
				}
				boolean removedObject = !outcome.pocketedBalls().isEmpty() || trace.offTable().stream().anyMatch(BallId::isObjectBall);
				if (removedObject && be.activeObjectBallCount() == 0) {
					be.notifyNearby("message.ballsports.billiards.practice.cleared", false);
				}
			} else {
				be.notifyShotOutcome(world, pos, outcome);
			}
			be.recordBilliardsShotAdvancements(world, outcome);
			be.markDirtyAndSync();
		} else {
			be.setChanged();
			io.github.hiroaaaa.ballsports.core.BlockEntitySync.send(be, BilliardsMotionPayload.ID,
					() -> BilliardsMotionPayload.capture(pos, be.rackAnimSeq, be.shotSequence,
							be.matchEngine.balls(), be.pocketedTrayOrder));
		}
	}

	public void resetRack() {
		tryResetRack(null);
	}

	public boolean tryResetRack(Player initiator) {
		if (this.rackAnimTicksRemaining > 0 || isSeriesActuallyActive()) {
			return false;
		}
		if (isPractice()) {
			rackForSeat(0);
			return true;
		}
		if (this.level instanceof ServerLevel) {
			cleanZombieDynamicSeats((ServerLevel) this.level);
		}
		int breakingSeat = BilliardsMaidStateLogic.chooseBreakingSeatOnRerack(
				this.matchFormat.seatCount(),
				initiator != null ? initiator.getUUID() : null,
				this.seatUuids,
				this.seatKinds,
				this.boundMaidUuids);
		BilliardsMaidStateLogic.preserveMaidSeatsOnRerack(MAX_SEATS, this.seatUuids, this.seatKinds, this.boundMaidUuids);
		if (initiator != null && this.boundMaidUuids[breakingSeat] == null
				&& this.seatKinds[breakingSeat] != BilliardsMaidStateLogic.SeatKind.MAID) {
			this.seatUuids[breakingSeat] = initiator.getUUID();
			this.seatKinds[breakingSeat] = BilliardsMaidStateLogic.SeatKind.PLAYER;
		}
		rackForSeat(breakingSeat);
		return true;
	}

	private void rackForSeat(int breakingSeat) {
		rackForSeat(breakingSeat, isPractice());
	}

	private void rackForSeat(int breakingSeat, boolean practice) {
		this.dismissedMaids.clear();
		this.lastShooterUuid = null;
		this.consecutivePotOwner = null;
		this.consecutivePotShots = 0;
		this.matchEngine = BilliardsMatchEngine.rackFor(this.gameMode, this.matchFormat, this.dims, breakingSeat);
		this.matchEngine.restorePractice(practice, 0);
		this.shotDeadline = 0L;
		this.maidClockSequence = -1;
		this.pocketedTrayOrder.clear();
		this.shotInProgress = false;
		this.activeShotSnap = null;
		this.activeTraySnap = null;
		this.pendingTraySnap = null;
		this.rackAnimTicksRemaining = RACK_ANIM_TICKS;
		this.rackAnimSeq++;
		this.shotSequence++;
		this.humanRackGraceUntilTick = 0L;
		clearTrace();
		markDirtyAndSync();
	}

	public boolean isSeriesLocked() {
		return this.seriesSession != null;
	}

	private boolean isSeriesActuallyActive() {
		if (this.seriesSession == null) {
			return false;
		}
		if (!(this.level instanceof ServerLevel)) {
			return true;
		}
		if (this.seriesBoard == null || !this.level.hasChunkAt(this.seriesBoard)) {
			return true;
		}
		if (ScoreboardMatchRegistry.getLoadedActiveBoard(this.level, this.seriesBoard, this.seriesSession) == null) {
			releaseSeries(this.seriesBoard, this.seriesSession);
			return false;
		}
		return true;
	}

	public BlockPos getSeriesBoard() {
		return this.seriesBoard;
	}

	@Override
	public boolean acceptsSeriesRule(BilliardsSeries.Rule rule) {
		return rule != null && BilliardsTablePlay.acceptsSeries(isPractice(), this.snookerTable,
				rule == BilliardsSeries.Rule.SNOOKER);
	}

	@Override
	public boolean ownsSeries(BlockPos boardPos, UUID session) {
		return session != null && session.equals(this.seriesSession) && boardPos.equals(this.seriesBoard);
	}

	@Override
	public boolean startSeriesRack(BlockPos boardPos, UUID session, BilliardsSeries.Rule rule,
								   boolean doubles, UUID[] seats, boolean[] maids, int breakingSeat) {
		if (!acceptsSeriesRule(rule) || this.shotInProgress
				|| (isSeriesActuallyActive() && !ownsSeries(boardPos, session)) || this.rackAnimTicksRemaining > 0) {
			return false;
		}
		for (int i = 0; i < (doubles ? 4 : 2); i++) {
			if (seats[i] == null) {
				return false;
			}
			BilliardsTableBlockEntity other = SERIES_MAIDS.get(seats[i]);
			if (maids[i] && other != null && other != this) {
				if (loadedOnSameServer(other) && other.isSeriesActuallyActive()) {
					return false;
				}
				SERIES_MAIDS.remove(seats[i], other);
			}
		}
		unindexSeriesMaids();
		this.seriesBoard = boardPos.immutable();
		this.seriesSession = session;
		this.gameMode = BilliardsGameMode.byId(rule.ordinal());
		this.matchFormat = doubles ? BilliardsMatchFormat.DOUBLES : BilliardsMatchFormat.SINGLES;
		for (int i = 0; i < MAX_SEATS; i++) {
			this.seatUuids[i] = i < this.matchFormat.seatCount() ? seats[i] : null;
			this.seatKinds[i] = this.seatUuids[i] == null ? BilliardsMaidStateLogic.SeatKind.OPEN
					: maids[i] ? BilliardsMaidStateLogic.SeatKind.MAID : BilliardsMaidStateLogic.SeatKind.PLAYER;
		}
		indexSeriesMaids();
		rackForSeat(breakingSeat);
		return true;
	}

	@Override
	public void releaseSeries(BlockPos boardPos, UUID session) {
		if (ownsSeries(boardPos, session)) {
			unindexSeriesMaids();
			this.seriesBoard = null;
			this.seriesSession = null;
			this.shotDeadline = 0L;
			this.maidClockSequence = -1;
			resetSeatsPreservingBindings();
			markDirtyAndSync();
		}
	}

	private void indexSeriesMaids() {
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.seatKinds[i] == BilliardsMaidStateLogic.SeatKind.MAID && this.seatUuids[i] != null) {
				SERIES_MAIDS.put(this.seatUuids[i], this);
			}
		}
	}

	private void unindexSeriesMaids() {
		for (UUID seat : this.seatUuids) {
			if (seat != null) {
				SERIES_MAIDS.remove(seat, this);
			}
		}
	}

	private boolean isSeriesPlayable() {
		if (!isSeriesLocked()) {
			return true;
		}
		ScoreboardBlockEntity board = ScoreboardMatchRegistry.getLoadedActiveBoard(this.level, this.seriesBoard, this.seriesSession);
		return board != null && board.getPhase() == ScoreboardBlockEntity.PHASE_PLAYING;
	}

	private void resetSeatsPreservingBindings() {
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.boundMaidUuids[i] != null) {
				this.seatUuids[i] = this.boundMaidUuids[i];
				this.seatKinds[i] = BilliardsMaidStateLogic.SeatKind.MAID;
			} else {
				this.seatUuids[i] = null;
				this.seatKinds[i] = BilliardsMaidStateLogic.SeatKind.OPEN;
			}
		}
	}

	public boolean submitShot(ShotInput input) {
		if (input == null || this.shotInProgress || this.rackAnimTicksRemaining > 0 || !isSeriesPlayable()
				|| this.matchEngine.isSnookerMissDecisionPending()) {
			return false;
		}
		MatchPhase phase = this.matchEngine.phase();
		if (phase == MatchPhase.FINISHED || phase == MatchPhase.BALL_IN_HAND) {
			return false;
		}
		BallState cue = this.matchEngine.findBall(BallId.CUE_BALL);
		if (cue == null || cue.isPocketed()) {
			return false;
		}
		this.shotDeadline = 0L;
		this.maidClockSequence = -1;
		this.activeTraySnap = new ArrayList<BallId>(this.pocketedTrayOrder);
		this.activeShotSnap = this.matchEngine.beginShot();
		clearTrace();
		BilliardsPhysics.applyShot(cue, input, this.dims);
		this.shotInProgress = true;
		this.shotSequence++;
		markDirtyAndSync();
		return true;
	}

	public boolean submitShot(ShotInput input, Entity shooter) {
		if (isPractice() && !(shooter instanceof Player)) {
			return false;
		}
		int activeIdx = this.matchEngine.currentSeatIndex();
		if (shooter instanceof Player) {
			if (!canHumanPlay(shooter.getUUID())) {
				((Player) shooter).sendSystemMessage(
						Component.translatable("message.ballsports.billiards.not_your_turn").withStyle(ChatFormatting.GOLD));
				return false;
			}
		}
		boolean wasBreakReady = this.matchEngine.phase() == MatchPhase.BREAK_READY;
		if (!submitShot(input)) {
			return false;
		}
		if (this.level != null && !this.level.isClientSide()) {
			this.lastShooterUuid = (shooter instanceof ServerPlayer) ? shooter.getUUID() : null;
			if (shooter instanceof ServerPlayer) {
				ServerPlayer sp = (ServerPlayer) shooter;
				if (wasBreakReady) {
					io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(sp, "billiards_first_pot");
				}
				BallState cueAfter = this.matchEngine.findBall(BallId.CUE_BALL);
				if (cueAfter != null && cueAfter.vy() > 0.0) {
					io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(sp, "billiards_trick_shot");
				}
			}
			float eff = (float) input.effectivePower();
			float vol = BilliardsImpactAudio.cueVolume(eff);
			float pitch = 0.94F + 0.12F * eff + (this.level.getRandom().nextFloat() - 0.5F) * 0.04F;
			SoundEvent cueSfx = eff < 0.30F ? ModSounds.BILLIARDS_CUE_SOFT : ModSounds.BILLIARDS_CUE_HIT;
			if (cueSfx == null) {
				cueSfx = SoundEvents.WOOD_HIT;
			}
			this.level.playSound(null, this.worldPosition, cueSfx, SoundSource.BLOCKS, vol, pitch);
			boolean seatChanged = false;
			if (shooter != null && !isPractice()) {
				boolean isMaid = !(shooter instanceof Player);
				BilliardsMaidStateLogic.SeatKind shooterKind = isMaid
						? BilliardsMaidStateLogic.SeatKind.MAID
						: BilliardsMaidStateLogic.SeatKind.PLAYER;
				if (this.seatUuids[activeIdx] == null) {
					this.seatUuids[activeIdx] = shooter.getUUID();
					this.seatKinds[activeIdx] = shooterKind;
					seatChanged = true;
				}
			}
			if (seatChanged) {
				markDirtyAndSync();
			}
		}
		return true;
	}

	public boolean controlsMaidMovement() {
		return !isPractice() && !isRackingInProgress() && isSeriesPlayable() && matchEngine.phase() != MatchPhase.FINISHED;
	}

	public boolean canMaidAct(UUID maidUuid) {
		return canMaidAct(maidUuid, false);
	}

	public boolean canMaidAct(UUID maidUuid, boolean humanNearHoldingCue) {
		if (dismissedMaids.contains(maidUuid) || isPractice() || this.rackAnimTicksRemaining > 0 || !isSeriesPlayable()) {
			return false;
		}
		int seat = this.matchEngine.currentSeatIndex();
		if (this.seatKinds[seat] == BilliardsMaidStateLogic.SeatKind.PLAYER) {
			return false;
		}
		if (isSeriesLocked()) {
			return !this.shotInProgress && this.matchEngine.phase() != MatchPhase.FINISHED
					&& this.seatKinds[seat] == BilliardsMaidStateLogic.SeatKind.MAID
					&& maidUuid != null && maidUuid.equals(this.seatUuids[seat]);
		}
		return BilliardsMaidStateLogic.canMaidClaimSeat(
				this.matchEngine.currentSeatIndex(),
				this.matchEngine.phase(),
				this.shotInProgress,
				maidUuid,
				this.seatUuids,
				this.seatKinds,
				this.boundMaidUuids,
				humanNearHoldingCue);
	}

	public void claimMaidSeat(UUID maidUuid) {
		if (maidUuid == null || isPractice()) {
			return;
		}
		int activeIdx = this.matchEngine.currentSeatIndex();
		if (this.boundMaidUuids[activeIdx] != null && !this.boundMaidUuids[activeIdx].equals(maidUuid)) {
			return;
		}
		for (int i = 0; i < MAX_SEATS; i++) {
			if (i != activeIdx && maidUuid.equals(this.boundMaidUuids[i])) {
				return;
			}
			if (i != activeIdx && maidUuid.equals(this.seatUuids[i])) {
				return;
			}
		}
		if (this.seatUuids[activeIdx] == null) {
			this.seatUuids[activeIdx] = maidUuid;
			this.seatKinds[activeIdx] = BilliardsMaidStateLogic.SeatKind.MAID;
			markDirtyAndSync();
		}
	}

	public void releaseDynamicMaidSeat(UUID maidUuid) {
		if (maidUuid == null || isSeriesLocked()) {
			return;
		}
		boolean changed = false;
		for (int i = 0; i < MAX_SEATS; i++) {
			if (maidUuid.equals(this.boundMaidUuids[i])) {
				continue;
			}
			if (maidUuid.equals(this.seatUuids[i]) && this.seatKinds[i] == BilliardsMaidStateLogic.SeatKind.MAID) {
				this.seatUuids[i] = null;
				this.seatKinds[i] = BilliardsMaidStateLogic.SeatKind.OPEN;
				changed = true;
			}
		}
		if (changed) {
			markDirtyAndSync();
		}
	}

	public void releaseMaidSeat(UUID maidUuid) {
		releaseDynamicMaidSeat(maidUuid);
	}

	public boolean isMaidSeated(UUID maidUuid) {
		if (isPractice()) {
			return false;
		}
		if (maidUuid == null) {
			return false;
		}
		for (int i = 0; i < this.matchFormat.seatCount(); i++) {
			if (this.seatKinds[i] == BilliardsMaidStateLogic.SeatKind.MAID && maidUuid.equals(this.seatUuids[i])) {
				return true;
			}
		}
		return false;
	}

	public boolean isMaidBoundHere(UUID maidUuid) {
		if (maidUuid == null) {
			return false;
		}
		for (int i = 0; i < MAX_SEATS; i++) {
			if (maidUuid.equals(this.boundMaidUuids[i])) {
				return true;
			}
		}
		return false;
	}

	public BilliardsMaidStateLogic.BindResult tryBindMaidToSeat(int seatIdx, UUID maidUuid, String maidName) {
		if (seatIdx < 0 || seatIdx >= MAX_SEATS || maidUuid == null) {
			return BilliardsMaidStateLogic.BindResult.INVALID_SEAT;
		}
		if (isSeriesActuallyActive()) {
			return BilliardsMaidStateLogic.BindResult.SERIES_LOCKED;
		}
		if (this.level instanceof ServerLevel) {
			BilliardsMaidBridge.MaidBindStatus status = BilliardsMaidBridge.tryCheckMaidStatus((ServerLevel) this.level, maidUuid);
			if (status == BilliardsMaidBridge.MaidBindStatus.INVALID_OR_DEAD) {
				return BilliardsMaidStateLogic.BindResult.MAID_UNAVAILABLE;
			}
			BilliardsTableBlockEntity seriesOther = SERIES_MAIDS.get(maidUuid);
			if (seriesOther != null && seriesOther != this) {
				if (loadedOnSameServer(seriesOther) && seriesOther.isSeriesActuallyActive()) {
					return BilliardsMaidStateLogic.BindResult.OTHER_TABLE_SERIES_LOCKED;
				}
				SERIES_MAIDS.remove(maidUuid, seriesOther);
			}
			BilliardsTableBlockEntity prevBound = BOUND_TABLES.get(maidUuid);
			if (prevBound != null && prevBound != this) {
				if (loadedOnSameServer(prevBound)) {
					if (prevBound.isSeriesActuallyActive()) {
						return BilliardsMaidStateLogic.BindResult.OTHER_TABLE_SERIES_LOCKED;
					}
					prevBound.unbindMaidByUuid(maidUuid);
				} else {
					BOUND_TABLES.remove(maidUuid, prevBound);
				}
			}
		}
		this.dismissedMaids.remove(maidUuid);
		UUID displaced = this.boundMaidUuids[seatIdx];
		if (displaced != null && !displaced.equals(maidUuid)) {
			this.dismissedMaids.add(displaced);
			BOUND_TABLES.remove(displaced, this);
			if (this.level instanceof ServerLevel) {
				BilliardsMaidBridge.tryReleaseMaidMovement((ServerLevel) this.level, displaced);
			}
		}
		BilliardsMaidStateLogic.applyBindMaidToSeat(
				MAX_SEATS, seatIdx, maidUuid, this.seatUuids, this.seatKinds, this.boundMaidUuids);
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.boundMaidUuids[i] == null) {
				this.boundMaidNames[i] = "";
				this.boundMaidObservedSportsTask[i] = false;
			}
		}
		this.boundMaidNames[seatIdx] = maidName != null ? maidName : "";
		this.boundMaidObservedSportsTask[seatIdx] = (this.level instanceof ServerLevel)
				&& BilliardsMaidBridge.tryCheckMaidStatus((ServerLevel) this.level, maidUuid) == BilliardsMaidBridge.MaidBindStatus.VALID;
		if (seatIdx == this.matchEngine.currentSeatIndex()) {
			this.shotDeadline = 0L;
			this.maidClockSequence = -1;
		}
		if (this.level instanceof ServerLevel) {
			BOUND_TABLES.put(maidUuid, this);
		}
		markDirtyAndSync();
		return BilliardsMaidStateLogic.BindResult.SUCCESS;
	}

	public void bindMaidToSeat(int seatIdx, UUID maidUuid, String maidName) {
		tryBindMaidToSeat(seatIdx, maidUuid, maidName);
	}

	public void unbindSeat(int seatIdx) {
		if (seatIdx < 0 || seatIdx >= MAX_SEATS || isSeriesActuallyActive()) {
			return;
		}
		UUID prev = BilliardsMaidStateLogic.applyUnbindSeat(
				MAX_SEATS, seatIdx, this.seatUuids, this.seatKinds, this.boundMaidUuids);
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.boundMaidUuids[i] == null) {
				this.boundMaidNames[i] = "";
				this.boundMaidObservedSportsTask[i] = false;
			}
		}
		if (prev != null) {
			this.dismissedMaids.add(prev);
			BOUND_TABLES.remove(prev, this);
			if (this.level instanceof ServerLevel) {
				BilliardsMaidBridge.tryReleaseMaidMovement((ServerLevel) this.level, prev);
			}
		}
		markDirtyAndSync();
	}

	private void unbindMaidByUuid(UUID maidUuid) {
		if (maidUuid == null) {
			return;
		}
		boolean changed = BilliardsMaidStateLogic.applyUnbindMaidByUuid(
				MAX_SEATS, maidUuid, this.seatUuids, this.seatKinds, this.boundMaidUuids);
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.boundMaidUuids[i] == null) {
				this.boundMaidNames[i] = "";
				this.boundMaidObservedSportsTask[i] = false;
			}
		}
		BOUND_TABLES.remove(maidUuid, this);
		if (this.level instanceof ServerLevel) {
			BilliardsMaidBridge.tryReleaseMaidMovement((ServerLevel) this.level, maidUuid);
		}
		if (changed) {
			markDirtyAndSync();
		}
	}

	public boolean repairBoundSeat(UUID maidUuid) {
		if (maidUuid == null || isPractice() || isSeriesActuallyActive() || !isMaidBoundHere(maidUuid)) {
			return false;
		}
		boolean changed = BilliardsMaidStateLogic.repairBoundSeats(
				MAX_SEATS, this.seatUuids, this.seatKinds, this.boundMaidUuids);
		if (changed) {
			markDirtyAndSync();
		}
		return isMaidSeated(maidUuid);
	}

	private boolean cleanZombieDynamicSeats(ServerLevel world) {
		boolean changed = false;
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.boundMaidUuids[i] != null) {
				continue;
			}
			if (this.seatKinds[i] == BilliardsMaidStateLogic.SeatKind.MAID && this.seatUuids[i] != null) {
				BilliardsMaidBridge.MaidBindStatus status = BilliardsMaidBridge.tryCheckMaidStatus(world, this.seatUuids[i]);
				if (status == BilliardsMaidBridge.MaidBindStatus.INVALID_OR_DEAD
						|| status == BilliardsMaidBridge.MaidBindStatus.WRONG_TASK) {
					this.seatUuids[i] = null;
					this.seatKinds[i] = BilliardsMaidStateLogic.SeatKind.OPEN;
					changed = true;
				}
			}
		}
		return changed;
	}

	private void auditLoadedMaidBindings(ServerLevel world) {
		if (!isPractice() && !isSeriesLocked()
				&& BilliardsMaidStateLogic.repairBoundSeats(MAX_SEATS, this.seatUuids, this.seatKinds, this.boundMaidUuids)) {
			markDirtyAndSync();
		}
		if (this.bindingAuditCooldown > 0) {
			this.bindingAuditCooldown--;
			return;
		}
		this.bindingAuditCooldown = 20;
		boolean changed = false;
		for (int i = 0; i < MAX_SEATS; i++) {
			UUID bound = this.boundMaidUuids[i];
			if (bound == null) {
				continue;
			}
			BilliardsMaidBridge.MaidBindStatus status = BilliardsMaidBridge.tryCheckMaidStatus(world, bound);
			if (status == BilliardsMaidBridge.MaidBindStatus.UNLOADED) {
				continue;
			}
			if (status == BilliardsMaidBridge.MaidBindStatus.VALID) {
				this.boundMaidObservedSportsTask[i] = true;
				if (this.boundMaidNames[i] == null || this.boundMaidNames[i].isEmpty()) {
					String resolved = BilliardsMaidBridge.tryResolveMaidName(world, bound);
					if (!resolved.isEmpty()) {
						this.boundMaidNames[i] = resolved;
						changed = true;
					}
				}
				continue;
			}
			if ((status == BilliardsMaidBridge.MaidBindStatus.INVALID_OR_DEAD
					|| (status == BilliardsMaidBridge.MaidBindStatus.WRONG_TASK && this.boundMaidObservedSportsTask[i]))
					&& !isSeriesLocked()) {
				BilliardsMaidStateLogic.applyUnbindSeat(MAX_SEATS, i, this.seatUuids, this.seatKinds, this.boundMaidUuids);
				this.boundMaidNames[i] = "";
				this.boundMaidObservedSportsTask[i] = false;
				BOUND_TABLES.remove(bound, this);
				BilliardsMaidBridge.tryReleaseMaidMovement(world, bound);
				changed = true;
			}
		}
		if (!isSeriesLocked()) {
			changed |= cleanZombieDynamicSeats(world);
		}
		if (changed) {
			markDirtyAndSync();
		}
	}

	public boolean canHumanPlay(UUID player) {
		int seat = this.matchEngine.currentSeatIndex();
		return BilliardsTablePlay.canHumanPlay(isPractice(), isSeriesPlayable(),
				this.seatKinds[seat] == BilliardsMaidStateLogic.SeatKind.MAID, this.seatUuids[seat], player);
	}

	public boolean resolveSnookerMissDecision(boolean askReplay, Entity actor) {
		return resolveSnookerMissDecision(askReplay, actor, -1);
	}

	public boolean resolveSnookerMissDecision(boolean askReplay, Entity actor, int expectedShotSequence) {
		if (!this.matchEngine.isSnookerMissDecisionPending() || this.shotInProgress
				|| this.rackAnimTicksRemaining > 0 || !isSeriesPlayable()) {
			return false;
		}
		if (expectedShotSequence >= 0 && expectedShotSequence != this.shotSequence) {
			return false;
		}
		if (actor instanceof Player) {
			if (!canHumanPlay(actor.getUUID())) {
				return false;
			}
		} else if (actor != null) {
			int seat = this.matchEngine.currentSeatIndex();
			if (this.seatKinds[seat] == BilliardsMaidStateLogic.SeatKind.PLAYER
					|| (this.seatUuids[seat] != null && !actor.getUUID().equals(this.seatUuids[seat]))) {
				return false;
			}
		}
		boolean ok = this.matchEngine.resolveSnookerMissDecision(askReplay);
		if (!ok) {
			return false;
		}
		if (askReplay && this.pendingTraySnap != null) {
			this.pocketedTrayOrder.clear();
			this.pocketedTrayOrder.addAll(this.pendingTraySnap);
		}
		if (askReplay) reconcileTray(this.matchEngine.balls(), this.pocketedTrayOrder);
		this.pendingTraySnap = null;
		this.shotSequence++;
		this.shotDeadline = 0L;
		this.maidClockSequence = -1;
		if (this.level instanceof ServerLevel) {
			ServerLevel sw = (ServerLevel) this.level;
			sw.playSound(null, this.worldPosition, SoundEvents.NOTE_BLOCK_CHIME.value(),
					SoundSource.BLOCKS, 0.35F, askReplay ? 0.92F : 1.18F);
		}
		notifyNearby(askReplay ? "message.ballsports.billiards.snooker.miss_replay"
				: "message.ballsports.billiards.snooker.miss_play", false);
		markDirtyAndSync();
		return true;
	}

	public boolean canHumanPlaceCueBall(UUID player) {
		return !this.shotInProgress && this.rackAnimTicksRemaining == 0
				&& !this.matchEngine.isSnookerMissDecisionPending()
				&& canHumanPlay(player) && this.matchEngine.canPlaceCueBall();
	}

	public void placeCueBallForPlayer(double x, double z, UUID player) {
		if (!canHumanPlaceCueBall(player) || !this.matchEngine.placeCueBall(x, z)) {
			return;
		}
		int seat = this.matchEngine.currentSeatIndex();
		if (isPractice()) {
			this.shotSequence++;
		} else if (this.seatUuids[seat] == null) {
			this.seatUuids[seat] = player;
			this.seatKinds[seat] = BilliardsMaidStateLogic.SeatKind.PLAYER;
		}
		markDirtyAndSync();
	}

	public boolean nudgeCueBall(int dx, int dz, long tick) {
		if (this.shotInProgress || isRackingInProgress()
				|| this.matchEngine.isSnookerMissDecisionPending()
				|| tick == this.lastCueNudgeTick || !this.matchEngine.nudgeCueBall(dx, dz)) {
			return false;
		}
		this.lastCueNudgeTick = tick;
		if (isPractice()) {
			this.shotSequence++;
		}
		markDirtyAndSync();
		return true;
	}

	public boolean placeCueBall(double x, double z) {
		if (this.shotInProgress || this.rackAnimTicksRemaining > 0 || this.matchEngine.isSnookerMissDecisionPending()) {
			return false;
		}
		boolean ok = this.matchEngine.placeCueBall(x, z);
		if (ok) {
			markDirtyAndSync();
		}
		return ok;
	}

	public boolean isSnookerTable() {
		return this.snookerTable;
	}

	public BilliardsGameMode getGameMode() {
		return this.gameMode;
	}

	public void setGameMode(BilliardsGameMode mode, Player initiator) {
		if (isSeriesLocked() || (!isPractice() && this.shotInProgress) || mode == null
				|| (!isPractice() && (this.snookerTable || mode == BilliardsGameMode.SNOOKER))) {
			return;
		}
		if (this.gameMode == mode) {
			return;
		}
		this.gameMode = mode;
		if (isRackingInProgress() || isPractice()) {
			rackForSeat(isPractice() ? 0 : this.matchEngine.currentSeatIndex());
		} else {
			tryResetRack(initiator);
		}
	}

	public boolean isPractice() {
		return this.matchEngine.isPractice();
	}

	public void setPractice(boolean enabled, Player initiator) {
		if (isSeriesLocked() || enabled == isPractice()) {
			return;
		}
		if (!enabled) {
			this.gameMode = this.snookerTable ? BilliardsGameMode.SNOOKER
					: this.gameMode == BilliardsGameMode.SNOOKER ? BilliardsGameMode.EIGHT_BALL : this.gameMode;
		}
		resetSeatsPreservingBindings();
		rackForSeat(0, enabled);
		if (initiator != null) {
			initiator.sendSystemMessage(Component.translatable(enabled
					? "message.ballsports.billiards.practice.enabled" : "message.ballsports.billiards.practice.disabled"));
		}
	}

	public int getShotClockSeconds() {
		return this.shotClockSeconds;
	}

	public void setShotClockSeconds(int seconds) {
		if (isPractice() || (seconds != 0 && seconds != 15 && seconds != 30 && seconds != 45 && seconds != 60)) {
			return;
		}
		this.shotClockSeconds = seconds;
		this.shotDeadline = 0L;
		this.maidClockSequence = -1;
		markDirtyAndSync();
	}

	public void startStandaloneShotClock() {
		if (!isPractice() && !isSeriesLocked() && this.shotClockSeconds > 0 && this.shotDeadline == 0L
				&& this.level instanceof ServerLevel && this.matchEngine.phase() != MatchPhase.FINISHED) {
			this.shotDeadline = this.level.getGameTime() + 20L * this.shotClockSeconds;
			markDirtyAndSync();
		}
	}

	public int getShotSecondsRemaining() {
		if (this.level == null || isPractice() || this.shotDeadline == 0L) {
			return -1;
		}
		return (int) Math.max(0L, (this.shotDeadline - this.level.getGameTime() + 19L) / 20L);
	}

	private boolean hasOccupiedSeat() {
		for (UUID seat : this.seatUuids) {
			if (seat != null) {
				return true;
			}
		}
		return false;
	}

	private boolean isActiveSeatMaid() {
		int idx = this.matchEngine.currentSeatIndex();
		return this.seatKinds[idx] == BilliardsMaidStateLogic.SeatKind.MAID
				|| this.boundMaidUuids[idx] != null;
	}

	private void tickShotClock(long tick) {
		int limit = BilliardsTablePlay.shotLimit(isPractice(), isSeriesLocked(), this.shotClockSeconds);
		if (limit == 0 || this.matchEngine.phase() == MatchPhase.FINISHED || !isSeriesPlayable()
				|| (this.shotDeadline == 0L && !isSeriesLocked() && !hasOccupiedSeat())) {
			if (this.shotDeadline != 0L || this.maidClockSequence != -1) {
				this.shotDeadline = 0L;
				this.maidClockSequence = -1;
				markDirtyAndSync();
			}
			return;
		}
		if (this.shotDeadline == 0L) {
			boolean maidTurn = isActiveSeatMaid();
			this.shotDeadline = tick + BilliardsTablePlay.turnDurationTicks(
					limit, maidTurn, BilliardsMaidStateLogic.MAX_TURN_TICKS);
			this.maidClockSequence = maidTurn ? this.shotSequence : -1;
			markDirtyAndSync();
		} else if (BilliardsTablePlay.isClockExpired(tick, this.shotDeadline)) {
			if (this.matchEngine.isSnookerMissDecisionPending()) {
				resolveSnookerMissDecision(false, null);
			} else if (this.matchEngine.expireTurn()) {
				this.shotSequence++;
				boolean maidTurn = isActiveSeatMaid();
				this.shotDeadline = tick + BilliardsTablePlay.turnDurationTicks(
						limit, maidTurn, BilliardsMaidStateLogic.MAX_TURN_TICKS);
				this.maidClockSequence = maidTurn ? this.shotSequence : -1;
				notifyNearby("message.ballsports.billiards.shot_timeout", false);
				markDirtyAndSync();
			}
		}
	}

	public void reserveMaidTurnTime() {
		if (this.shotDeadline == 0 || this.maidClockSequence == this.shotSequence) return;
		this.maidClockSequence = this.shotSequence;
		long minimum = this.level.getGameTime() + BilliardsMaidStateLogic.MAX_TURN_TICKS;
		if (this.shotDeadline < minimum) {
			this.shotDeadline = minimum;
			markDirtyAndSync();
		}
	}

	/** An unusable board must not keep a maid's seat forever, even with the shot clock disabled. */
	public void expireBlockedMaidTurn(UUID maidUuid) {
		if (this.level != null && !this.level.isClientSide() && isMaidSeated(maidUuid)
				&& canMaidAct(maidUuid) && this.matchEngine.expireTurn()) {
			this.shotSequence++;
			this.shotDeadline = 0L;
			this.maidClockSequence = -1;
			notifyNearby("message.ballsports.billiards.shot_timeout", false);
			markDirtyAndSync();
		}
	}

	public BilliardsMatchFormat getMatchFormat() {
		return this.matchFormat;
	}

	public void setMatchFormat(BilliardsMatchFormat format) {
		if (isSeriesLocked() || isPractice()) {
			return;
		}
		if (format == null || this.matchFormat == format) {
			return;
		}
		this.matchFormat = format;
		this.matchEngine.setFormat(format);
		markDirtyAndSync();
	}

	public TableDimensions getDimensions() {
		return this.dims;
	}

	public BilliardsMatchEngine getMatchEngine() {
		return this.matchEngine;
	}

	public EightBallRuleEngine getRuleEngine() {
		EightBallRuleEngine eight = this.matchEngine.asEightBallOrNull();
		if (eight != null) {
			return eight;
		}
		return new EightBallRuleEngine(
				this.dims,
				this.matchEngine.balls(),
				this.matchEngine.currentTeam(),
				BallGroup.OPEN,
				BallGroup.OPEN,
				this.matchEngine.phase());
	}

	public List<BallState> getBalls() {
		return this.matchEngine.balls();
	}

	public List<BallId> getPocketedTrayOrder() {
		return trayView;
	}

	public int activeBallCount() {
		int count = 0;
		List<BallState> balls = this.matchEngine.balls();
		for (int i = 0; i < balls.size(); i++) {
			if (!balls.get(i).isPocketed()) {
				count++;
			}
		}
		return count;
	}

	public int activeObjectBallCount() {
		BallState cue = this.matchEngine.findBall(BallId.CUE_BALL);
		return activeBallCount() - (cue != null && !cue.isPocketed() ? 1 : 0);
	}

	public boolean isShotInProgress() {
		return this.shotInProgress;
	}

	public boolean isRackingInProgress() {
		return this.rackAnimTicksRemaining > 0;
	}

	public int getRackAnimTicks() {
		return this.rackAnimTicksRemaining;
	}

	public void applyMotion(BilliardsMotionPayload sample) {
		if (level != null && level.isClientSide() && shotInProgress && sample.shot == shotSequence
				&& sample.rack == rackAnimSeq && sample.pos.equals(worldPosition)
				&& sample.apply(matchEngine.balls(), pocketedTrayOrder)) {
			sampleSequence++;
		}
	}

	public int getSampleSequence() {
		return sampleSequence;
	}

	public int getShotSequence() {
		return this.shotSequence;
	}

	public int getRackAnimSeq() {
		return this.rackAnimSeq;
	}

	public boolean isWithinHumanRackGrace(long worldTime) {
		return worldTime > 0L && worldTime < this.humanRackGraceUntilTick;
	}

	public int getMaidDifficulty() {
		return this.maidDifficulty;
	}

	public void setMaidDifficulty(int diff) {
		int clamped = diff == -1 ? -1 : BilliardsMaidStateLogic.clampMaidDifficulty(diff);
		if (this.maidDifficulty != clamped) {
			this.maidDifficulty = clamped;
			markDirtyAndSync();
		}
	}

	public BilliardsMaidStateLogic.SeatKind getSeatKind(int seatIdx) {
		int idx = clampIdx(seatIdx, MAX_SEATS);
		return this.seatKinds[idx];
	}

	public BilliardsMaidStateLogic.SeatKind getSeatKind(PlayerSeat seat) {
		int idx = this.matchEngine.turnTracker().activeSeatIndex(seat);
		return getSeatKind(idx);
	}

	public UUID getBoundMaidUuid(int seatIdx) {
		int idx = clampIdx(seatIdx, MAX_SEATS);
		return this.boundMaidUuids[idx];
	}

	public String getBoundMaidName(int seatIdx) {
		int idx = clampIdx(seatIdx, MAX_SEATS);
		return this.boundMaidNames[idx];
	}

	public Component seatText(int seatIdx) {
		int idx = clampIdx(seatIdx, MAX_SEATS);
		String key = BilliardsMaidStateLogic.seatLabelKey(this.matchFormat, idx, this.seatKinds[idx]);
		String boundName = this.boundMaidNames[idx];
		if (this.seatKinds[idx] == BilliardsMaidStateLogic.SeatKind.MAID && boundName != null && !boundName.isEmpty()) {
			return Component.translatable(key).append(" (").append(ParticipantNames.component(boundName)).append(")");
		}
		return Component.translatable(key);
	}

	public Component seatText(PlayerSeat team) {
		if (this.matchFormat == BilliardsMatchFormat.DOUBLES) {
			return Component.translatable(team == PlayerSeat.PLAYER_TWO
					? "message.ballsports.billiards.team.b"
					: "message.ballsports.billiards.team.a");
		}
		return seatText(team == PlayerSeat.PLAYER_TWO ? 1 : 0);
	}

	public Component activeShooterText() {
		return seatText(this.matchEngine.currentSeatIndex());
	}

	public Direction getFacing() {
		BlockState state = getBlockState();
		if (state != null && state.hasProperty(BilliardsTableBlock.FACING)) {
			return state.getValue(BilliardsTableBlock.FACING);
		}
		return Direction.EAST;
	}

	private void notifyNearby(String key, boolean overlay) {
		sendNearby(Component.translatable(key), overlay);
	}

	private void sendNearby(Component notice, boolean overlay) {
		if (this.level instanceof ServerLevel) {
			for (ServerPlayer player : ((ServerLevel) this.level).players()) {
				if (player.distanceToSqr(this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 0.5, this.worldPosition.getZ() + 0.5) <= 120.0) {
					if (overlay) player.sendOverlayMessage(notice); else player.sendSystemMessage(notice);
				}
			}
		}
	}

	private void notifyShotOutcome(Level world, BlockPos pos, EightBallRuleEngine.ShotOutcome outcome) {
		if (!(world instanceof ServerLevel) || outcome == null) {
			return;
		}
		ServerLevel sw = (ServerLevel) world;
		if (outcome.winner() != null || outcome.isFoul() || outcome.turnContinues()) {
			PlayerSeat favored = outcome.winner() != null ? outcome.winner() : this.matchEngine.currentTeam();
			int first = favored == PlayerSeat.PLAYER_ONE ? 0 : 1;
			java.util.List<UUID> humanPlayers = new java.util.ArrayList<UUID>();
			for (int i = 0; i < seatUuids.length; i++) {
				if (seatKinds[i] == BilliardsMaidStateLogic.SeatKind.PLAYER && seatUuids[i] != null) {
					humanPlayers.add(seatUuids[i]);
				}
			}
			MaidSpeech.result(sw, pos, MaidVoiceRules.Game.BILLIARDS,
					java.util.Arrays.asList(seatUuids[first], seatUuids[first + 2]),
					java.util.Arrays.asList(seatUuids[1 - first], seatUuids[3 - first]), outcome.winner() != null,
					humanPlayers);
		}
		Component notice;
		if (outcome.winner() != null) {
			if (isSeriesLocked()) {
				ScoreboardMatchRegistry.notifyBilliardsRackWon(sw, this.seriesBoard, pos, this.seriesSession,
						outcome.winner() == PlayerSeat.PLAYER_ONE ? 0 : 1);
				return;
			}
			grantStandaloneWinAdvancements(sw, outcome.winner());
			String winKey = this.gameMode == BilliardsGameMode.SNOOKER
					? "message.ballsports.billiards.snooker.win"
					: (this.gameMode == BilliardsGameMode.NINE_BALL
					? "message.ballsports.billiards.nine_ball.win"
					: "message.ballsports.billiards.win");
			notice = this.gameMode == BilliardsGameMode.SNOOKER
					? Component.translatable(winKey, this.seatText(outcome.winner()),
							this.matchEngine.teamAScore(), this.matchEngine.teamBScore())
							.withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
					: Component.translatable(winKey, this.seatText(outcome.winner()))
							.withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
		} else if (outcome.isFoul()) {
			if (this.gameMode == BilliardsGameMode.SNOOKER) {
				if (this.matchEngine.isSnookerMissDecisionPending()) {
					notice = Component.translatable("message.ballsports.billiards.snooker.foul_miss",
							this.matchEngine.lastSnookerFoulPenalty(),
							this.activeShooterText()).withStyle(ChatFormatting.GOLD);
				} else {
					notice = Component.translatable(outcome.foulType() == EightBallRuleEngine.FoulType.BALL_OFF_TABLE
							? "message.ballsports.billiards.snooker.off_table" : "message.ballsports.billiards.snooker.foul",
							this.matchEngine.lastSnookerFoulPenalty(),
							this.activeShooterText()).withStyle(ChatFormatting.RED);
				}
			} else {
				notice = Component.translatable(foulTranslationKey(outcome.foulType()),
						this.activeShooterText()).withStyle(ChatFormatting.RED);
			}
		} else if (outcome.groupsAssignedNow()) {
			notice = Component.translatable("message.ballsports.billiards.groups_assigned",
					groupText(this.matchEngine.eightBallGroupOf(PlayerSeat.PLAYER_ONE)),
					groupText(this.matchEngine.eightBallGroupOf(PlayerSeat.PLAYER_TWO))).withStyle(ChatFormatting.AQUA);
		} else if (outcome.turnContinues()) {
			if (this.gameMode == BilliardsGameMode.SNOOKER) {
				notice = Component.translatable("message.ballsports.billiards.snooker.score",
						this.matchEngine.lastSnookerPointsScored(),
						this.activeShooterText()).withStyle(ChatFormatting.GREEN);
			} else {
				notice = Component.translatable("message.ballsports.billiards.turn_continue",
						this.activeShooterText()).withStyle(ChatFormatting.GREEN);
			}
		} else {
			notice = Component.translatable("message.ballsports.billiards.turn_switch",
					this.activeShooterText()).withStyle(ChatFormatting.YELLOW);
		}
		sendNearby(notice, false);
	}

	private void recordBilliardsShotAdvancements(Level world, EightBallRuleEngine.ShotOutcome outcome) {
		if (!(world instanceof ServerLevel) || outcome == null) {
			return;
		}
		boolean legalPot = !outcome.isFoul() && !outcome.pocketedBalls().isEmpty();
		if (this.lastShooterUuid != null && legalPot) {
			if (!this.lastShooterUuid.equals(this.consecutivePotOwner)) {
				this.consecutivePotOwner = this.lastShooterUuid;
				this.consecutivePotShots = 1;
			} else {
				this.consecutivePotShots++;
			}
			ServerLevel sw = (ServerLevel) world;
			ServerPlayer shooter = sw.getServer() == null ? null
					: sw.getServer().getPlayerList().getPlayer(this.lastShooterUuid);
			if (shooter != null) {
				io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(shooter, "billiards_first_pot");
				if (this.consecutivePotShots >= 2) {
					io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(shooter, "billiards_trick_shot");
				}
			}
		} else {
			this.consecutivePotOwner = null;
			this.consecutivePotShots = 0;
		}
		this.lastShooterUuid = null;
	}

	private void grantStandaloneWinAdvancements(ServerLevel sw, PlayerSeat winner) {
		if (sw.getServer() == null) {
			return;
		}
		int first = winner == PlayerSeat.PLAYER_ONE ? 0 : 1;
		grantBilliardsSeat(sw, first, "billiards_win");
		grantBilliardsSeat(sw, first + 2, "billiards_win");
		boolean hasMaid = false;
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.seatUuids[i] != null && BilliardsMaidBridge.tryIsMaid(sw.getEntity(this.seatUuids[i]))) {
				hasMaid = true;
				break;
			}
		}
		if (hasMaid) {
			for (int i = 0; i < MAX_SEATS; i++) {
				grantBilliardsSeat(sw, i, "maid_sparring");
			}
		}
	}

	private void grantBilliardsSeat(ServerLevel sw, int seat, String advId) {
		if (seat < 0 || seat >= MAX_SEATS || this.seatUuids[seat] == null || sw.getServer() == null) {
			return;
		}
		ServerPlayer player = sw.getServer().getPlayerList().getPlayer(this.seatUuids[seat]);
		if (player != null) {
			io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(player, advId);
		}
	}

	private static Component groupText(BallGroup group) {
		if (group == BallGroup.SOLIDS) {
			return Component.translatable("hud.ballsports.billiards.group.solids");
		}
		if (group == BallGroup.STRIPES) {
			return Component.translatable("hud.ballsports.billiards.group.stripes");
		}
		return Component.translatable("hud.ballsports.billiards.group.open");
	}

	private static String foulTranslationKey(EightBallRuleEngine.FoulType foul) {
		if (foul == null) {
			return "message.ballsports.billiards.foul.scratch";
		}
		switch (foul) {
			case BALL_OFF_TABLE:
				return "message.ballsports.billiards.foul.off_table";
			case NO_BALL_HIT:
				return "message.ballsports.billiards.foul.no_hit";
			case WRONG_FIRST_CONTACT:
				return "message.ballsports.billiards.foul.wrong_first";
			case NO_RAIL_OR_POCKET:
				return "message.ballsports.billiards.foul.no_rail";
			case ILLEGAL_BREAK:
				return "message.ballsports.billiards.foul.illegal_break";
			case EARLY_EIGHT_BALL:
				return "message.ballsports.billiards.foul.early_eight";
			case SCRATCH_CUE_BALL:
			default:
				return "message.ballsports.billiards.foul.scratch";
		}
	}

	private void clearTrace() {
		this.shotElapsedSeconds = 0.0;
		this.traceFirstHit = null;
		this.tracePocketed.clear();
		this.traceOffTable.clear();
		this.traceAnyRailAfterFirst = false;
		this.traceObjHitRail.clear();
		this.traceBallCols = 0;
		this.traceRailCols = 0;
	}

	public void markDirtyAndSync() {
		setChanged();
		if (this.level != null && !this.level.isClientSide()) {
			io.github.hiroaaaa.ballsports.core.BlockEntitySync.send(this);
		}
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this, (be, lookup) -> ((BilliardsTableBlockEntity) be).createSyncNbt());
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registryLookup) {
		return createSyncNbt();
	}

	public CompoundTag createSyncNbt() {
		CompoundTag nbt = new CompoundTag();
		writeSharedNbt(nbt, true);
		return nbt;
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		CompoundTag nbt = new CompoundTag();
		writeSharedNbt(nbt, false);
		GameData.write(output, nbt);
	}

	@Override
	public void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		CompoundTag nbt = GameData.read(input);
		readSharedNbt(nbt);
	}

	private void writeSharedNbt(CompoundTag nbt, boolean forClientSync) {
		nbt.putBoolean("IsSnookerTable", this.snookerTable);
		nbt.putInt("GameMode", this.gameMode.id);
		nbt.putInt("MatchFormat", this.matchFormat.id);
		DoublesTurnTracker tt = this.matchEngine.turnTracker();
		nbt.putInt("TeamASub", tt.teamASubIndex());
		nbt.putInt("TeamBSub", tt.teamBSubIndex());

		nbt.putInt("Shooter", this.matchEngine.currentTeam().ordinal());
		nbt.putInt("P1Group", this.matchEngine.eightBallGroupOf(PlayerSeat.PLAYER_ONE).ordinal());
		nbt.putInt("P2Group", this.matchEngine.eightBallGroupOf(PlayerSeat.PLAYER_TWO).ordinal());
		nbt.putInt("Phase", this.matchEngine.phase().ordinal());
		PlayerSeat winner = this.matchEngine.winner();
		nbt.putInt("Winner", winner != null ? winner.ordinal() : -1);
		nbt.putInt("ScoreA", this.matchEngine.teamAScore());
		nbt.putInt("ScoreB", this.matchEngine.teamBScore());
		nbt.putInt("SnookerPhase", this.matchEngine.snookerTargetPhase().ordinal());
		nbt.putInt("SnookerClearIdx", this.matchEngine.snookerClearanceIndex());
		nbt.putBoolean("SnookerMissPending", this.matchEngine.isSnookerMissDecisionPending());
		nbt.putInt("SnookerMissCount", this.matchEngine.consecutiveSnookerMisses());
		nbt.putInt("SnookerMissPenalty", this.matchEngine.pendingSnookerMissPenalty());
		if (!forClientSync && this.matchEngine.isSnookerMissDecisionPending()
				&& this.matchEngine.pendingSnookerMissSnapshot() != null) {
			BilliardsMatchEngine.SnookerMissSnapshot snap = this.matchEngine.pendingSnookerMissSnapshot();
			CompoundTag ms = new CompoundTag();
			ms.putInt("Phase", snap.phaseBefore().ordinal());
			ms.putInt("TargetPhase", snap.targetPhaseBefore().ordinal());
			ms.putInt("ClearIdx", snap.clearanceIdxBefore());
			ms.putInt("Shooter", snap.shooterTeamBefore().ordinal());
			ms.putInt("TeamASub", snap.teamASubBefore());
			ms.putInt("TeamBSub", snap.teamBSubBefore());
			ms.putBoolean("CueRepo", snap.cueRepositionOpenBefore());
			ms.putInt("Penalty", snap.penaltyAwarded());
			if (this.pendingTraySnap != null) ms.putIntArray("Tray", numbers(this.pendingTraySnap));
			ms.put("Balls", writeBalls(snap.copyBalls()));
			nbt.put("SnookerMissSnap", ms);
		}
		if (!forClientSync) {
			if (this.shotInProgress) nbt.put("ActiveShot", writeActiveShot());
			if (this.consecutivePotOwner != null) {
				nbt.store("PotOwner", UUIDUtil.CODEC, this.consecutivePotOwner);
				nbt.putInt("PotCount", this.consecutivePotShots);
			}
		}
		nbt.putBoolean("ShotInProgress", this.shotInProgress);
		if (this.shotInProgress && !this.traceOffTable.isEmpty()) {
			nbt.putIntArray("OffTable", numbers(this.traceOffTable));
		}
		nbt.putBoolean("CueRepositionOpen", this.matchEngine.isCueRepositionOpen());
		nbt.putBoolean("Practice", isPractice());
		nbt.putInt("PracticeStreak", this.matchEngine.practiceStreak());
		nbt.putInt("ShotClockSeconds", this.shotClockSeconds);
		nbt.putLong("ShotDeadline", forClientSync ? this.shotDeadline : 0L);

		for (int i = 0; i < MAX_SEATS; i++) {
			nbt.putInt("Seat" + i + "Kind", this.seatKinds[i].ordinal());
			if (this.seatUuids[i] != null) {
				nbt.store("Seat" + i + "Uuid", UUIDUtil.CODEC, this.seatUuids[i]);
			}
			if (this.boundMaidUuids[i] != null) {
				nbt.store("Bound" + i + "Uuid", UUIDUtil.CODEC, this.boundMaidUuids[i]);
			}
			if (this.boundMaidNames[i] != null && !this.boundMaidNames[i].isEmpty()) {
				nbt.putString("Bound" + i + "Name", this.boundMaidNames[i]);
			}
		}

		nbt.putInt("RackAnimTicks", forClientSync ? this.rackAnimTicksRemaining : 0);
		nbt.putInt("ShotSequence", this.shotSequence);
		nbt.putInt("RackAnimSeq", this.rackAnimSeq);
		if (this.seriesSession != null && this.seriesBoard != null) {
			nbt.store("SeriesSession", UUIDUtil.CODEC, this.seriesSession);
			nbt.putLong("SeriesBoard", this.seriesBoard.asLong());
		}
		nbt.putInt("MaidDifficulty", this.maidDifficulty);
		nbt.putBoolean("MaidDifficultyOverride", this.maidDifficulty >= 0);

		nbt.putIntArray("TrayOrder", numbers(this.pocketedTrayOrder));
		nbt.put("Balls", writeBalls(this.matchEngine.balls()));
	}

	private static ListTag writeBalls(List<BallState> balls) {
		ListTag list = new ListTag();
		for (BallState b : balls) list.add(writeBallNbt(b));
		return list;
	}

	private static int[] numbers(java.util.Collection<BallId> ids) {
		int[] nums = new int[ids.size()];
		int i = 0;
		for (BallId id : ids) nums[i++] = id.number;
		return nums;
	}

	private void readNumbers(CompoundTag tag, String key, java.util.Collection<BallId> result, boolean includeCue) {
		result.clear();
		int[] numbers = tag.getIntArray(key).orElse(null);
		if (numbers == null || numbers.length > BallId.TOTAL_COUNT) return;
		for (int number : numbers) {
			if (number >= (includeCue ? 0 : 1) && number < this.matchEngine.balls().size()) {
				BallId id = BallId.byNumber(number);
				if (!result.contains(id)) result.add(id);
			}
		}
	}

	private CompoundTag writeActiveShot() {
		CompoundTag tag = new CompoundTag();
		tag.putDouble("Elapsed", shotElapsedSeconds);
		if (traceFirstHit != null) tag.putInt("First", traceFirstHit.number);
		tag.putIntArray("Pocketed", numbers(tracePocketed));
		tag.putIntArray("Rail", numbers(traceObjHitRail));
		tag.putBoolean("RailAfterFirst", traceAnyRailAfterFirst);
		tag.putInt("BallHits", traceBallCols);
		tag.putInt("RailHits", traceRailCols);
		if (lastShooterUuid != null) tag.store("Player", UUIDUtil.CODEC, lastShooterUuid);
		if (activeShotSnap != null) {
			tag.putBoolean("OnEight", activeShotSnap.wasOnEight());
			BallId lowest = activeShotSnap.lowestBefore();
			if (lowest != null) tag.putInt("Lowest", lowest.number);
			if (gameMode == BilliardsGameMode.SNOOKER) {
				tag.put("Before", writeBalls(activeShotSnap.copySnookerBalls()));
				if (activeTraySnap != null) tag.putIntArray("Tray", numbers(activeTraySnap));
			}
		}
		return tag;
	}

	private void readActiveShot(CompoundTag tag) {
		double elapsed = tag.getDoubleOr("Elapsed", 0.0);
		if (Double.isFinite(elapsed)) shotElapsedSeconds = Math.max(0, Math.min(elapsed, BilliardsPhysics.MAX_SIM_SECONDS));
		int first = tag.getIntOr("First", -1);
		if (first > 0 && first < matchEngine.balls().size()) traceFirstHit = BallId.byNumber(first);
		readNumbers(tag, "Pocketed", tracePocketed, true);
		readNumbers(tag, "Rail", traceObjHitRail, false);
		traceAnyRailAfterFirst = tag.getBooleanOr("RailAfterFirst", false);
		traceBallCols = Math.max(0, tag.getIntOr("BallHits", 0));
		traceRailCols = Math.max(0, tag.getIntOr("RailHits", 0));
		lastShooterUuid = tag.read("Player", UUIDUtil.CODEC).orElse(null);
		int lowest = tag.getIntOr("Lowest", -1);
		List<BallState> before = null;
		if (gameMode == BilliardsGameMode.SNOOKER) {
			before = readBalls(tag.getListOrEmpty("Before"), gameMode);
			activeTraySnap = new ArrayList<BallId>();
			readNumbers(tag, "Tray", activeTraySnap, false);
		}
		activeShotSnap = matchEngine.resumeShot(tag.getBooleanOr("OnEight", false),
				lowest > 0 && lowest <= 9 ? BallId.byNumber(lowest) : null, before);
	}

	private static CompoundTag writeBallNbt(BallState b) {
		CompoundTag entry = new CompoundTag();
		entry.putInt("id", b.id().number);
		entry.putDouble("x", b.x());
		entry.putDouble("z", b.z());
		entry.putDouble("vx", b.vx());
		entry.putDouble("y", b.y());
		entry.putDouble("vy", b.vy());
		entry.putDouble("vz", b.vz());
		entry.putDouble("st", b.spinTop());
		entry.putDouble("ss", b.spinSide());
		entry.putDouble("sdx", b.spinDirX());
		entry.putDouble("sdz", b.spinDirZ());
		entry.putFloat("qx", (float) b.rotationX());
		entry.putFloat("qy", (float) b.rotationY());
		entry.putFloat("qz", (float) b.rotationZ());
		entry.putFloat("qw", (float) b.rotationW());
		entry.putBoolean("p", b.isPocketed());
		entry.putInt("pid", b.pocketId());
		return entry;
	}

	/** Reject incomplete or duplicate racks before modifying the live table or its seat indices. */
	static List<BallState> readBalls(ListTag list, BilliardsGameMode mode) {
		int count = mode == BilliardsGameMode.SNOOKER ? BallId.TOTAL_COUNT
				: mode == BilliardsGameMode.NINE_BALL ? 10 : 16;
		if (list.size() != count) return null;
		int seen = 0;
		List<BallState> loaded = new ArrayList<BallState>(list.size());
		for (int i = 0; i < list.size(); i++) {
			CompoundTag entry = list.getCompoundOrEmpty(i);
			int number = entry.getIntOr("id", -1);
			if (number < 0 || number >= count || (seen & (1 << number)) != 0) return null;
			seen |= 1 << number;
			BallId id = BallId.byNumber(number);
			BallState b = new BallState(id, entry.getDoubleOr("x", 0.0), entry.getDoubleOr("z", 0.0));
			b.setVelocity(entry.getDoubleOr("vx", 0.0), entry.getDoubleOr("vz", 0.0));
			b.setVerticalMotion(entry.getDoubleOr("y", 0.0), entry.getDoubleOr("vy", 0.0));
			b.setSpinDirection(entry.getDoubleOr("sdx", 0.0), entry.getDoubleOr("sdz", 0.0));
			b.setSpinTop(entry.getDoubleOr("st", 0.0));
			b.setSpinSide(entry.getDoubleOr("ss", 0.0));
			b.setRotation(entry.getFloatOr("qx", 0.0F), entry.getFloatOr("qy", 0.0F), entry.getFloatOr("qz", 0.0F), entry.getFloatOr("qw", 0.0F));
			if (!Double.isFinite(b.x()) || !Double.isFinite(b.z()) || !Double.isFinite(b.y())
					|| !Double.isFinite(b.vx()) || !Double.isFinite(b.vy()) || !Double.isFinite(b.vz())
					|| !Double.isFinite(b.spinTop()) || !Double.isFinite(b.spinSide())
					|| !Double.isFinite(b.spinDirX()) || !Double.isFinite(b.spinDirZ())) return null;
			if (entry.getBooleanOr("p", false)) {
				int pocket = entry.getIntOr("pid", 0);
				if (pocket != BallState.OFF_TABLE && (pocket < 0 || pocket > 5)) return null;
				b.markPocketed(pocket);
			}
			loaded.add(b);
		}
		return loaded;
	}

	private void readSharedNbt(CompoundTag nbt) {
		if (!nbt.getList("Balls").isPresent()) {
			return;
		}
		boolean snooker = nbt.getBooleanOr("IsSnookerTable", this.snookerTable);
		BilliardsGameMode loadedMode = nbt.getInt("GameMode").isPresent()
				? BilliardsGameMode.byId(nbt.getIntOr("GameMode", 0))
				: (snooker ? BilliardsGameMode.SNOOKER : BilliardsGameMode.EIGHT_BALL);
		boolean practice = nbt.getBooleanOr("Practice", false) && !nbt.read("SeriesSession", UUIDUtil.CODEC).isPresent();
		if (snooker && !practice) {
			loadedMode = BilliardsGameMode.SNOOKER;
		}
		List<BallState> loaded = readBalls(nbt.getListOrEmpty("Balls"), loadedMode);
		if (loaded == null) return;
		if (this.level instanceof ServerLevel) {
			unindexSeriesMaids();
			unindexBoundMaids();
		}
		this.snookerTable = snooker;
		this.gameMode = loadedMode;
		this.dims = this.snookerTable ? TableDimensions.snooker()
				: TableDimensions.STANDARD_CHINESE_EIGHT_BALL;
		this.matchFormat = nbt.getInt("MatchFormat").isPresent()
				? BilliardsMatchFormat.byId(nbt.getIntOr("MatchFormat", 0))
				: BilliardsMatchFormat.SINGLES;

		PlayerSeat[] seats = PlayerSeat.values();
		BallGroup[] groups = BallGroup.values();
		MatchPhase[] phases = MatchPhase.values();
		SnookerTargetPhase[] sPhases = SnookerTargetPhase.values();

		boolean hasP1Key = nbt.getInt("P1Group").isPresent();
		boolean hasP2Key = nbt.getInt("P2Group").isPresent();
		int loadedRackSeq = nbt.getIntOr("RackAnimSeq", 0);
		int sOrd = clampIdx(nbt.getIntOr("Shooter", 0), seats.length);
		int g1Ord = clampIdx(nbt.getIntOr("P1Group", 0), groups.length);
		int g2Ord = clampIdx(nbt.getIntOr("P2Group", 0), groups.length);
		int pOrd = clampIdx(nbt.getIntOr("Phase", 0), phases.length);
		int spOrd = clampIdx(nbt.getIntOr("SnookerPhase", 0), sPhases.length);
		int winnerOrd = nbt.getInt("Winner").isPresent() ? nbt.getIntOr("Winner", 0) : -1;
		PlayerSeat winSeat = (winnerOrd >= 0 && winnerOrd < seats.length) ? seats[winnerOrd] : null;
		BallGroup[] resolvedGroups = resolveLoadedGroups(
				this.matchEngine, this.rackAnimSeq, this.gameMode, practice, phases[pOrd], loadedRackSeq,
				hasP1Key, groups[g1Ord], hasP2Key, groups[g2Ord]);

		this.matchEngine = new BilliardsMatchEngine(
				this.gameMode,
				this.matchFormat,
				this.dims,
				loaded,
				seats[sOrd],
				resolvedGroups[0],
				resolvedGroups[1],
				phases[pOrd],
				winSeat,
				nbt.getIntOr("TeamASub", 0),
				nbt.getIntOr("TeamBSub", 0),
				sPhases[spOrd],
				nbt.getIntOr("SnookerClearIdx", 0),
				nbt.getIntOr("ScoreA", 0),
				nbt.getIntOr("ScoreB", 0));
		this.matchEngine.restorePractice(practice, nbt.getIntOr("PracticeStreak", 0));
		boolean missPending = nbt.getBooleanOr("SnookerMissPending", false);
		int missCount = nbt.getIntOr("SnookerMissCount", 0);
		int missPenalty = nbt.getIntOr("SnookerMissPenalty", 0);
		BilliardsMatchEngine.SnookerMissSnapshot restoredSnap = null;
		this.pendingTraySnap = null;
		if (missPending && nbt.getCompound("SnookerMissSnap").isPresent()) {
			CompoundTag ms = nbt.getCompoundOrEmpty("SnookerMissSnap");
			List<BallState> mBalls = readBalls(ms.getListOrEmpty("Balls"), BilliardsGameMode.SNOOKER);
			if (mBalls != null) {
				restoredSnap = new BilliardsMatchEngine.SnookerMissSnapshot(
						mBalls,
						phases[clampIdx(ms.getIntOr("Phase", 0), phases.length)],
						sPhases[clampIdx(ms.getIntOr("TargetPhase", 0), sPhases.length)],
						ms.getIntOr("ClearIdx", 0),
						seats[clampIdx(ms.getIntOr("Shooter", 0), seats.length)],
						ms.getIntOr("TeamASub", 0),
						ms.getIntOr("TeamBSub", 0),
						ms.getBooleanOr("CueRepo", false),
						ms.getIntOr("Penalty", 0));
				if (ms.contains("Tray")) {
					this.pendingTraySnap = new ArrayList<BallId>();
					readNumbers(ms, "Tray", this.pendingTraySnap, false);
				}
			}
		}
		this.matchEngine.restoreSnookerMissState(missPending, restoredSnap, missCount, missPenalty);
		this.shotClockSeconds = Math.max(0, Math.min(60, nbt.getIntOr("ShotClockSeconds", 0)));
		this.shotDeadline = practice ? 0L : nbt.getLongOr("ShotDeadline", 0L);
		this.shotSequence = nbt.getIntOr("ShotSequence", 0);
		this.sampleSequence++;
		this.shotInProgress = nbt.getBooleanOr("ShotInProgress", false);
		clearTrace();
		this.activeShotSnap = null;
		this.activeTraySnap = null;
		this.lastShooterUuid = null;
		this.consecutivePotOwner = nbt.read("PotOwner", UUIDUtil.CODEC).orElse(null);
		this.consecutivePotShots = this.consecutivePotOwner == null ? 0 : Math.max(0, nbt.getIntOr("PotCount", 0));
		if (this.shotInProgress) {
			readNumbers(nbt, "OffTable", this.traceOffTable, true);
			nbt.getCompound("ActiveShot").ifPresent(this::readActiveShot);
		}
		this.seriesSession = nbt.read("SeriesSession", UUIDUtil.CODEC).isPresent() && nbt.contains("SeriesBoard")
				? nbt.read("SeriesSession", UUIDUtil.CODEC).orElse(null) : null;
		this.seriesBoard = this.seriesSession != null ? BlockPos.of(nbt.getLongOr("SeriesBoard", 0L)) : null;
		this.matchEngine.setCueRepositionOpen(!this.shotInProgress && nbt.getBooleanOr("CueRepositionOpen", false));

		BilliardsMaidStateLogic.SeatKind[] skValues = BilliardsMaidStateLogic.SeatKind.values();
		for (int i = 0; i < MAX_SEATS; i++) {
			this.seatKinds[i] = skValues[clampIdx(nbt.getIntOr("Seat" + i + "Kind", 0), skValues.length)];
			this.seatUuids[i] = nbt.read("Seat" + i + "Uuid", UUIDUtil.CODEC).orElse(null);
			this.boundMaidUuids[i] = nbt.read("Bound" + i + "Uuid", UUIDUtil.CODEC).orElse(null);
			this.boundMaidNames[i] = nbt.getString("Bound" + i + "Name").isPresent()
					? nbt.getStringOr("Bound" + i + "Name", "")
					: "";
		}
		// Backward-compatibility migration from legacy Seat1/Seat2 keys if Seat0 not present
		if (!nbt.contains("Seat0Kind") && nbt.contains("Seat1Kind")) {
			this.seatKinds[0] = skValues[clampIdx(nbt.getIntOr("Seat1Kind", 0), skValues.length)];
			this.seatKinds[1] = skValues[clampIdx(nbt.getIntOr("Seat2Kind", 0), skValues.length)];
			this.seatUuids[0] = nbt.read("Seat1Uuid", UUIDUtil.CODEC).orElse(null);
			this.seatUuids[1] = nbt.read("Seat2Uuid", UUIDUtil.CODEC).orElse(null);
		}
		if (!isPractice() && !isSeriesLocked()) {
			BilliardsMaidStateLogic.repairBoundSeats(MAX_SEATS, this.seatUuids, this.seatKinds, this.boundMaidUuids);
		}

		if (this.level instanceof ServerLevel && !isRemoved()) {
			indexBoundMaids();
			if (this.seriesSession != null) indexSeriesMaids();
		}

		this.rackAnimSeq = loadedRackSeq;
		if (this.level != null && this.level.isClientSide()) {
			this.rackAnimTicksRemaining = Math.max(0, nbt.getIntOr("RackAnimTicks", 0));
		} else {
			this.rackAnimTicksRemaining = 0;
		}
		if (nbt.getInt("MaidDifficulty").isPresent()) {
			int saved = nbt.getIntOr("MaidDifficulty", 0);
			this.maidDifficulty = saved < 0 || (saved == 1 && !nbt.getBooleanOr("MaidDifficultyOverride", false))
					? -1 : BilliardsMaidStateLogic.clampMaidDifficulty(saved);
		}

		readNumbers(nbt, "TrayOrder", this.pocketedTrayOrder, false);
		reconcileTray(loaded, this.pocketedTrayOrder);
	}

	/** Keep known pot order, then recover any missing balls in the saved rack's order. */
	static void reconcileTray(List<BallState> balls, List<BallId> tray) {
		int missing = 0;
		for (int i = 0; i < balls.size(); i++) {
			BallState ball = balls.get(i);
			if (ball.isPocketed() && ball.pocketId() != BallState.OFF_TABLE && ball.id().isObjectBall()) {
				missing |= 1 << ball.id().number;
			}
		}
		for (int i = 0; i < tray.size();) {
			int bit = 1 << tray.get(i).number;
			if ((missing & bit) == 0) {
				tray.remove(i);
			} else {
				missing &= ~bit;
				i++;
			}
		}
		for (int i = 0; missing != 0 && i < balls.size(); i++) {
			BallId id = balls.get(i).id();
			if ((missing & (1 << id.number)) != 0) tray.add(id);
		}
	}

	public static BallGroup[] resolveLoadedGroups(BilliardsMatchEngine existing,
												  int existingRackSeq,
												  BilliardsGameMode loadedMode,
												  boolean practice,
												  MatchPhase loadedPhase,
												  int loadedRackSeq,
												  boolean hasP1Key,
												  BallGroup loadedP1,
												  boolean hasP2Key,
												  BallGroup loadedP2) {
		BallGroup[] norm = EightBallRuleEngine.normalizeGroupPair(loadedP1, loadedP2);
		if (loadedMode == BilliardsGameMode.EIGHT_BALL && !practice && loadedPhase != MatchPhase.BREAK_READY
				&& existing != null && existing.mode() == BilliardsGameMode.EIGHT_BALL && !existing.isPractice()
				&& loadedRackSeq == existingRackSeq) {
			BallGroup existingP1 = existing.eightBallGroupOf(PlayerSeat.PLAYER_ONE);
			BallGroup existingP2 = existing.eightBallGroupOf(PlayerSeat.PLAYER_TWO);
			if ((existingP1 != BallGroup.OPEN || existingP2 != BallGroup.OPEN)
					&& (!hasP1Key || !hasP2Key || (norm[0] == BallGroup.OPEN && norm[1] == BallGroup.OPEN))) {
				return EightBallRuleEngine.normalizeGroupPair(existingP1, existingP2);
			}
		}
		return norm;
	}

	private static int clampIdx(int idx, int len) {
		if (idx < 0 || idx >= len) {
			return 0;
		}
		return idx;
	}

	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		onTableBroken();
		super.preRemoveSideEffects(pos, state);
	}
}
