package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.client.AirClient;
import io.github.hiroaaaa.ballsports.card.client.EstateScreen;
import io.github.hiroaaaa.ballsports.card.client.RoundScreen;
import io.github.hiroaaaa.ballsports.mahjong.client.MahjongHudOverlay;
import io.github.hiroaaaa.ballsports.mahjong.client.MahjongSkillScreen;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.mixin.HudAccessor;
import io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClient;
import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.ChatVisiblity;

/** Selects what to draw for this frame without changing any saved HUD preferences. */
public final class GameHudFocus {
	private static final String SCREEN_PACKAGE = BallSportsMod.class.getPackage().getName() + ".";

	private GameHudFocus() {}

	public static boolean seated(Player player) {
		Entity seat = player.getVehicle();
		return seat instanceof CardSeatEntity || seat instanceof MahjongSeatEntity || seat instanceof XiangqiSeatEntity;
	}

	public static boolean active(Minecraft mc) {
		if (!BallSportsClientSettings.isFocusHud() || mc.player == null || mc.level == null || mc.gameMode == null
				|| !mc.player.isAlive() || mc.player.isSpectator() || mc.player.isSleeping() || mc.gui.overlay() != null) {
			return false;
		}
		Screen screen = mc.gui.screen();
		if (screen != null && !(screen instanceof ChatScreen)) return screen.getClass().getName().startsWith(SCREEN_PACKAGE);
		if (mc.options.keyPlayerList.isDown()) return false;
		return seated(mc.player) || BallSportsHud.hasSportControls(mc);
	}

	/** Open after the key's character event, so T or / is not inserted into the draft. */
	public static boolean openTableChat(Minecraft mc, KeyEvent event) {
		boolean command = mc.options.keyCommand.matches(event);
		if (!command && !mc.options.keyChat.matches(event)) return false;
		Screen table = mc.gui.screen();
		mc.schedule(() -> {
			if (mc.gui.screen() == table) {
				mc.gui.openChatScreen(command ? ChatComponent.ChatMethod.COMMAND : ChatComponent.ChatMethod.MESSAGE);
			}
		});
		return true;
	}

	private static String translationKey(Component message) {
		return message != null && message.getContents() instanceof TranslatableContents
				? ((TranslatableContents) message.getContents()).getKey() : "";
	}

	// Only expire prompts belonging to the tool being put away. Scores, chat and
	// action bar messages from other mods must survive the same item change.
	static boolean equipmentHint(Component message, boolean cue) {
		String key = translationKey(message);
		if (cue) return key.startsWith("hud.ballsports.billiards.prompt.")
				|| key.equals("hud.ballsports.billiards.action.aim")
				|| key.equals("hud.ballsports.billiards.practice.aim")
				|| key.equals("hud.ballsports.billiards.practice.ready");
		return key.startsWith("hud.ballsports.badminton.") || key.startsWith("hud.ballsports.hand.")
				|| key.startsWith("hud.ballsports.autohand.") || key.equals("message.ballsports.paddle.twiddled")
				|| key.equals("message.ballsports.smash.not_ready");
	}

	public static void clearEquipmentHint(Minecraft mc, boolean cue) {
		HudAccessor hud = (HudAccessor) mc.gui.hud;
		if (hud.ballsports$messageTime() > 0 && equipmentHint(hud.ballsports$message(), cue)) {
			hud.ballsports$messageTime(0);
		}
	}

	static boolean gameMessage(Component message) {
		String key = translationKey(message);
		// Machine prompts have their own lifetime and must not follow the player into another sport.
		return !key.startsWith("message.ballsports.whac.") && !"voice.ballsports.spectator_prefix".equals(key)
				&& (key.contains(".ballsports.") || key.startsWith("volley."));
	}

