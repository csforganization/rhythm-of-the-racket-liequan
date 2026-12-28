package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.core.match.ParticipantNames;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleState;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import java.util.List;

/**
 * Renders the unified in-game maid voice subtitle bar for active match/table participants.
 * Spectators never receive this S2C packet; they receive spectator chat instead.
 */
public final class MaidVoiceSubtitleOverlay {
    private static final MaidVoiceSubtitleState STATE = new MaidVoiceSubtitleState();
    private static int seq;

    private static final int SUB_BG = 0x101820;
    private static final int BORDER_GOLD = 0xDAA952;
    private static final int ACCENT_GOLD = 0xFFD86B;

    private MaidVoiceSubtitleOverlay() {
    }

    public static void register() {
        BallSportsServices.client().registerS2C(MaidVoiceSubtitleRouter.CHANNEL, buf -> {
            final String speaker = buf.readUtf(128);
            final String key = buf.readUtf(256);
            final Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.level != null) {
                    STATE.push(++seq, speaker, key, mc.level.getGameTime());
                }
            });
        });
    }

    public static void reset() {
        STATE.clear();
    }

    public static void render(GuiGraphicsExtractor ctx, Minecraft mc, float tickDelta) {
        if (ctx == null || mc == null || mc.level == null || mc.player == null || mc.gui.hud.isHidden()) {
            return;
        }
        long now = mc.level.getGameTime();
        float alpha = STATE.alpha(now, tickDelta);
        int a = Math.round(alpha * 255f);
        if (a < 8 || STATE.translationKey().isEmpty()) {
            return;
        }
        Font tr = mc.font;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();

        Component speakerText = ParticipantNames.component(STATE.speaker()).withStyle(ChatFormatting.GOLD);
        Component lineText = Component.translatable(STATE.translationKey()).withStyle(ChatFormatting.WHITE);
        Component full = Component.translatable("voice.ballsports.subtitle_format", speakerText, lineText)
                .withStyle(ChatFormatting.GOLD);

        int maxW = Math.min(320, Math.max(120, sw - 48));
        List<FormattedCharSequence> wrapped = tr.split(full, maxW - 18);
        if (wrapped.isEmpty()) {
            return;
        }
        int lineCount = Math.min(2, wrapped.size());
        int longest = 0;
        for (int i = 0; i < lineCount; i++) {
            longest = Math.max(longest, tr.width(wrapped.get(i)));
        }
        int boxW = Math.min(maxW, Math.max(108, longest + 18));
        int boxH = 8 + lineCount * 11;
        int bx = (sw - boxW) / 2;
        int by = sh - boxH - (mc.player.getVehicle() instanceof MahjongSeatEntity ? 54 : 46);

        int bg = (Math.min(255, Math.round(a * 0.80f)) << 24) | SUB_BG;
        int border = (Math.min(255, Math.round(a * 0.90f)) << 24) | BORDER_GOLD;
        int accent = (a << 24) | ACCENT_GOLD;
        int textColor = (a << 24) | 0xFFF6E7;

        ctx.fill(bx - 1, by - 1, bx + boxW + 1, by + boxH + 1, border);
        ctx.fill(bx, by, bx + boxW, by + boxH, bg);
        ctx.fill(bx, by, bx + 2, by + boxH, accent);
        for (int i = 0; i < lineCount; i++) {
            ctx.centeredText(tr, wrapped.get(i), sw / 2 + 1, by + 4 + i * 11, textColor);
        }
    }
}
