package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;

/**
 * Lightweight two-option overlay allowing the incoming player after a Snooker
 * "Foul and a Miss" to play from the current table or restore the pre-shot snapshot.
 */
public class SnookerMissDecisionScreen extends Screen {
	private final BlockPos tablePos;
	private final int expectedShotSequence;
	private final int penaltyPoints;

	public SnookerMissDecisionScreen(BlockPos tablePos, int expectedShotSequence, int penaltyPoints) {
		super(Component.translatable("gui.ballsports.billiards.miss.title"));
		this.tablePos = tablePos;
		this.expectedShotSequence = expectedShotSequence;
		this.penaltyPoints = penaltyPoints;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
		// Keep the 3D snooker table completely visible behind the decision bar.
	}

	@Override
	protected void init() {
		int cx = this.width / 2;
		int y = Math.max(54, this.height - 104);
		addRenderableWidget(Button.builder(
				Component.translatable("gui.ballsports.billiards.miss.replay"),
				btn -> sendAndClose(true))
				.bounds(cx - 144, y + 26, 138, 22)
				.build());
		addRenderableWidget(Button.builder(
				Component.translatable("gui.ballsports.billiards.miss.play"),
				btn -> sendAndClose(false))
				.bounds(cx + 6, y + 26, 138, 22)
				.build());
	}

	private void sendAndClose(boolean replay) {
		BilliardsNetwork.sendSnookerMissDecision(this.tablePos, replay, this.expectedShotSequence);
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(null);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.minecraft == null || this.minecraft.level == null || this.minecraft.player == null) {
			return;
		}
		if (!(LoadedBlocks.entity(this.minecraft.level, this.tablePos) instanceof BilliardsTableBlockEntity)) {
			this.minecraft.gui.setScreen(null);
			return;
		}
		BilliardsTableBlockEntity table = (BilliardsTableBlockEntity) LoadedBlocks.entity(this.minecraft.level, this.tablePos);
		if (!table.getMatchEngine().isSnookerMissDecisionPending()
				|| table.getShotSequence() != this.expectedShotSequence
				|| !table.canHumanPlay(this.minecraft.player.getUUID())) {
			this.minecraft.gui.setScreen(null);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
		int cx = this.width / 2;
		int y = Math.max(54, this.height - 104);
		int boxW = 308;
		context.fill(cx - boxW / 2, y, cx + boxW / 2, y + 58, 0xCC111924);
		context.outline(cx - boxW / 2, y, boxW, 58, 0xFFE0B85A);
		context.centeredText(
				this.font,
				Component.translatable("gui.ballsports.billiards.miss.title", this.penaltyPoints).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
				cx, y + 8, 0xFFFFFFFF);
		super.extractRenderState(context, mouseX, mouseY, delta);
	}
}
