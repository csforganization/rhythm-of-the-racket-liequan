package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.core.client.GameHudFocus;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.SnookerTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.AimState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.player.Input;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.entity.Entity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import org.lwjgl.glfw.GLFW;

/** Client input, placement controls, and camera for the table-local cue stance. */
public final class BilliardsAimController {


	public static final class CameraTarget {
		public final Vec3 pos;
		public final float yaw;
		public final float pitch;

		public CameraTarget(Vec3 pos, float yaw, float pitch) {
			this.pos = pos;
			this.yaw = yaw;
			this.pitch = pitch;
		}
	}

	private static boolean inStance;
	private static BlockPos activeTablePos;
	private static BlockPos nearbyHudTable;
	private static BlockPos dismissedHudTable;
	private static double anchorYaw;
	private static double localYaw;
	private static double requestedElevation;
	private static double elevation;
	private static int elevationDirection;
	private static int stanceHeartbeat;
	private static BlockPos placementControlsPos;
	private static int pendingArrows;
	private static double power = BilliardsStanceLogic.DEFAULT_POWER;
	private static double tipX;
	private static double tipY;
	private static boolean usingRestCue;
	private static boolean orbitLeft;
	private static boolean orbitRight;
	private static boolean orbitFast;
	private static int yawLimitHintCooldown;
	private static Component actionNotice;
	private static long actionNoticeUntil;
	private static BlockPos actionNoticeTable;
	private static boolean actionNoticePractice;
	private static int activeShotSequence;

	private static double stanceProgress;
	private static long lastCameraFrameNanos;
	private static BlockPos camTablePos;
	private static Direction camTableFacing = Direction.EAST;
	private static double camCueX;
	private static double camCueZ;
	private static boolean camRestCue;
	private static boolean camSnookerTable;

	private static BlockPos strokeTablePos;
	private static double strokeYaw;
	private static double strokeElevation;
	private static double strikeOriginX;
	private static double strikeOriginZ;
	private static boolean hasStrikeOrigin;
	private static boolean strokeRestCue;
	private static long strokeStartNanos;
	private static float strokePower = (float) BilliardsStanceLogic.DEFAULT_POWER;

	private static double lastSyncedElevation;
	private static double lastSyncedYaw = Double.NaN;
	private static double lastSyncedAnchorYaw = Double.NaN;
	private static double lastSyncedPower = Double.NaN;
	private static double lastSyncedTipX = Double.NaN;
	private static double lastSyncedTipY = Double.NaN;
	private static boolean lastSyncedRest;
	private static int stanceSyncCooldown;

	private BilliardsAimController() {
	}

	private static long cameraTick;
	private static Vec3 rayOrigin, rayEnd, clippedCamera;

	public static void reset() {
		clippedCamera = null;
		nearbyHudTable = dismissedHudTable = null;
		placementControlsPos = null;
		pendingArrows = 0;
		inStance = false;
		activeTablePos = null;
		anchorYaw = 0.0;
		orbitLeft = false;
		orbitRight = false;
		orbitFast = false;
		yawLimitHintCooldown = 0;
		stanceProgress = 0.0;
		actionNotice = null;
		actionNoticeTable = null;
		lastCameraFrameNanos = 0L;
		camTablePos = null;
		camSnookerTable = false;
		strokeTablePos = null;
		hasStrikeOrigin = false;
		strokeStartNanos = 0L;
		lastSyncedYaw = Double.NaN;
		lastSyncedAnchorYaw = Double.NaN;
		lastSyncedPower = Double.NaN;
		lastSyncedTipX = Double.NaN;
		lastSyncedTipY = Double.NaN;
		stanceSyncCooldown = 0;
	}

	public static boolean isInStance() {
		return inStance;
	}

	public static double getStanceBlend() {
		return BilliardsStanceLogic.smoothStanceCurve(stanceProgress);
	}

	public static boolean isInStanceAt(BlockPos tablePos) {
		return inStance && tablePos != null && tablePos.equals(activeTablePos);
	}

	public static BlockPos getActiveTablePos() {
		return activeTablePos;
	}

	private static final BilliardsStanceLogic.AimCache AIM_CACHE = new BilliardsStanceLogic.AimCache();
	private static BilliardsStanceLogic.AimGuidePreview guide;

	static BilliardsStanceLogic.AimGuidePreview aimGuide() {
		return guide;
	}

	private static void updateGuide(BilliardsTableBlockEntity table) {
		guide = BallSportsClientSettings.isBilliardsAimGuideEnabled()
				? AIM_CACHE.update(table.getDimensions(), table.getBalls(), localYaw) : null;
	}

	public static double getLocalYaw() {
		return localYaw;
	}

	public static double getAnchorYaw() {
		return anchorYaw;
	}

