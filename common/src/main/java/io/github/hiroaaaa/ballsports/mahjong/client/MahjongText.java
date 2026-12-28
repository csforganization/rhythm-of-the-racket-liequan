package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongTile;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;

import java.util.Locale;

/** Client labels stay independent of the rule engine's tile and scoring names. */
final class MahjongText {
    private MahjongText() {}

    static String label(String key, Object... args) {
        return I18n.get("hud.ballsports.mahjong." + key, args);
    }

    static String tile(MahjongTile tile) {
        return label("tile." + tile.name().toLowerCase(Locale.ROOT));
    }

    static String wind(int index) {
        return label("wind." + (index & 3));
    }

    static void fit(GuiGraphicsExtractor ctx, Font font, String text, int x, int y,
                    int width, int color, boolean centered) {
        if (width <= 0 || text.isEmpty()) return;
        int pixels = font.width(text);
        if (pixels <= width) {
            ctx.text(font, text, x + (centered ? (width - pixels) / 2 : 0), y, color);
            return;
        }
        float scale = (float) width / pixels;
        ctx.pose().pushMatrix();
        ctx.pose().translate(x, y + (1 - scale) * 4);
        ctx.pose().scale(scale, scale);
        ctx.text(font, text, 0, 0, color);
        ctx.pose().popMatrix();
    }
}
