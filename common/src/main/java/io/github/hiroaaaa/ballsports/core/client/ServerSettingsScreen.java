package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.mahjong.client.MahjongGlobalSettingsScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

/** Values are read back from the server. Two operators may edit different rows at once. */
final class ServerSettingsScreen extends Screen {
	private static final String PREFIX = "gui.ballsports.server.";
	private static final int ROW = 24;
	private static final int GAMES = 0, CARDS = 1, ITEMS = 2, RULES = 3;
	private static final String[] TABS = {"games", "cards", "items", "rules"};
	private final Screen parent;
	private final List<Row> rows = new ArrayList<>();
	private final List<Button> buttons = new ArrayList<>();
	private int tab, offset, left, top, panelW, panelH, listY;
	private String filter = "";
	private Button prev, next;

	private static final class Row {
		final Component label;
		final ItemStack icon;
		final String id;
		final Supplier<Component> value;
		final Runnable action;

		Row(Component label, ItemStack icon, String id, Supplier<Component> value, Runnable action) {
			this.label = label;
			this.icon = icon;
			this.id = id;
			this.value = value;
			this.action = action;
		}
	}

	ServerSettingsScreen(Screen parent) {
		super(Component.translatable(PREFIX + "title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		rows.clear();
		buttons.clear();
		if (!BallSportsServerConfig.canClientViewServerConfig()) return;
		panelW = Math.min(390, width - 16);
		panelH = Math.min(278, height - 10);
		left = (width - panelW) / 2;
		top = (height - panelH) / 2;
		int tabW = (panelW - 24 - 4 * (TABS.length - 1)) / TABS.length;
		for (int i = 0; i < TABS.length; i++) {
			final int index = i;
			Button button = addRenderableWidget(Button.builder(Component.translatable(PREFIX + TABS[i]), b -> {
				tab = index;
				offset = 0;
				rebuildWidgets();
			}).bounds(left + 12 + i * (tabW + 4), top + 22, tabW, 18).build());
			button.active = tab != i;
		}
		listY = top + 59;
		if (tab == ITEMS) {
			Component hint = Component.translatable(PREFIX + "search");
			EditBox search = addRenderableWidget(new EditBox(font, left + 14, top + 45, panelW - 28, 18, hint));
			search.setHint(hint);
			search.setMaxLength(64);
			search.setValue(filter);
			search.setResponder(text -> {
				filter = text;
				offset = 0;
				refreshFromSync();
			});
			listY = top + 68;
		}
		int bottom = top + panelH - 25;
		int count = Math.max(1, (bottom - listY - 3) / ROW);
		for (int i = 0; i < count; i++) {
			final int index = i;
			buttons.add(addRenderableWidget(Button.builder(Component.empty(), b -> {
				if (BallSportsServerConfig.canClientViewServerConfig() && offset + index < rows.size() && rows.get(offset + index).action != null)
					rows.get(offset + index).action.run();
			}).bounds(left + panelW - 109, listY + i * ROW + 2, 93, 18).build()));
		}
		prev = addRenderableWidget(Button.builder(Component.literal("▲"), b -> scroll(-buttons.size()))
				.bounds(left + panelW - 54, bottom, 20, 18).build());
		next = addRenderableWidget(Button.builder(Component.literal("▼"), b -> scroll(buttons.size()))
				.bounds(left + panelW - 32, bottom, 20, 18).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.back"), b -> onClose())
				.bounds(left + panelW / 2 - 51, bottom, 102, 18).build());
		refreshFromSync();
	}

	void refreshFromSync() {
		if (!BallSportsServerConfig.canClientViewServerConfig()) {
			onClose();
			return;
		}
		rows.clear();
		if (tab == RULES) {
			for (SportSettingsEntry entry : SportSettingsRegistry.allEntries()) {
				if (entry.matchRules().isEmpty()) continue;
				rule(entry.entryButtonKey, () -> minecraft.gui.setScreen(
						new SportSettingsScreen(this, entry, SportSettingsScreen.TAB_RULES)));
			}
			rule("gui.ballsports.settings.sport_entry.mahjong", () -> minecraft.gui.setScreen(new MahjongGlobalSettingsScreen(this)));
			if (BallSportsServices.hasMaidMod()) {
				rows.add(new Row(Component.translatable(PREFIX + "billiards_maid"), ItemStack.EMPTY, null,
						() -> MaidPingPongDifficulty.byId(BallSportsMatchConfig.getBilliardsMaidDifficulty()).label(),
						() -> ModNetworking.sendGlobalMatchRule(BallSportsMatchConfig.RULE_BILLIARDS_MAID_DIFFICULTY, true, 1)));
				rows.add(new Row(Component.translatable("gui.ballsports.settings.label.disable_maid_gui"), ItemStack.EMPTY, null,
						() -> badge(BallSportsMatchConfig.isDisableMaidGuiDuringMatch()),
						() -> ModNetworking.sendGlobalMatchRule(BallSportsMatchConfig.RULE_DISABLE_MAID_GUI_DURING_MATCH, true, 1)));
			}
		} else {
			Set<String> disabled = tab == ITEMS ? BallSportsServerConfig.disabledItems() : BallSportsServerConfig.disabledGames();
			if (tab != CARDS && disabled.contains("*")) choice("*", Component.translatable(PREFIX + "all_" + TABS[tab]), ItemStack.EMPTY, true);
			if (tab == GAMES) {
				for (String id : BallSportsServerConfig.GAMES)
					choice(id, Component.translatable("sport.ballsports." + id), ItemStack.EMPTY, disabled.contains(id));
			} else if (tab == CARDS) {
				for (String id : BallSportsServerConfig.CARD_GAMES)
					choice(id, Component.translatable("card.ballsports." + id), ItemStack.EMPTY, disabled.contains(id));
			} else {
				String query = filter.trim().toLowerCase(Locale.ROOT);
				List<Identifier> ids = new ArrayList<>();
				for (Identifier id : BuiltInRegistries.ITEM.keySet()) if (BallSportsMod.MOD_ID.equals(id.getNamespace())) ids.add(id);
				Collections.sort(ids);
				for (Identifier id : ids) {
					ItemStack icon = BuiltInRegistries.ITEM.getValue(id).getDefaultInstance();
					Component label = icon.getHoverName();
					if (id.toString().contains(query) || label.getString().toLowerCase(Locale.ROOT).contains(query))
						choice(id.toString(), label, icon, disabled.contains(id.toString()));
				}
			}
		}
		scroll(0);
	}

	private void rule(String key, Runnable action) {
		rows.add(new Row(Component.translatable(key), ItemStack.EMPTY, null,
				() -> Component.translatable(PREFIX + "edit"), action));
	}

	private static Component badge(boolean enabled) {
		return Component.translatable(enabled ? "hud.ballsports.short.on" : "hud.ballsports.short.off")
				.withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED);
	}

	private void choice(String id, Component label, ItemStack icon, boolean disabled) {
		boolean game = tab != ITEMS;
		boolean inherited = !disabled && !(game ? BallSportsServerConfig.isGameEnabled(id) : BallSportsServerConfig.isItemEnabled(id));
		rows.add(new Row(label, icon, id,
				() -> inherited ? Component.translatable(PREFIX + "inherited") : Component.translatable(PREFIX + (disabled ? "off" : "on"))
						.withStyle(disabled ? ChatFormatting.RED : ChatFormatting.GREEN),
				inherited ? null : () -> ModNetworking.sendDisabled(game, id, !disabled)));
	}

	private void scroll(int delta) {
		int max = Math.max(0, rows.size() - buttons.size());
		offset = Math.max(0, Math.min(max, offset + delta));
		prev.visible = next.visible = max > 0;
		prev.active = offset > 0;
		next.active = offset < max;
		for (int i = 0; i < buttons.size(); i++) {
			Button button = buttons.get(i);
			button.visible = offset + i < rows.size();
			if (!button.visible) continue;
			Row row = rows.get(offset + i);
			button.active = row.action != null;
			button.setMessage(row.value.get());
		}
	}

	@Override
	public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
		if (vertical == 0 || rows.size() <= buttons.size()) return super.mouseScrolled(x, y, horizontal, vertical);
		scroll(vertical < 0 ? 1 : -1);
		return true;
	}

