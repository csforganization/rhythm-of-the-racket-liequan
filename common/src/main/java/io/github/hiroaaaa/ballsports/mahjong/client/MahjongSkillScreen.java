package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.card.SeatExitGuard;
import io.github.hiroaaaa.ballsports.core.client.GameHudFocus;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkillState;
import io.github.hiroaaaa.ballsports.mahjong.network.C2SMahjongActionPacket;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import org.lwjgl.glfw.GLFW;

import java.util.List;

public final class MahjongSkillScreen extends Screen {
    public static final int CHAT_FOOTER = 23;
    private static final String KEY = "skill.ballsports.mahjong.";
    private static final String BUTTON = "button.ballsports.mahjong.";
    private static final MahjongSkill[] OPTIONS = MahjongSkill.values();
    private static final int ROWS = (OPTIONS.length + 2) / 3;
    private static final int GRID_TOP = 63, GRID_BOTTOM = GRID_TOP + ROWS * 20;
    private static final int W = 456, H = GRID_BOTTOM + 113, GOLD = 0xFFFFDA88, MINT = 0xFF96EDBE, WHITE = 0xFFF2F5EA;
    private final SeatExitGuard exit = new SeatExitGuard();
    private final io.github.hiroaaaa.ballsports.core.util.ForceEndConfirmState forceEndConfirm =
            new io.github.hiroaaaa.ballsports.core.util.ForceEndConfirmState();
    private final BlockPos pos;
    private float scale;
    private int left, top;

    MahjongSkillScreen(BlockPos pos) {
        super(Component.translatable(KEY + "select_title"));
        this.pos = pos;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean shouldCloseOnEsc() { return false; }

    private boolean sneakDown() {
        InputConstants.Key key = InputConstants.getKey(minecraft.options.keyShift.saveString());
        return net.minecraft.client.Minecraft.getInstance().hasShiftDown() || (key.getType() == InputConstants.Type.KEYSYM && key.getValue() >= 0
                && InputConstants.isKeyDown(minecraft.getWindow(), key.getValue()));
    }

    @Override protected void init() {
        exit.opened(sneakDown());
        int panelHeight = height - (GameHudFocus.active(minecraft) ? CHAT_FOOTER : 0);
        scale = Math.min(1F, Math.min((width - 6F) / W, (panelHeight - 6F) / H));
        left = (int) ((width - W * scale) / 2);
        top = (int) ((panelHeight - H * scale) / 2);
    }

    @Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        // The normal screen blur would also blur the chat below the skill selector.
        if (!GameHudFocus.active(minecraft)) super.extractBackground(g, mx, my, delta);
    }

    private MahjongClientView current() {
        MahjongClientView v = MahjongNetwork.getClientView(pos);
        if (v == null || v.getPhase() != GamePhase.SKILL_SELECT || v.getViewerSeat() < 0
                || minecraft.player == null || !(minecraft.player.getVehicle() instanceof MahjongSeatEntity)) return null;
        MahjongSeatEntity seat = (MahjongSeatEntity) minecraft.player.getVehicle();
        return pos.equals(seat.getTablePos()) && seat.getSeatIndex() == v.getViewerSeat() ? v : null;
    }

    @Override public void tick() {
        exit.observeRelease(sneakDown());
        forceEndConfirm.expireIfNeeded(System.currentTimeMillis());
        if (current() == null) onClose();
    }

