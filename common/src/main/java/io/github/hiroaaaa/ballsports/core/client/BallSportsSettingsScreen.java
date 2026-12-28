package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.mahjong.client.MahjongGlobalSettingsScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.item.ItemStack;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 球类运动 Mod 主设置菜单（Ctrl+] 或 Forge 模组列表「配置」入口）：
 * <ul>
 *   <li>「运动设置」：从 {@link SportSettingsRegistry} 动态加载各运动的二级专属菜单入口；</li>
 *   <li>「客户端设置」只保存个人偏好，服务端授权后另行显示全服设置入口；</li>
 *   <li>自适配屏幕缩放（GUI Scale 2/3/4），保证底部「完成」按钮始终完整居于面板内且不贴边裁切。</li>
 * </ul>
 */
public class BallSportsSettingsScreen extends Screen {

	private static final int TAB_SPORTS = 0;
	private static final int TAB_GENERAL = 1;
	private static final int SPORT_ROW_H = 34;

	private final Screen parent;
	private int activeTab = TAB_SPORTS;
	private int scrollOffset = 0;
	private int maxScroll = 0;

	private int panelW;
	private int panelH;
	private int panelLeft;
	private int panelTop;
	private int cardTop;
	private int cardBottom;
	private int visibleSportRows;

	private Button tabSportsBtn;
	private Button tabGeneralBtn;
	private Button scrollUpBtn;
	private Button scrollDownBtn;
	private final List<Button> generalButtons = new ArrayList<Button>();
	private final List<String> generalKeys = new ArrayList<String>();
	private final List<java.util.function.BooleanSupplier> generalValues = new ArrayList<java.util.function.BooleanSupplier>();
	private Button serverSettingsBtn;
	private int generalRowHeight;

	private final List<SportRowButton> sportRows = new ArrayList<SportRowButton>();
	private static volatile java.util.function.Function<Screen, Screen> billiardsSettingsOpener;

	private static java.util.function.Function<Screen, Screen> baseballOpener;
	private static Supplier<ItemStack> baseballIcon;

	public static void setBaseballSettingsOpener(java.util.function.Function<Screen, Screen> opener, Supplier<ItemStack> icon) {
		baseballOpener = opener;
		baseballIcon = icon;
	}

	public static void setBilliardsSettingsOpener(java.util.function.Function<Screen, Screen> opener) {
		billiardsSettingsOpener = opener;
	}

	private static final class SportRowButton {
		final String entryButtonKey;
		final String summaryKey;
		final int accentColor;
		final Supplier<ItemStack> iconSupplier;
		final Button openBtn;
		int rowY;
		boolean visible;

		SportRowButton(String entryButtonKey, String summaryKey, int accentColor,
					   Supplier<ItemStack> iconSupplier, Button openBtn) {
			this.entryButtonKey = entryButtonKey;
			this.summaryKey = summaryKey;
			this.accentColor = accentColor;
			this.iconSupplier = iconSupplier;
			this.openBtn = openBtn;
		}
	}

