package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.AbstractMaidContainerGui;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongCompat;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongConfigContainer;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongData;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDrillMode;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongExtension;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * 女仆乒乓球模式的任务配置界面：点击难度按钮即时同步给女仆。
 */
public class MaidPingPongConfigGui extends AbstractMaidContainerGui<MaidPingPongConfigContainer> {

	private static final Identifier BG = Identifier.fromNamespaceAndPath(TouhouLittleMaid.MOD_ID, "textures/gui/default_task_config.png");

	private MaidPingPongDifficulty currentDifficulty;
	private MaidPingPongDrillMode currentDrillMode;
	private Button drillBtn;
	private Button inheritBtn;
	private boolean inherited;
	private boolean business;
	private final List<Button> diffButtons = new ArrayList<Button>();

	public MaidPingPongConfigGui(MaidPingPongConfigContainer container, Inventory inv, Component title) {
		super(container, inv, title);
		MaidPingPongData data = this.getMaid().getAttachedOrElse(MaidPingPongExtension.PINGPONG_DATA, MaidPingPongData.DEFAULT);
		this.currentDifficulty = data.difficulty();
		this.business = data.business();
		this.inherited = !data.isDifficultyConfigured();
		this.currentDrillMode = data.drillMode();
	}

	@Override
	protected void initAdditionWidgets() {
		this.diffButtons.clear();
		int startLeft = this.leftPos + 92;
		int row1Y = this.topPos + 49;
		int row2Y = this.topPos + 70;
		MaidPingPongDifficulty[] all = MaidPingPongDifficulty.values();
		for (int i = 0; i < all.length; i++) {
			final MaidPingPongDifficulty diff = all[i];
			int bx = startLeft + (i % 3) * 52;
			int by = i < 3 ? row1Y : row2Y;
			Component label = diff == MaidPingPongDifficulty.GODLIKE
					? diff.label().copy().withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD)
					: diff.label();
			Button btn = Button.builder(label, b -> this.selectDifficulty(diff))
					.bounds(bx, by, 49, 18)
					.build();
			btn.active = this.inherited || diff != this.currentDifficulty;
			this.diffButtons.add(btn);
			this.addRenderableWidget(btn);
		}
		this.inheritBtn = this.addRenderableWidget(Button.builder(
				Component.translatable("gui.ballsports.maid.difficulty.inherit"), b -> this.selectDifficulty(null))
				.bounds(startLeft + 104, row2Y, 49, 18).build());
		this.inheritBtn.active = !this.inherited;
		this.addRenderableWidget(Button.builder(businessLabel(), button -> {
			this.business = !this.business;
			button.setMessage(businessLabel());
			this.syncConfig();
		}).bounds(startLeft, this.topPos + 118, 154, 18).build());
		this.drillBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> {
			this.currentDrillMode = this.currentDrillMode.next();
			this.syncConfig();
			this.refreshDrillLabel();
		}).bounds(startLeft, this.topPos + 140, 104, 18).build());
		this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.maid.speed.button"), b -> {
			if (this.minecraft != null) {
				io.github.hiroaaaa.ballsports.core.client.SportSettingsEntry entry =
						io.github.hiroaaaa.ballsports.core.client.SportSettingsRegistry.bySport(io.github.hiroaaaa.ballsports.core.match.SportType.PINGPONG);
				if (entry != null) {
					this.minecraft.gui.setScreen(new io.github.hiroaaaa.ballsports.core.client.SportSettingsScreen(
							this, entry, io.github.hiroaaaa.ballsports.core.client.SportSettingsScreen.TAB_RULES));
				}
			}
		}).bounds(startLeft + 108, this.topPos + 140, 46, 18).build());
		this.refreshDrillLabel();
	}

	private Component businessLabel() {
		return Component.translatable("gui.ballsports.maid.business." + (this.business ? "on" : "off"));
	}

	private void selectDifficulty(MaidPingPongDifficulty difficulty) {
		this.inherited = difficulty == null;
		this.inheritBtn.active = !this.inherited;
		this.currentDifficulty = this.inherited ? MaidPingPongDifficulty.NORMAL : difficulty;
		this.syncConfig();
		MaidPingPongDifficulty[] all = MaidPingPongDifficulty.values();
		for (int i = 0; i < all.length && i < this.diffButtons.size(); i++) {
			this.diffButtons.get(i).active = this.inherited || all[i] != this.currentDifficulty;
		}
	}

	private void syncConfig() {
		if (this.maid != null) {
			MaidPingPongCompat.sendConfig(this.maid.getId(), this.menu.containerId, this.inherited ? null : this.currentDifficulty, this.currentDrillMode, this.business);
		}
	}

	private void refreshDrillLabel() {
		if (this.drillBtn != null) {
			Component full = Component.translatable("gui.ballsports.maid.drill.button",
					this.currentDrillMode.label().copy().withStyle(ChatFormatting.DARK_AQUA));
			Component caption = this.font.width(full) <= this.drillBtn.getWidth() - 8 ? full
					: Component.translatable("gui.ballsports.maid.drill.short." + this.currentDrillMode.key);
			this.drillBtn.setMessage(caption);
			this.drillBtn.setTooltip(Tooltip.create(full));
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
		super.extractBackground(context, mouseX, mouseY, delta);
		int x = this.leftPos + 80;
		int y = this.topPos + 28;
		com.github.tartaricacid.touhoulittlemaid.util.GuiTools.guiBlit(context, BG, x, y, 0, 0, 176, 137);
		// Keep the native bevel. The default illustration overlaps the two live difficulty readouts.
		context.fill(x + 4, y + 4, x + 172, y + 133, 0xFFC6C6C6);
		context.fill(x + 12, y + 16, x + 166, y + 17, 0xFF999999);
		context.fill(x + 12, y + 17, x + 166, y + 18, 0xFFEEEEEE);
	}

	@Override
	protected void renderAddition(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
		Component titleText = Component.translatable("gui.ballsports.maid.difficulty.title");
		context.text(this.font, titleText, this.leftPos + 92, this.topPos + 36, 0xFF3F3F3F, false);

		ChatFormatting activeColor = this.currentDifficulty == MaidPingPongDifficulty.GODLIKE
				? ChatFormatting.DARK_RED
				: ChatFormatting.DARK_PURPLE;
		Component activeLine = Component.translatable("gui.ballsports.maid.difficulty.current",
				this.currentDifficulty.label().copy().withStyle(activeColor, ChatFormatting.BOLD));
		context.text(this.font, activeLine, this.leftPos + 92, this.topPos + 93, 0xFF222222, false);
		String source = this.menu.hasTableOverride() ? "table" : this.inherited ? "global" : "personal";
		Component billiards = Component.translatable("gui.ballsports.maid.difficulty.billiards." + source,
				this.menu.effectiveBilliardsDifficulty().label().copy().withStyle(ChatFormatting.DARK_AQUA));
		context.text(this.font, billiards, this.leftPos + 92, this.topPos + 105, 0xFF222222, false);
		if (mouseX >= this.leftPos + 92 && mouseX < this.leftPos + 246 && mouseY >= this.topPos + 93 && mouseY < this.topPos + 104) {
			context.setTooltipForNextFrame(this.font, this.font.split(this.currentDifficulty.description(), 152),
					mouseX, mouseY);
		}
	}
}
