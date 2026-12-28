package io.github.hiroaaaa.ballsports.core.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Reject non-numeric typing and paste before a settings listener observes it. */
public final class DigitEditBox extends EditBox {
    public DigitEditBox(Font font, int x, int y, int width, int height, Component message) {
        super(font, x, y, width, height, message);
    }

    @Override
    public void insertText(String text) {
        if (text.chars().allMatch(Character::isDigit)) super.insertText(text);
    }
}
