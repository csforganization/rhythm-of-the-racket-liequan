package io.github.hiroaaaa.ballsports.whacamole.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.components.MultiLineLabel;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;

/** Retain one machine prompt for its original action bar lifetime, independently of other overlays. */
final class WhacAMolePrompt {
    private Component message;
    private int expiresAt;
    private MultiLineLabel label;
    private int labelWidth;

    private static boolean isPrompt(Component text) {
        // Accept empty style wrappers, but never extract a prompt from chat or a mixed message.
        for (int depth = 0; text != null && depth < 8; depth++) {
            if (text.getContents() instanceof TranslatableContents) {
                return text.getSiblings().isEmpty()
                        && ((TranslatableContents) text.getContents()).getKey().startsWith("message.ballsports.whac.");
            }
            if (!(text.getContents() instanceof PlainTextContents)
                    || !((PlainTextContents) text.getContents()).text().isEmpty()
                    || text.getSiblings().size() != 1) return false;
            text = text.getSiblings().get(0);
        }
        return false;
    }

    void accept(Component text, int now, int duration) {
        if (duration <= 0 || !isPrompt(text)) return;
        message = text;
        expiresAt = now + duration;
        label = null;
    }

    void clear() {
        message = null;
        label = null;
    }

    Component current(int now) {
        if (message != null && expiresAt - now <= 0) clear();
        return message;
    }

    boolean render(Minecraft mc, GuiGraphicsExtractor graphics) {
        if (current(mc.gui.hud.getGuiTicks()) == null) return false;
        int width = Math.max(1, graphics.guiWidth() - 24);
        if (label == null || labelWidth != width) {
            labelWidth = width;
            label = MultiLineLabel.create(mc.font, width, 3, message);
        }
        int x = graphics.guiWidth() / 2;
        int half = (label.getWidth() + 1) / 2 + 6;
        int line = mc.font.lineHeight + 2;
        graphics.nextStratum();
        graphics.fill(x - half, 5, x + half, 10 + label.getLineCount() * line, 0xD010141C);
        label.visitLines(TextAlignment.CENTER, x, 9, line, graphics.textRenderer());
        return true;
    }
}