	public BallSportsSettingsScreen(Screen parent) {
		super(Component.translatable("gui.ballsports.settings.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		this.sportRows.clear();

		this.panelW = Math.min(390, Math.max(252, this.width - 16));
		this.panelH = Math.min(268, Math.max(206, this.height - 10));
		this.panelLeft = (this.width - this.panelW) / 2;
		this.panelTop = Math.max(5, (this.height - this.panelH) / 2);

		this.cardTop = this.panelTop + 46;
		this.cardBottom = this.panelTop + this.panelH - 30;
		this.visibleSportRows = Math.max(2, (this.cardBottom - this.cardTop - 8) / SPORT_ROW_H);

		int tabW = (this.panelW - 30) / 2;
		this.tabSportsBtn = this.addRenderableWidget(Button.builder(
						Component.translatable("gui.ballsports.settings.tab.sports"), b -> {
							this.activeTab = TAB_SPORTS;
							refreshLabels();
						})
				.bounds(this.panelLeft + 12, this.panelTop + 23, tabW, 18).build());
		this.tabGeneralBtn = this.addRenderableWidget(Button.builder(
						Component.translatable("gui.ballsports.settings.tab.general"), b -> {
							this.activeTab = TAB_GENERAL;
							refreshLabels();
						})
				.bounds(this.panelLeft + 18 + tabW, this.panelTop + 23, tabW, 18).build());

		List<SportSettingsEntry> entries = SportSettingsRegistry.allEntries();
		for (int i = 0; i < entries.size(); i++) {
			final SportSettingsEntry entry = entries.get(i);
			Button openBtn = this.addRenderableWidget(Button.builder(
							Component.translatable("gui.ballsports.settings.open_sport_menu"), b -> {
								if (this.minecraft != null) {
									this.minecraft.gui.setScreen(new SportSettingsScreen(this, entry));
								}
							})
					.bounds(this.panelLeft + this.panelW - 96, this.cardTop + 8, 76, 20).build());
			this.sportRows.add(new SportRowButton(
					entry.entryButtonKey, entry.summaryKey, entry.accentColor, entry.iconSupplier, openBtn));
		}

		// 在运动设置列表中与乒乓球、羽毛球并列接入「麻将 / Mahjong」全局设置入口
		Button mahjongOpenBtn = this.addRenderableWidget(Button.builder(
						Component.translatable("gui.ballsports.settings.open_sport_menu"), b -> {
							if (this.minecraft != null) {
								this.minecraft.gui.setScreen(new MahjongGlobalSettingsScreen(this));
							}
						})
				.bounds(this.panelLeft + this.panelW - 96, this.cardTop + 8, 76, 20).build());
		this.sportRows.add(new SportRowButton(
				"gui.ballsports.settings.sport_entry.mahjong",
				"gui.ballsports.settings.sport_summary.mahjong",
				0xFFE2C062,
				() -> ModBlocks.MAHJONG_TABLE_ITEM != null
						? new ItemStack(ModBlocks.MAHJONG_TABLE_ITEM)
						: ItemStack.EMPTY,
				mahjongOpenBtn));

		Button billiardsOpenBtn = this.addRenderableWidget(Button.builder(
						Component.translatable("gui.ballsports.settings.open_sport_menu"), b -> {
							if (this.minecraft != null && billiardsSettingsOpener != null) {
								this.minecraft.gui.setScreen(billiardsSettingsOpener.apply(this));
							}
						})
				.bounds(this.panelLeft + this.panelW - 96, this.cardTop + 8, 76, 20).build());
		this.sportRows.add(new SportRowButton(
				"gui.ballsports.settings.sport_entry.billiards",
				"gui.ballsports.settings.sport_summary.billiards",
				0xFF22C55E,
				() -> ModItems.BILLIARDS_CUE != null
						? new ItemStack(ModItems.BILLIARDS_CUE)
						: ItemStack.EMPTY,
				billiardsOpenBtn));

		Button baseball = this.addRenderableWidget(Button.builder(
				Component.translatable("gui.ballsports.settings.open_sport_menu"), button -> {
					if (minecraft != null && baseballOpener != null) minecraft.gui.setScreen(baseballOpener.apply(this));
				}).bounds(panelLeft + panelW - 96, cardTop + 8, 76, 20).build());
		sportRows.add(new SportRowButton("gui.ballsports.settings.sport_entry.baseball",
				"gui.ballsports.settings.sport_summary.baseball", 0xFF67E8FF,
				() -> baseballIcon == null ? ItemStack.EMPTY : baseballIcon.get(), baseball));

		generalButtons.clear();
		generalKeys.clear();
		generalValues.clear();
		addGeneral("focus_hud", BallSportsClientSettings::isFocusHud, BallSportsClientSettings::toggleFocusHud);
		addGeneral("stamina_hud", BallSportsClientSettings::isShowStaminaHud, BallSportsClientSettings::toggleShowStaminaHud);
		addGeneral("pingpong_ball_trail", BallSportsClientSettings::isPingPongBallTrailEnabled, BallSportsClientSettings::togglePingPongBallTrail);
		addGeneral("pingpong_hit_particles", BallSportsClientSettings::isPingPongHitParticlesEnabled, BallSportsClientSettings::togglePingPongHitParticles);
		addGeneral("mahjong_vfx", BallSportsClientSettings::isMahjongParticleEffectsEnabled, BallSportsClientSettings::toggleMahjongParticleEffects);
		addGeneral("mahjong_voice", BallSportsClientSettings::isMahjongVoiceEnabled, BallSportsClientSettings::toggleMahjongVoiceEnabled);
		serverSettingsBtn = addRenderableWidget(Button.builder(
				Component.translatable("gui.ballsports.settings.tab.server").withStyle(ChatFormatting.GOLD), b -> {
					if (BallSportsServerConfig.canClientViewServerConfig()) minecraft.gui.setScreen(new ServerSettingsScreen(this));
				}).bounds(panelLeft, panelTop + 23, tabW, 18).build());

		this.scrollUpBtn = this.addRenderableWidget(Button.builder(Component.literal("▲"), b -> {
			this.scrollOffset = Math.max(0, this.scrollOffset - 1);
			refreshLabels();
		}).bounds(this.panelLeft + this.panelW - 44, this.panelTop + this.panelH - 24, 18, 18).build());
		this.scrollDownBtn = this.addRenderableWidget(Button.builder(Component.literal("▼"), b -> {
			this.scrollOffset = Math.min(this.maxScroll, this.scrollOffset + 1);
			refreshLabels();
		}).bounds(this.panelLeft + this.panelW - 24, this.panelTop + this.panelH - 24, 18, 18).build());

		this.addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
				.bounds(this.panelLeft + this.panelW / 2 - 55, this.panelTop + this.panelH - 24, 110, 18).build());

		refreshLabels();
	}

	private Button addGeneral(String key, java.util.function.BooleanSupplier value, Runnable toggle) {
		Button button = this.addRenderableWidget(Button.builder(Component.empty(), b -> {
			toggle.run();
			refreshLabels();
		}).bounds(panelLeft + panelW - 96, cardTop, 76, 18).build());
		generalKeys.add(key);
		generalValues.add(value);
		generalButtons.add(button);
		return button;
	}

	public void refreshFromSync() {
		refreshLabels();
	}

	private void refreshLabels() {
		this.tabSportsBtn.active = this.activeTab != TAB_SPORTS;
		this.tabGeneralBtn.active = this.activeTab != TAB_GENERAL;

		boolean showSports = this.activeTab == TAB_SPORTS;
		this.maxScroll = showSports ? Math.max(0, this.sportRows.size() - this.visibleSportRows) : 0;
		if (this.scrollOffset > this.maxScroll) {
			this.scrollOffset = this.maxScroll;
		}
		this.scrollUpBtn.visible = showSports && this.maxScroll > 0;
		this.scrollDownBtn.visible = showSports && this.maxScroll > 0;
		this.scrollUpBtn.active = this.scrollOffset > 0;
		this.scrollDownBtn.active = this.scrollOffset < this.maxScroll;

		int startY = this.cardTop + 6;
		for (int i = 0; i < this.sportRows.size(); i++) {
			SportRowButton row = this.sportRows.get(i);
			int relIdx = i - this.scrollOffset;
			boolean vis = showSports && relIdx >= 0 && relIdx < this.visibleSportRows;
			row.visible = vis;
			row.rowY = startY + relIdx * SPORT_ROW_H;
			row.openBtn.visible = vis;
			if (vis) {
				row.openBtn.setY(row.rowY + 5);
			}
		}

		serverSettingsBtn.visible = BallSportsServerConfig.canClientViewServerConfig();
		int tabs = serverSettingsBtn.visible ? 3 : 2;
		int tabW = (panelW - 24 - (tabs - 1) * 6) / tabs;
		tabSportsBtn.setWidth(tabW);
		tabGeneralBtn.setWidth(tabW);
		tabGeneralBtn.setX(panelLeft + 18 + tabW);
		serverSettingsBtn.setX(panelLeft + 24 + 2 * tabW);
		serverSettingsBtn.setWidth(tabW);
		generalRowHeight = Math.min(21, (cardBottom - cardTop - 4) / generalButtons.size());
		for (int i = 0; i < generalButtons.size(); i++) {
			Button button = generalButtons.get(i);
			button.visible = !showSports;
			if (!button.visible) continue;
			button.setY(cardTop + 2 + i * generalRowHeight);
			button.setMessage(onOffBadge(generalValues.get(i).getAsBoolean()));
		}
	}

	private static Component onOffBadge(boolean on) {
		return Component.translatable(on ? "hud.ballsports.short.on" : "hud.ballsports.short.off")
				.withStyle(on ? ChatFormatting.GREEN : ChatFormatting.RED);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (this.activeTab == TAB_SPORTS && this.maxScroll > 0) {
			if (verticalAmount < 0) {
				this.scrollOffset = Math.min(this.maxScroll, this.scrollOffset + 1);
				refreshLabels();
				return true;
			}
			if (verticalAmount > 0) {
				this.scrollOffset = Math.max(0, this.scrollOffset - 1);
				refreshLabels();
				return true;
			}
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(this.parent);
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
		super.extractBackground(context, mouseX, mouseY, delta);
		int left = this.panelLeft;
		int top = this.panelTop;

		context.fill(left, top, left + this.panelW, top + this.panelH, 0xEE161922);
		context.outline(left, top, this.panelW, this.panelH, 0xFF4F5A6E);

		context.fill(left + 12, this.cardTop, left + this.panelW - 12, this.cardBottom, 0xCC11151E);
		context.outline(left + 12, this.cardTop, this.panelW - 24, this.cardBottom - this.cardTop, 0xFF394254);

		if (this.activeTab == TAB_SPORTS) {
			for (int i = 0; i < this.sportRows.size(); i++) {
				SportRowButton row = this.sportRows.get(i);
				if (!row.visible) {
					continue;
				}
				boolean hover = mouseX >= left + 16 && mouseX <= left + this.panelW - 16
						&& mouseY >= row.rowY && mouseY <= row.rowY + 30;
				int bg = hover ? 0x552B3548 : 0x331D2432;
				context.fill(left + 16, row.rowY, left + this.panelW - 16, row.rowY + 30, bg);
				context.fill(left + 16, row.rowY, left + 19, row.rowY + 30, row.accentColor);
				context.outline(left + 16, row.rowY, this.panelW - 32, 30, 0x664A5568);
			}
		} else {
			for (Button button : generalButtons) {
				if (!button.visible) continue;
				int ry = button.getY();
				boolean hover = mouseX >= left + 16 && mouseX <= left + this.panelW - 16
						&& mouseY >= ry && mouseY < ry + 18;
				context.fill(left + 16, ry, left + this.panelW - 16, ry + 18, hover ? 0x552B3548 : 0x331D2432);
			}
		}
	}

	private void rowText(GuiGraphicsExtractor context, Component line, int x, int y, int available,
						 int mouseX, int mouseY) {
		int length = font.width(line);
		if (length <= available) {
			context.text(font, line, x, y, 0xFFFFFFFF);
			return;
		}
		// Keep translated descriptions out of the adjacent button, even at high GUI scale.
		String abbreviated = font.plainSubstrByWidth(line.getString(), available - font.width("…") - 2) + "…";
		context.text(font, Component.literal(abbreviated).setStyle(line.getStyle()), x, y, 0xFFFFFFFF);
		if (mouseX >= x && mouseX < x + available && mouseY >= y - 1 && mouseY < y + font.lineHeight + 2) {
			context.setTooltipForNextFrame(font, font.split(line, Math.min(235, width - 38)), mouseX, mouseY);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
		super.extractRenderState(context, mouseX, mouseY, delta);
		int left = this.panelLeft;
		int top = this.panelTop;
		context.text(font, title, left + 13, top + 8, 0xFFFFFFFF);
		String role = minecraft.player == null ? "local" : serverSettingsBtn.visible ? "op" : "player";
		Component badge = Component.translatable("gui.ballsports.settings.role." + role);
		context.text(font, badge, left + panelW - 13 - font.width(badge), top + 8,
				serverSettingsBtn.visible ? 0xFFFFD479 : 0xFF97DCE7);

		if (this.activeTab == TAB_SPORTS) {
			for (int i = 0; i < this.sportRows.size(); i++) {
				SportRowButton row = this.sportRows.get(i);
				if (!row.visible) {
					continue;
				}
				ItemStack icon = row.iconSupplier.get();
				if (icon != null && !icon.isEmpty()) {
					context.item(icon, left + 24, row.rowY + 7);
				}
				int x = left + 44;
				int space = row.openBtn.getX() - x - 5;
				rowText(context, Component.translatable(row.entryButtonKey).withStyle(ChatFormatting.BOLD),
						x, row.rowY + 5, space, mouseX, mouseY);
				rowText(context, Component.translatable(row.summaryKey).withStyle(ChatFormatting.GRAY),
						x, row.rowY + 17, space, mouseX, mouseY);
			}
		} else {
			int noteY = cardTop + 2;
			for (int i = 0; i < generalButtons.size(); i++) {
				Button button = generalButtons.get(i);
				if (!button.visible) continue;
				String key = generalKeys.get(i);
				Component label = Component.translatable("gui.ballsports.settings.label." + key);
				int y = button.getY();
				rowText(context, label, left + 22, y + 5, button.getX() - left - 27, mouseX, mouseY);
				if (mouseX >= left + 22 && mouseX < Math.min(button.getX(), left + 22 + font.width(label))
						&& mouseY >= y && mouseY < y + 18) {
					Component tip = label.copy().withStyle(ChatFormatting.GOLD).append("\n")
							.append(Component.translatable("gui.ballsports.settings.tip." + key).withStyle(ChatFormatting.WHITE));
					context.setTooltipForNextFrame(font, font.split(tip, Math.min(220, width - 38)), mouseX, mouseY);
				}
				noteY = y + generalRowHeight + 2;
			}
			List<FormattedCharSequence> note1 = this.font.split(
					Component.translatable("gui.ballsports.settings.note.general_isolation").withStyle(ChatFormatting.GRAY),
					this.panelW - 38);
			for (int i = 0; i < note1.size(); i++) {
				int ly = noteY + i * 11;
				if (ly + 10 <= this.cardBottom - 2) {
					context.text(this.font, note1.get(i), left + 20, ly, 0xFFFFFFFF);
				}
			}
		}
	}
}