	public static double getYawOffsetRad() {
		return BilliardsStanceLogic.shortestArcDiffRad(localYaw, anchorYaw);
	}

	public static double getPower() {
		return power;
	}

	public static double getTipX() {
		return tipX;
	}

	public static double getTipY() {
		return tipY;
	}

	public static boolean isUsingRestCue() {
		return usingRestCue;
	}

	public static AimState currentAimState() {
		return new AimState(localYaw, power, tipX, tipY, usingRestCue,
				BallSportsClientSettings.isBilliardsAimGuideEnabled(), elevation);
	}

	public static double getElevation() {
		return elevation;
	}

	public static boolean hasPlacementControl(Minecraft client, BilliardsTableBlockEntity table) {
		return table != null && client.player != null && client.gui.screen() == null && !isStrokeAnimating()
				&& !table.getMatchEngine().isSnookerMissDecisionPending()
				&& BilliardsCueItem.isHoldingCue(client.player) && table.canHumanPlaceCueBall(client.player.getUUID());
	}

	public static boolean onMissDecisionKey(Minecraft client, int key) {
		if (client == null || client.player == null || client.gui.screen() != null) {
			return false;
		}
		if (key != GLFW.GLFW_KEY_Y && key != GLFW.GLFW_KEY_N) {
			return false;
		}
		BilliardsTableBlockEntity table = hudTable(client);
		if (table == null || !table.getMatchEngine().isSnookerMissDecisionPending()
				|| !table.canHumanPlay(client.player.getUUID())) {
			return false;
		}
		BilliardsNetwork.sendSnookerMissDecision(table.getBlockPos(), key == GLFW.GLFW_KEY_Y, table.getShotSequence());
		return true;
	}

	static BilliardsTableBlockEntity hudTable(Minecraft client) {
		return inStance && activeTablePos != null ? getLoadedTable(client, activeTablePos) : resolveTargetTable(client, 7.6);
	}

	static BilliardsTableBlockEntity visibleHudTable(Minecraft client) {
		if (inStance) return getLoadedTable(client, activeTablePos);
		return dismissedHudTable == null ? getLoadedTable(client, nearbyHudTable) : null;
	}

	static boolean canNudgeAt(Minecraft client, BilliardsTableBlockEntity table) {
		return hasPlacementControl(client, table)
				&& (table.isPractice() ? !inStance : table.getBlockPos().equals(placementControlsPos))
				&& table.getMatchEngine().canNudgeCueBall();
	}

	public static boolean onPlacementArrow(Minecraft client, int key, boolean pressed) {
		if (key != GLFW.GLFW_KEY_UP && key != GLFW.GLFW_KEY_DOWN
				&& key != GLFW.GLFW_KEY_LEFT && key != GLFW.GLFW_KEY_RIGHT) {
			return false;
		}
		if (!canNudgeAt(client, hudTable(client))) {
			return false;
		}
		if (pressed) {
			pendingArrows |= 1 << (key - GLFW.GLFW_KEY_RIGHT);
		}
		return true;
	}

	public static boolean onPowerKey(Minecraft client, int key) {
		if (!inStance || client.gui.screen() != null || (key != GLFW.GLFW_KEY_LEFT_BRACKET && key != GLFW.GLFW_KEY_RIGHT_BRACKET)) {
			return false;
		}
		return onMouseScroll(client, client.getWindow().handle(), key == GLFW.GLFW_KEY_RIGHT_BRACKET ? 1 : -1);
	}

	private static int arrow(Minecraft client, int key) {
		return (pendingArrows & (1 << (key - GLFW.GLFW_KEY_RIGHT))) != 0
				|| InputConstants.isKeyDown(client.getWindow(), key) ? 1 : 0;
	}

	private static void nudgeWithArrows(Minecraft client, BilliardsTableBlockEntity target) {
		if (placementControlsPos == null && (target == null || !target.isPractice())) {
			return;
		}
		BilliardsTableBlockEntity table = target != null && target.isPractice() ? target : getLoadedTable(client, placementControlsPos);
		double maxNudgeDist = table != null && table.getDimensions().isSnooker() ? 8.2 : 7.4;
		if (table == null || !BilliardsCueItem.isHoldingCue(client.player) || table.isShotInProgress()
				|| !table.getMatchEngine().canPlaceCueBall()
				|| client.player.distanceToSqr(Vec3.atCenterOf(table.getBlockPos())) > maxNudgeDist * maxNudgeDist) {
			placementControlsPos = null;
			pendingArrows = 0;
			return;
		}
		int dx = arrow(client, GLFW.GLFW_KEY_UP) - arrow(client, GLFW.GLFW_KEY_DOWN);
		int dz = arrow(client, GLFW.GLFW_KEY_RIGHT) - arrow(client, GLFW.GLFW_KEY_LEFT);
		pendingArrows = 0;
		if ((dx != 0 || dz != 0) && canNudgeAt(client, table)) {
			BilliardsNetwork.sendCueNudge(table.getBlockPos(), dx, dz);
		}
	}

