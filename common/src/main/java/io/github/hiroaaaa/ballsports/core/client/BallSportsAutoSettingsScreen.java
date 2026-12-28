package io.github.hiroaaaa.ballsports.core.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * 自动模式子设置菜单：分别控制自动切手、自动角度、自动 A/D 变线与自动调力度开关。
 */
public class BallSportsAutoSettingsScreen extends Screen {

	private final Screen parent;
	private Button autoHandBtn;
	private Button autoTiltBtn;
	private Button autoSideBtn;
	private Button autoPowerBtn;

	public BallSportsAutoSettingsScreen(Screen parent) {
		super(Component.translatable("gui.ballsports.settings.auto.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		int cx = this.width / 2;
		int y = this.height / 2 - 64;

		this.autoHandBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> {
			BallSportsClientSettings.toggleAutoHandSwitch();
			refreshLabels();
		}).bounds(cx - 115, y, 230, 20).build());

		this.autoTiltBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> {
			BallSportsClientSettings.toggleAutoTilt();
			refreshLabels();
		}).bounds(cx - 115, y + 25, 230, 20).build());

		this.autoSideBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> {
			BallSportsClientSettings.toggleAutoSideStrafe();
			refreshLabels();
		}).bounds(cx - 115, y + 50, 230, 20).build());

		this.autoPowerBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> {
			BallSportsClientSettings.toggleAutoPower();
			refreshLabels();
		}).bounds(cx - 115, y + 75, 230, 20).build());

		this.addRenderableWidget(Button.builder(Component.translatable("gui.ballsports.settings.back"), b -> onClose())
				.bounds(cx - 60, y + 106, 120, 20).build());

		refreshLabels();
	}

	private void refreshLabels() {
		this.autoHandBtn.setMessage(Component.translatable("gui.ballsports.settings.auto.hand",
				stateText(BallSportsClientSettings.isAutoHandSwitch())));
		this.autoTiltBtn.setMessage(Component.translatable("gui.ballsports.settings.auto.tilt",
				stateText(BallSportsClientSettings.isAutoTilt())));
		this.autoSideBtn.setMessage(Component.translatable("gui.ballsports.settings.auto.side",
				stateText(BallSportsClientSettings.isAutoSideStrafe())));
		this.autoPowerBtn.setMessage(Component.translatable("gui.ballsports.settings.auto.power",
				stateText(BallSportsClientSettings.isAutoPower())));
	}

	private static Component stateText(boolean on) {
		return Component.translatable(on ? "hud.ballsports.short.on" : "hud.ballsports.short.off");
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
		int cx = this.width / 2;
		int top = this.height / 2 - 86;
		context.fill(cx - 135, top - 8, cx + 135, top + 162, 0xCC161A22);
		context.outline(cx - 135, top - 8, 270, 170, 0xFF4F5A6E);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
		super.extractRenderState(context, mouseX, mouseY, delta);
		int cx = this.width / 2;
		int top = this.height / 2 - 86;
		context.centeredText(this.font, this.title, cx, top, 0xFFFFFFFF);
	}
}