	/** Reserve whole lines. Vanilla owns wrapping, message visibility, timing and chat history. */
	public static void renderChat(Minecraft mc, GuiGraphicsExtractor graphics, Runnable extractChat) {
		if (mc.gui.screen() instanceof ChatScreen || mc.options.chatVisibility().get() == ChatVisiblity.HIDDEN) return;
		int height = graphics.guiHeight();
		int width = graphics.guiWidth();
		Screen screen = mc.gui.screen();
		int available = width - 8;
		int bottom = BallSportsHud.chatBottom(mc, height);
		int limit = height >= 320 ? 4 : 3;
		int space = height >= 320 ? 52 : 33;
		if (mc.player.getVehicle() instanceof XiangqiSeatEntity
				&& (screen == null || screen instanceof io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiRoundScreen)) {
			XiangqiTableBlockEntity table = XiangqiCrosshairController.seatedTable(mc);
			boolean undo = table != null && table.undoOfferMask() != 0;
			bottom = chessChatBottom(height, undo);
			space = undo && height < 320 ? 19 : bottom - (undo ? 60 : 40);
		} else if (screen instanceof RoundScreen) {
			available = width - Math.min(116, width / 3);
			bottom = Math.min(height / 2 - 10, 110);
			limit = 2;
			space = 19;
		} else if (screen instanceof MahjongSkillScreen) {
			bottom = height - 4;
			limit = 2;
			space = MahjongSkillScreen.CHAT_FOOTER - 4;
		} else if (screen instanceof EstateScreen) {
			// Funding controls extend to y=155 and the property status starts at height-36.
			bottom = height - 40;
			space = Math.min(space, bottom - 158);
		} else if (screen == null && AirClient.seated(mc) != null) {
			// Keep chat between the side panels and the bottom row of board controls.
			bottom = height - 19;
			limit = height >= 320 ? 3 : 2;
			space = height >= 320 ? 29 : 19;
		} else if (screen == null && mc.player.getVehicle() instanceof MahjongSeatEntity) {
			int skillWidth = MahjongHudOverlay.skillChatWidth(mc, width);
			if (skillWidth > 0) {
				available = skillWidth;
				bottom = height - 22;
				limit = height >= 320 ? 3 : 2;
				space = height >= 320 ? 29 : 19;
			}
		}
		float scale = chatScale(available, ChatComponent.getWidth(mc.options.chatWidth().get()));
		int row = (int) (9 * (1.0 + mc.options.chatLineSpacing().get()));
		float chatScale = mc.options.chatScale().get().floatValue();
		float line = row * chatScale * scale;
		int rows = chatRows(limit, space, line);
		int top = bottom - (int) Math.ceil(rows * line);
		graphics.enableScissor(0, top, available + 4, bottom);
		graphics.pose().pushMatrix();
		try {
			// Match the whole-pixel anchor used by vanilla before it scales chat.
			int anchor = (int) ((height - 40) / chatScale);
			graphics.pose().translate(2, bottom - scale * chatScale * anchor);
			graphics.pose().scale(scale, scale);
			extractChat.run();
		} finally {
			graphics.pose().popMatrix();
			graphics.disableScissor();
		}
	}

	// Keep the far rank clear. On short screens the undo controls occupy the upper chat band.
	static int chessChatBottom(int height, boolean undo) {
		return undo && height < 320 ? height - 32 : Math.min(height / 4, 96);
	}

	static int chatRows(int limit, int space, float line) {
		return Math.max(1, Math.min(limit, (int) (space / line)));
	}

	static float chatScale(int available, int chatWidth) {
		return Math.min(1.0F, Math.max(1, available) / (float) (chatWidth + 12));
	}

	public static void renderAction(Minecraft mc, GuiGraphicsExtractor graphics, Component overlay, int ticks) {
		if (WhacAMoleClient.renderPrompt(mc, graphics)) return;
		if (ticks <= 0 || !gameMessage(overlay)) return;
		graphics.nextStratum();
		BallSportsHud.drawHint(graphics, mc, overlay, graphics.guiWidth() / 2,
				BallSportsHud.messageY(mc, graphics.guiHeight()));
	}
}
