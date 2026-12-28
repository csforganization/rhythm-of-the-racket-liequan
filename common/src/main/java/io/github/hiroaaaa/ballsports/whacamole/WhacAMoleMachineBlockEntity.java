package io.github.hiroaaaa.ballsports.whacamole;

import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;

import io.github.hiroaaaa.ballsports.core.match.ParticipantNames;
import io.github.hiroaaaa.ballsports.core.util.GameData;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.whacamole.core.MaidActionState;
import io.github.hiroaaaa.ballsports.whacamole.core.MoleType;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleEngine;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleGeometry;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacGameMode;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacHoleState;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacMaidAiPlanner;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacPhase;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * BlockEntity driving server-authoritative Whac-A-Mole gameplay, dual-machine PK pairing,
 * maid AI planning & safe teleport recovery, restrained sound FX, particles, subtitles,
 * and lightweight client state sync.
 */
public class WhacAMoleMachineBlockEntity extends BlockEntity {
    public static final int SYNC_INTERVAL_TICKS = 2;
    public static final double SYNC_RADIUS_SQ = 36.0 * 36.0;
    public static final double SUBTITLE_RADIUS = 16.0;
    public static final int RESULT_DISPLAY_TICKS = 140; // 7s post-round display
    private static final int RESTART_PAUSE_TICKS = 2 * WhacAMoleEngine.MIN_SWING_COOLDOWN_TICKS;

    private final WhacAMoleEngine engine = new WhacAMoleEngine(new Random());
    private final WhacMaidAiPlanner maidAi = new WhacMaidAiPlanner();
    private final Random fxRandom = new Random();

    // Server-side match bookkeeping
    private WhacGameMode selectedMode = WhacGameMode.SOLO;
    private UUID playerA;
    private UUID playerB;
    private UUID maidId;
    private BlockPos partnerPos;
    private boolean isSecondaryPkMachine = false;
    private int maidTier = 2;
    private long lastSyncedTick = -1L;
    private int resultDisplayTicks = 0;
    private int lastResultClickTicks = RESULT_DISPLAY_TICKS;
    private boolean noSpotWarned = false;
    private int lastResultScoreA = 0;
    private int lastResultScoreB = 0;

    // Client mirror snapshot (updated by S2C_SYNC / chunk NBT)
    private boolean clientRunning = false;
    private WhacGameMode clientMode = WhacGameMode.SOLO;
    private WhacPhase clientPhase = WhacPhase.WARMUP;
    private int clientRemainingTicks = 0;
    private int clientScoreA = 0;
    private int clientScoreB = 0;
    private int clientCombo = 0;
    private int clientMaxCombo = 0;
    private int clientResultTicks = 0;
    private boolean clientFever = false;
    private final WhacHoleState[] clientHoles = new WhacHoleState[WhacAMoleEngine.GRID_SIZE];
    private VoxelShape clientPickShape;
    private MaidActionState clientMaidAction = MaidActionState.NONE;
    private int clientMaidTargetHole = -1;
    private int clientMaidEntityId = -1;

    public WhacAMoleMachineBlockEntity(BlockPos pos, BlockState state) {
        super(WhacAMole.MACHINE_TYPE, pos, state);
        for (int i = 0; i < WhacAMoleEngine.GRID_SIZE; i++) {
            clientHoles[i] = new WhacHoleState();
        }
    }

    public Direction facing() {
        BlockState s = getBlockState();
        if (s != null && s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return s.getValue(BlockStateProperties.HORIZONTAL_FACING);
        }
        return Direction.NORTH;
    }

    public boolean isRunning() {
        return level != null && level.isClientSide() ? clientRunning : engine.isRunning();
    }

    public UUID getMaidId() {
        return maidId;
    }

    public WhacGameMode getSelectedMode() {
        return level != null && level.isClientSide() ? clientMode : selectedMode;
    }

    public WhacGameMode getClientMode() {
        return clientMode;
    }

    public WhacPhase getClientPhase() {
        return clientPhase;
    }

    public int getClientRemainingTicks() {
        return clientRemainingTicks;
    }

    public int getClientScoreA() {
        return clientScoreA;
    }

    public int getClientScoreB() {
        return clientScoreB;
    }

    public int getClientCombo() {
        return clientCombo;
    }

    public int getClientMaxCombo() {
        return clientMaxCombo;
    }

    public boolean isClientFever() {
        return clientFever;
    }

    public int getClientResultTicks() {
        return clientResultTicks;
    }

    public WhacHoleState getClientHole(int index) {
        return clientHoles[index];
    }

    VoxelShape pickShape(VoxelShape cabinet) {
        if (!clientRunning) return cabinet;
        if (clientPickShape == null) {
            clientPickShape = WhacAMoleMachineBlock.withTargets(cabinet,
                    WhacAMoleMachineBlock.facingToYawDegrees(facing()), clientHoles);
        }
        return clientPickShape;
    }

    public MaidActionState getClientMaidAction() {
        return clientMaidAction;
    }

    public int getClientMaidTargetHole() {
        return clientMaidTargetHole;
    }

    public int getClientMaidEntityId() {
        return clientMaidEntityId;
    }

    public boolean hasParticipant(UUID id) {
        if (id == null) {
            return false;
        }
        return id.equals(playerA) || id.equals(playerB) || id.equals(maidId);
    }