	@Override
	public void tick() {
		if (!BallSportsServerConfig.canClientViewServerConfig()) onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractBackground(g, mouseX, mouseY, delta);
		g.fill(left, top, left + panelW, top + panelH, 0xF0161922);
		g.outline(left, top, panelW, panelH, 0xFF596479);
		for (int i = 0; i < buttons.size() && i + offset < rows.size(); i++) {
			int y = listY + i * ROW;
			boolean hover = mouseX >= left + 12 && mouseX < left + panelW - 12 && mouseY >= y && mouseY < y + 22;
			g.fill(left + 12, y, left + panelW - 12, y + 22, hover ? 0xFF323F55 : 0xFF202736);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		if (!BallSportsServerConfig.canClientViewServerConfig()) return;
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(font, title, left + panelW / 2, top + 8, 0xFFFFD479);
		if (tab != ITEMS) g.centeredText(font, Component.translatable(PREFIX + "note." + TABS[tab]), left + panelW / 2, top + 45, 0xFFB7CDDE);
		for (int i = 0; i < buttons.size() && i + offset < rows.size(); i++) {
			Row row = rows.get(offset + i);
			int y = listY + i * ROW;
			int x = left + 19;
			if (!row.icon.isEmpty()) {
				g.item(row.icon, x, y + 3);
				x += 22;
			}
			int room = buttons.get(i).getX() - x - 6;
			Component line = font.width(row.label) <= room ? row.label
					: Component.literal(font.plainSubstrByWidth(row.label.getString(), room - font.width("…")) + "…");
			g.text(font, line, x, y + 7, 0xFFE9F2FF);
			boolean overIcon = !row.icon.isEmpty() && mouseX >= x - 22 && mouseX < x - 6;
			boolean clippedLabel = line != row.label && mouseX >= x && mouseX < x + room;
			if ((overIcon || clippedLabel) && mouseY >= y && mouseY < y + 22) {
				Component tip = row.id == null ? row.label : row.label.copy().append("\n").append(Component.literal(row.id).withStyle(ChatFormatting.GRAY));
				g.setTooltipForNextFrame(font, font.split(tip, Math.min(240, width - 32)), mouseX, mouseY);
			}
		}
		if (rows.isEmpty()) g.centeredText(font, Component.translatable(PREFIX + "empty"), left + panelW / 2, listY + 12, 0xFFB7CDDE);
		if (next.visible) g.text(font, (offset + 1) + "–" + (offset + buttons.size()) + " / " + rows.size(),
				left + 13, top + panelH - 20, 0xFF99B6D1);
	}
}
