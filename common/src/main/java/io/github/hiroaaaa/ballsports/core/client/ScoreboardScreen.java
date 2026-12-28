package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.match.MatchRuleOption;
import io.github.hiroaaaa.ballsports.core.match.MatchRuleRegistry;
import io.github.hiroaaaa.ballsports.core.match.MatchRuleSettings;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardScreenHandler;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import java.util.List;

/**
 * 记分牌配置与比赛控制界面：
 * 主页负责选队、准备与即时赛况；规则分页以「赛制规则 / 间歇计时 / 体力与操控」三标签卡片分组排版。
 */
public class ScoreboardScreen extends AbstractContainerScreen<ScoreboardScreenHandler> {

	private static final int TAB_MATCH = 0;
	private static final int TAB_TIMERS = 1;
	private static final int TAB_STAMINA = 2;

	private Button sportTypeBtn;
	private Button modeBtn;
	private Button billiardsBreakBtn;
	private Button billiardsBindBtn;
	private Button formatBtn;
	private Button autoRulesBtn;
	private Button resetBtn;
	private Button joinABtn;
	private Button maidABtn;
	private Button joinA2Btn;
	private Button maidA2Btn;
	private Button readyABtn;
	private Button joinBBtn;
	private Button maidBBtn;
	private Button joinB2Btn;
	private Button maidB2Btn;
	private Button readyBBtn;
	private Button batchABtn;
	private Button batchBBtn;
	private Button targetPointsBtn;
	private Button clearNoRulesBtn;
	private Button skipIntermissionBtn;

	private boolean showAutoRulesPage = false;
	private int rulesTab = TAB_MATCH;

	private Button tabMatchBtn;
	private Button tabTimersBtn;
	private Button tabStaminaBtn;

	// Tab 0: 赛制规则开关
	private Button ruleHandToggleBtn;
	private Button ruleTiltToggleBtn;
	private Button ruleSideToggleBtn;
	private Button rulePowerToggleBtn;

	// Tab 1: 间歇计时步进器
	private Button startPrepMinusBtn;
	private Button startPrepPlusBtn;
	private Button gameBreakMinusBtn;
	private Button gameBreakPlusBtn;
	private Button midGameMinusBtn;
	private Button midGamePlusBtn;
	private Button rulesSkipIntermissionBtn;

	// Tab 2: 体力与消耗倍率
	private Button staminaToggleBtn;
	private Button staminaRateMinusBtn;
	private Button staminaRatePlusBtn;
	private Button refillBetweenToggleBtn;

	private Button backToMainBtn;

	public ScoreboardScreen(ScoreboardScreenHandler handler, Inventory inventory, Component title) {
		super(handler, inventory, title, 304, 212);
	}

