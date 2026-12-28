package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.core.match.ParticipantNames;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.util.WagerItems;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoiceSubtitle;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

/**
 * Non-blocking free-look HUD overlay for seated Chinese Chess play:
 * top turn/timer/check bar, maid subtitle strip, and compact bottom-right keybind hints.
 */
public final class XiangqiHudOverlay {

    private static final int WALNUT_BG = 0xCC16100E;
    private static final int GOLD = 0xFFE3B868;
    private static final int GOLD_BORDER = 0xBB9F7A3E;
    private static final int SUB_BG = 0xCC121A18;

    private XiangqiHudOverlay() {
    }

    public static void render(GuiGraphicsExtractor ctx, float tickDelta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui.hud.isHidden()
                || (mc.gui.screen() != null && !(mc.gui.screen() instanceof ChatScreen))) {
            return;
        }
        XiangqiTableBlockEntity table = XiangqiCrosshairController.seatedTable(mc);
        if (table == null || (mc.gui.screen() != null && table.undoOfferMask() == 0)) {
            return;
        }
        XiangqiCrosshairController.refreshHover(mc, table, tickDelta);

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        Font tr = mc.font;

        renderTopStatusBar(ctx, tr, mc, table, sw);
        if (mc.gui.screen() != null) return;
        renderVoiceSubtitle(ctx, tr, mc, table, sw, sh, tickDelta);
        renderKeybindHints(ctx, tr, table, sw, sh);
    }

    private static Component txt(String key, Object... args) {
        return Component.translatable("xiangqi.ballsports." + key, args);
    }

    static String lobbyStatus(Minecraft mc, XiangqiTableBlockEntity table) {
        if (!table.rules.isWagering()) return txt("hud.rule_summary", table.rules.maidDifficulty().label()).getString();
        int required = table.rules.getStakeMultiplier();
        String item = "×" + required + " · " + table.stakeItem().getHoverName().getString();
        if (mc.player != null) {
            int seat = table.seatOf(mc.player.getUUID());
            if (table.isReady(seat)) return Component.translatable("card.ballsports.paid").getString() + " " + item;
            if (seat >= 0 && table.stakeItem().getComponentsPatch().isEmpty()) {
                int missing = required - WagerItems.count(mc.player, table.stakeItem());
                if (missing > 0) return txt("hud.missing_stake", missing).getString() + " · " + item;
            }
        }
        return txt("settings.stake_item", item).getString();
    }

    private static void renderTopStatusBar(GuiGraphicsExtractor ctx, Font tr, Minecraft mc,
                                           XiangqiTableBlockEntity table, int sw) {
        int barW = Math.min(430, sw - 16);
        int bx = (sw - barW) / 2;
        int by = 6;
        int bh = 30;
        ctx.fill(bx, by, bx + barW, by + bh, WALNUT_BG);
        ctx.outline(bx, by, barW, bh, GOLD_BORDER);

        XiangqiBoard board = table.board();
        Component centerTitle;
        int centerCol = GOLD;
        if (!table.playing()) {
            if (board.status() != XiangqiBoard.Status.ONGOING) {
                centerTitle = txt("hud.result." + board.status().name().toLowerCase() + "." + board.endReason().key);
                centerCol = 0xFFFFE57F;
            } else {
                centerTitle = txt("hud.waiting");
            }
        } else if (board.isInCheck(board.turn())) {
            centerTitle = txt("hud.check", txt("side." + board.turn().key));
            centerCol = 0xFFFF5A4E;
        } else {
            centerTitle = txt("hud.turn", txt("side." + board.turn().key));
            centerCol = board.turn() == XiangqiSide.RED ? 0xFFFF8878 : 0xFF9AD8EA;
        }
        renderSeats(ctx, tr, table, bx, by + 4, barW, centerTitle);
        ctx.centeredText(tr, centerTitle, sw / 2, by + 4, centerCol);

        long now = mc.level != null ? mc.level.getGameTime() : 0L;
        int remSec = table.turnRemainingSeconds(now);
        String subCenter = table.playing()
                ? (remSec >= 0 ? txt("hud.timer", remSec).getString() : txt("hud.unlimited").getString())
                : lobbyStatus(mc, table);
        if (table.playing() && table.undoOfferMask() != 0) {
            int seat = table.seatOf(mc.player.getUUID());
            String label = txt(seat >= 0 && table.undoOfferMask() == (1 << seat)
                    ? "hud.undo_waiting" : "hud.undo_pending").getString();
            if (mc.gui.screen() == null) {
                String menu = TableTopDownCamera.keyOpenMenu == null ? "M"
                        : TableTopDownCamera.keyOpenMenu.getTranslatedKeyMessage().getString();
                label += "  " + txt("hud.hint_menu", menu).getString();
            }
            label = tr.plainSubstrByWidth(label, barW - 16);
            int half = tr.width(label) / 2 + 8;
            ctx.fill(sw / 2 - half, 37, sw / 2 + half, 53, WALNUT_BG);
            ctx.centeredText(tr, label, sw / 2, 41, GOLD);
        } else if (table.playing() && table.drawOfferMask() != 0) {
            subCenter = txt("hud.draw_pending").getString();
        }
        ctx.centeredText(tr, fitStatus(tr, subCenter, barW), sw / 2, by + 17, 0xFFE6D6B8);
    }

    static String fitStatus(Font font, String status, int width) {
        int side = font.width(txt("hud.captured", 16)) + 12;
        return font.plainSubstrByWidth(status, Math.max(0, width - 2 * side));
    }

    static void renderSeats(GuiGraphicsExtractor ctx, Font tr, XiangqiTableBlockEntity table,
                            int x, int y, int width, Component title) {
        int space = Math.max(0, (width - tr.width(title)) / 2 - 12);
        String red = formatSeatLabel(tr, table, 0, space);
        String black = formatSeatLabel(tr, table, 1, space);
        int right = x + width - 8;
        ctx.text(tr, Component.literal(red).withStyle(ChatFormatting.RED), x + 8, y, 0xFFFF7A70);
        ctx.text(tr, Component.literal(black).withStyle(ChatFormatting.AQUA), right - tr.width(black), y, 0xFF9ED0DE);
        String redCap = txt("hud.captured", table.capturedPieceCount(XiangqiSide.BLACK)).getString();
        String blackCap = txt("hud.captured", table.capturedPieceCount(XiangqiSide.RED)).getString();
        ctx.text(tr, redCap, x + 8, y + 13, 0xFFD9C7A3, false);
        ctx.text(tr, blackCap, right - tr.width(blackCap), y + 13, 0xFFD9C7A3, false);
    }

    static String formatSeatLabel(Font tr, XiangqiTableBlockEntity table, int seat, int space) {
        String side = txt("side.short." + (seat == 0 ? "red" : "black")).getString() + " ";
        if (table.occupant(seat) == null && !table.isVirtualAiSeat(seat)) {
            return tr.plainSubstrByWidth(side + txt("seat.vacant").getString(), space);
        }
        UUID owner = table.owner(seat);
        String tag = table.isMaidSeat(seat) ? " [" + txt("seat.maid").getString() + "]"
                : owner != null && table.isHost(owner) ? " [" + txt("seat.host").getString() + "]" : "";
        String ready = !table.playing() && owner != null && table.isReady(seat) ? " ✔" : "";
        int budget = space - tr.width(side) - tr.width(ready);
        if (budget - tr.width(tag) < 24) tag = "";
        String name = tr.plainSubstrByWidth(table.seatDisplayName(seat), Math.max(0, budget - tr.width(tag)));
        return tr.plainSubstrByWidth(side + name + tag + ready, space);
    }

    private static void renderVoiceSubtitle(GuiGraphicsExtractor ctx, Font tr, Minecraft mc,
                                            XiangqiTableBlockEntity table, int sw, int sh, float delta) {
        if (mc.level == null || !table.rules.isVoices()) {
            return;
        }
        XiangqiVoiceSubtitle sub = table.voiceSubtitle();
        float alpha = sub.alpha(mc.level.getGameTime(), delta);
        if (alpha <= 0.02F || sub.voice() == null) {
            return;
        }
        String speakerName = sub.speaker().isEmpty() ? txt("seat.maid").getString() : ParticipantNames.display(sub.speaker());
        Component full = Component.translatable("voice.ballsports.subtitle_format",
                Component.literal(speakerName).withStyle(ChatFormatting.GOLD),
                Component.translatable(sub.voice().translationKey()).withStyle(ChatFormatting.WHITE))
                .withStyle(ChatFormatting.GOLD);

        int boxW = Math.min(300, sw - 48);
        List<FormattedCharSequence> wrapped = tr.split(full, boxW - 16);
        if (wrapped.isEmpty()) {
            return;
        }
        int lineCount = Math.min(2, wrapped.size());
        int boxH = 10 + lineCount * 11;
        int bx = (sw - boxW) / 2;
        int by = sh - 46 - boxH;

        int aBg = ((int) (alpha * 0xCC) & 0xFF) << 24;
        int aBorder = ((int) (alpha * 0xFF) & 0xFF) << 24;
        int aText = ((int) (alpha * 0xFF) & 0xFF) << 24;

        ctx.fill(bx, by, bx + boxW, by + boxH, aBg | (SUB_BG & 0x00FFFFFF));
        ctx.outline(bx, by, boxW, boxH, aBorder | (GOLD_BORDER & 0x00FFFFFF));
        for (int i = 0; i < lineCount; i++) {
            ctx.centeredText(tr, wrapped.get(i), sw / 2, by + 5 + i * 11, aText | 0x00FFFFFF);
        }
    }

    private static void renderKeybindHints(GuiGraphicsExtractor ctx, Font tr, XiangqiTableBlockEntity table, int sw, int sh) {
        String menuKey = TableTopDownCamera.keyOpenMenu != null
                ? TableTopDownCamera.keyOpenMenu.getTranslatedKeyMessage().getString()
                : "M";
        String firstHint = table.playing()
                ? txt("hud.hint_play").getString()
                : txt("hud.hint_lobby", menuKey).getString();
        String viewHint = TableTopDownCamera.hudToggleHintText().getString();
        String menuHint = table.playing() ? ("  " + txt("hud.hint_menu", menuKey).getString()) : "";
        String leaveHint = "  " + txt("hud.hint_leave").getString();
        String line = firstHint + menuHint + "  " + viewHint + leaveHint;

        int hw = tr.width(line) + 12;
        int hx = sw - hw - 8;
        int hy = sh - 20;
        ctx.fill(hx, hy, hx + hw, hy + 14, WALNUT_BG);
        ctx.outline(hx, hy, hw, 14, GOLD_BORDER);
        ctx.text(tr, line, hx + 6, hy + 3,
                TableTopDownCamera.isTopDownEnabled() ? 0xFFFFE588 : 0xFFE8D8B8, false);
    }
}
