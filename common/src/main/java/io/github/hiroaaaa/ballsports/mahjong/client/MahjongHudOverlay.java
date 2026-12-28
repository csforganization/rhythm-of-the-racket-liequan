package io.github.hiroaaaa.ballsports.mahjong.client;

import static io.github.hiroaaaa.ballsports.mahjong.client.MahjongText.label;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongMode;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.*;
import io.github.hiroaaaa.ballsports.core.client.GameHudFocus;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongTile;
import io.github.hiroaaaa.ballsports.mahjong.core.model.TileSuit;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 入座后轻量化 HUD 浮层（深墨绿/黑曜底 + 1px 淡金边线统一风格）：
 * - 顶部单行半透明状态条 + 右侧常驻当前听牌/立直等待牌迷你图标条；
 * - 准心下方精致微提示卡片：展示牌名、操作提示，以及打出该牌后的完整听牌牌对与精确余张。
 */
public final class MahjongHudOverlay {

    private static final int BG_DARK = 0xCC0D1712;
    private static final int BORDER_GOLD = 0xBBDFB958;

    private MahjongHudOverlay() {
    }

    public static void render(GuiGraphicsExtractor ctx, float tickDelta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui.hud.isHidden() || mc.gui.screen() != null) {
            return;
        }
        if (!(mc.player.getVehicle() instanceof MahjongSeatEntity)) {
            return;
        }
        MahjongCrosshairController.refreshHover(mc, tickDelta);
        MahjongSeatEntity seatEnt = (MahjongSeatEntity) mc.player.getVehicle();
        BlockPos tablePos = seatEnt.getTablePos();
        MahjongClientView view = MahjongNetwork.getClientView(tablePos);
        if (view == null || view.getPhase() == GamePhase.SKILL_SELECT) {
            return;
        }

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        Font tr = mc.font;

