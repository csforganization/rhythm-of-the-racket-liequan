package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.core.client.BallSportsHud;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine.SnookerTargetPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

/**
 * Clean billiards HUD rendered when holding a cue near a billiards table or in bridge stance:
 * displays match status, cue mode, power bar, enlarged cue-ball English disc, and separated controls.
 */
public final class BilliardsHudOverlay {

	private BilliardsHudOverlay() {
	}

	// The lowest control glyph (including shadow) ends 13 px below the anchor.
	static int stanceAnchor(int height) {
		return Math.max(100, height - 89);
	}

	static float stanceScale(int height) {
		return Math.min(1.0F, Math.max(1, height - 76) / 113.0F);
	}

	public static BilliardsTableBlockEntity target(Minecraft client) {
		if (client.player == null || client.level == null
				|| (!BilliardsAimController.isInStance() && !BilliardsCueItem.isHoldingCue(client.player))) {
			return null;
		}
		return BilliardsAimController.visibleHudTable(client);
	}

	public static void render(GuiGraphicsExtractor context, Minecraft client, BilliardsTableBlockEntity table) {
		if (table == null) {
			return;
		}
		boolean inStance = BilliardsAimController.isInStance();

		int sw = client.getWindow().getGuiScaledWidth();
		int sh = client.getWindow().getGuiScaledHeight();
		int cx = sw / 2;
		if (inStance) {
			float scale = stanceScale(sh);
			context.pose().pushMatrix();
			context.pose().translate(cx * (1 - scale), 0);
			context.pose().scale(scale, scale);
		}

		BilliardsMatchEngine match = table.getMatchEngine();
		Component status = buildStatusText(table, match);
		int statusW = Math.min(sw - 6, client.font.width(status) + 14);
		context.fill(cx - statusW / 2, 26, cx + statusW / 2, 39, 0xCC0D131D);
		context.outline(cx - statusW / 2, 26, statusW, 13, 0xFF2D5E4A);
		BallSportsHud.drawHint(context, client, status, cx, 29);

		if (!table.isPractice() && table.getSeriesBoard() != null
				&& LoadedBlocks.entity(client.level, table.getSeriesBoard()) instanceof ScoreboardBlockEntity) {
			ScoreboardBlockEntity board = (ScoreboardBlockEntity) LoadedBlocks.entity(client.level, table.getSeriesBoard());
			Component rackScore = Component.translatable("hud.ballsports.billiards.series", board.getGamesA(), board.getGamesB(),
					(board.getBestOf() + 1) / 2);
			context.centeredText(client.font, rackScore, cx, 15, 0xFFFFD278);
		}

		int baseBottom = stanceAnchor(sh);
		if (!inStance) {
			return;
		}
		Component elevation = Component.translatable("hud.ballsports.billiards.elevation",
				Math.round(Math.toDegrees(BilliardsAimController.getElevation())));
		context.centeredText(client.font, elevation, cx, baseBottom - 53, 0xFFFFFFFF);

		boolean rest = BilliardsAimController.isUsingRestCue();
		double pwr = BilliardsAimController.getPower();
		double tipX = BilliardsAimController.getTipX();
		double tipY = BilliardsAimController.getTipY();
		int pct = BilliardsStanceLogic.powerPercent(pwr);
		boolean guideOn = BallSportsClientSettings.isBilliardsAimGuideEnabled();

		int barW = 166;
		int barX = cx - barW / 2;
		int barY = baseBottom - 24;
		context.fill(barX - 5, barY - 16, barX + barW + 5, barY + 23, 0xCC0E141E);
		context.outline(barX - 5, barY - 16, barW + 10, 39, rest ? 0xFFE3B23C : 0xFF38BDF8);

		Component cueLabel = Component.translatable(
				rest ? "hud.ballsports.billiards.cue_rest" : "hud.ballsports.billiards.cue_standard",
				pct).withStyle(rest ? ChatFormatting.GOLD : ChatFormatting.AQUA);
		context.text(client.font, cueLabel, barX, barY - 12, 0xFFFFFFFF);

		Component guideBadge = Component.translatable(
				guideOn ? "hud.ballsports.billiards.guide_on" : "hud.ballsports.billiards.guide_off")
				.withStyle(guideOn ? ChatFormatting.GREEN : ChatFormatting.GRAY);
		int gw = client.font.width(guideBadge);
		context.text(client.font, guideBadge, barX + barW - gw - 28, barY - 12, 0xFFFFFFFF);

		// Power bar
		int trackW = barW - 30;
		context.fill(barX, barY - 1, barX + trackW, barY + 5, 0xFF1E293B);
		int fillW = Math.max(2, (int) Math.round(trackW * pwr));
		int barCol = pwr >= 0.80 ? 0xFFEF4444 : (pwr >= 0.50 ? 0xFFF59E0B : 0xFF22C55E);
		context.fill(barX, barY - 1, barX + fillW, barY + 5, barCol);
		context.outline(barX, barY - 1, trackW, 6, 0x88FFFFFF);

		// Enlarged 22x22 cue-ball English disc with crosshair & contact dot
		int ballSize = 22;
		int ballBoxX = barX + barW - ballSize;
		int ballBoxY = barY - 14;
		context.fill(ballBoxX, ballBoxY, ballBoxX + ballSize, ballBoxY + ballSize, 0xFFF5F3EB);
		context.outline(ballBoxX, ballBoxY, ballSize, ballSize, 0xFF64748B);
		int centerPx = ballBoxX + ballSize / 2;
		int centerPy = ballBoxY + ballSize / 2;
		context.fill(centerPx, ballBoxY + 2, centerPx + 1, ballBoxY + ballSize - 2, 0x44334155);
		context.fill(ballBoxX + 2, centerPy, ballBoxX + ballSize - 2, centerPy + 1, 0x44334155);

		int dotX = centerPx + (int) Math.round(tipX * 8.0) - 1;
		int dotY = centerPy - (int) Math.round(tipY * 8.0) - 1;
		context.fill(dotX, dotY, dotX + 3, dotY + 3, 0xFFDC2626);

		Component tipLabel = describeTip(tipX, tipY);
		context.text(client.font, tipLabel, barX, barY + 9, 0xFFE2E8F0);

		Component controls = Component.translatable("hud.ballsports.billiards.controls").withStyle(ChatFormatting.GRAY);
		BallSportsHud.drawHint(context, client, controls, cx, barY + 27);
		context.pose().popMatrix();
	}