    @Override public boolean keyReleased(net.minecraft.client.input.KeyEvent event) {
     int key = event.key(), scan = event.scancode(), mods = event.modifiers();
        exit.observeRelease(sneakDown());
        return super.keyReleased(event);
    }

    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
     int key = event.key(), scan = event.scancode(), mods = event.modifiers();
        if (key == GLFW.GLFW_KEY_LEFT_SHIFT || key == GLFW.GLFW_KEY_RIGHT_SHIFT
                || minecraft.options.keyShift.matches(event)) {
            if (exit.press(current() != null, false)) MahjongNetwork.sendToServer(C2SMahjongActionPacket.leave(pos));
            return true;
        }
        if (GameHudFocus.openTableChat(minecraft, event)) return true;
        return super.keyPressed(event);
    }

    // Both pointer events and paint use the same scaled panel coordinates.
    private int hit(double mx, double my) {
        int x = (int) ((mx - left) / scale) - 12, y = (int) ((my - top) / scale);
        if (x < 0 || x >= 432 || x % 144 >= 140) return -1;
        if (y >= H - 30 && y < H - 12) return OPTIONS.length + x / 144;
        if (y < GRID_TOP || y >= GRID_BOTTOM || (y - GRID_TOP) % 20 >= 18) return -1;
        int index = (y - GRID_TOP) / 20 * 3 + x / 144;
        return index < OPTIONS.length ? index : -1;
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
     double x = event.x(), y = event.y();
     int button = event.button();
        MahjongClientView v = current();
        int i = hit(x, y);
        if (button != 0 || v == null || i < 0) return false;
        int s = v.getViewerSeat();
        if (i < OPTIONS.length) {
            if (!v.ready(s)) MahjongNetwork.sendToServer(C2SMahjongActionPacket.selectSkill(pos, s, i));
        } else if (i == OPTIONS.length) {
            MahjongNetwork.sendToServer(C2SMahjongActionPacket.leave(pos));
        } else if (i == OPTIONS.length + 1) {
            if (!v.selectionHost()) return false;
            if (forceEndConfirm.press(System.currentTimeMillis())) {
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.forceEndRound(pos));
            } else if (minecraft != null && minecraft.player != null) {
                minecraft.player.sendOverlayMessage(Component.translatable(BUTTON + "force_end_confirm_hint"));
            }
        } else if (v.selected(s)) {
            MahjongNetwork.sendToServer(C2SMahjongActionPacket.selectSkill(pos, s,
                    v.ready(s) ? MahjongSkillState.UNREADY : MahjongSkillState.READY));
        }
        return true;
    }

    private void label(GuiGraphicsExtractor g, Component text, int x, int y, int width, int color) {
        float fit = Math.min(1F, (float) width / Math.max(1, font.width(text)));
        g.pose().pushMatrix();
        g.pose().translate(x + width / 2F, y);
        g.pose().scale(fit, fit);
        g.centeredText(font, text, 0, 0, color);
        g.pose().popMatrix();
    }

    private void button(GuiGraphicsExtractor g, int x, int y, Component text, boolean hover, boolean active, int color) {
        g.fill(x, y, x + 140, y + 18, active ? color : hover ? GOLD : 0xFF486658);
        g.fill(x + 1, y + 1, x + 139, y + 17, hover ? 0xFF365747 : active ? 0xFF235642 : 0xFF182F29);
        label(g, text, x + 3, y + 5, 134, color);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        MahjongClientView v = current();
        if (v == null) return;
        int s = v.getViewerSeat(), hover = hit(mx, my);
        int chosen = v.selected(s) ? v.skill(s).ordinal() : -1;
        int ticks = v.selectionTicks();
        g.pose().pushMatrix();
        g.pose().translate(left, top);
        g.pose().scale(scale, scale);
        g.fill(0, 0, W, H, 0xFFD6B574);
        g.fill(1, 1, W - 1, H - 1, 0xFC0C201D);
        label(g, title, 12, 9, 204, GOLD);
        label(g, Component.translatable(KEY + "seconds", (ticks + 19) / 20), 312, 9, 128, ticks <= 100 ? 0xFFFF937D : WHITE);
        g.fill(12, 23, 440, 26, 0xFF364A43);
        g.fill(12, 23, 12 + 428 * ticks / MahjongSkillState.SELECT_TICKS, 26, MINT);
        for (int i = 0; i < 4; i++) {
            int x = 12 + 108 * i;
            g.fill(x, 30, x + 104, 58, i == s ? 0xFF314339 : 0xFF142C25);
            label(g, Component.literal((i + 1) + " · " + v.getSeatName(i)), x + 3, 34, 98, i == s ? GOLD : WHITE);
            label(g, Component.translatable(KEY + (v.ready(i) ? "confirmed" : "waiting")), x, 46, 104,
                    v.ready(i) ? MINT : 0xFFADBDB2);
        }
        for (int i = 0; i < OPTIONS.length; i++) {
            button(g, 12 + i % 3 * 144, GRID_TOP + i / 3 * 20, Component.translatable(OPTIONS[i].key()),
                    hover == i, chosen == i, chosen == i ? GOLD : WHITE);
        }
        int preview = hover >= 0 && hover < OPTIONS.length ? hover : Math.max(0, chosen);
        int previewY = GRID_BOTTOM + 4;
        label(g, Component.translatable(OPTIONS[preview].key()), 12, previewY, 180, MINT);
        label(g, chosen < 0 ? Component.translatable(KEY + "choose")
                : Component.translatable(KEY + "selected", Component.translatable(v.skill(s).key())), 196, previewY, 244, GOLD);
        List<FormattedCharSequence> lines = font.split(Component.translatable(OPTIONS[preview].key() + ".desc"), 424);
        int lineHeight = font.lineHeight + 2;
        float fit = Math.min(1F, 60F / Math.max(1, lines.size() * lineHeight));
        g.pose().pushMatrix();
        g.pose().translate(15, previewY + 14);
        g.pose().scale(fit, fit);
        int y = 0;
        for (FormattedCharSequence line : lines) {
            g.text(font, line, 0, y, WHITE);
            y += lineHeight;
        }
        g.pose().popMatrix();
        int action = hover - OPTIONS.length;
        int btnY = H - 30;
        button(g, 12, btnY, Component.translatable(BUTTON + "leave"), action == 0, false, WHITE);
        boolean armed = forceEndConfirm.isArmed(System.currentTimeMillis());
        if (v.selectionHost()) button(g, 156, btnY, Component.translatable(BUTTON + (armed ? "force_end_confirm" : "force_end")),
                action == 1, armed, 0xFFFFAA99);
        button(g, 300, btnY, Component.translatable(KEY + (v.ready(s) ? "unready" : "ready")),
                chosen >= 0 && action == 2, chosen >= 0, chosen >= 0 ? MINT : 0xFF819087);
        g.pose().popMatrix();
    }
}
