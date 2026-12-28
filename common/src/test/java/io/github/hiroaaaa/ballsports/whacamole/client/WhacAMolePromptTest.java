package io.github.hiroaaaa.ballsports.whacamole.client;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class WhacAMolePromptTest {
    private final WhacAMolePrompt prompt = new WhacAMolePrompt();

    @Test
    void unrelatedOverlaysCannotReplaceOrExtendThePrompt() {
        Component wait = Component.translatable("message.ballsports.whac.waiting_p2");
        prompt.accept(wait, 10, 60);
        prompt.accept(Component.literal("External action bar"), 10, 60);
        prompt.accept(Component.translatable("hud.othermod.score"), 42, 60);
        prompt.accept(Component.translatable("message.ballsports.whac.clock_bonus"), 60, 0);
        assertSame(wait, prompt.current(69));
        assertNull(prompt.current(70));
    }

    @Test
    void latestPromptWinsAndLeavingTheMachineClearsIt() {
        int now = Integer.MAX_VALUE - 3;
        for (String key : new String[]{"mode_switched", "started_solo", "waiting_p2", "bomb_hit", "clock_bonus"}) {
            Component text = Component.translatable("message.ballsports.whac." + key);
            prompt.accept(text, now, 4);
            assertSame(text, prompt.current(now + 2));
            now += 2;
        }
        assertNull(prompt.current(now + 2));
        prompt.accept(Component.translatable("message.ballsports.whac.started_coop"), now, 60);
        prompt.clear();
        assertNull(prompt.current(now));
    }

    @Test
    void onlyAnEmptyWrapperCanSurroundTheTranslatedPrompt() {
        Component message = Component.translatable("message.ballsports.whac.mode_switched", "PK");
        Component styled = Component.empty().withStyle(ChatFormatting.AQUA).append(Component.empty().append(message));
        prompt.accept(styled, 0, 60);
        for (Component foreign : new Component[] {null, Component.literal("message.ballsports.whac.mode_switched"),
                Component.translatable("message.ballsports.whac_stall_built"),
                Component.translatable("voice.ballsports.spectator_prefix").append(message),
                Component.literal("external").append(message), Component.empty().append(message).append("external"),
                message.copy().append("external"), Component.translatable("chat.type.text", "Name", message)}) {
            prompt.accept(foreign, 1, 60);
            assertSame(styled, prompt.current(1));
        }
    }
}
