package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.card.CardSeatMenu;
import io.github.hiroaaaa.ballsports.card.CardSettingsMenu;
import io.github.hiroaaaa.ballsports.core.client.GameHudFocus;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoice;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeats.UndoReply;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;

/**
 * Interactive seated Chinese Chess screen with accurate 3D board intersection ray-picking
 * (first-person and rotated U-key top-down views), walnut-gold action bar, host seat menu,
 * top turn/timer HUD, and maid subtitle strip.
 */
public final class XiangqiRoundScreen extends Screen {

    private static final int WALNUT_BG = 0xD8201310;
    private static final int GOLD = 0xFFE3B868;
    private static final int GOLD_BORDER = 0xFF9F7A3E;
    private static final int CRIMSON = 0xFFD94A40;
    private static final int IVORY = 0xFFF7EEDB;
    private static final int SUB_BG = 0xD2151C19;

    private final XiangqiTableBlockEntity table;
    private final io.github.hiroaaaa.ballsports.core.util.ForceEndConfirmState stopConfirm =
            new io.github.hiroaaaa.ballsports.core.util.ForceEndConfirmState();
    private final CardSeatMenu seatMenu = new CardSeatMenu();
    private final List<Button> barButtons = new ArrayList<Button>();
    private Button switchButton;
    private int seat = -1;
    private int version = -1;
    private boolean lastPlaying;
    private String seatNotice;
    private long seatNoticeUntil;

    public XiangqiRoundScreen(XiangqiTableBlockEntity table) {
        super(Component.translatable("xiangqi.ballsports.screen.round"));
        this.table = table;
    }