	static Component describeTip(double tipX, double tipY) {
		if (Math.hypot(tipX, tipY) < 0.12) {
			return Component.translatable("hud.ballsports.billiards.tip.center").withStyle(ChatFormatting.WHITE);
		}
		if (Math.abs(tipY) >= Math.abs(tipX)) {
			return Component.translatable(tipY >= 0.0
					? "hud.ballsports.billiards.tip.follow"
					: "hud.ballsports.billiards.tip.draw").withStyle(ChatFormatting.AQUA);
		}
		return Component.translatable(tipX < 0.0
				? "hud.ballsports.billiards.tip.left"
				: "hud.ballsports.billiards.tip.right").withStyle(ChatFormatting.GOLD);
	}

	private static Component buildStatusText(BilliardsTableBlockEntity table, BilliardsMatchEngine match) {
		if (table.isPractice()) {
			return Component.translatable("hud.ballsports.billiards.practice.status", Component.translatable(match.mode().langKey()),
					table.getPocketedTrayOrder().size(), match.practiceStreak()).withStyle(ChatFormatting.AQUA);
		}
		if (table.isRackingInProgress()) {
			return Component.translatable("hud.ballsports.billiards.status.racking").withStyle(ChatFormatting.AQUA);
		}
		if (table.isShotInProgress()) {
			return Component.translatable("hud.ballsports.billiards.status.simulating").withStyle(ChatFormatting.YELLOW);
		}
		if (match.phase() == EightBallRuleEngine.MatchPhase.FINISHED) {
			EightBallRuleEngine.PlayerSeat winSeat = match.winner() != null
					? match.winner()
					: match.currentTeam();
			return Component.translatable("hud.ballsports.billiards.status.winner", table.seatText(winSeat))
					.withStyle(ChatFormatting.GOLD);
		}
		Component seat = table.activeShooterText();
		BilliardsGameMode mode = match.mode();
		if (mode == BilliardsGameMode.SNOOKER) {
			if (match.isSnookerMissDecisionPending()) {
				return Component.translatable("hud.ballsports.billiards.status.snooker_miss_decision",
						match.teamAScore(), match.teamBScore(), seat, match.pendingSnookerMissPenalty())
						.withStyle(ChatFormatting.GOLD);
			}
			Component targetText = snookerTargetText(match);
			return Component.translatable("hud.ballsports.billiards.status.snooker",
					match.teamAScore(), match.teamBScore(), seat, targetText)
					.withStyle(match.phase() == EightBallRuleEngine.MatchPhase.BALL_IN_HAND ? ChatFormatting.GOLD : ChatFormatting.GREEN);
		}
		if (mode == BilliardsGameMode.NINE_BALL) {
			BallId low = match.nineBallLowestTarget();
			int lowNum = low != null ? low.number : 9;
			String key = match.phase() == EightBallRuleEngine.MatchPhase.BALL_IN_HAND
					? "hud.ballsports.billiards.status.nine_ball_hand"
					: "hud.ballsports.billiards.status.nine_ball";
			return Component.translatable(key, seat, lowNum, table.activeBallCount())
					.withStyle(match.phase() == EightBallRuleEngine.MatchPhase.BALL_IN_HAND ? ChatFormatting.GOLD : ChatFormatting.GREEN);
		}
		EightBallRuleEngine.BallGroup group = match.eightBallGroupOf(match.currentTeam());
		String groupKey = group == EightBallRuleEngine.BallGroup.SOLIDS
				? "hud.ballsports.billiards.group.solids"
				: (group == EightBallRuleEngine.BallGroup.STRIPES
				? "hud.ballsports.billiards.group.stripes"
				: "hud.ballsports.billiards.group.open");
		if (match.phase() == EightBallRuleEngine.MatchPhase.BALL_IN_HAND) {
			return Component.translatable("hud.ballsports.billiards.status.ball_in_hand", seat, Component.translatable(groupKey))
					.withStyle(ChatFormatting.GOLD);
		}
		return Component.translatable("hud.ballsports.billiards.status.turn",
				seat, Component.translatable(groupKey), table.activeBallCount()).withStyle(ChatFormatting.GREEN);
	}

	private static Component snookerTargetText(BilliardsMatchEngine match) {
		SnookerTargetPhase sp = match.snookerTargetPhase();
		if (sp == SnookerTargetPhase.RED) {
			return Component.translatable("hud.ballsports.billiards.snooker_target.red");
		}
		if (sp == SnookerTargetPhase.ANY_COLOR) {
			return Component.translatable("hud.ballsports.billiards.snooker_target.any_color");
		}
		BallId c = match.snookerClearanceColor();
		if (c == null) {
			return Component.translatable("hud.ballsports.billiards.snooker_target.any_color");
		}
		return Component.translatable("hud.ballsports.billiards.snooker_target.color_" + (c.number - 15));
	}
}