	@Override
	protected void init() {
		super.init();
		int left = this.leftPos;
		int top = this.topPos;

		// 主页顶部工具栏
		this.sportTypeBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(22))
				.bounds(left + 12, top + 24, 52, 18).build());
		this.modeBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(12))
				.bounds(left + 66, top + 24, 54, 18).build());
		this.formatBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(6))
				.bounds(left + 122, top + 24, 56, 18).build());
		this.autoRulesBtn = this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.scoreboard.auto_rules"), b -> {
			ScoreboardBlockEntity board = this.minecraft != null ? this.menu.getBoard(this.minecraft.player) : null;
			if (board != null && board.isBilliardsMode()) {
				sendAction(24);
			} else {
				this.showAutoRulesPage = true;
				refreshButtons();
			}
		}).bounds(left + 180, top + 24, 58, 18).build());
		this.resetBtn = this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.scoreboard.reset"), b -> sendAction(7))
				.bounds(left + 240, top + 24, 52, 18).build());

		// 主页红方 1/2 号位
		this.joinABtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(2))
				.bounds(left + 14, top + 116, 62, 18).build());
		this.maidABtn = this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.scoreboard.bind_maid_short"), b -> sendAction(4))
				.bounds(left + 80, top + 116, 62, 18).build());
		this.joinA2Btn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(13))
				.bounds(left + 14, top + 137, 62, 18).build());
		this.maidA2Btn = this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.scoreboard.bind_maid_short"), b -> sendAction(15))
				.bounds(left + 80, top + 137, 62, 18).build());
		this.readyABtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(0))
				.bounds(left + 14, top + 180, 128, 20).build());

		// 主页蓝方 1/2 号位
		this.joinBBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(3))
				.bounds(left + 162, top + 116, 62, 18).build());
		this.maidBBtn = this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.scoreboard.bind_maid_short"), b -> sendAction(5))
				.bounds(left + 228, top + 116, 62, 18).build());
		this.joinB2Btn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(14))
				.bounds(left + 162, top + 137, 62, 18).build());
		this.maidB2Btn = this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.scoreboard.bind_maid_short"), b -> sendAction(16))
				.bounds(left + 228, top + 137, 62, 18).build());
		this.readyBBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(1))
				.bounds(left + 162, top + 180, 128, 20).build());

		this.batchABtn = this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.scoreboard.batch_bind"), b -> sendAction(18))
				.bounds(left + 14, top + 137, 128, 18).build());
		this.batchBBtn = this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.scoreboard.batch_bind"), b -> sendAction(19))
				.bounds(left + 162, top + 137, 128, 18).build());
		this.targetPointsBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(17))
				.bounds(left + 58, top + 158, 88, 16).build());
		this.clearNoRulesBtn = this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.scoreboard.clear_teams"), b -> sendAction(20))
				.bounds(left + 158, top + 158, 88, 16).build());
		this.skipIntermissionBtn = this.addRenderableWidget(Button.builder(
						Component.translatable("gui.ballsports.scoreboard.skip_intermission").withStyle(ChatFormatting.GOLD), b -> sendAction(23))
				.bounds(left + 86, top + 154, 132, 18).build());

		this.billiardsBreakBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(25))
				.bounds(left + 14, top + 158, 136, 16).build());
		this.billiardsBindBtn = this.addRenderableWidget(Button.builder(
				Component.translatable("gui.ballsports.scoreboard.billiards_bind"), b -> sendAction(26))
				.bounds(left + 154, top + 158, 136, 16).build());

		// 规则分页顶部 3 标签
		this.tabMatchBtn = this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.rules.tab.match"), b -> {
			this.rulesTab = TAB_MATCH;
			refreshButtons();
		}).bounds(left + 12, top + 24, 90, 18).build());
		this.tabTimersBtn = this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.rules.tab.timers"), b -> {
			this.rulesTab = TAB_TIMERS;
			refreshButtons();
		}).bounds(left + 107, top + 24, 90, 18).build());
		this.tabStaminaBtn = this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.rules.tab.stamina"), b -> {
			this.rulesTab = TAB_STAMINA;
			refreshButtons();
		}).bounds(left + 202, top + 24, 90, 18).build());

		// Tab 0 右侧开关按钮（固定右侧控制区 left+178 .. left+284）
		int ctrlX = left + 186;
		int ctrlW = 98;
		this.ruleHandToggleBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(8))
				.bounds(ctrlX, top + 54, ctrlW, 20).build());
		this.ruleTiltToggleBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(9))
				.bounds(ctrlX, top + 82, ctrlW, 20).build());
		this.ruleSideToggleBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(10))
				.bounds(ctrlX, top + 110, ctrlW, 20).build());
		this.rulePowerToggleBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(11))
				.bounds(ctrlX, top + 138, ctrlW, 20).build());

		// Tab 1 计时步进器（[-] [值展示区] [+] 对齐右侧）
		int stepLeftX = left + 166;
		int stepRightX = left + 258;
		this.startPrepMinusBtn = this.addRenderableWidget(Button.builder(Component.literal("-5s"),
						b -> stepBoardRule(MatchRuleRegistry.MATCH_START_PREP_SECONDS, -1))
				.bounds(stepLeftX, top + 56, 28, 20).build());
		this.startPrepPlusBtn = this.addRenderableWidget(Button.builder(Component.literal("+5s"),
						b -> stepBoardRule(MatchRuleRegistry.MATCH_START_PREP_SECONDS, 1))
				.bounds(stepRightX, top + 56, 28, 20).build());

		this.gameBreakMinusBtn = this.addRenderableWidget(Button.builder(Component.literal("-5s"),
						b -> stepBoardRule(MatchRuleRegistry.GAME_BREAK_SWITCH_SECONDS, -1))
				.bounds(stepLeftX, top + 84, 28, 20).build());
		this.gameBreakPlusBtn = this.addRenderableWidget(Button.builder(Component.literal("+5s"),
						b -> stepBoardRule(MatchRuleRegistry.GAME_BREAK_SWITCH_SECONDS, 1))
				.bounds(stepRightX, top + 84, 28, 20).build());

		this.midGameMinusBtn = this.addRenderableWidget(Button.builder(Component.literal("-5s"),
						b -> stepBoardRule(MatchRuleRegistry.MID_GAME_SWITCH_SECONDS, -1))
				.bounds(stepLeftX, top + 112, 28, 20).build());
		this.midGamePlusBtn = this.addRenderableWidget(Button.builder(Component.literal("+5s"),
						b -> stepBoardRule(MatchRuleRegistry.MID_GAME_SWITCH_SECONDS, 1))
				.bounds(stepRightX, top + 112, 28, 20).build());

		this.rulesSkipIntermissionBtn = this.addRenderableWidget(Button.builder(
						Component.translatable("gui.ballsports.scoreboard.skip_intermission").withStyle(ChatFormatting.GOLD), b -> sendAction(23))
				.bounds(left + 84, top + 144, 136, 20).build());

		// Tab 2 体力设置
		this.staminaToggleBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> sendAction(21))
				.bounds(ctrlX, top + 56, ctrlW, 20).build());
		this.staminaRateMinusBtn = this.addRenderableWidget(Button.builder(Component.literal("-25%"),
						b -> stepBoardRule(MatchRuleRegistry.STAMINA_DRAIN_PERCENT, -1))
				.bounds(stepLeftX, top + 84, 30, 20).build());
		this.staminaRatePlusBtn = this.addRenderableWidget(Button.builder(Component.literal("+25%"),
						b -> stepBoardRule(MatchRuleRegistry.STAMINA_DRAIN_PERCENT, 1))
				.bounds(stepRightX - 2, top + 84, 30, 20).build());
		this.refillBetweenToggleBtn = this.addRenderableWidget(Button.builder(Component.empty(),
						b -> toggleBoardRule(MatchRuleRegistry.REFILL_STAMINA_BETWEEN_GAMES))
				.bounds(ctrlX, top + 112, ctrlW, 20).build());

		// 底部固定返回按钮
		this.backToMainBtn = this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.scoreboard.back"), b -> {
			this.showAutoRulesPage = false;
			refreshButtons();
		}).bounds(left + 206, top + 184, 86, 18).build());

		refreshButtons();
	}

	private void sendAction(int action) {
		ModNetworking.sendScoreboardAction(this.menu.getBoardPos(), action);
	}

	private void stepBoardRule(MatchRuleOption option, int direction) {
		ScoreboardBlockEntity board = this.minecraft != null ? this.menu.getBoard(this.minecraft.player) : null;
		if (board == null) {
			return;
		}
		int cur = option.getInt(board.getRuleSettings());
		int nextVal = option.stepValue(cur, direction);
		option.setInt(board.getRuleSettings(), nextVal);
		refreshButtons();
		ModNetworking.sendScoreboardRule(this.menu.getBoardPos(), option.id, false, nextVal);
	}

	private void toggleBoardRule(MatchRuleOption option) {
		ScoreboardBlockEntity board = this.minecraft != null ? this.menu.getBoard(this.minecraft.player) : null;
		if (board == null || board.isMatchActiveOrIntermission()) {
			return;
		}
		int cur = option.getInt(board.getRuleSettings());
		int nextVal = cur == 0 ? 1 : 0;
		option.setInt(board.getRuleSettings(), nextVal);
		refreshButtons();
		ModNetworking.sendScoreboardRule(this.menu.getBoardPos(), option.id, false, nextVal);
	}

	private void refreshButtons() {
		ScoreboardBlockEntity board = this.minecraft != null ? this.menu.getBoard(this.minecraft.player) : null;
		if (board == null) {
			return;
		}
		boolean doubles = board.isDoublesMode();
		boolean noRules = board.isNoRulesMode();
		boolean badminton = board.isBadmintonMode();
		boolean billiards = board.isBilliardsMode();
		if (billiards) {
			this.showAutoRulesPage = false;
		}
		boolean mainVisible = !this.showAutoRulesPage;
		boolean maids = BallSportsServices.hasMaidMod();
		int joinWidth = maids ? 62 : 128;
		joinABtn.setWidth(joinWidth);
		joinA2Btn.setWidth(joinWidth);
		joinBBtn.setWidth(joinWidth);
		joinB2Btn.setWidth(joinWidth);
		boolean waiting = !board.isMatchActiveOrIntermission();
		boolean intermission = board.isIntermission();

		this.sportTypeBtn.visible = mainVisible;
		this.modeBtn.visible = mainVisible;
		this.formatBtn.visible = mainVisible;
		this.autoRulesBtn.visible = mainVisible;
		this.resetBtn.visible = mainVisible;
		this.joinABtn.visible = mainVisible;
		this.maidABtn.visible = maids && mainVisible;
		this.joinA2Btn.visible = mainVisible && doubles;
		this.maidA2Btn.visible = maids && mainVisible && doubles;
		this.readyABtn.visible = mainVisible;
		this.joinBBtn.visible = mainVisible;
		this.maidBBtn.visible = maids && mainVisible;
		this.joinB2Btn.visible = mainVisible && doubles;
		this.maidB2Btn.visible = maids && mainVisible && doubles;
		this.readyBBtn.visible = mainVisible;
		this.batchABtn.visible = mainVisible && noRules;
		this.batchBBtn.visible = mainVisible && noRules;
		this.targetPointsBtn.visible = mainVisible && (noRules || board.isVolley()) && waiting;
		this.clearNoRulesBtn.visible = mainVisible && noRules && waiting;
		this.billiardsBreakBtn.visible = mainVisible && billiards && board.getPhase() == ScoreboardBlockEntity.PHASE_WAITING;
		this.billiardsBindBtn.visible = this.billiardsBreakBtn.visible;
		this.billiardsBreakBtn.setMessage(Component.translatable(board.usesBilliardsWinnerBreaks()
				? "gui.ballsports.scoreboard.billiards_winner_breaks" : "gui.ballsports.scoreboard.billiards_alternate"));
		this.autoRulesBtn.active = !billiards || board.getPhase() == ScoreboardBlockEntity.PHASE_WAITING;
		this.autoRulesBtn.setMessage(Component.translatable(billiards ? board.getBilliardsRule().translationKey()
				: "gui.ballsports.scoreboard.auto_rules"));
		this.skipIntermissionBtn.visible = mainVisible && intermission;
		this.skipIntermissionBtn.active = intermission;

		boolean rulesOpen = this.showAutoRulesPage;
		this.tabMatchBtn.visible = rulesOpen;
		this.tabTimersBtn.visible = rulesOpen;
		this.tabStaminaBtn.visible = rulesOpen;
		this.backToMainBtn.visible = rulesOpen;

		this.tabMatchBtn.active = rulesOpen && this.rulesTab != TAB_MATCH;
		this.tabTimersBtn.active = rulesOpen && this.rulesTab != TAB_TIMERS;
		this.tabStaminaBtn.active = rulesOpen && this.rulesTab != TAB_STAMINA;

		boolean showMatchTab = rulesOpen && this.rulesTab == TAB_MATCH;
		boolean showTimersTab = rulesOpen && this.rulesTab == TAB_TIMERS;
		boolean showStaminaTab = rulesOpen && this.rulesTab == TAB_STAMINA;

		this.ruleHandToggleBtn.visible = showMatchTab && !badminton;
		this.ruleTiltToggleBtn.visible = showMatchTab && !badminton;
		this.ruleSideToggleBtn.visible = showMatchTab && !badminton;
		this.rulePowerToggleBtn.visible = showMatchTab;
		this.rulePowerToggleBtn.setY(this.topPos + (badminton ? 54 : 138));

		this.startPrepMinusBtn.visible = showTimersTab;
		this.startPrepPlusBtn.visible = showTimersTab;
		this.gameBreakMinusBtn.visible = showTimersTab;
		this.gameBreakPlusBtn.visible = showTimersTab;
		this.midGameMinusBtn.visible = showTimersTab;
		this.midGamePlusBtn.visible = showTimersTab;
		this.rulesSkipIntermissionBtn.visible = showTimersTab && intermission;
		this.rulesSkipIntermissionBtn.active = intermission;

		this.staminaToggleBtn.visible = showStaminaTab;
		this.staminaRateMinusBtn.visible = showStaminaTab;
		this.staminaRatePlusBtn.visible = showStaminaTab;
		this.refillBetweenToggleBtn.visible = showStaminaTab;

		this.sportTypeBtn.active = waiting;
		this.sportTypeBtn.setMessage(Component.translatable("gui.ballsports.scoreboard.sport_" + board.getSportType().pathName)
				.withStyle(badminton ? ChatFormatting.GREEN : ChatFormatting.AQUA));
		this.modeBtn.active = waiting;
		String modeKey = noRules ? "gui.ballsports.scoreboard.mode_no_rules"
				: (doubles ? "gui.ballsports.scoreboard.mode_doubles" : "gui.ballsports.scoreboard.mode_singles");
		ChatFormatting modeColor = noRules ? ChatFormatting.GOLD : (doubles ? ChatFormatting.AQUA : ChatFormatting.WHITE);
		this.modeBtn.setMessage(Component.translatable(modeKey).withStyle(modeColor));
		this.formatBtn.active = waiting;
		this.formatBtn.setMessage(Component.translatable("gui.ballsports.scoreboard.format", board.getBestOf()));

		this.joinABtn.active = waiting;
		this.maidABtn.active = waiting;
		this.joinA2Btn.active = waiting;
		this.maidA2Btn.active = waiting;
		this.joinBBtn.active = waiting;
		this.maidBBtn.active = waiting;
		this.joinB2Btn.active = waiting;
		this.maidB2Btn.active = waiting;
		this.readyABtn.active = waiting;
		this.readyBBtn.active = waiting;
		this.batchABtn.active = waiting;
		this.batchBBtn.active = waiting;
		this.targetPointsBtn.active = waiting;
		this.clearNoRulesBtn.active = waiting;
		this.targetPointsBtn.setMessage(Component.translatable("gui.ballsports.scoreboard.target_points", board.getTargetPoints()));

		this.ruleHandToggleBtn.active = waiting;
		this.ruleTiltToggleBtn.active = waiting;
		this.ruleSideToggleBtn.active = waiting;
		this.rulePowerToggleBtn.active = waiting;
		this.staminaToggleBtn.active = waiting;
		this.refillBetweenToggleBtn.active = waiting;

		this.ruleHandToggleBtn.setMessage(onOffBadge(board.isAllowAutoHand()));
		this.ruleTiltToggleBtn.setMessage(onOffBadge(board.isAllowAutoTilt()));
		this.ruleSideToggleBtn.setMessage(onOffBadge(board.isAllowAutoSide()));
		this.rulePowerToggleBtn.setMessage(onOffBadge(board.isAllowAutoPower()));
		this.staminaToggleBtn.setMessage(onOffBadge(board.isStaminaEnabled()));
		this.refillBetweenToggleBtn.setMessage(onOffBadge(board.isRefillStaminaBetweenGames()));

		int prepSec = board.getMatchStartPrepSeconds();
		int gbSec = board.getGameBreakSwitchSeconds();
		int mgSec = board.getMidGameSwitchSeconds();
		this.startPrepMinusBtn.active = prepSec > MatchRuleSettings.MIN_SIDE_SWITCH_SECONDS;
		this.startPrepPlusBtn.active = prepSec < MatchRuleSettings.MAX_SIDE_SWITCH_SECONDS;
		this.gameBreakMinusBtn.active = gbSec > MatchRuleSettings.MIN_SIDE_SWITCH_SECONDS;
		this.gameBreakPlusBtn.active = gbSec < MatchRuleSettings.MAX_SIDE_SWITCH_SECONDS;
		this.midGameMinusBtn.active = mgSec > MatchRuleSettings.MIN_SIDE_SWITCH_SECONDS;
		this.midGamePlusBtn.active = mgSec < MatchRuleSettings.MAX_SIDE_SWITCH_SECONDS;

		int ratePct = board.getStaminaDrainPercent();
		this.staminaRateMinusBtn.active = ratePct > MatchRuleSettings.MIN_STAMINA_DRAIN_PERCENT;
		this.staminaRatePlusBtn.active = ratePct < MatchRuleSettings.MAX_STAMINA_DRAIN_PERCENT;

		java.util.UUID myId = (this.minecraft != null && this.minecraft.player != null) ? this.minecraft.player.getUUID() : null;
		boolean selfInA1 = myId != null && myId.equals(board.getParticipantA());
		boolean selfInA2 = myId != null && myId.equals(board.getParticipantA2());
		boolean selfInB1 = myId != null && myId.equals(board.getParticipantB());
		boolean selfInB2 = myId != null && myId.equals(board.getParticipantB2());

		this.joinABtn.setMessage(Component.translatable(selfInA1 ? "gui.ballsports.scoreboard.leave" : (doubles ? "gui.ballsports.scoreboard.join_r1" : "gui.ballsports.scoreboard.join_red")));
		this.joinA2Btn.setMessage(Component.translatable(selfInA2 ? "gui.ballsports.scoreboard.leave" : "gui.ballsports.scoreboard.join_r2"));
		this.joinBBtn.setMessage(Component.translatable(selfInB1 ? "gui.ballsports.scoreboard.leave" : (doubles ? "gui.ballsports.scoreboard.join_b1" : "gui.ballsports.scoreboard.join_blue")));
		this.joinB2Btn.setMessage(Component.translatable(selfInB2 ? "gui.ballsports.scoreboard.leave" : "gui.ballsports.scoreboard.join_b2"));

		this.readyABtn.setMessage(Component.translatable(board.isReadyA() ? "gui.ballsports.scoreboard.ready_done" : "gui.ballsports.scoreboard.ready")
				.withStyle(board.isReadyA() ? ChatFormatting.GREEN : ChatFormatting.WHITE));
		this.readyBBtn.setMessage(Component.translatable(board.isReadyB() ? "gui.ballsports.scoreboard.ready_done" : "gui.ballsports.scoreboard.ready")
				.withStyle(board.isReadyB() ? ChatFormatting.GREEN : ChatFormatting.WHITE));
	}

	private static Component onOffBadge(boolean on) {
		return Component.translatable(on ? "hud.ballsports.short.on" : "hud.ballsports.short.off")
				.withStyle(on ? ChatFormatting.GREEN : ChatFormatting.RED);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractBackground(context, mouseX, mouseY, delta);
		int left = this.leftPos;
		int top = this.topPos;
		context.fill(left, top, left + this.imageWidth, top + this.imageHeight, 0xEE161922);
		context.outline(left, top, this.imageWidth, this.imageHeight, 0xFF4F5A6E);

		if (this.showAutoRulesPage) {
			// 内容主卡片区
			context.fill(left + 12, top + 46, left + this.imageWidth - 12, top + 176, 0xCC11151E);
			context.outline(left + 12, top + 46, this.imageWidth - 24, 130, 0xFF394254);

			int rowCount = this.rulesTab == TAB_TIMERS ? 3 : (this.rulesTab == TAB_STAMINA ? 3 : 0);
			if (this.rulesTab == TAB_MATCH) {
				ScoreboardBlockEntity board = this.minecraft != null ? this.menu.getBoard(this.minecraft.player) : null;
				boolean badminton = board != null && board.isBadmintonMode();
				rowCount = badminton ? 1 : 4;
			}
			int firstY = this.rulesTab == TAB_MATCH ? 54 : 56;
			for (int i = 0; i < rowCount; i++) {
				int ry = top + firstY + i * 28;
				boolean hover = mouseX >= left + 16 && mouseX <= left + this.imageWidth - 16
						&& mouseY >= ry - 2 && mouseY <= ry + 22;
				int bg = hover ? 0x552B3548 : ((i & 1) == 0 ? 0x331D2432 : 0x22161C28);
				context.fill(left + 16, ry - 2, left + this.imageWidth - 16, ry + 22, bg);
			}
			// 步进数值框背景（Tab 1 & Tab 2）
			if (this.rulesTab == TAB_TIMERS) {
				for (int i = 0; i < 3; i++) {
					int ry = top + 56 + i * 28;
					context.fill(left + 196, ry, left + 256, ry + 20, 0xEE0D1119);
					context.outline(left + 196, ry, 60, 20, 0xFF3C475B);
				}
			} else if (this.rulesTab == TAB_STAMINA) {
				int ry = top + 84;
				context.fill(left + 198, ry, left + 254, ry + 20, 0xEE0D1119);
				context.outline(left + 198, ry, 56, 20, 0xFF3C475B);
			}
			return;
		}

		// 红方 & 蓝方卡片区
		context.fill(left + 12, top + 48, left + 144, top + 112, 0xCC3B1820);
		context.outline(left + 12, top + 48, 132, 64, 0xFFD94A4A);

		context.fill(left + 160, top + 48, left + 292, top + 112, 0xCC162640);
		context.outline(left + 160, top + 48, 132, 64, 0xFF4A90E2);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor context, int mouseX, int mouseY) {
		ScoreboardBlockEntity board = this.minecraft != null ? this.menu.getBoard(this.minecraft.player) : null;
		if (this.showAutoRulesPage) {
			context.centeredText(this.font,
					Component.translatable("gui.ballsports.scoreboard.auto_rules.title"), this.imageWidth / 2, 8, 0xFFFFFFFF);
			if (board == null) {
				return;
			}
			MatchRuleSettings rules = board.getRuleSettings();
			boolean badminton = board.isBadmintonMode();
			boolean waiting = !board.isMatchActiveOrIntermission();

			if (this.rulesTab == TAB_MATCH) {
				if (badminton) {
					drawRowTitle(context, "gui.ballsports.rules.label.auto_power", 54);
					context.centeredText(this.font,
							Component.translatable("gui.ballsports.rules.note.badminton_assists").withStyle(ChatFormatting.GRAY),
							this.imageWidth / 2, 96, 0xFFFFFFFF);
				} else {
					drawRowTitle(context, "gui.ballsports.rules.label.auto_hand", 54);
					drawRowTitle(context, "gui.ballsports.rules.label.auto_tilt", 82);
					drawRowTitle(context, "gui.ballsports.rules.label.auto_side", 110);
					drawRowTitle(context, "gui.ballsports.rules.label.auto_power", 138);
				}
			} else if (this.rulesTab == TAB_TIMERS) {
				drawRowTitle(context, "gui.ballsports.rules.label.match_start_prep", 56);
				drawStepperValue(context, MatchRuleRegistry.MATCH_START_PREP_SECONDS.formatValueText(rules), 226, 56);

				drawRowTitle(context, "gui.ballsports.rules.label.game_break_switch", 84);
				drawStepperValue(context, MatchRuleRegistry.GAME_BREAK_SWITCH_SECONDS.formatValueText(rules), 226, 84);

				drawRowTitle(context, "gui.ballsports.rules.label.mid_game_switch", 112);
				drawStepperValue(context, MatchRuleRegistry.MID_GAME_SWITCH_SECONDS.formatValueText(rules), 226, 112);
			} else {
				drawRowTitle(context, "gui.ballsports.rules.label.stamina_enabled", 56);
				drawRowTitle(context, "gui.ballsports.rules.label.stamina_drain_percent", 84);
				drawStepperValue(context, MatchRuleRegistry.STAMINA_DRAIN_PERCENT.formatValueText(rules), 226, 84);
				drawRowTitle(context, "gui.ballsports.rules.label.refill_stamina_games", 112);
				context.centeredText(this.font,
						Component.translatable("gui.ballsports.rules.note.stamina").withStyle(ChatFormatting.GRAY),
						this.imageWidth / 2, 150, 0xFFFFFFFF);
			}

			Component footerHint = waiting
					? Component.translatable("gui.ballsports.rules.footer.ready").withStyle(ChatFormatting.GRAY)
					: Component.translatable("gui.ballsports.rules.footer.locked").withStyle(ChatFormatting.YELLOW);
			context.text(this.font, footerHint, 14, 189, 0xFFFFFFFF);
			return;
		}

		Component dynamicTitle = board != null ? board.getDisplayName() : Component.translatable("block.ballsports.scoreboard");
		context.centeredText(this.font, dynamicTitle, this.imageWidth / 2, 8, 0xFFFFFFFF);
		if (board == null) {
			return;
		}

		String emptyStr = Component.translatable("gui.ballsports.scoreboard.empty").getString();
		boolean doubles = board.isDoublesMode();
		boolean noRules = board.isNoRulesMode();
		if (noRules) {
			String labelA = board.getTeamLabelA().isEmpty() ? emptyStr : board.getTeamLabelA();
			String labelB = board.getTeamLabelB().isEmpty() ? emptyStr : board.getTeamLabelB();
			context.centeredText(this.font, Component.literal(labelA), 78, 53, 0xFFFF9999);
			context.centeredText(this.font, Component.literal(labelB), 226, 53, 0xFF99CCFF);
		} else if (doubles) {
			String r1 = board.getNameA().isEmpty() ? emptyStr : board.getNameA();
			String r2 = board.getNameA2().isEmpty() ? emptyStr : board.getNameA2();
			String b1 = board.getNameB().isEmpty() ? emptyStr : board.getNameB();
			String b2 = board.getNameB2().isEmpty() ? emptyStr : board.getNameB2();
			context.centeredText(this.font, Component.literal("1:" + r1 + "  2:" + r2), 78, 53, 0xFFFF9999);
			context.centeredText(this.font, Component.literal("1:" + b1 + "  2:" + b2), 226, 53, 0xFF99CCFF);
		} else {
			String nameA = board.getNameA().isEmpty() ? emptyStr : board.getNameA();
			String nameB = board.getNameB().isEmpty() ? emptyStr : board.getNameB();
			context.centeredText(this.font, Component.literal(nameA), 78, 53, 0xFFFF9999);
			context.centeredText(this.font, Component.literal(nameB), 226, 53, 0xFF99CCFF);
		}

		context.centeredText(this.font,
				Component.literal(String.valueOf(board.isBilliardsMode() ? board.getGamesA() : board.getScoreA())).withStyle(ChatFormatting.BOLD), 78, 72, 0xFFFFFFFF);
		context.centeredText(this.font,
				Component.literal(String.valueOf(board.isBilliardsMode() ? board.getGamesB() : board.getScoreB())).withStyle(ChatFormatting.BOLD), 226, 72, 0xFFFFFFFF);
		context.centeredText(this.font,
				(board.isBilliardsMode() ? Component.translatable("gui.ballsports.scoreboard.billiards_race", (board.getBestOf() + 1) / 2)
						: Component.literal(board.getGamesA() + " - " + board.getGamesB())).withStyle(ChatFormatting.GOLD),
				this.imageWidth / 2, 72, 0xFFFFFFFF);

		if (board.isBilliardsMode() && (board.getPhase() == ScoreboardBlockEntity.PHASE_PLAYING
				|| board.getPhase() == ScoreboardBlockEntity.PHASE_WAITING)) {
			Component line;
			if (board.getPhase() == ScoreboardBlockEntity.PHASE_PLAYING) {
				line = Component.translatable("gui.ballsports.scoreboard.billiards_turn", board.getBilliardsShooter());
			} else if (board.getBilliardsTablePos() == null) {
				line = Component.translatable("message.ballsports.scoreboard.billiards_unavailable");
			} else {
				line = Component.translatable("gui.ballsports.scoreboard.billiards_table",
						board.getBilliardsTablePos().toShortString());
			}
			context.centeredText(this.font, line, this.imageWidth / 2, 98, 0xFF7DD3FC);
			return;
		}

		if (board.getPhase() == ScoreboardBlockEntity.PHASE_INTERMISSION) {
			Component waitBanner = Component.translatable(
					board.getIntermissionReason().hudBannerKey,
					board.getIntermissionSecondsRemaining()).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD);
			context.centeredText(this.font, waitBanner, this.imageWidth / 2, 138, 0xFFFFFFFF);
		} else if (board.getPhase() == ScoreboardBlockEntity.PHASE_PLAYING) {
			int srvIdx = board.getCurrentServerIndex();
			Component serveTag = Component.translatable("gui.ballsports.scoreboard.serve_tag",
					board.getRemainingServes(), board.getCurrentServerName());
			context.centeredText(this.font, serveTag, srvIdx == 0 ? 78 : 226, 96, 0xFF55FF55);
			if (board.getRallyHits() > 0 || board.getMaxShotSpeedBps() > 0.0F) {
				Component stats = Component.translatable("gui.ballsports.scoreboard.stats_line",
						board.getRallyHits(), String.format("%.1f", board.getLastShotSpeedBps()),
						board.getMaxRallyHits()).withStyle(ChatFormatting.GRAY);
				context.centeredText(this.font, stats, this.imageWidth / 2, 158, 0xFFFFFFFF);
			}
			if (doubles) {
				Component turnInfo = Component.translatable("gui.ballsports.scoreboard.doubles_turn",
						board.getCurrentServerName(), board.getDoublesReceiverName(), board.getDoublesExpectedHitterName())
						.withStyle(ChatFormatting.AQUA);
				context.centeredText(this.font, turnInfo,
						this.imageWidth / 2, 168, 0xFFFFFFFF);
			}
			if (board.isDeuce()) {
				context.centeredText(this.font,
						Component.translatable(board.isBadmintonMode() || board.isVolley()
								? "gui.ballsports.scoreboard.deuce_rally" : "gui.ballsports.scoreboard.deuce")
								.withStyle(ChatFormatting.YELLOW),
						this.imageWidth / 2, 96, 0xFFFFFFFF);
			}
		} else if (board.getPhase() == ScoreboardBlockEntity.PHASE_MATCH_OVER) {
			context.centeredText(this.font,
					Component.translatable("gui.ballsports.scoreboard.winner", board.getWinnerName()).withStyle(ChatFormatting.GOLD),
					this.imageWidth / 2, 158, 0xFFFFFFFF);
			Component matchSummary = Component.translatable("gui.ballsports.scoreboard.stats_over",
					board.getMaxRallyHits(), String.format("%.1f", board.getMaxShotSpeedBps()),
					board.getSmashScoresA() + board.getSmashScoresB()).withStyle(ChatFormatting.AQUA);
			context.centeredText(this.font, matchSummary, this.imageWidth / 2, 168, 0xFFFFFFFF);
		} else {
			context.centeredText(this.font,
					Component.translatable(board.isReadyA() ? "gui.ballsports.scoreboard.ready_done" : "gui.ballsports.scoreboard.not_ready"),
					78, 96, board.isReadyA() ? 0xFF55FF55 : 0xFFAAAAAA);
			context.centeredText(this.font,
					Component.translatable(board.isReadyB() ? "gui.ballsports.scoreboard.ready_done" : "gui.ballsports.scoreboard.not_ready"),
					226, 96, board.isReadyB() ? 0xFF55FF55 : 0xFFAAAAAA);
		}
	}

	private void drawRowTitle(GuiGraphicsExtractor context, String key, int relY) {
		context.text(this.font, Component.translatable(key), 22, relY + 6, 0xFFE6ECF5);
	}

	private void drawStepperValue(GuiGraphicsExtractor context, Component valueText, int centerRelX, int relY) {
		context.centeredText(this.font, valueText, centerRelX, relY + 6, 0xFFFFFFFF);
	}

	private void drawRulesTooltip(GuiGraphicsExtractor context, int mouseX, int mouseY) {
		if (!this.showAutoRulesPage) {
			return;
		}
		int left = this.leftPos;
		int top = this.topPos;
		if (mouseX < left + 16 || mouseX > left + this.imageWidth - 16) {
			return;
		}
		String tipKey = null;
		ScoreboardBlockEntity board = this.minecraft != null ? this.menu.getBoard(this.minecraft.player) : null;
		boolean badminton = board != null && board.isBadmintonMode();
		if (this.rulesTab == TAB_MATCH) {
			if (badminton) {
				if (isInRow(mouseY, top + 54)) {
					tipKey = "gui.ballsports.rules.tip.auto_power";
				}
			} else {
				if (isInRow(mouseY, top + 54)) tipKey = "gui.ballsports.rules.tip.auto_hand";
				else if (isInRow(mouseY, top + 82)) tipKey = "gui.ballsports.rules.tip.auto_tilt";
				else if (isInRow(mouseY, top + 110)) tipKey = "gui.ballsports.rules.tip.auto_side";
				else if (isInRow(mouseY, top + 138)) tipKey = "gui.ballsports.rules.tip.auto_power";
			}
		} else if (this.rulesTab == TAB_TIMERS) {
			if (isInRow(mouseY, top + 56)) tipKey = "gui.ballsports.rules.tip.match_start_prep";
			else if (isInRow(mouseY, top + 84)) tipKey = "gui.ballsports.rules.tip.game_break_switch";
			else if (isInRow(mouseY, top + 112)) tipKey = "gui.ballsports.rules.tip.mid_game_switch";
		} else if (this.rulesTab == TAB_STAMINA) {
			if (isInRow(mouseY, top + 56)) tipKey = "gui.ballsports.rules.tip.stamina_enabled";
			else if (isInRow(mouseY, top + 84)) tipKey = "gui.ballsports.rules.tip.stamina_drain_percent";
			else if (isInRow(mouseY, top + 112)) tipKey = "gui.ballsports.rules.tip.refill_stamina_games";
		}
		if (tipKey != null) {
			List<net.minecraft.util.FormattedCharSequence> lines = this.font.split(Component.translatable(tipKey), 190);
			context.setTooltipForNextFrame(this.font, lines, mouseX, mouseY);
		}
	}

	private static boolean isInRow(int mouseY, int rowY) {
		return mouseY >= rowY - 2 && mouseY <= rowY + 22;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
		refreshButtons();
		super.extractRenderState(context, mouseX, mouseY, delta);
		drawRulesTooltip(context, mouseX, mouseY);
	}
}