	public static void confirmStrike(BlockPos tablePos, float yaw, float pitch, double originX, double originZ) {
		if (tablePos.equals(strokeTablePos) && isStrokeAnimating()) {
			strokeYaw = yaw;
			strokeElevation = pitch;
			strikeOriginX = originX;
			strikeOriginZ = originZ;
			camCueX = originX;
			camCueZ = originZ;
		}
	}

	public static boolean isStrokeAnimating() {
		return BilliardsStanceLogic.strokeActive(strokeStartNanos, System.nanoTime());
	}

	public static boolean tryConsumeRightClick(Minecraft client) {
		if (client == null || client.player == null || client.level == null || client.gui.screen() != null) {
			return false;
		}
		if (!BilliardsCueItem.isHoldingCue(client.player)) {
			return false;
		}
		BilliardsTableBlockEntity table = hudTable(client);
		dismissedHudTable = null;
		if (client.options.keyShift.isDown() || client.player.isShiftKeyDown()) {
			if (table != null && table.isPractice() && (inStance || hitTargetTable(client, table))) {
				exitStance(client, true);
				BilliardsNetwork.sendTablePlaySetting(table.getBlockPos(), BilliardsNetwork.OP_PRACTICE_RERACK, 0);
				return true;
			}
			return false;
		}
		if (table != null && table.isPractice() && !inStance && !hitTargetTable(client, table)) {
			return false;
		}
		if (hasPlacementControl(client, table)
				&& (!table.isPractice() || hitTargetTable(client, table))
				&& client.hitResult instanceof BlockHitResult
				&& client.hitResult.getType() == HitResult.Type.BLOCK) {
			Vec3 hit = client.hitResult.getLocation();
			double[] local = BilliardsTableCoords.worldToLocal(table.getBlockPos(), table.getFacing(), hit.x, hit.z);
			if (hit.y >= table.getBlockPos().getY() + BilliardsTableCoords.FELT_Y - 0.002
					&& table.getMatchEngine().isLegalCueBallPlacement(local[0], local[1])) {
				placementControlsPos = table.getBlockPos();
				pendingArrows = 0;
				BilliardsNetwork.sendPlaceCueBall(table.getBlockPos(), local[0], local[1]);
				if (inStance) {
					exitStance(client, true);
				}
				return true;
			}
		}
		if (inStance) {
			tryConsumeEscape(client);
			return true;
		}
		if (table == null) {
			return false;
		}
		if (table.getMatchEngine().isSnookerMissDecisionPending() && table.canHumanPlay(client.player.getUUID())) {
			client.gui.setScreen(new SnookerMissDecisionScreen(
					table.getBlockPos(), table.getShotSequence(), table.getMatchEngine().pendingSnookerMissPenalty()));
			return true;
		}
		return table.isPractice() || enterStance(client, table);
	}

	private static boolean hitTargetTable(Minecraft client, BilliardsTableBlockEntity table) {
		return lookedAtTable(client) == table;
	}

	private static void setActionNotice(Minecraft client, BilliardsTableBlockEntity table, Component notice) {
		actionNotice = notice;
		actionNoticeTable = table.getBlockPos();
		actionNoticePractice = table.isPractice();
		actionNoticeUntil = client.level.getGameTime() + 25L;
		updateActionBar(client, table);
	}

	private static void updateActionBar(Minecraft client, BilliardsTableBlockEntity table) {
		if (table == null || client.gui.screen() != null || !BilliardsCueItem.isHoldingCue(client.player)) {
			return;
		}
		boolean aiming = inStance && table.getBlockPos().equals(activeTablePos);
		BilliardsMatchEngine match = table.getMatchEngine();
		boolean nudge = !table.isPractice() && canNudgeAt(client, table);
		boolean missDecision = !table.isPractice() && match.isSnookerMissDecisionPending()
				&& table.canHumanPlay(client.player.getUUID());
		String key = nudge && !aiming ? "hud.ballsports.billiards.prompt.nudge"
				: BilliardsActionHints.key(table.isPractice(), aiming,
						hasPlacementControl(client, table), match.isFreeBallInD(), missDecision);
		MutableComponent line = aiming
				? Component.translatable(key, BilliardsStanceLogic.powerPercent(power), Math.round(Math.toDegrees(elevation)),
					BilliardsHudOverlay.describeTip(tipX, tipY))
				: Component.translatable(key);
		if (actionNotice != null && table.isPractice() == actionNoticePractice && table.getBlockPos().equals(actionNoticeTable)
				&& client.level.getGameTime() < actionNoticeUntil) {
			line.append(" | ").append(actionNotice);
		}
		if (nudge && aiming) {
			line.append(" | ").append(Component.translatable("hud.ballsports.billiards.prompt.nudge"));
		}
		int seconds = table.getShotSecondsRemaining();
		if (seconds >= 0) {
			line.append(" | ").append(Component.translatable("hud.ballsports.billiards.action.clock", seconds)
					.withStyle(seconds <= 5 ? ChatFormatting.RED : ChatFormatting.GOLD));
		}
		client.gui.hud.setOverlayMessage(line, false);
	}