    public void cycleMode(ServerPlayer player) {
        if (engine.isRunning()) {
            player.sendOverlayMessage(Component.translatable("message.ballsports.whac.busy").withStyle(ChatFormatting.YELLOW));
            return;
        }
        selectedMode = selectedMode.next();
        setChanged();
        broadcastSync();
        player.sendOverlayMessage(Component.translatable("message.ballsports.whac.mode_switched",
                Component.translatable(selectedMode.getTranslationKey())).withStyle(ChatFormatting.AQUA));
        playSoftSound(SoundEvents.NOTE_BLOCK_HAT.value(), 0.40F, 1.35F);
    }

    static boolean isTrailingSwing(int resultTicks, int previousClickTicks) {
        return resultTicks > 0 && previousClickTicks - resultTicks < RESTART_PAUSE_TICKS;
    }

    public void tryStartGame(ServerPlayer starter) {
        if (!(level instanceof ServerLevel)) {
            return;
        }
        ServerLevel sw = (ServerLevel) level;
        if (engine.isRunning()) {
            return;
        }
        // Whacking and starting share the same click. Wait for a gap in auto-repeat
        // while showing the result, without extending the result timer.
        if (isTrailingSwing(resultDisplayTicks, lastResultClickTicks)) {
            lastResultClickTicks = resultDisplayTicks;
            return;
        }

        // A waiting player may have practiced on the first machine. Start both clocks together.
        WhacAMoleMachineBlockEntity waitingPartner = findAdjacentPartner(sw);
        if (waitingPartner != null && waitingPartner.engine.isRunning()
                && waitingPartner.engine.getMode() == WhacGameMode.PK_PVP
                && waitingPartner.playerB == null && worldPosition.equals(waitingPartner.partnerPos)) {
            if (starter.getUUID().equals(waitingPartner.playerA)) {
                starter.sendOverlayMessage(Component.translatable("message.ballsports.whac.waiting_p2").withStyle(ChatFormatting.AQUA));
                return;
            }
            UUID host = waitingPartner.playerA;
            waitingPartner.beginRound(WhacGameMode.PK_PVP, host, starter.getUUID(), null, worldPosition, false);
            beginRound(WhacGameMode.PK_PVP, starter.getUUID(), host, null, waitingPartner.worldPosition, true);
            starter.sendOverlayMessage(Component.translatable("message.ballsports.whac.pk_joined").withStyle(ChatFormatting.GREEN));
            notifyPlayer(sw, host, "message.ballsports.whac.pk_started", ChatFormatting.GREEN);
            return;
        }

        if (selectedMode == WhacGameMode.SOLO) {
            beginRound(WhacGameMode.SOLO, starter.getUUID(), null, null, null, false);
            starter.sendOverlayMessage(Component.translatable("message.ballsports.whac.started_solo").withStyle(ChatFormatting.GREEN));
            return;
        }

        if (selectedMode == WhacGameMode.COOP) {
            ServerPlayer ally = findNearbyPlayer(sw, starter.getUUID(), 6.0);
            beginRound(WhacGameMode.COOP, starter.getUUID(), ally != null ? ally.getUUID() : null, null, null, false);
            if (ally != null) {
                ally.sendOverlayMessage(Component.translatable("message.ballsports.whac.started_coop").withStyle(ChatFormatting.GREEN));
            }
            starter.sendOverlayMessage(Component.translatable(ally != null
                    ? "message.ballsports.whac.started_coop"
                    : "message.ballsports.whac.started_coop_solo").withStyle(ChatFormatting.GREEN));
            return;
        }

        // Dual-machine PK modes require an adjacent side-by-side machine.
        WhacAMoleMachineBlockEntity partner = waitingPartner;
        if (partner == null) {
            starter.sendOverlayMessage(Component.translatable("message.ballsports.whac.need_partner").withStyle(ChatFormatting.RED));
            return;
        }
        if (partner.engine.isRunning()) {
            starter.sendOverlayMessage(Component.translatable("message.ballsports.whac.partner_busy").withStyle(ChatFormatting.YELLOW));
            return;
        }

        if (selectedMode == WhacGameMode.PK_PVP) {
            ServerPlayer opponent = findNearbyPlayer(sw, starter.getUUID(), 6.5);
            if (opponent == null) {
                // Start solo lane waiting for player 2 to right-click the partner machine.
                beginRound(WhacGameMode.PK_PVP, starter.getUUID(), null, null, partner.worldPosition, false);
                starter.sendOverlayMessage(Component.translatable("message.ballsports.whac.waiting_p2").withStyle(ChatFormatting.AQUA));
                return;
            }
            beginRound(WhacGameMode.PK_PVP, starter.getUUID(), opponent.getUUID(), null, partner.worldPosition, false);
            partner.beginRound(WhacGameMode.PK_PVP, opponent.getUUID(), starter.getUUID(), null, this.worldPosition, true);
            starter.sendOverlayMessage(Component.translatable("message.ballsports.whac.pk_started").withStyle(ChatFormatting.GREEN));
            opponent.sendOverlayMessage(Component.translatable("message.ballsports.whac.pk_started").withStyle(ChatFormatting.GREEN));
            return;
        }

        // PK_PVM (Player vs Maid)
        Entity maid = WhacAMoleServer.maidBridge.findAvailableMaid(sw, partner.worldPosition, starter);
        if (maid == null) {
            starter.sendOverlayMessage(Component.translatable("message.ballsports.whac.no_maid").withStyle(ChatFormatting.YELLOW));
            return;
        }
        int tier = WhacAMoleServer.maidBridge.getMaidDifficulty(maid);
        beginRound(WhacGameMode.PK_PVM, starter.getUUID(), null, null, partner.worldPosition, false);
        partner.maidTier = tier;
        partner.beginRound(WhacGameMode.PK_PVM, null, starter.getUUID(), maid.getUUID(), this.worldPosition, true);
        Vec3 stand = partner.findSafeStandPos(sw);
        if (stand != null) {
            WhacAMoleServer.maidBridge.onMaidPrepare(maid, stand, Vec3.atCenterOf(partner.worldPosition));
        }
        starter.sendOverlayMessage(Component.translatable("message.ballsports.whac.pvm_started",
                ParticipantNames.component(ParticipantNames.snapshot(maid))).withStyle(ChatFormatting.LIGHT_PURPLE));
        MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid, "voice.ballsports.whac.start",
                collectHumanParticipants(), SUBTITLE_RADIUS, false, true);
    }

    private void beginRound(WhacGameMode mode, UUID pA, UUID pB, UUID maid, BlockPos partner, boolean secondary) {
        this.selectedMode = mode;
        this.playerA = pA;
        this.playerB = pB;
        this.maidId = maid;
        this.partnerPos = partner;
        this.isSecondaryPkMachine = secondary;
        this.resultDisplayTicks = 0;
        this.lastResultClickTicks = RESULT_DISPLAY_TICKS;
        this.noSpotWarned = false;
        this.maidAi.reset();
        this.engine.start(mode);
        WhacAMoleServer.track(this);
        playSoftSound(SoundEvents.NOTE_BLOCK_BELL.value(), 0.50F, 1.15F);
        broadcastMaidPose(MaidActionState.READY, -1, 0);
        setChanged();
        broadcastSync();
    }

    public static void tickServer(Level world, BlockPos pos, BlockState state, WhacAMoleMachineBlockEntity be) {
        if (!(world instanceof ServerLevel) || !world.hasChunkAt(pos)) {
            return;
        }
        ServerLevel sw = (ServerLevel) world;
        if (be.resultDisplayTicks > 0) {
            be.resultDisplayTicks--;
            if (be.resultDisplayTicks == 0) {
                be.broadcastSync();
            }
        }
        if (!be.engine.isRunning()) {
            return;
        }
        if (!BallSportsServerConfig.isBlockEnabled(state)) {
            be.abortGame("message.ballsports.whac.aborted");
            return;
        }

        WhacAMoleServer.track(be);
        long nowTick = sw.getGameTime();
        boolean prevFever = be.engine.isFever();

        // Check away timeout (>8 blocks for 5s = 100 ticks) on human participants belonging to this machine.
        if (be.maidId == null) {
            boolean anyInRange = false;
            if (be.playerA != null && isPlayerInRange(sw, be.playerA, pos)) {
                anyInRange = true;
            }
            if (be.playerB != null && be.engine.getMode() == WhacGameMode.COOP
                    && isPlayerInRange(sw, be.playerB, pos)) {
                anyInRange = true;
            }
            if (be.engine.updateAwayStatus(anyInRange)) {
                be.abortGame("message.ballsports.whac.away_timeout");
                return;
            }
        }

        WhacAMoleMachineBlockEntity partner = null;
        if (be.engine.getMode().isDualMachinePk()) {
            partner = be.getPartner(sw);
            boolean waiting = be.engine.getMode() == WhacGameMode.PK_PVP && be.playerB == null;
            if (partner == null || (waiting ? partner.isRunning() : !be.pairedWith(partner))) {
                be.abortGame("message.ballsports.whac.aborted_broken");
                return;
            }
        }

        // Advance simulation clock & spawning
        boolean finished = be.engine.tick(nowTick);

        if (!prevFever && be.engine.isFever()) {
            be.playSoftSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.55F, 1.50F);
            be.spawnWorldParticles(sw, ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 1.25, pos.getZ() + 0.5, 14, 0.35, 0.25, 0.35);
            if (be.maidId != null) {
                Entity maid = sw.getEntity(be.maidId);
                if (maid != null) {
                    MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid, "voice.ballsports.whac.fever",
                            be.collectHumanParticipants(), SUBTITLE_RADIUS, false, true);
                }
            }
        }

        // Drive Maid AI on maid-owned PK machine
        if (be.maidId != null && !finished) {
            be.tickMaidAi(sw, nowTick);
        }

        if (finished) {
            // Whichever lane ticks first, settle in the primary player's order exactly once.
            if (partner != null && be.isSecondaryPkMachine) {
                partner.settleRound(sw, be);
            } else {
                be.settleRound(sw, partner);
            }
            return;
        }

        // Periodic compact sync (every 2 ticks = 10Hz) keeps animations crisp and light.
        if (nowTick - be.lastSyncedTick >= SYNC_INTERVAL_TICKS) {
            be.broadcastSync();
        }
    }

    private void tickMaidAi(ServerLevel sw, long nowTick) {
        Entity maid = sw.getEntity(maidId);
        if (maid == null || !maid.isAlive() || !WhacAMoleServer.maidBridge.isMaidValidForGame(maid)) {
            abortGame("message.ballsports.whac.maid_left");
            return;
        }
        Vec3 standSpot = findSafeStandPos(sw);
        if (standSpot != null && !LoadedArea.seat(sw, maid, standSpot)) return;
        // Adjacent cabinets can be a single block apart. Stop inside this lane only.
        boolean atStation = standSpot != null && maid.distanceToSqr(standSpot) <= 0.45 * 0.45;

        if (!atStation) {
            if (standSpot != null) {
                WhacAMoleServer.maidBridge.onMaidMoveToward(maid, standSpot);
            }
            if (maidAi.updateStuck(false)) {
                if (standSpot != null) {
                    maid.setDeltaMovement(Vec3.ZERO);
                    maid.hurtMarked = true;
                    maid.snapTo(standSpot.x, standSpot.y, standSpot.z,
                            facing().getOpposite().toYRot(), 0.0F);
                    spawnWorldParticles(sw, ParticleTypes.PORTAL, standSpot.x, standSpot.y + 0.6, standSpot.z, 10, 0.25, 0.35, 0.25);
                    noSpotWarned = false;
                } else if (!noSpotWarned) {
                    noSpotWarned = true;
                    notifyHumans("message.ballsports.whac.maid_no_stand_spot", ChatFormatting.YELLOW);
                }
            }
            return;
        }

        maidAi.updateStuck(true);
        WhacAMoleServer.maidBridge.onMaidStopMove(maid);

        // Keep maid facing the arcade deck.
        double[] offset = WhacAMoleGeometry.localToWorldOffset(0.5, 0.5,
                WhacAMoleMachineBlock.facingToYawDegrees(facing()));
        Vec3 lookAt = new Vec3(worldPosition.getX() + offset[0], worldPosition.getY() + WhacAMoleGeometry.DECK_Y, worldPosition.getZ() + offset[1]);
        double dx = lookAt.x - maid.getX();
        double dz = lookAt.z - maid.getZ();
        float yaw = (float) (Math.atan2(-dx, dz) * (180.0 / Math.PI));
        maid.setYRot(yaw);
        maid.setYHeadRot(yaw);

        MaidActionState prevAction = maidAi.getActionState();
        int holeToHit = maidAi.tickDecision(engine, maidTier, nowTick, fxRandom);
        if (holeToHit >= 0) {
            WhacAMoleEngine.HitResult res = engine.whack(maidId, holeToHit, false, nowTick);
            if (res.outcome != WhacAMoleEngine.HitOutcome.IGNORED_COOLDOWN
                    && res.outcome != WhacAMoleEngine.HitOutcome.IGNORED_STUNNED
                    && res.outcome != WhacAMoleEngine.HitOutcome.IGNORED_NOT_RUNNING) {
                WhacAMoleServer.maidBridge.onMaidSwingArm(maid);
                handleHitFeedback(sw, maid, res);
                if (res.outcome == WhacAMoleEngine.HitOutcome.HIT_BOMB) {
                    maidAi.triggerBombedDizzy();
                    MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid, "voice.ballsports.whac.bomb",
                            collectHumanParticipants(), SUBTITLE_RADIUS, false, true);
                } else if (res.outcome == WhacAMoleEngine.HitOutcome.HIT_GOLDEN) {
                    maidAi.triggerCheer(26);
                    spawnWorldParticles(sw, ParticleTypes.HEART, maid.getX(), maid.getY() + 1.5, maid.getZ(), 5, 0.3, 0.2, 0.3);
                    MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid, "voice.ballsports.whac.golden",
                            collectHumanParticipants(), SUBTITLE_RADIUS, false, true);
                } else if (res.outcome == WhacAMoleEngine.HitOutcome.MISS) {
                    maidAi.triggerMissPout();
                    MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid, "voice.ballsports.whac.miss",
                            collectHumanParticipants(), SUBTITLE_RADIUS, false, true);
                } else {
                    boolean feverRush = engine.isFever() || engine.getCombo() >= WhacAMoleEngine.FEVER_COMBO_THRESHOLD;
                    maidAi.triggerSmash(holeToHit, feverRush);
                }
                broadcastMaidPose(maidAi.getActionState(), holeToHit, maidAi.getActionTicks());
                broadcastSync();
                return;
            }
        }
        if (maidAi.getActionState() != prevAction || (nowTick % 4 == 0)) {
            broadcastMaidPose(maidAi.getActionState(), maidAi.getTargetHole(), maidAi.getActionTicks());
        }
    }

    public void handlePlayerWhack(ServerPlayer player, int holeIndex, boolean goldHammer) {
        if (!(level instanceof ServerLevel) || !engine.isRunning()) {
            return;
        }
        ServerLevel sw = (ServerLevel) level;
        UUID pid = player.getUUID();
        if (engine.getMode() == WhacGameMode.SOLO && !pid.equals(playerA)) {
            player.sendOverlayMessage(Component.translatable("message.ballsports.whac.not_your_machine").withStyle(ChatFormatting.YELLOW));
            return;
        }
        if (engine.getMode() == WhacGameMode.COOP) {
            if (playerB == null && !pid.equals(playerA)) {
                playerB = pid;
            }
            if (!pid.equals(playerA) && !pid.equals(playerB)) {
                player.sendOverlayMessage(Component.translatable("message.ballsports.whac.not_your_machine").withStyle(ChatFormatting.YELLOW));
                return;
            }
        }
        if (engine.getMode().isDualMachinePk() && !pid.equals(playerA)) {
            player.sendOverlayMessage(Component.translatable("message.ballsports.whac.not_your_machine").withStyle(ChatFormatting.YELLOW));
            return;
        }

        WhacAMoleEngine.HitResult res = engine.whack(pid, holeIndex, goldHammer, sw.getGameTime());
        if (res.outcome == WhacAMoleEngine.HitOutcome.IGNORED_COOLDOWN
                || res.outcome == WhacAMoleEngine.HitOutcome.IGNORED_STUNNED
                || res.outcome == WhacAMoleEngine.HitOutcome.IGNORED_BAD_HOLE
                || res.outcome == WhacAMoleEngine.HitOutcome.IGNORED_NOT_RUNNING) {
            return;
        }
        handleHitFeedback(sw, player, res);
        broadcastSync();
    }

    private void handleHitFeedback(ServerLevel sw, Entity attacker, WhacAMoleEngine.HitResult res) {
        Vec3 holePos = holeWorldPos(res.holeIndex);
        switch (res.outcome) {
            case HIT_NORMAL:
                playSoftSound(SoundEvents.WOOD_HIT, 0.55F, 1.15F + Math.min(0.4F, res.comboAfter * 0.03F));
                spawnWorldParticles(sw, ParticleTypes.CRIT, holePos.x, holePos.y + 0.18, holePos.z, 6, 0.10, 0.08, 0.10);
                break;
            case HIT_GOLDEN:
                playSoftSound(SoundEvents.NOTE_BLOCK_BELL.value(), 0.60F, 1.55F);
                spawnWorldParticles(sw, ParticleTypes.WAX_ON, holePos.x, holePos.y + 0.22, holePos.z, 12, 0.14, 0.15, 0.14);
                spawnWorldParticles(sw, ParticleTypes.HAPPY_VILLAGER, holePos.x, holePos.y + 0.25, holePos.z, 6, 0.12, 0.12, 0.12);
                break;
            case HIT_HELMET_CRACK:
                playSoftSound(SoundEvents.ANVIL_LAND, 0.30F, 1.75F);
                spawnWorldParticles(sw, ParticleTypes.CLOUD, holePos.x, holePos.y + 0.22, holePos.z, 5, 0.10, 0.10, 0.10);
                break;
            case HIT_HELMET_KO:
                playSoftSound(SoundEvents.NOTE_BLOCK_PLING.value(), 0.55F, 1.35F);
                spawnWorldParticles(sw, ParticleTypes.CRIT, holePos.x, holePos.y + 0.20, holePos.z, 10, 0.12, 0.12, 0.12);
                break;
            case HIT_BOMB:
                playSoftSound(SoundEvents.GENERIC_EXTINGUISH_FIRE, 0.55F, 0.72F);
                spawnWorldParticles(sw, ParticleTypes.LARGE_SMOKE, holePos.x, holePos.y + 0.20, holePos.z, 14, 0.18, 0.18, 0.18);
                spawnWorldParticles(sw, ParticleTypes.SMOKE, holePos.x, holePos.y + 0.28, holePos.z, 10, 0.15, 0.15, 0.15);
                if (attacker instanceof ServerPlayer) {
                    ((ServerPlayer) attacker).sendOverlayMessage(Component.translatable("message.ballsports.whac.bomb_hit").withStyle(ChatFormatting.RED));
                }
                break;
            case HIT_CLOCK:
                playSoftSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.58F, 1.40F);
                spawnWorldParticles(sw, ParticleTypes.END_ROD, holePos.x, holePos.y + 0.22, holePos.z, 10, 0.12, 0.16, 0.12);
                if (attacker instanceof ServerPlayer) {
                    ((ServerPlayer) attacker).sendOverlayMessage(Component.translatable("message.ballsports.whac.clock_bonus").withStyle(ChatFormatting.AQUA));
                }
                break;
            case MISS:
                playSoftSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.35F, 0.75F);
                break;
            default:
                break;
        }
        if (res.goldBonusApplied) {
            spawnWorldParticles(sw, ParticleTypes.ELECTRIC_SPARK, holePos.x, holePos.y + 0.28, holePos.z, 5, 0.10, 0.10, 0.10);
        }
        sendHitFx(sw, res.holeIndex, res.outcome.ordinal(), res.scoreDelta, res.comboAfter,
                attacker != null ? attacker.getId() : -1);
    }

    private boolean pairedWith(WhacAMoleMachineBlockEntity partner) {
        return partner.engine.isRunning() && partner.engine.getMode() == engine.getMode()
                && worldPosition.equals(partner.partnerPos) && isSecondaryPkMachine != partner.isSecondaryPkMachine;
    }

    private void settleRound(ServerLevel sw, WhacAMoleMachineBlockEntity partner) {
        int myScore = engine.getScore();
        int myMaxCombo = engine.getMaxCombo();
        WhacGameMode mode = engine.getMode();

        if (mode == WhacGameMode.PK_PVP && playerB == null) {
            // No opponent joined. Never use an idle neighbor's score from a previous match.
            notifyHumans("message.ballsports.whac.aborted", ChatFormatting.YELLOW);
            clearRound(sw);
            return;
        }
        if (partner != null) {
            int oppScore = partner.engine.getScore();
            partner.resultDisplayTicks = RESULT_DISPLAY_TICKS;
            partner.lastResultScoreA = oppScore;
            partner.lastResultScoreB = myScore;
            lastResultScoreA = myScore;
            lastResultScoreB = oppScore;
            resultDisplayTicks = RESULT_DISPLAY_TICKS;
            boolean pAWon = myScore > oppScore;
            boolean tied = myScore == oppScore;
            if (tied) {
                notifyHumans("message.ballsports.whac.result_pk_tie", ChatFormatting.GOLD, myScore, oppScore);
            } else {
                String key = pAWon ? "message.ballsports.whac.result_pk_win" : "message.ballsports.whac.result_pk_lose";
                notifyPlayer(sw, playerA, key, pAWon ? ChatFormatting.GREEN : ChatFormatting.YELLOW, myScore, oppScore);
                if (mode == WhacGameMode.PK_PVP && playerB != null) {
                    notifyPlayer(sw, playerB, pAWon ? "message.ballsports.whac.result_pk_lose" : "message.ballsports.whac.result_pk_win",
                            pAWon ? ChatFormatting.YELLOW : ChatFormatting.GREEN, oppScore, myScore);
                }
            }
            if (mode == WhacGameMode.PK_PVM && !tied && partner.maidId != null) {
                Entity maid = sw.getEntity(partner.maidId);
                if (maid != null) {
                    boolean maidWon = oppScore > myScore;
                    partner.broadcastMaidPose(maidWon ? MaidActionState.CHEER : MaidActionState.MISS_POUT, -1, 40);
                    MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid,
                            maidWon ? "voice.ballsports.whac.win" : "voice.ballsports.whac.lose",
                            collectHumanParticipants(), SUBTITLE_RADIUS, false, true);
                }
            }
            // The result packet needs the maid's entity id. Release her only after sending it.
            partner.clearRound(sw);
        } else {
            lastResultScoreA = myScore;
            lastResultScoreB = 0;
            resultDisplayTicks = RESULT_DISPLAY_TICKS;
            notifyHumans("message.ballsports.whac.result_solo", ChatFormatting.GOLD,
                    myScore, myMaxCombo, engine.getHits(), engine.getGoldenHits());
        }

        // Restrained celebratory chime (volume <= 0.65F).
        playSoftSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.55F, 1.25F);
        spawnWorldParticles(sw, ParticleTypes.HAPPY_VILLAGER, worldPosition.getX() + 0.5, worldPosition.getY() + 1.2, worldPosition.getZ() + 0.5, 16, 0.45, 0.30, 0.45);
        clearRound(sw);
    }

    private void clearRound(ServerLevel sw) {
        engine.stop();
        releaseMaid(sw);
        WhacAMoleServer.untrack(this);
        partnerPos = null;
        isSecondaryPkMachine = false;
        playerA = null;
        playerB = null;
        setChanged();
        broadcastSync();
    }

    public void handleParticipantDisconnect(UUID pid) {
        if (!engine.isRunning() || !hasParticipant(pid)) {
            return;
        }
        if (engine.getMode() == WhacGameMode.COOP && pid.equals(playerB)) {
            playerB = null;
            return;
        }
        abortGame("message.ballsports.whac.aborted_disconnect");
    }

    public void abortGame(String msgKey) {
        if (!(level instanceof ServerLevel)) {
            engine.stop();
            return;
        }
        ServerLevel sw = (ServerLevel) level;
        if (engine.isRunning()) {
            notifyHumans(msgKey, ChatFormatting.YELLOW);
        }
        WhacAMoleMachineBlockEntity partner = getPartner(sw);
        if (partner != null && pairedWith(partner)) {
            partner.clearRound(sw);
        }
        clearRound(sw);
    }

    public void onMachineDestroyed() {
        abortGame("message.ballsports.whac.aborted_broken");
        WhacAMoleServer.untrack(this);
    }

    private void releaseMaid(ServerLevel sw) {
        if (maidId != null) {
            Entity maid = sw.getEntity(maidId);
            if (maid != null) {
                WhacAMoleServer.maidBridge.onMaidRelease(maid);
            }
            maidId = null;
        }
    }

    private WhacAMoleMachineBlockEntity findAdjacentPartner(ServerLevel sw) {
        Direction myFacing = facing();
        Direction left = myFacing.getCounterClockWise();
        Direction right = myFacing.getClockWise();
        for (int dist = 1; dist <= 3; dist++) {
            for (Direction side : new Direction[]{right, left}) {
                BlockPos cand = worldPosition.relative(side, dist);
                if (!sw.hasChunkAt(cand)) {
                    continue;
                }
                BlockEntity be = sw.getBlockEntity(cand);
                if (be instanceof WhacAMoleMachineBlockEntity) {
                    WhacAMoleMachineBlockEntity other = (WhacAMoleMachineBlockEntity) be;
                    if (other.facing() == myFacing) {
                        return other;
                    }
                }
            }
        }
        return null;
    }

    private WhacAMoleMachineBlockEntity getPartner(ServerLevel sw) {
        if (partnerPos == null || !sw.hasChunkAt(partnerPos)) {
            return null;
        }
        BlockEntity be = sw.getBlockEntity(partnerPos);
        return be instanceof WhacAMoleMachineBlockEntity ? (WhacAMoleMachineBlockEntity) be : null;
    }

    private ServerPlayer findNearbyPlayer(ServerLevel sw, UUID exclude, double radius) {
        double bestSq = radius * radius;
        ServerPlayer best = null;
        for (ServerPlayer p : sw.players()) {
            if (p == null || p.isSpectator() || p.hasDisconnected() || p.getUUID().equals(exclude)) {
                continue;
            }
            double dSq = p.distanceToSqr(Vec3.atCenterOf(worldPosition));
            if (dSq <= bestSq) {
                bestSq = dSq;
                best = p;
            }
        }
        return best;
    }

    private static boolean isPlayerInRange(ServerLevel sw, UUID pid, BlockPos pos) {
        if (pid == null) {
            return false;
        }
        ServerPlayer p = sw.getServer().getPlayerList().getPlayer(pid);
        if (p == null || p.hasDisconnected() || p.level() != sw) {
            return false;
        }
        return p.distanceToSqr(Vec3.atCenterOf(pos)) <= WhacAMoleEngine.MAX_PLAY_DISTANCE_SQ;
    }

    private Vec3 findSafeStandPos(ServerLevel sw) {
        Direction front = facing();
        Direction right = front.getClockWise();
        int[][] offsets = {{1, 0}, {2, 0}, {1, -1}, {1, 1}, {2, -1}, {2, 1}};
        for (int i = 0; i < offsets.length; i++) {
            BlockPos lane = worldPosition.relative(right, offsets[i][1]);
            if (lane.equals(partnerPos)) continue;
            BlockPos cand = lane.relative(front, offsets[i][0]);
            if (isSafeStandBlock(sw, cand)) {
                return new Vec3(cand.getX() + 0.5, cand.getY(), cand.getZ() + 0.5);
            }
            if (isSafeStandBlock(sw, cand.below())) {
                BlockPos lower = cand.below();
                return new Vec3(lower.getX() + 0.5, lower.getY(), lower.getZ() + 0.5);
            }
            if (isSafeStandBlock(sw, cand.above())) {
                BlockPos upper = cand.above();
                return new Vec3(upper.getX() + 0.5, upper.getY(), upper.getZ() + 0.5);
            }
        }
        return null;
    }

    private static boolean isSafeStandBlock(ServerLevel sw, BlockPos feetPos) {
        if (!sw.hasChunkAt(feetPos)) {
            return false;
        }
        BlockState floor = sw.getBlockState(feetPos.below());
        BlockState feet = sw.getBlockState(feetPos);
        BlockState head = sw.getBlockState(feetPos.above());
        return floor.isSolid() && feet.getCollisionShape(sw, feetPos).isEmpty()
                && head.getCollisionShape(sw, feetPos.above()).isEmpty();
    }

    private Vec3 holeWorldPos(int holeIndex) {
        double[] off = WhacAMoleGeometry.localToWorldOffset(
                WhacAMoleGeometry.holeLocalX(holeIndex),
                WhacAMoleGeometry.holeLocalZ(holeIndex),
                WhacAMoleMachineBlock.facingToYawDegrees(facing()));
        return new Vec3(worldPosition.getX() + off[0], worldPosition.getY() + WhacAMoleGeometry.DECK_Y, worldPosition.getZ() + off[1]);
    }

    private List<UUID> collectHumanParticipants() {
        List<UUID> list = new ArrayList<UUID>();
        if (playerA != null) list.add(playerA);
        if (playerB != null && !playerB.equals(playerA)) list.add(playerB);
        return list;
    }

    private void notifyHumans(String key, ChatFormatting color, Object... args) {
        if (!(level instanceof ServerLevel)) {
            return;
        }
        ServerLevel sw = (ServerLevel) level;
        for (UUID id : collectHumanParticipants()) {
            notifyPlayer(sw, id, key, color, args);
        }
    }

    private void notifyPlayer(ServerLevel sw, UUID pid, String key, ChatFormatting color, Object... args) {
        if (pid == null) {
            return;
        }
        ServerPlayer p = sw.getServer().getPlayerList().getPlayer(pid);
        if (p != null && !p.hasDisconnected()) {
            p.sendSystemMessage(Component.translatable(key, args).withStyle(color));
        }
    }

    private void playSoftSound(net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        if (level != null && !level.isClientSide()) {
            level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, Math.min(0.65F, volume), pitch);
        }
    }

    private void spawnWorldParticles(ServerLevel sw, net.minecraft.core.particles.ParticleOptions effect,
                                     double x, double y, double z, int count,
                                     double ox, double oy, double oz) {
        sw.sendParticles(effect, x, y, z, count, ox, oy, oz, 0.03);
    }

    public void broadcastSync() {
        if (!(level instanceof ServerLevel)) {
            return;
        }
        ServerLevel sw = (ServerLevel) level;
        lastSyncedTick = sw.getGameTime();
        int partnerScore = engine.isRunning() ? 0 : lastResultScoreB;
        if (engine.isRunning() && partnerPos != null) {
            WhacAMoleMachineBlockEntity p = getPartner(sw);
            if (p != null && pairedWith(p)) {
                partnerScore = p.engine.getScore();
            }
        }
        final int scoreAOut = engine.isRunning() ? engine.getScore() : lastResultScoreA;
        final int scoreBOut = partnerScore;
        final boolean runningOut = engine.isRunning();
        final WhacGameMode modeOut = engine.isRunning() ? engine.getMode() : selectedMode;
        final WhacPhase phaseOut = engine.getPhase();
        final int remOut = engine.getRemainingTicks();
        final int comboOut = engine.getCombo();
        final int maxComboOut = engine.getMaxCombo();
        final int resTicksOut = resultDisplayTicks;
        final boolean feverOut = engine.isFever();
        final Entity boundMaid = maidId == null ? null : sw.getEntity(maidId);
        final int maidEntId = boundMaid == null ? -1 : boundMaid.getId();
        final int maidActId = maidAi.getActionState().getId();
        final int maidHole = maidAi.getTargetHole();

        BallSportsServices.PLATFORM.sendNearby(sw, Vec3.atCenterOf(worldPosition), SYNC_RADIUS_SQ,
                WhacAMoleNet.S2C_SYNC, buf -> {
                buf.writeBlockPos(worldPosition);
                buf.writeBoolean(runningOut);
                buf.writeByte(modeOut.getId());
                buf.writeByte(phaseOut.getId());
                buf.writeVarInt(remOut);
                buf.writeVarInt(scoreAOut);
                buf.writeVarInt(scoreBOut);
                buf.writeVarInt(comboOut);
                buf.writeVarInt(maxComboOut);
                buf.writeVarInt(resTicksOut);
                buf.writeBoolean(feverOut);
                buf.writeInt(maidEntId);
                buf.writeByte(maidActId);
                buf.writeByte(maidHole);
                for (int i = 0; i < WhacAMoleEngine.GRID_SIZE; i++) {
                    WhacHoleState h = engine.getHole(i);
                    buf.writeByte(h.stage.getId());
                    buf.writeByte(h.type.getId());
                    buf.writeBoolean(h.helmetOn);
                    buf.writeByte(Math.min(127, h.stateTicks));
                    buf.writeByte(Math.min(127, h.stayDuration));
                    buf.writeByte(Math.min(127, h.helmetFlyTicks));
                }
            });
    }

    private void sendHitFx(ServerLevel sw, int holeIndex, int outcomeOrd, int delta, int comboAfter, int attackerId) {
        BallSportsServices.PLATFORM.sendNearby(sw, Vec3.atCenterOf(worldPosition), SYNC_RADIUS_SQ,
                WhacAMoleNet.S2C_HIT_FX, buf -> {
                buf.writeBlockPos(worldPosition);
                buf.writeByte(holeIndex);
                buf.writeByte(outcomeOrd);
                buf.writeVarInt(delta);
                buf.writeVarInt(comboAfter);
                buf.writeInt(attackerId);
            });
    }

    private void broadcastMaidPose(MaidActionState action, int targetHole, int durationTicks) {
        if (!(level instanceof ServerLevel) || maidId == null) {
            return;
        }
        ServerLevel sw = (ServerLevel) level;
        Entity maid = sw.getEntity(maidId);
        if (maid == null) {
            return;
        }
        final int entId = maid.getId();
        final int actId = action.getId();
        BallSportsServices.PLATFORM.sendNearby(sw, Vec3.atCenterOf(worldPosition), SYNC_RADIUS_SQ,
                WhacAMoleNet.S2C_MAID_POSE, buf -> {
                buf.writeInt(entId);
                buf.writeByte(actId);
                buf.writeByte(targetHole);
                buf.writeVarInt(durationTicks);
                buf.writeBlockPos(worldPosition);
            });
    }

    public void applyClientSync(boolean running, int modeId, int phaseId, int remTicks,
                                int scoreA, int scoreB, int combo, int maxCombo, int resTicks,
                                boolean fever, int maidEntId, int maidActId, int maidHole,
                                int[] stages, int[] types, boolean[] helmets,
                                int[] stateTicks, int[] stayTicks, int[] flyTicks) {
        this.clientRunning = running;
        this.clientPickShape = null;
        this.clientMode = WhacGameMode.byId(modeId);
        this.clientPhase = WhacPhase.byId(phaseId);
        this.clientRemainingTicks = remTicks;
        this.clientScoreA = scoreA;
        this.clientScoreB = scoreB;
        this.clientCombo = combo;
        this.clientMaxCombo = maxCombo;
        this.clientResultTicks = resTicks;
        this.clientFever = fever;
        this.clientMaidEntityId = maidEntId;
        this.clientMaidAction = MaidActionState.byId(maidActId);
        this.clientMaidTargetHole = maidHole;
        for (int i = 0; i < WhacAMoleEngine.GRID_SIZE; i++) {
            WhacHoleState h = clientHoles[i];
            h.stage = WhacHoleState.Stage.byId(stages[i]);
            h.type = MoleType.byId(types[i]);
            h.helmetOn = helmets[i];
            h.stateTicks = stateTicks[i];
            h.stayDuration = stayTicks[i];
            h.helmetFlyTicks = flyTicks[i];
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        CompoundTag nbt = new CompoundTag();
        nbt.putInt("SelectedMode", selectedMode.getId());
        nbt.putInt("LastScoreA", lastResultScoreA);
        nbt.putInt("LastScoreB", lastResultScoreB);
        GameData.write(output, nbt);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        CompoundTag nbt = GameData.read(input);
        selectedMode = WhacGameMode.byId(nbt.getIntOr("SelectedMode", 0));
        lastResultScoreA = nbt.getIntOr("LastScoreA", 0);
        lastResultScoreB = nbt.getIntOr("LastScoreB", 0);
        clientMode = selectedMode;
        clientScoreA = lastResultScoreA;
        clientScoreB = lastResultScoreB;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registryLookup) {
        return saveWithoutMetadata(registryLookup);
    }

    @Override
    public void setRemoved() {
        // Command replacement can skip preRemoveSideEffects, including the maid's normal release.
        if (level instanceof ServerLevel) {
            releaseMaid((ServerLevel) level);
            WhacAMoleServer.untrack(this);
        }
        super.setRemoved();
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        onMachineDestroyed();
        super.preRemoveSideEffects(pos, state);
    }
}