    public static void register() {
        XiangqiSettingsScreen.registerRoster();
        XiangqiTableBlockEntity.openGame = t -> Minecraft.getInstance().gui.setScreen(new XiangqiRoundScreen(t));
        XiangqiTableBlockEntity.openSettings = t -> Minecraft.getInstance().gui.setScreen(new XiangqiSettingsScreen(t));

        BallSportsServices.client().registerS2C(XiangqiTableBlockEntity.SEAT_VIEW, buf -> {
            BlockPos pos = buf.readBlockPos();
            int seatIdx = buf.readUnsignedByte();
            float yaw = buf.readFloat();
            float pitch = buf.readFloat();
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.player != null) {
                    mc.player.setYRot(yaw);
                    mc.player.yRotO = yaw;
                    mc.player.setYHeadRot(yaw);
                    mc.player.setYBodyRot(yaw);
                    mc.player.setXRot(pitch);
                    mc.player.xRotO = pitch;
                    TableTopDownCamera.onSeatSwapped(TableTopDownCamera.KIND_XIANGQI, pos, seatIdx);
                }
            });
        });

        BallSportsServices.client().registerS2C(XiangqiTableBlockEntity.VOICE, buf -> {
            BlockPos pos = buf.readBlockPos();
            int seq = buf.readInt();
            int seatIdx = buf.readUnsignedByte();
            String speaker = buf.readUtf();
            XiangqiVoice voice = XiangqiVoice.byOrdinal(buf.readUnsignedByte());
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.level != null && voice != null
                        && LoadedBlocks.entity(mc.level, pos) instanceof XiangqiTableBlockEntity) {
                    ((XiangqiTableBlockEntity) LoadedBlocks.entity(mc.level, pos))
                            .receiveVoiceSubtitle(seq, seatIdx, speaker, voice, mc.level.getGameTime());
                }
            });
        });

        BallSportsServices.client().registerS2C(XiangqiTableBlockEntity.VFX, buf -> {
            BlockPos pos = buf.readBlockPos();
            XiangqiVfx.Preset preset = XiangqiVfx.Preset.byOrdinal(buf.readUnsignedByte());
            int fromCol = buf.readByte();
            int fromRow = buf.readByte();
            int toCol = buf.readByte();
            int toRow = buf.readByte();
            int checkCol = buf.readByte();
            int checkRow = buf.readByte();
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.level != null && preset != null) {
                    XiangqiVfxPlayer.enqueue(pos, new XiangqiVfx.Event(
                            preset, fromCol, fromRow, toCol, toRow, checkCol, checkRow));
                }
            });
        });
    }

    private static Component txt(String key, Object... args) {
        return Component.translatable("xiangqi.ballsports." + key, args);
    }

    private void sendAction(int action) {
        sendAction(action, 0, 0, 0, 0);
    }

    private void sendAction(int action, int a, int b, int c, int d) {
        BallSportsServices.PLATFORM.sendToServer(XiangqiTableBlockEntity.ACTION, buf -> {
            buf.writeBlockPos(table.getBlockPos());
            buf.writeInt(version);
            buf.writeByte(action);
            buf.writeInt(a);
            buf.writeInt(b);
            buf.writeInt(c);
            buf.writeInt(d);
        });
    }

    private void addBarButton(Component text, boolean active, Runnable action) {
        Button btn = Button.builder(text, b -> action.run())
                .bounds(0, 0, 68, 18)
                .build();
        btn.active = active;
        barButtons.add(btn);
    }

    @Override
    protected void init() {
        version = table.revision();
        lastPlaying = table.playing();
        seat = minecraft != null && minecraft.player != null ? table.seatOf(minecraft.player.getUUID()) : -1;
        if (seat < 0 || !table.playing()) {
            XiangqiClientState.clearSelection();
        } else if (XiangqiClientState.isTableActive(table.getBlockPos())
                && !XiangqiClientState.hasSelectedOwnPiece(table.getBlockPos(), table.board(), seat)) {
            XiangqiClientState.clearSelection();
        }

        UUID localId = minecraft != null && minecraft.player != null ? minecraft.player.getUUID() : null;
        boolean spectatorMgr = table.canManageAsSpectator(localId);
        boolean[] occ = {table.occupant(0) != null, table.occupant(1) != null};
        if (table.playing() || (seat < 0 && !spectatorMgr)) {
            seatMenu.close();
        } else {
            seatMenu.validateSelection(2, occ);
        }

        barButtons.clear();
        switchButton = null;

        if (seat < 0) {
            if (!table.playing()) {
                stopConfirm.reset();
                if (table.seatedHumanCount() == 0) {
                    addBarButton(txt(table.allMaids() ? "btn.start_all_maids" : "btn.start_with_ai"), true, () -> {
                        sendAction(XiangqiTableBlockEntity.ACT_START);
                        onClose();
                    });
                    String swLbl = CardSettingsMenu.triggerLabel(txt("btn.switch_seat").getString(), seatMenu.isOpen());
                    addBarButton(Component.literal(swLbl), true, () -> {
                        seatMenu.toggle(true);
                        rebuildWidgets();
                    });
                    switchButton = barButtons.get(barButtons.size() - 1);
                }
                if (table.occupant(0) == null || table.occupant(1) == null) {
                    addBarButton(txt("btn.join"), true, () -> sendAction(XiangqiTableBlockEntity.ACT_JOIN));
                }
            } else if (spectatorMgr) {
                boolean armed = stopConfirm.isArmed(System.currentTimeMillis());
                addBarButton(txt(armed ? "settings.confirm_stop" : "settings.stop"), true, () -> {
                    if (stopConfirm.press(System.currentTimeMillis())) {
                        sendAction(XiangqiTableBlockEntity.ACT_STOP);
                        onClose();
                    } else {
                        if (minecraft != null && minecraft.player != null) {
                            minecraft.player.sendOverlayMessage(txt("settings.confirm_stop_hint"));
                        }
                        rebuildWidgets();
                    }
                });
            }
            addBarButton(txt("btn.settings"), true, () -> minecraft.gui.setScreen(new XiangqiSettingsScreen(table)));
        } else if (!table.playing()) {
            boolean ready = table.isReady(seat);
            addBarButton(txt(ready ? "btn.unready" : "btn.ready"), true,
                    () -> sendAction(XiangqiTableBlockEntity.ACT_READY));
            boolean canStart = (table.owner(0) == null || table.isReady(0))
                    && (table.owner(1) == null || table.isReady(1));
            boolean host = table.host() == null || table.isHost(minecraft.player.getUUID());
            addBarButton(host ? txt("btn.start") : Component.translatable("message.ballsports.wager.wait_host"), host && canStart, () -> {
                sendAction(XiangqiTableBlockEntity.ACT_START);
                onClose();
            });
            String switchLbl = CardSettingsMenu.triggerLabel(txt("btn.switch_seat").getString(), seatMenu.isOpen());
            addBarButton(Component.literal(switchLbl), true, () -> {
                seatMenu.toggle(true);
                rebuildWidgets();
            });
            switchButton = barButtons.get(barButtons.size() - 1);
            addBarButton(txt("btn.settings"), true, () -> minecraft.gui.setScreen(new XiangqiSettingsScreen(table)));
            addBarButton(txt("btn.leave"), true, () -> {
                sendAction(XiangqiTableBlockEntity.ACT_LEAVE);
                onClose();
            });
        } else {
            boolean waitingForUndo = table.undoOfferMask() == (1 << seat);
            String undoLabel = waitingForUndo ? "btn.undo.waiting" : "btn.undo";
            if (table.aiUndoReply() == UndoReply.ACCEPTED) undoLabel = "btn.undo.accepted";
            if (table.aiUndoReply() == UndoReply.DECLINED) undoLabel = "btn.undo.declined";
            addBarButton(txt(undoLabel), table.canRequestUndo(seat),
                    () -> sendAction(XiangqiTableBlockEntity.ACT_UNDO));
            if (table.undoOfferMask() != 0) {
                // Keep approval away from the request button, even if both players click at once.
                int right = (width + Math.min(430, width - 24)) / 2 - 5;
                addRenderableWidget(Button.builder(txt("btn.chat"), b -> {
                    minecraft.gui.openChatScreen(ChatComponent.ChatMethod.MESSAGE);
                    XiangqiCrosshairController.returnAfterChat(minecraft);
                }).bounds(right - 42, 40, 42, 18).build());
                if (waitingForUndo) {
                    addUndoResponse("withdraw", right - 120, XiangqiTableBlockEntity.ACT_WITHDRAW_UNDO);
                } else {
                    addUndoResponse("accept", right - 194, XiangqiTableBlockEntity.ACT_ACCEPT_UNDO);
                    addUndoResponse("decline", right - 120, XiangqiTableBlockEntity.ACT_DECLINE_UNDO);
                }
            }
            addBarButton(txt("btn.draw"), true, () -> {
                sendAction(XiangqiTableBlockEntity.ACT_DRAW);
                onClose();
            });
            addBarButton(txt("btn.resign"), true, () -> {
                sendAction(XiangqiTableBlockEntity.ACT_RESIGN);
                onClose();
            });
            addBarButton(txt("btn.settings"), true, () -> minecraft.gui.setScreen(new XiangqiSettingsScreen(table)));
            addBarButton(txt("btn.leave"), true, () -> {
                sendAction(XiangqiTableBlockEntity.ACT_LEAVE);
                onClose();
            });
        }

        int n = barButtons.size();
        int btnW = n > 0 ? Math.min(76, Math.max(54, (width - 24) / n - 4)) : 68;
        int totalW = n * btnW + Math.max(0, n - 1) * 4;
        int startX = (width - totalW) / 2;
        int by = height - 24;
        for (int i = 0; i < n; i++) {
            Button b = barButtons.get(i);
            b.setWidth(btnW);
            b.setPosition(startX + i * (btnW + 4), by);
            addRenderableWidget(b);
        }
    }

    private void addUndoResponse(String label, int x, int action) {
        addRenderableWidget(Button.builder(txt("btn.undo." + label), b -> sendAction(action))
                .bounds(x, 40, 70, 18).build());
    }

    @Override
    public void tick() {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        BlockPos p = table.getBlockPos();
        if (table.isRemoved()
                || minecraft.player.distanceToSqr(p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D) > 64.0D) {
            onClose();
            return;
        }
        int curSeat = table.seatOf(minecraft.player.getUUID());
        if (seat >= 0 && (curSeat < 0 || !(minecraft.player.getVehicle() instanceof XiangqiSeatEntity))) {
            onClose();
            return;
        }
        if (stopConfirm.expireIfNeeded(System.currentTimeMillis()) || version != table.revision() || lastPlaying != table.playing()) {
            rebuildWidgets();
        }
    }

    @Override
    public void removed() {
        TableTopDownCamera.screenClosed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int keyCode = event.key(), scanCode = event.scancode(), modifiers = event.modifiers();
        if (TableTopDownCamera.viewKey(minecraft, keyCode, scanCode)) return true;
        if (keyCode == 256 && seatMenu.onEscape()) {
            rebuildWidgets();
            return true;
        }
        if (keyCode == 256 || TableTopDownCamera.isMenuKey(event)) {
            onClose();
            return true;
        }
        if (GameHudFocus.openTableChat(minecraft, event)) {
            if (seat >= 0 && table.undoOfferMask() != 0) {
                minecraft.schedule(() -> XiangqiCrosshairController.returnAfterChat(minecraft));
            }
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
    }

    private CardSettingsMenu.Rect switchTriggerRect() {
        if (switchButton == null) {
            return new CardSettingsMenu.Rect(width / 2 - 36, height - 24, 72, 18);
        }
        return new CardSettingsMenu.Rect(
                switchButton.getX(), switchButton.getY(), switchButton.getWidth(), switchButton.getHeight());
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        double x = event.x(), y = event.y();
        int button = event.button();
        if (button == 0 && TableTopDownCamera.drag(minecraft, dx, dy)) return true;
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        double x = event.x(), y = event.y();
        int button = event.button();
        if (button == 0 && TableTopDownCamera.releaseDrag()) { onClose(); return true; }
        return super.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(x, y, event.buttonInfo()));
    }

    public BlockPos tablePos() { return table.getBlockPos(); }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double amount) {
        if (super.mouseScrolled(x, y, horizontal, amount) || seatMenu.isOpen()) return true;
        return TableTopDownCamera.onTableScroll(minecraft, table.getBlockPos(), TableTopDownCamera.KIND_XIANGQI, amount);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (seatMenu.isOpen() && (seat >= 0 || table.canManageAsSpectator(minecraft.player != null ? minecraft.player.getUUID() : null)) && !table.playing()) {
            UUID local = minecraft.player != null ? minecraft.player.getUUID() : null;
            boolean host = table.isHost(local) || table.canManageAsSpectator(local);
            CardSettingsMenu.Rect trig = switchTriggerRect();
            CardSettingsMenu.Rect panel = seatMenu.panelRect(trig.x, trig.y - 82, width, height, 2, host);
            boolean[] occ = {table.occupant(0) != null, table.occupant(1) != null};
            CardSeatMenu.Action sel = seatMenu.handleClick(
                    mouseX, mouseY, button, panel, trig, 2, seat, host, table.playing(), occ);
            if (sel.outcome == CardSeatMenu.Outcome.MOVE_OR_SWAP) {
                sendAction(XiangqiTableBlockEntity.ACT_SWAP_SEATS, sel.fromSeat, sel.toSeat, 0, 0);
                seatMenu.close();
                rebuildWidgets();
            } else if (sel.outcome == CardSeatMenu.Outcome.REMOVE_SEAT) {
                sendAction(XiangqiTableBlockEntity.ACT_REMOVE_SEAT, sel.fromSeat, 0, 0, 0);
                rebuildWidgets();
            } else if (sel.outcome == CardSeatMenu.Outcome.DENIED_OCCUPIED) {
                seatNotice = Component.translatable("card.ballsports.seat_occupied_denied").getString();
                seatNoticeUntil = System.nanoTime() + 2000000000L;
            } else if (sel.outcome == CardSeatMenu.Outcome.SELECT_SOURCE
                    || sel.outcome == CardSeatMenu.Outcome.CLEAR_SOURCE
                    || sel.outcome == CardSeatMenu.Outcome.CONSUMED_CLOSE) {
                rebuildWidgets();
            }
            return true;
        }

        if (super.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(mouseX, mouseY, event.buttonInfo()), doubleClick)) {
            return true;
        }
        if ((button == 0 || button == 1) && overTable(mouseX, mouseY)) {
            boolean hit = XiangqiCrosshairController.aim(minecraft, table,
                    TableTopDownCamera.cursorRay(minecraft, mouseX, mouseY), 1);
            if (hit && seat >= 0 && table.playing()) {
                XiangqiCrosshairController.playHovered(minecraft, table);
                return true;
            }
            if (button != 0) return false;
            if (TableTopDownCamera.beginDrag(minecraft, table.getBlockPos(), TableTopDownCamera.KIND_XIANGQI, !hit)) return true;
            onClose();
            return true;
        }
        return false;
    }

    private boolean overTable(double x, double y) {
        return y >= (table.undoOfferMask() != 0 ? 59 : 38) && y < height - 28
                && !seatMenu.isOpen() && !getChildAt(x, y).isPresent();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        if (seat >= 0 && table.playing() && overTable(mouseX, mouseY)) {
            XiangqiCrosshairController.aim(minecraft, table, TableTopDownCamera.cursorRay(minecraft, mouseX, mouseY), delta);
        } else {
            XiangqiClientState.setHover(table.getBlockPos(), -1, -1);
        }
        renderTopHudBar(context);
        renderBottomBarBackdrop(context);
        super.extractRenderState(context, mouseX, mouseY, delta);
        renderSwitchSeatDropdown(context, mouseX, mouseY);
    }

    private void renderTopHudBar(GuiGraphicsExtractor context) {
        int barW = Math.min(430, width - 24);
        int bx = (width - barW) / 2;
        int by = 6;
        int bh = 32;

        context.fill(bx, by, bx + barW, by + bh, WALNUT_BG);
        context.outline(bx, by, barW, bh, GOLD_BORDER);

        // Center turn / check / timer / result banner
        XiangqiBoard board = table.board();
        Component topCenter;
        int topCol = GOLD;
        if (!table.playing()) {
            if (board.status() != XiangqiBoard.Status.ONGOING) {
                topCenter = txt("hud.result." + board.status().name().toLowerCase() + "." + board.endReason().key);
                topCol = 0xFFFFE57F;
            } else {
                topCenter = txt("hud.waiting");
            }
        } else if (board.isInCheck(board.turn())) {
            topCenter = txt("hud.check", txt("side." + board.turn().key));
            topCol = 0xFFFF5A4E;
        } else {
            topCenter = txt("hud.turn", txt("side." + board.turn().key));
            topCol = board.turn() == XiangqiSide.RED ? 0xFFFF8878 : 0xFF9AD8EA;
        }
        XiangqiHudOverlay.renderSeats(context, font, table, bx, by + 5, barW, topCenter);
        context.centeredText(font, topCenter, width / 2, by + 5, topCol);

        long now = minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0L;
        int remSec = table.turnRemainingSeconds(now);
        String subCenter = table.playing()
                ? (remSec >= 0 ? txt("hud.timer", remSec).getString() : txt("hud.unlimited").getString())
                : XiangqiHudOverlay.lobbyStatus(minecraft, table);
        if (table.playing() && table.undoOfferMask() != 0 && seat >= 0) {
            context.fill(bx, 39, bx + barW, 59, WALNUT_BG);
            context.outline(bx, 39, barW, 20, GOLD_BORDER);
            context.text(font, txt(table.undoOfferMask() == (1 << seat) ? "hud.undo_waiting" : "hud.undo_pending"),
                    bx + 8, 45, GOLD);
        } else if (table.playing() && table.drawOfferMask() != 0) {
            subCenter = txt("hud.draw_pending").getString();
        }
        context.centeredText(font, XiangqiHudOverlay.fitStatus(font, subCenter, barW), width / 2, by + 18, 0xFFE6D6B8);
    }

    private void renderBottomBarBackdrop(GuiGraphicsExtractor context) {
        if (barButtons.isEmpty()) return;
        int minX = width;
        int maxX = 0;
        for (int i = 0; i < barButtons.size(); i++) {
            Button b = barButtons.get(i);
            minX = Math.min(minX, b.getX());
            maxX = Math.max(maxX, b.getX() + b.getWidth());
        }
        context.fill(minX - 6, height - 28, maxX + 6, height - 3, WALNUT_BG);
        context.outline(minX - 6, height - 28, maxX - minX + 12, 25, GOLD_BORDER);
    }

    private void renderSwitchSeatDropdown(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (!seatMenu.isOpen() || table.playing()) {
            return;
        }
        UUID local = minecraft != null && minecraft.player != null ? minecraft.player.getUUID() : null;
        if (seat < 0 && !table.canManageAsSpectator(local)) {
            return;
        }
        boolean host = table.isHost(local) || table.canManageAsSpectator(local);
        CardSettingsMenu.Rect trig = switchTriggerRect();
        CardSettingsMenu.Rect panel = seatMenu.panelRect(trig.x, trig.y - 82, width, height, 2, host);
        context.fill(panel.x, panel.y, panel.x + panel.w, panel.y + panel.h, 0xEE18110E);
        context.outline(panel.x, panel.y, panel.w, panel.h, GOLD);

        for (int i = 0; i < 2; i++) {
            CardSettingsMenu.Rect row = seatMenu.rowRect(panel, 2, i);
            boolean hov = row.contains(mouseX, mouseY);
            boolean sel = seatMenu.selectedSeat() == i;
            if (sel) context.fill(row.x, row.y, row.x + row.w, row.y + row.h, 0x66E3B868);
            else if (hov) context.fill(row.x, row.y, row.x + row.w, row.y + row.h, 0x33FFFFFF);
            String label = "#" + (i + 1) + " " + XiangqiHudOverlay.formatSeatLabel(font, table, i, row.w - 8);
            context.text(font, font.plainSubstrByWidth(label, row.w - 8),
                    row.x + 4, row.y + 4, IVORY, false);
        }

        if (host) {
            boolean[] occ = {table.occupant(0) != null, table.occupant(1) != null};
            CardSettingsMenu.Rect footer = seatMenu.removeButtonRect(panel, 2, true);
            boolean canRem = seatMenu.canRemove(2, seat, true, table.playing(), occ);
            int bg = canRem ? (footer.contains(mouseX, mouseY) ? 0xCC9E2822 : 0xAA781E1A) : 0x44333333;
            context.fill(footer.x, footer.y, footer.x + footer.w, footer.y + footer.h, bg);
            context.outline(footer.x, footer.y, footer.w, footer.h, canRem ? CRIMSON : 0xFF555555);
            context.centeredText(font,
                    Component.translatable("card.ballsports.seat_remove"),
                    footer.x + footer.w / 2, footer.y + 4, canRem ? IVORY : 0xFF888888);
        }

        if (seatNotice != null && System.nanoTime() < seatNoticeUntil) {
            context.centeredText(font, Component.literal(seatNotice),
                    panel.x + panel.w / 2, panel.y - 12, 0xFFFF8877);
        }
    }
}