	private static boolean enterStance(Minecraft client, BilliardsTableBlockEntity table) {
		BlockPos tablePos = table.getBlockPos();
		BilliardsMatchEngine match = table.getMatchEngine();
		TableDimensions dims = table.getDimensions();

		if (table.isRackingInProgress()) {
			setActionNotice(client, table, Component.translatable("message.ballsports.billiards.racking").withStyle(ChatFormatting.YELLOW));
			return true;
		}
		if (match.isSnookerMissDecisionPending()) {
			return false;
		}
		if (table.isShotInProgress()) {
			setActionNotice(client, table, Component.translatable("message.ballsports.billiards.balls_moving").withStyle(ChatFormatting.YELLOW));
			return true;
		}
		if (match.phase() == MatchPhase.FINISHED) {
			setActionNotice(client, table, Component.translatable("message.ballsports.billiards.empty_hand_hint").withStyle(ChatFormatting.GOLD));
			return true;
		}
		if (!table.canHumanPlay(client.player.getUUID())) {
			return true;
		}
		if (match.phase() == MatchPhase.BALL_IN_HAND) {
			updateActionBar(client, table);
			return true;
		}

		BallState cue = match.findBall(BallId.CUE_BALL);
		if (cue == null || cue.isPocketed()) {
			return false;
		}
		boolean rest = BilliardsCueItem.isUsingRestCue(client.player);
		Vec3 cueWorld = BilliardsTableCoords.localToWorld(tablePos, table.getFacing(), cue.x(), cue.z(), dims);
		double horizMeters = Math.hypot(client.player.getX() - cueWorld.x, client.player.getZ() - cueWorld.z)
				/ BilliardsTableCoords.RENDER_SCALE;
		if (horizMeters > BilliardsStanceLogic.maxCueReachMeters(dims, rest)) {
			String key = rest
					? "message.ballsports.billiards.out_of_reach"
					: "message.ballsports.billiards.out_of_reach_use_rest";
			setActionNotice(client, table, Component.translatable(key).withStyle(ChatFormatting.YELLOW));
			return true;
		}

		activeTablePos = tablePos;
		activeShotSequence = table.getShotSequence();
		double dx = cueWorld.x - client.player.getX();
		double dz = cueWorld.z - client.player.getZ();
		if (Math.hypot(dx, dz) > 0.08) {
			anchorYaw = BilliardsTableCoords.worldDirToLocalYaw(table.getFacing(), dx, dz);
		} else {
			anchorYaw = BilliardsTableCoords.mcYawDegToLocalYaw(table.getFacing(), client.player.getYRot());
		}
		double initialCandidateYaw = BilliardsTableCoords.mcYawDegToLocalYaw(table.getFacing(), client.player.getYRot());
		localYaw = BilliardsStanceLogic.clampYawToStanceCone(initialCandidateYaw, anchorYaw, rest);
		usingRestCue = rest;
		requestedElevation = 0.0;
		elevationDirection = 0;
		elevation = BilliardsCueGeometry.safeElevation(dims, table.getBalls(), cue, localYaw, 0.0, tipX, tipY);
		inStance = true;
		updateGuide(table);
		strokeStartNanos = 0L;
		strokeTablePos = null;
		hasStrikeOrigin = false;
		orbitLeft = false;
		orbitRight = false;
		orbitFast = false;
		yawLimitHintCooldown = 0;
		camTablePos = tablePos;
		camTableFacing = table.getFacing();
		camCueX = cue.x();
		camCueZ = cue.z();
		camRestCue = rest;
		camSnookerTable = dims.isSnooker();
		lastCameraFrameNanos = System.nanoTime();

		lastSyncedElevation = elevation;
		stanceHeartbeat = 0;
		lastSyncedYaw = localYaw;
		lastSyncedAnchorYaw = anchorYaw;
		lastSyncedPower = power;
		lastSyncedTipX = tipX;
		lastSyncedTipY = tipY;
		lastSyncedRest = usingRestCue;
		stanceSyncCooldown = 0;

		float baseMcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), anchorYaw);
		float aimMcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), localYaw);
		float clampedPitch = Mth.clamp(client.player.getXRot(), 8.0F, 36.0F);
		client.player.setXRot(clampedPitch);
		client.player.setYRot(baseMcYaw);
		client.player.yBodyRot = baseMcYaw;
		client.player.setYHeadRot(aimMcYaw);

		BilliardsNetwork.sendStance(
				tablePos, true, (float) localYaw, (float) power, usingRestCue,
				(float) tipX, (float) tipY, (float) anchorYaw, (float) elevation);
		BilliardsClientAnimator.updateLocalPose(
				client.player.getUUID(),
				client.player.getId(),
				tablePos,
				true,
				localYaw,
				power,
				usingRestCue,
				strokeStartNanos,
				(float) tipX,
				(float) tipY,
				true,
				cue.x(),
				cue.z(),
				anchorYaw, elevation);
		client.player.playSound(SoundEvents.WOODEN_BUTTON_CLICK_ON, 0.30F, 1.4F);
		return true;
	}

	public static boolean tryConsumeLeftClick(Minecraft client) {
		if (client == null || client.player == null || client.gui.screen() != null) {
			return false;
		}
		if (!BilliardsCueItem.isHoldingCue(client.player)) {
			return false;
		}
		if (inStance && activeTablePos != null && !isStrokeAnimating()) {
			BilliardsTableBlockEntity table = getLoadedTable(client, activeTablePos);
			if (table == null || table.isShotInProgress() || table.isRackingInProgress()
					|| activeShotSequence != table.getShotSequence()) {
				exitStance(client, true);
				return true;
			}
			BallState cue = table.getMatchEngine().findBall(BallId.CUE_BALL);
			if (cue == null || cue.isPocketed()) {
				return true;
			}
			boolean rest = usingRestCue || BilliardsCueItem.isUsingRestCue(client.player);
			elevation = BilliardsCueGeometry.safeElevation(table.getDimensions(), table.getBalls(), cue,
					localYaw, elevation, tipX, tipY);
			if (!BilliardsCueGeometry.isClear(table.getDimensions(), table.getBalls(), cue,
					localYaw, elevation, tipX, tipY)) {
				return true;
			}
			ShotInput shot = new ShotInput(localYaw, power, tipX, tipY, rest, elevation);
			// Lock stationary cue-ball coordinates BEFORE dispatching shot so stroke cue stays anchored
			strikeOriginX = cue.x();
			strikeOriginZ = cue.z();
			hasStrikeOrigin = true;
			camCueX = strikeOriginX;
			camCueZ = strikeOriginZ;
			strokeTablePos = activeTablePos;
			strokeYaw = shot.yaw();
			strokeElevation = shot.elevation();
			strokeRestCue = rest;
			strokeStartNanos = System.nanoTime();
			strokePower = (float) shot.power();

			placementControlsPos = null;
			pendingArrows = 0;
			BilliardsNetwork.sendShot(
					activeTablePos, shot.yaw(), shot.power(), shot.tipX(), shot.tipY(), shot.isUsingRestCue(), shot.elevation(), activeShotSequence);
			inStance = false;
			activeTablePos = null;
			orbitLeft = false;
			orbitRight = false;
			orbitFast = false;

			BilliardsClientAnimator.updateLocalPose(
					client.player.getUUID(),
					client.player.getId(),
					strokeTablePos,
					false,
					strokeYaw,
					strokePower,
					strokeRestCue,
					strokeStartNanos,
					(float) shot.tipX(),
					(float) shot.tipY(),
					true,
					strikeOriginX,
					strikeOriginZ,
					anchorYaw, strokeElevation);
			return true;
		}
		BilliardsTableBlockEntity table = resolveTargetTable(client, 7.6);
		if (table != null && table.isPractice()) {
			if (!hitTargetTable(client, table)) {
				return false;
			}
			enterStance(client, table);
			return true;
		}
		if (hasPlacementControl(client, table) && table.getMatchEngine().canNudgeCueBall()) {
			return enterStance(client, table);
		}
		return table != null;
	}

	public static boolean tryConsumeEscape(Minecraft client) {
		boolean consumed = inStance || placementControlsPos != null;
		if (consumed && BallSportsClientSettings.isFocusHud()) {
			dismissedHudTable = inStance ? activeTablePos : placementControlsPos;
			GameHudFocus.clearEquipmentHint(client, true);
		}
		if (inStance) {
			exitStance(client, true);
		}
		placementControlsPos = null;
		pendingArrows = 0;
		return consumed;
	}

	/**
	 * Mouse movement during bridge stance controls cue-tip contact point (tipX/tipY)
	 * within the cue ball circle rather than swinging aiming yaw.
	 */
	public static boolean onMouseDelta(Minecraft client, double dx, double dy) {
		if (!inStance || client == null || client.player == null || activeTablePos == null) {
			return false;
		}
		if (getLoadedTable(client, activeTablePos) == null) {
			exitStance(client, false);
			return false;
		}
		double[] nextTip = BilliardsStanceLogic.applyMouseTipOffset(tipX, tipY, dx, dy);
		tipX = nextTip[0];
		tipY = nextTip[1];
		return true;
	}

	/**
	 * Scroll wheel adjusts shot power cleanly without mutating English offsets.
	 */
	public static boolean onMouseScroll(Minecraft client, long window, double vertical) {
		if (!inStance || vertical == 0.0 || client == null || client.player == null) {
			return false;
		}
		power = BilliardsStanceLogic.adjustPowerByScroll(power, vertical, client.options.keyShift.isDown());
		return true;
	}

	public static Input onKeyboardInput(Input input) {
		if (!inStance || input == null) {
			orbitLeft = false;
			orbitRight = false;
			orbitFast = false;
			return input;
		}
		orbitLeft = input.left();
		orbitRight = input.right();
		elevationDirection = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
		return Input.EMPTY;
	}

	public static void onClientTick(Minecraft client) {
		if (client == null || client.player == null || client.level == null) {
			reset();
			return;
		}
		if (BilliardsCueItem.isHoldingCue(client.player) && client.gui.screen() == null) {
			BilliardsTableBlockEntity target = hudTable(client);
			if (target == null && nearbyHudTable != null) GameHudFocus.clearEquipmentHint(client, true);
			nearbyHudTable = target == null ? null : target.getBlockPos();
			if (inStance || dismissedHudTable != null && !dismissedHudTable.equals(nearbyHudTable)) {
				dismissedHudTable = null;
			}
			nudgeWithArrows(client, target);
			if (dismissedHudTable == null) updateActionBar(client, target);
		} else {
			if (nearbyHudTable != null && !BilliardsCueItem.isHoldingCue(client.player)) {
				GameHudFocus.clearEquipmentHint(client, true);
				nearbyHudTable = dismissedHudTable = null;
			}
			placementControlsPos = null;
			pendingArrows = 0;
		}
		if (inStance) {
			if (client.gui.screen() != null || !BilliardsCueItem.isHoldingCue(client.player) || activeTablePos == null) {
				exitStance(client, true);
				return;
			}
			BilliardsTableBlockEntity table = getLoadedTable(client, activeTablePos);
			if (table == null || table.isShotInProgress() || table.isRackingInProgress()
					|| activeShotSequence != table.getShotSequence()) {
				exitStance(client, true);
				return;
			}
			Vec3 center = Vec3.atCenterOf(activeTablePos);
			double dist = client.player.position().distanceTo(center);
			double exitMaxDist = table.getDimensions().isSnooker()
					? 8.2
					: BilliardsStanceLogic.STANCE_EXIT_MAX_DIST_BLOCKS;
			if (dist > exitMaxDist) {
				exitStance(client, true);
				return;
			}
			BallState cue = table.getMatchEngine().findBall(BallId.CUE_BALL);
			if (cue == null || cue.isPocketed() || !table.canHumanPlay(client.player.getUUID())) {
				exitStance(client, true);
				return;
			}
			camCueX = cue.x();
			camCueZ = cue.z();
			camTableFacing = table.getFacing();
			usingRestCue = BilliardsCueItem.isUsingRestCue(client.player);
			camRestCue = usingRestCue;
			if (yawLimitHintCooldown > 0) {
				yawLimitHintCooldown--;
			}

			int ad = (orbitRight ? 1 : 0) - (orbitLeft ? 1 : 0);
			orbitFast = net.minecraft.client.Minecraft.getInstance().hasShiftDown();
			if (ad != 0) {
				boolean atLimit = BilliardsStanceLogic.isAtYawClampLimit(localYaw, anchorYaw, ad, usingRestCue);
				localYaw = BilliardsStanceLogic.applyClampedOrbitYaw(
						localYaw, anchorYaw, ad, orbitFast, usingRestCue, 1.0);
				if (atLimit && yawLimitHintCooldown == 0) {
					setActionNotice(client, table, Component.translatable("message.ballsports.billiards.yaw_limit_reached",
							(int) Math.round(BilliardsStanceLogic.maxStanceYawOffsetDeg(usingRestCue))).withStyle(ChatFormatting.GOLD));
					yawLimitHintCooldown = 25;
				}
			}
			updateGuide(table);
			if (elevationDirection != 0) {
				double start = elevationDirection > 0 ? elevation : requestedElevation;
				requestedElevation = BilliardsCueGeometry.clampElevation(start + elevationDirection * Math.toRadians(0.9));
			}
			double targetPitch = BilliardsCueGeometry.safeElevation(table.getDimensions(), table.getBalls(), cue,
					localYaw, requestedElevation, tipX, tipY);
			double eased = Math.max(targetPitch, elevation - Math.toRadians(1.6));
			elevation = BilliardsCueGeometry.safeElevation(table.getDimensions(), table.getBalls(), cue,
					localYaw, eased, tipX, tipY);
			float baseMcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), anchorYaw);
			float aimMcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), localYaw);
			client.player.setYRot(baseMcYaw);
			client.player.yBodyRot = baseMcYaw;
			client.player.setYHeadRot(aimMcYaw);
			if (stanceSyncCooldown > 0) {
				stanceSyncCooldown--;
			}
			boolean changed = ++stanceHeartbeat >= 20
					|| Math.abs(elevation - lastSyncedElevation) > 0.0002
					|| Math.abs(localYaw - lastSyncedYaw) > 0.00015
					|| Math.abs(anchorYaw - lastSyncedAnchorYaw) > 0.008
					|| Math.abs(power - lastSyncedPower) > 0.005
					|| Math.abs(tipX - lastSyncedTipX) > 0.025
					|| Math.abs(tipY - lastSyncedTipY) > 0.025
					|| usingRestCue != lastSyncedRest;
			if (changed && stanceSyncCooldown == 0) {
				lastSyncedYaw = localYaw;
				lastSyncedElevation = elevation;
				stanceHeartbeat = 0;
				lastSyncedAnchorYaw = anchorYaw;
				lastSyncedPower = power;
				lastSyncedTipX = tipX;
				lastSyncedTipY = tipY;
				lastSyncedRest = usingRestCue;
				stanceSyncCooldown = 2;
				BilliardsNetwork.sendStance(
						activeTablePos, true, (float) localYaw, (float) power, usingRestCue,
						(float) tipX, (float) tipY, (float) anchorYaw, (float) elevation);
			}
			BilliardsClientAnimator.updateLocalPose(
					client.player.getUUID(),
					client.player.getId(),
					activeTablePos,
					true,
					localYaw,
					power,
					usingRestCue,
					strokeStartNanos,
					(float) tipX,
					(float) tipY,
					true,
					camCueX,
					camCueZ,
					anchorYaw, elevation);
			return;
		}

		if (isStrokeAnimating() && strokeTablePos != null) {
			BilliardsClientAnimator.updateLocalPose(
					client.player.getUUID(),
					client.player.getId(),
					strokeTablePos,
					false,
					strokeYaw,
					strokePower,
					strokeRestCue,
					strokeStartNanos,
					(float) tipX,
					(float) tipY,
					hasStrikeOrigin,
					strikeOriginX,
					strikeOriginZ,
					anchorYaw, strokeElevation);
		} else if (strokeStartNanos != 0L) {
			strokeStartNanos = 0L;
			strokeTablePos = null;
			hasStrikeOrigin = false;
			BilliardsClientAnimator.updateLocalPose(
					client.player.getUUID(),
					client.player.getId(),
					null,
					false,
					0.0,
					power,
					false,
					0L,
					(float) tipX,
					(float) tipY,
					false,
					0.0,
					0.0);
		}
	}

	public static CameraTarget computeCameraOverride(BlockGetter area,
													 Entity focusedEntity,
													 boolean thirdPerson,
													 Vec3 vanillaPos,
													 float vanillaYaw,
													 float vanillaPitch) {
		long now = System.nanoTime();
		double dt = lastCameraFrameNanos == 0L
				? 0.016
				: Mth.clamp((now - lastCameraFrameNanos) * 1.0e-9, 0.001, 0.05);
		lastCameraFrameNanos = now;

		boolean cameraHold = inStance
				|| (isStrokeAnimating() && (now - strokeStartNanos) < 380_000_000L);
		stanceProgress = BilliardsStanceLogic.stepStanceProgress(stanceProgress, cameraHold, dt);
		if (stanceProgress <= 1.0e-4 || thirdPerson || camTablePos == null) {
			if (!cameraHold && stanceProgress <= 1.0e-4) {
				camTablePos = null;
			}
			return null;
		}
		Minecraft mc = Minecraft.getInstance();
		if (focusedEntity != mc.player) {
			return null;
		}

		double activeCamYaw = isStrokeAnimating() ? strokeYaw : localYaw;
		float s = (float) BilliardsStanceLogic.smoothStanceCurve(stanceProgress);
		TableDimensions camDims = camSnookerTable ? TableDimensions.STANDARD_SNOOKER : TableDimensions.STANDARD_CHINESE_EIGHT_BALL;
		Vec3 cueWorld = BilliardsTableCoords.localToWorld(camTablePos, camTableFacing, camCueX, camCueZ, camDims);
		Vec3 dir = BilliardsTableCoords.localYawToWorldDir(camTableFacing, activeCamYaw);

		double activeElevation = isStrokeAnimating() ? strokeElevation : elevation;
		double eyeOffset = (camRestCue ? 0.56 : 0.28) + 1.50 * Math.sin(activeElevation);
		double backDist = (camRestCue ? 1.04 : 0.78) + 0.20 * Math.sin(activeElevation);
		float targetPitch = (float) Math.toDegrees(Math.atan2(eyeOffset, backDist));
		float targetYaw = BilliardsTableCoords.localYawToMcYawDeg(camTableFacing, activeCamYaw);

		Vec3 targetPos = cueWorld.subtract(dir.scale(backDist)).add(0.0, eyeOffset, 0.0);
		if (area instanceof Level) {
			Vec3 rayStart = cueWorld.add(0.0, 0.22, 0.0);
			long tick = ((Level) area).getGameTime();
			if (clippedCamera == null || cameraTick != tick || !rayStart.equals(rayOrigin) || !targetPos.equals(rayEnd)) {
				cameraTick = tick;
				rayOrigin = rayStart;
				rayEnd = targetPos;
				BlockHitResult hit = ((Level) area).clip(new ClipContext(
						rayStart, targetPos,
						ClipContext.Block.VISUAL,
						ClipContext.Fluid.NONE,
						focusedEntity));
				if (hit.getType() == HitResult.Type.BLOCK) {
					targetPos = rayStart.lerp(hit.getLocation(), 0.85);
				}
				clippedCamera = targetPos;
			}
			targetPos = clippedCamera;
		}

		Vec3 blendedPos = vanillaPos.lerp(targetPos, s);
		float blendedYaw = Mth.rotLerp(s, vanillaYaw, targetYaw);
		float blendedPitch = Mth.lerp(s, vanillaPitch, targetPitch);
		return new CameraTarget(blendedPos, blendedYaw, blendedPitch);
	}

	private static void exitStance(Minecraft client, boolean notifyServer) {
		BlockPos prevTable = activeTablePos;
		inStance = false;
		activeTablePos = null;
		orbitLeft = false;
		orbitRight = false;
		orbitFast = false;
		if (client != null && client.player != null) {
			BilliardsClientAnimator.updateLocalPose(
					client.player.getUUID(),
					client.player.getId(),
					prevTable,
					false,
					localYaw,
					power,
					usingRestCue,
					strokeStartNanos,
					(float) tipX,
					(float) tipY,
					false,
					0.0,
					0.0,
					anchorYaw, elevation);
		}
		if (notifyServer && prevTable != null && client != null && client.getConnection() != null) {
			BilliardsNetwork.sendStance(
					prevTable, false, (float) localYaw, (float) power, false, (float) tipX, (float) tipY, (float) anchorYaw, (float) elevation);
		}
	}

	public static BilliardsTableBlockEntity resolveTargetTable(Minecraft client, double maxDist) {
		if (client == null || client.level == null || client.player == null) {
			return null;
		}
		BilliardsTableBlockEntity target = lookedAtTable(client);
		return target != null ? target : BilliardsTableCoords.findNearestTable(client.level, client.player.position(), maxDist);
	}

	private static BilliardsTableBlockEntity lookedAtTable(Minecraft client) {
		if (client.hitResult instanceof BlockHitResult && client.hitResult.getType() == HitResult.Type.BLOCK) {
			BlockPos hitPos = ((BlockHitResult) client.hitResult).getBlockPos();
			BlockState st = LoadedBlocks.stateOrAir(client.level, hitPos);
			if (st.getBlock() instanceof BilliardsTableBlock) {
				BlockEntity be = LoadedBlocks.entity(client.level, hitPos);
				if (be instanceof BilliardsTableBlockEntity) {
					return (BilliardsTableBlockEntity) be;
				}
			} else if (st.getBlock() instanceof BilliardsTablePartBlock) {
				BlockPos center = BilliardsTablePartBlock.centerPosOf(hitPos, st);
				BlockEntity be = LoadedBlocks.entity(client.level, center);
				if (be instanceof BilliardsTableBlockEntity) {
					return (BilliardsTableBlockEntity) be;
				}
			} else if (st.getBlock() instanceof SnookerTablePartBlock) {
				BlockPos center = SnookerTablePartBlock.centerPosOf(hitPos, st);
				BlockEntity be = LoadedBlocks.entity(client.level, center);
				if (be instanceof BilliardsTableBlockEntity) {
					return (BilliardsTableBlockEntity) be;
				}
			}
		}
		return null;
	}

	private static BilliardsTableBlockEntity getLoadedTable(Minecraft client, BlockPos pos) {
		if (client == null || client.level == null || pos == null || !client.level.hasChunkAt(pos)) {
			return null;
		}
		BlockEntity be = LoadedBlocks.entity(client.level, pos);
		return be instanceof BilliardsTableBlockEntity ? (BilliardsTableBlockEntity) be : null;
	}
}