        int extraHeight = renderTopStatusBar(ctx, tr, view, sw);
        ctx.pose().pushMatrix();
        ctx.pose().translate(0, extraHeight);
        int s = view.getViewerSeat();
        if (hasSkillPanel(view)) {
            MahjongSkill skill = view.skill(s);
            String label = net.minecraft.network.chat.Component.translatable(skill.key()).getString();
            int env = view.environment();
            String info = env % 3 == 0 ? "☀" : env % 3 == 1 ? "☂" : "⚡";
            info += env % 6 >= 3 ? " ☾" + (env / 6) : " ☼";
            switch (skill) {
                case CLEAR_MIRROR:
                    info += "  " + net.minecraft.network.chat.Component.translatable("skill.ballsports.mahjong.shanten", view.shanten()).getString();
                    if (view.recommendation() >= 0) info += " → " + MahjongText.tile(MahjongTile.fromId(view.recommendation()));
                    break;
                case SPIRIT_TALLY:
                case ECHO_STEP: info += "  ×" + view.stacks(); break;
                case ANVIL_REFORGE:
                case RANK_ASCEND:
                case RIVER_EXCHANGE:
                case ORBIT_SHIFT:
                case SEAL_RECLAIM:
                    info += "  " + (view.pending() ? "◎ " : view.skillAvailable() ? "✦ " : "") + view.charges();
                    break;
                case SPIRIT_SAFEGUARD:
                    info += "  " + (view.safeguardActive() ? "◎ " : view.skillAvailable() ? "✦ " : "") + view.charges()
                        + " · " + net.minecraft.network.chat.Component.translatable("skill.ballsports.mahjong.safeguard_warn", view.safeguardWarningsLeft()).getString();
                    break;
                case CELESTIAL_GLIMPSE:
                    info += "  " + (view.glimpseTurnsLeft() > 0 ? "◉" + view.glimpseTurnsLeft() + " " : view.skillAvailable() ? "✦ " : "") + view.charges();
                    break;
                default:
                    if (view.cooldown() > 0) info += " " + net.minecraft.network.chat.Component.translatable("skill.ballsports.mahjong.cooldown", view.cooldown()).getString();
                    else if (skill == MahjongSkill.EMBER_COMEBACK ? view.boost()
                        : skill != MahjongSkill.LUNAR_NOCTURNE || view.getRemainingWallTiles() <= 24) info += " ✦";
            }
            renderPanelBox(ctx, 8, 60, Math.max(tr.width(label), tr.width(info)) + 12, 28, BG_DARK, BORDER_GOLD);
            ctx.text(tr, label, 14, 65, 0xFFFFE588);
            ctx.text(tr, info, 14, 76, 0xFF9AD8B4);
            if (skill == MahjongSkill.SPIRIT_SAFEGUARD && view.dangerMask() != 0L) {
                renderDangerStrip(ctx, tr, view);
            }
            if (skill == MahjongSkill.CELESTIAL_GLIMPSE && view.glimpseTarget() >= 0) {
                renderGlimpsePanel(ctx, tr, view);
            }
        }
        int waitWidth = renderCurrentTenpaiPill(ctx, tr, view, sw);
        renderNoticeToast(ctx, tr, sw, waitWidth);
        ctx.pose().popMatrix();
        renderCrosshairPrompt(ctx, tr, view, sw, sh);
        renderAutoDiscardBadge(ctx, tr, view, sw, sh);
        renderViewToggleHint(ctx, tr, sw, sh);
    }

    private static void renderDangerStrip(GuiGraphicsExtractor ctx, Font tr, MahjongClientView view) {
        String badge = net.minecraft.network.chat.Component.translatable("skill.ballsports.mahjong.danger_badge").getString();
        java.util.List<Integer> tiles = new java.util.ArrayList<Integer>();
        for (int t = 0; t < 34; t++) if (view.isDangerTile(t)) tiles.add(t);
        if (tiles.isEmpty()) return;
        int w = Math.max(40, 14 + tr.width(badge) + tiles.size() * 17);
        int x = 8, y = 92;
        renderPanelBox(ctx, x, y, w, 24, 0xCC2A1214, 0xFFE06A60);
        ctx.text(tr, badge, x + 5, y + 8, 0xFFFF8880);
        int tx = x + 9 + tr.width(badge);
        for (int t : tiles) {
            MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(t), tx, y + 3, 13, 18);
            ctx.text(tr, badge, tx + 3, y - 2, 0xFFFF6860);
            tx += 17;
        }
    }

    private static void renderGlimpsePanel(GuiGraphicsExtractor ctx, Font tr, MahjongClientView view) {
        List<Integer> hand = view.glimpseHandTiles();
        List<Integer> wall = view.glimpseWallTiles();
        String head = net.minecraft.network.chat.Component.translatable("skill.ballsports.mahjong.glimpse_panel",
            view.glimpseTarget() + 1, view.glimpseTurnsLeft()).getString();
        String wallLbl = net.minecraft.network.chat.Component.translatable("skill.ballsports.mahjong.glimpse_wall").getString();
        int rowW = hand.size() * 17 + (wall.isEmpty() ? 0 : tr.width(wallLbl) + 8 + wall.size() * 17);
        int w = Math.max(tr.width(head), rowW) + 12;
        int x = 8, y = 92;
        renderPanelBox(ctx, x, y, w, 34, 0xCC121B28, 0xFF9C86E8);
        ctx.text(tr, head, x + 6, y + 4, 0xFFCDBAFF);
        int tx = x + 6;
        for (int t : hand) {
            MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(t), tx, y + 14, 13, 18);
            tx += 17;
        }
        if (!wall.isEmpty()) {
            tx += 4;
            ctx.text(tr, wallLbl, tx, y + 18, 0xFF9AD8F4);
            tx += tr.width(wallLbl) + 4;
            for (int t : wall) {
                MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(t), tx, y + 14, 13, 18);
                tx += 17;
            }
        }
    }

    private static boolean hasSkillPanel(MahjongClientView view) {
        int seat = view.getViewerSeat();
        return seat >= 0 && view.skill(seat) != null && view.getPhase() != GamePhase.INIT
            && view.getPhase() != GamePhase.SKILL_SELECT;
    }

    /** Skill and danger panels occupy the usual chat rows. Share the space above the menu hint. */
    public static int skillChatWidth(Minecraft mc, int sw) {
        MahjongSeatEntity seat = (MahjongSeatEntity) mc.player.getVehicle();
        MahjongClientView view = MahjongNetwork.getClientView(seat.getTablePos());
        if (view == null || !hasSkillPanel(view)) return 0;
        if (!MahjongCrosshairController.isAutoDiscardControlAvailable(view)) return sw - 8;
        return sw - 16 - Math.min(sw / 2 - 8, mc.font.width(autoDiscardLabel(view)) + 12);
    }

    private static Component autoDiscardLabel(MahjongClientView view) {
        String keyLabel = MahjongCrosshairController.keyMahjongAutoDiscard != null
            ? MahjongCrosshairController.keyMahjongAutoDiscard.getTranslatedKeyMessage().getString()
            : "K";
        return Component.translatable(view.isViewerAutoDiscard() ? "hud.ballsports.mahjong.auto_discard_active_badge"
            : "hud.ballsports.mahjong.auto_discard_badge", keyLabel);
    }

    private static void renderAutoDiscardBadge(GuiGraphicsExtractor ctx, Font tr, MahjongClientView view, int sw, int sh) {
        if (!MahjongCrosshairController.isAutoDiscardControlAvailable(view)) return;
        boolean active = view.isViewerAutoDiscard();
        Component badge = autoDiscardLabel(view);
        int maxWidth = hasSkillPanel(view) && GameHudFocus.active(Minecraft.getInstance()) ? sw / 2 - 8 : sw - 16;
        int bw = Math.min(maxWidth, tr.width(badge) + 12);
        int bx = sw - bw - 8;
        int by = sh - 38;
        int bg = active ? 0xDD3A2610 : BG_DARK;
        int border = active ? 0xFFFFE67A : BORDER_GOLD;
        int textColor = active ? 0xFFFFE588 : 0xFF8BEEC4;
        renderPanelBox(ctx, bx, by, bw, 15, bg, border);
        MahjongText.fit(ctx, tr, badge.getString(), bx + 6, by + 3, bw - 12, textColor, true);
    }

    private static void renderViewToggleHint(GuiGraphicsExtractor ctx, Font tr, int sw, int sh) {
        String hint = TableTopDownCamera.hudToggleHintText().getString()
            + " · " + TableTopDownCamera.hudZoomHintText().getString();
        if (TableTopDownCamera.keyOpenMenu != null && !TableTopDownCamera.keyOpenMenu.isUnbound()) {
            hint = label("menu", TableTopDownCamera.keyOpenMenu.getTranslatedKeyMessage().getString()) + " · " + hint;
        }
        int bw = Math.min(sw - 16, tr.width(hint) + 10);
        int bx = sw - bw - 8;
        int by = sh - 20;
        renderPanelBox(ctx, bx, by, bw, 14, BG_DARK, BORDER_GOLD);
        MahjongText.fit(ctx, tr, hint, bx + 5, by + 3, bw - 10,
            (TableTopDownCamera.isTopDownEnabled() || TableTopDownCamera.isZoomed()) ? 0xFFFFE588 : 0xFFD2E4DC, true);
    }

    private static void renderNoticeToast(GuiGraphicsExtractor ctx, Font tr, int sw, int waitWidth) {
        String msg = MahjongCrosshairController.getActiveNoticeToast();
        if (msg == null || msg.isEmpty()) {
            return;
        }
        int barW = Math.min(sw - 16, 480);
        int x0 = (sw - barW) / 2;
        int y0 = 31;
        int space = barW - waitWidth - 4;
        if (space < Math.min(128, tr.width(msg) + 14)) {
            y0 += 27;
            space = barW;
            x0 += Math.max(0, barW - tr.width(msg) - 14);
        }
        int boxW = Math.min(space, tr.width(msg) + 14);
        renderPanelBox(ctx, x0, y0, boxW, 20, BG_DARK, MahjongCrosshairController.getActiveNoticeToastColor());
        MahjongText.fit(ctx, tr, msg, x0 + 7, y0 + 6, boxW - 14,
            MahjongCrosshairController.getActiveNoticeToastColor(), false);
    }

    private static void renderPanelBox(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int bg, int border) {
        ctx.fill(x, y, x + w, y + h, bg);
        ctx.fill(x, y, x + w, y + 1, border);
        ctx.fill(x, y + h - 1, x + w, y + h, border);
        ctx.fill(x, y, x + 1, y + h, border);
        ctx.fill(x + w - 1, y, x + w, y + h, border);
    }

    private static int renderTopStatusBar(GuiGraphicsExtractor ctx, Font tr, MahjongClientView view, int sw) {
        int barW = Math.min(sw - 16, 480);
        int x0 = (sw - barW) / 2;
        int y0 = 6;

        String ruleLabel = ruleShortName(view.getRuleId());
        if (view.getScoreMultiplierPercent() != 100) {
            ruleLabel = ruleLabel + " ×"
                + io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings
                    .formatScoreMultiplier(view.getScoreMultiplierPercent()).replace("x", "");
        }
        String windText = windShort(view.getPrevalentWind()) + " · " + label("wall", view.getRemainingWallTiles());
        if (view.getDealerRuleOrdinal() == 0) {
            windText = windText + " · " + label("status.dealer_tag");
        }
        if (!view.isAllowTenpaiChange() && !MahjongMode.isRiichi(view.getRuleId())) {
            windText = windText + " · " + label("status.locked_tag");
        }
        if (view.isMuteMaidVoice()) {
            windText = windText + " · " + label("status.mute_tag");
        }
        if (view.getPot() > 0) {
            windText = windText + " · " + label("pot", view.getPot());
        }
        if (view.isWageringMatchActive()) {
            int potTotal = 0;
            List<WageringItemEntry> wp = view.getWageringPotSummary();
            for (int i = 0; i < wp.size(); i++) {
                potTotal += wp.get(i).getCount();
            }
            windText = windText + " · " + label("wager", view.getWageringHandNumber(),
                view.getWageringTargetHands(), potTotal);
        } else if (view.isWageringEnabled()) {
            windText = windText + " · " + label("status.bet_tag");
        }
        if (view.isViewerFolded()) {
            windText = windText + " · " + label("status.fold_tag");
        }
        String[] scores = new String[4];
        int scoreWidth = 3 * 8;
        for (int s = 0; s < 4; s++) {
            String tag = seatWind(s, view) + ":" + view.getScore(s);
            if (view.isRiichi(s)) {
                tag = tag + "*";
            } else if (view.isSeatTenpai(s)) {
                tag = tag + "♪";
            }
            if (view.getLackSuitOrdinal(s) >= 0) {
                tag = tag + "[" + suitChar(view.getLackSuitOrdinal(s)) + "]";
            }
            scores[s] = tag;
            scoreWidth += tr.width(tag);
        }
        List<Integer> dora = view.getDoraIndicators();
        String doraLabel = label("dora");
        int doraWidth = dora.isEmpty() ? 0 : tr.width(doraLabel) + 11 + dora.size() * 15;
        String status = ruleLabel + " " + windText;
        int available = barW - 16;
        int statusWidth = Math.min(tr.width(status), available - doraWidth);
        int extraHeight = statusWidth + doraWidth + 8 + scoreWidth > available ? 13 : 0;
        renderPanelBox(ctx, x0, y0, barW, 22 + extraHeight, BG_DARK, BORDER_GOLD);
        MahjongText.fit(ctx, tr, status, x0 + 8, y0 + 7, statusWidth, 0xFFEFE3A8, false);
        if (!dora.isEmpty()) {
            int curX = x0 + 16 + statusWidth;
            ctx.text(tr, doraLabel, curX, y0 + 7, 0xFF9AD8B4);
            curX += tr.width(doraLabel) + 3;
            for (int d : dora) {
                MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(d), curX, y0 + 2, 13, 18);
                curX += 15;
            }
        }

        // A compact window still needs all four scores, including the local seat.
        ctx.pose().pushMatrix();
        ctx.pose().translate(x0 + barW - 8, y0 + 7 + extraHeight);
        float scale = Math.min(1F, (float) available / scoreWidth);
        ctx.pose().scale(scale, scale);
        int rx = 0;
        for (int s = 3; s >= 0; s--) {
            boolean turn = view.getPhase() != GamePhase.INIT && !view.getAnimState().isAnimatingStart()
                && s == view.getCurrentSeat();
            rx -= tr.width(scores[s]);
            int col = s == view.getViewerSeat()
                ? (turn ? 0xFFFFEA70 : 0xFF7CE8B4)
                : (turn ? 0xFFF8D070 : 0xFFD4DDD8);
            ctx.text(tr, scores[s], rx, 0, col);
            rx -= 8;
        }
        ctx.pose().popMatrix();
        return extraHeight;
    }

    private static int renderCurrentTenpaiPill(GuiGraphicsExtractor ctx, Font tr, MahjongClientView view, int sw) {
        int seat = view.getViewerSeat();
        if (seat < 0 || seat >= 4 || view.getPhase() == GamePhase.INIT || view.getAnimState().isAnimatingStart()) {
            return 0;
        }
        MahjongCrosshairController.TenpaiPreview current = MahjongCrosshairController.computeCurrentTenpai(view, seat);
        if (current == null || current.getWaitTiles().isEmpty()) {
            return 0;
        }
        int barRight = (sw + Math.min(sw - 16, 480)) / 2;
        String label;
        int labelColor;
        if (view.isRiichi(seat)) {
            label = label("status.riichi");
            labelColor = 0xFFFFD868;
        } else if (!view.isAllowTenpaiChange() && view.isTenpaiLocked(seat)) {
            label = label("status.locked");
            labelColor = 0xFFFFD868;
        } else if (MahjongMode.isRiichi(view.getRuleId())) {
            label = label("status.dama");
            labelColor = 0xFF8BEEC4;
        } else if (!view.isAllowTenpaiChange()) {
            label = label("status.ready");
            labelColor = 0xFF8BEEC4;
        } else {
            label = label("status.free");
            labelColor = 0xFF8BEEC4;
        }
        int shown = current.getWaitTiles().size();
        boolean allTsumoOnly = current.areAllWaitsTsumoOnly();
        String tsumoTag = allTsumoOnly
            ? net.minecraft.network.chat.Component.translatable("hud.ballsports.mahjong.tsumo_only_tag").getString()
            : "";
        int extraW = (current.isFuritenRisk() ? tr.width(label("furiten")) + 8 : 0)
            + (tsumoTag.isEmpty() ? 4 : tr.width(tsumoTag) + 8);
        int labelWidth = tr.width(label);
        int boxW = 14 + labelWidth + shown * 22 + extraW;
        float scale = Math.min(1F, (float) Math.min(sw - 16, 480) / boxW);
        ctx.pose().pushMatrix();
        ctx.pose().translate(barRight, 31);
        ctx.pose().scale(scale, scale);
        int x0 = -boxW;
        int y0 = 0;
        renderPanelBox(ctx, x0, y0, boxW, 24, BG_DARK, BORDER_GOLD);

        int cx = x0 + 6;
        ctx.text(tr, label, cx, y0 + 8, labelColor);
        cx += labelWidth + 6;

        for (int i = 0; i < shown; i++) {
            int wt = current.getWaitTiles().get(i);
            int rem = current.getRemainingCounts().get(i);
            boolean waitTsumoOnly = current.isWaitTsumoOnly(i);
            if (waitTsumoOnly) {
                ctx.fill(cx - 1, y0 + 2, cx + 21, y0 + 22, 0x44E68A20);
            }
            MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(wt), cx, y0 + 3, 13, 18);
            int numCol = rem <= 0 ? 0xFFFF6E6E : (waitTsumoOnly ? 0xFFFFC060 : 0xFFE8F4EC);
            ctx.text(tr, String.valueOf(rem), cx + 14, y0 + 8, numCol);
            cx += 22;
        }
        if (!tsumoTag.isEmpty()) {
            ctx.text(tr, tsumoTag, cx + 2, y0 + 8, 0xFFFFB040);
            cx += tr.width(tsumoTag) + 4;
        }
        if (current.isFuritenRisk()) {
            ctx.text(tr, label("furiten"), cx + 2, y0 + 8, 0xFFFF6666);
        }
        ctx.pose().popMatrix();
        return Math.round(boxW * scale);
    }

    private static void renderCrosshairPrompt(GuiGraphicsExtractor ctx, Font tr, MahjongClientView view, int sw, int sh) {
        int cx = sw / 2;
        int cy = sh / 2;

        if (MahjongCrosshairController.isPendingRiichiMode()) {
            String msg = label("hint.riichi");
            int mw = Math.min(sw - 8, tr.width(msg) + 16);
            renderPanelBox(ctx, cx - mw / 2, cy + 16, mw, 18, 0xCC3D1214, 0xFFE07060);
            MahjongText.fit(ctx, tr, msg, cx - mw / 2 + 8, cy + 21, mw - 16, 0xFFFFC860, true);
            return;
        }

        if (view.getPhase() == GamePhase.EXCHANGE
            && MahjongCrosshairController.hasLegalActionType(view, ActionType.EXCHANGE)) {
            int picked = MahjongCrosshairController.getSelectedExchangeSlots().size();
            String exMsg = label("hint.exchange", picked);
            int mw = Math.min(sw - 8, tr.width(exMsg) + 16);
            renderPanelBox(ctx, cx - mw / 2, sh - 54, mw, 18, BG_DARK, BORDER_GOLD);
            MahjongText.fit(ctx, tr, exMsg, cx - mw / 2 + 8, sh - 49, mw - 16, 0xFF9AF0C8, true);
        }

        MahjongTableLayout.RaycastHit hit = MahjongCrosshairController.getCurrentHit();
        if (!hit.isHit()) {
            return;
        }

        if (hit.getKind() == MahjongTableLayout.HitKind.CENTER_CONSOLE) {
            String hint;
            if (view.isWageringWindowActive() && view.needsViewerWager()) {
                int sec = Math.max(0, (view.getWageringCountdownTicks() + 19) / 20);
                hint = label("hint.wager", sec);
            } else if (view.getPhase() == GamePhase.INIT) {
                hint = label("hint.dice");
            } else if (view.getPhase() == GamePhase.AGARI || view.getPhase() == GamePhase.RYUKYOKU) {
                hint = label("hint.next");
            } else if (MahjongCrosshairController.isAutoDiscardControlAvailable(view)) {
                hint = net.minecraft.network.chat.Component.translatable(view.isViewerAutoDiscard()
                    ? "hud.ballsports.mahjong.console_cancel_auto"
                    : "hud.ballsports.mahjong.console_open_auto").getString();
            } else {
                hint = net.minecraft.network.chat.Component.translatable("hud.ballsports.mahjong.console_actions").getString();
            }
            int mw = Math.min(sw - 8, tr.width(hint) + 16);
            renderPanelBox(ctx, cx - mw / 2, cy + 14, mw, 18, BG_DARK, BORDER_GOLD);
            MahjongText.fit(ctx, tr, hint, cx - mw / 2 + 8, cy + 19, mw - 16, 0xFFFFE588, true);
            return;
        }
        if (view.isWageringWindowActive() && view.needsViewerWager()) {
            int sec = Math.max(0, (view.getWageringCountdownTicks() + 19) / 20);
            String wMsg = label("hint.fold", sec);
            int mw = Math.min(sw - 8, tr.width(wMsg) + 16);
            renderPanelBox(ctx, cx - mw / 2, cy + 16, mw, 18, 0xCC3D2810, BORDER_GOLD);
            MahjongText.fit(ctx, tr, wMsg, cx - mw / 2 + 8, cy + 21, mw - 16, 0xFFFFE588, true);
            return;
        }

        int tileId = MahjongCrosshairController.getHoveredTileId();
        if (tileId < 0 || tileId >= MahjongTile.ALL_TILE_KIND_COUNT) {
            return;
        }

        MahjongTile tile = MahjongTile.fromId(tileId);
        int seat = view.getViewerSeat();
        String actionHint = "";
        int hintColor = 0xFFEFECE0;

        if (view.getPhase() == GamePhase.EXCHANGE && MahjongCrosshairController.hasLegalActionType(view, ActionType.EXCHANGE)) {
            actionHint = label("hint.pick");
            hintColor = 0xFF88F2C0;
        } else if ((view.getPhase() == GamePhase.DISCARD || view.getPhase() == GamePhase.DRAW)
            && view.getCurrentSeat() == seat) {
            if (MahjongCrosshairController.isTileLegalFor(view, ActionType.DISCARD, tileId)) {
                actionHint = label("hint.play");
                hintColor = 0xFFFFE588;
            } else if (view.getLackSuitOrdinal(seat) >= 0) {
                actionHint = label("hint.lack");
                hintColor = 0xFFFF7A7A;
            }
        }

        MahjongCrosshairController.TenpaiPreview tp = MahjongCrosshairController.getHoveredTenpaiPreview();
        if (tp == null || tp.getWaitTiles().isEmpty()) {
            String title = MahjongText.tile(tile) + (actionHint.isEmpty() ? "" : " " + actionHint);
            int boxW = Math.min(sw - 8, Math.max(126, tr.width(title) + 34));
            int bx0 = cx - boxW / 2;
            int by0 = cy + 14;
            renderPanelBox(ctx, bx0, by0, boxW, 26, BG_DARK, BORDER_GOLD);
            MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(tileId), bx0 + 6, by0 + 3, 15, 20);
            MahjongText.fit(ctx, tr, title, bx0 + 26, by0 + 9, boxW - 34, hintColor, false);
            return;
        }

        // 打出可听牌时展示精致微卡片：标题 "打出 [牌名] 听牌（共 X 张）" + 横排所有听牌牌面与精确余张
        int totalRem = 0;
        for (int rem : tp.getRemainingCounts()) {
            totalRem += rem;
        }
        String tpTitle = label("hint.discard", MahjongText.tile(tile), totalRem);
        if (tp.isFuritenRisk()) {
            tpTitle = tpTitle + " [" + label("furiten") + "]";
        } else if (tp.areAllWaitsTsumoOnly()) {
            tpTitle = tpTitle + " " + net.minecraft.network.chat.Component.translatable("hud.ballsports.mahjong.tsumo_only_tag").getString();
        }
        int shown = tp.getWaitTiles().size();
        int stride = Math.min(22, (sw - 24) / shown);
        int rowW = shown * stride + 16;
        int boxW = Math.min(sw - 8, Math.max(tr.width(tpTitle) + 36, rowW));
        int bx0 = cx - boxW / 2;
        int by0 = cy + 14;
        boolean hasTsumoOnly = tp.hasAnyTsumoOnlyWait();
        int boxH = hasTsumoOnly ? 67 : 56;
        renderPanelBox(ctx, bx0, by0, boxW, boxH, BG_DARK, tp.isFuritenRisk() ? 0xFFE86A60 : BORDER_GOLD);

        MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(tileId), bx0 + 6, by0 + 3, 14, 19);
        MahjongText.fit(ctx, tr, tpTitle, bx0 + 24, by0 + 7, boxW - 32,
            tp.isFuritenRisk() ? 0xFFFF8878 : 0xFF8BEEC4, false);

        int wx = cx - (shown * stride - stride + 16) / 2;
        int wy = by0 + 24;
        for (int i = 0; i < shown; i++) {
            int wt = tp.getWaitTiles().get(i);
            int rem = tp.getRemainingCounts().get(i);
            boolean waitTsumoOnly = tp.isWaitTsumoOnly(i);
            if (rem == 0) {
                ctx.fill(wx, wy, wx + 16, wy + 22, 0x88303030);
            } else if (waitTsumoOnly) {
                ctx.fill(wx - 1, wy, wx + 17, wy + 22, 0x44E68A20);
            }
            MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(wt), wx + 1, wy + 1, 14, 19);
            String remTxt = label("remaining", rem);
            int rw = tr.width(remTxt);
            int remCol = rem <= 0 ? 0xFFFF6868 : (waitTsumoOnly ? 0xFFFFC060 : 0xFFE8F4EC);
            ctx.text(tr, remTxt, wx + 8 - rw / 2, wy + 22, remCol);
            wx += stride;
        }
        if (hasTsumoOnly) {
            String hint = net.minecraft.network.chat.Component.translatable("hud.ballsports.mahjong.tsumo_only_hint").getString();
            ctx.centeredText(tr, hint, cx, by0 + 55, 0xFFFFB040);
        }
    }

    private static String ruleShortName(String ruleId) {
        if ("spirit_riichi".equals(ruleId)) return net.minecraft.network.chat.Component.translatable("screen.ballsports.mahjong.rule.spirit_riichi").getString();
        if (MahjongMode.isRiichi(ruleId)) return label("riichi");
        if ("guobiao".equals(ruleId)) return label("rule.guobiao");
        if ("hk".equals(ruleId)) return label("rule.hk");
        return label("rule.sichuan");
    }

    private static String windShort(int windId) {
        return label("round." + (windId >= 27 && windId <= 30 ? windId - 27 : 0));
    }

    private static String seatWind(int seat, MahjongClientView view) {
        int windIdx = (view != null && view.getPhase() != GamePhase.INIT)
            ? ((seat - view.getDealerSeat() + 4) & 3)
            : (seat & 3);
        return MahjongText.wind(windIdx);
    }

    private static String suitChar(int ordinal) {
        if (ordinal == TileSuit.WAN.ordinal()) return label("suit.wan");
        if (ordinal == TileSuit.TIAO.ordinal()) return label("suit.tiao");
        if (ordinal == TileSuit.BING.ordinal()) return label("suit.bing");
        return "?";
    }
}
