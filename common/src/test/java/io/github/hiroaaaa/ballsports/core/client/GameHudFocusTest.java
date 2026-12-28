package io.github.hiroaaaa.ballsports.core.client;

import com.google.gson.Gson;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameHudFocusTest {
    @Test
    void olderClientConfigsStartFocusedAndKeepTheirOtherOptions() {
        Gson gson = new Gson();
        BallSportsClientSettings.Data prefs = gson.fromJson("{\"showStaminaHud\":false,\"autoPower\":true}",
                BallSportsClientSettings.Data.class);
        assertTrue(prefs.focusHud);
        prefs.focusHud = false;
        prefs = gson.fromJson(gson.toJson(prefs), BallSportsClientSettings.Data.class);
        assertFalse(prefs.focusHud);
        assertFalse(prefs.showStaminaHud);
        assertTrue(prefs.autoPower);
    }

    @Test
    void switchingEquipmentClearsOnlyTheRelevantControls() {
        Component cue = Component.translatable("hud.ballsports.billiards.action.aim");
        Component racket = Component.translatable("hud.ballsports.badminton.tier_selected", 4);
        assertTrue(GameHudFocus.equipmentHint(cue, true));
        assertFalse(GameHudFocus.equipmentHint(cue, false));
        assertTrue(GameHudFocus.equipmentHint(racket, false));
        assertFalse(GameHudFocus.equipmentHint(racket, true));
        for (boolean usingCue : new boolean[] {true, false}) {
            assertFalse(GameHudFocus.equipmentHint(null, usingCue));
            assertFalse(GameHudFocus.equipmentHint(Component.translatable("hud.ballsports.billiards.status.winner"), usingCue));
            assertFalse(GameHudFocus.equipmentHint(Component.translatable("hud.ballsports.banner.compact_serve"), usingCue));
            assertFalse(GameHudFocus.equipmentHint(Component.translatable("chat.type.text"), usingCue));
            assertFalse(GameHudFocus.equipmentHint(Component.translatable("hud.othermod.score"), usingCue));
            assertFalse(GameHudFocus.equipmentHint(Component.literal("hud.ballsports.hand.switched"), usingCue));
        }
    }

    @Test
    void chatFitsBesideTheControlsWithoutEnlargingNarrowChat() {
        assertEquals(1.0F, GameHudFocus.chatScale(400, 320));
        assertEquals(1.0F, GameHudFocus.chatScale(214, 160));
        for (int width : new int[] {214, 240, 312, 332, 640}) {
            float scale = GameHudFocus.chatScale(width, 320);
            assertTrue(scale > 0 && scale <= 1);
            assertEquals(Math.min(width, 332), 332 * scale, 0.001F);
        }
    }

    @Test
    void chessChatStaysOutsideTheCenteredBoardAndUndoControls() {
        for (int height : new int[] {240, 247, 300, 319, 320, 480}) {
            int bottom = GameHudFocus.chessChatBottom(height, false);
            assertTrue(bottom - 18 >= 40 && bottom <= height / 4);
            int pending = GameHudFocus.chessChatBottom(height, true);
            assertTrue(pending - 18 >= 60 && pending <= height - 30);
            assertTrue(pending <= height / 4 || pending - 19 >= height * .78);
        }
    }

    @Test
    void tableChatKeepsWholeLinesInsideTheSpaceLeftByControls() {
        for (int space : new int[] {18, 19, 23, 29, 33, 52}) {
            int limit = space == 19 ? 2 : space == 52 ? 4 : 3;
            for (int spacing = 9; spacing <= 18; spacing++) {
                for (float scale : new float[] {0.5F, 0.75F, 1F, GameHudFocus.chatScale(312, 320)}) {
                    float line = spacing * scale;
                    int rows = GameHudFocus.chatRows(limit, space, line);
                    assertTrue(rows >= 1 && rows <= limit);
                    assertTrue(Math.ceil(rows * line) <= space);
                    assertTrue(rows == limit || (rows + 1) * line > space);
                }
            }
        }
    }

    @Test
    void onlyParticipantMessagesAreMirroredOverTheGame() {
        assertTrue(GameHudFocus.gameMessage(Component.translatable("hud.ballsports.badminton.tier_selected", 4)));
        assertTrue(GameHudFocus.gameMessage(Component.translatable("voice.ballsports.subtitle_format", "Maid", "Serve")));
        assertTrue(GameHudFocus.gameMessage(Component.translatable("volley.serve")));
        assertFalse(GameHudFocus.gameMessage(null));
        assertFalse(GameHudFocus.gameMessage(Component.literal("hud.ballsports.badminton.tier_selected")));
        assertFalse(GameHudFocus.gameMessage(Component.translatable("chat.type.text")));
        assertFalse(GameHudFocus.gameMessage(Component.translatable("hud.othermod.score")));
        assertFalse(GameHudFocus.gameMessage(Component.translatable("message.ballsports.whac.mode_switched", "PK")));
        assertTrue(GameHudFocus.gameMessage(Component.translatable("message.ballsports.whac_stall_built")));
        assertFalse(GameHudFocus.gameMessage(Component.translatable("voice.ballsports.spectator_prefix")
                .append(Component.translatable("voice.ballsports.subtitle_format", "Maid", "Serve"))));
    }
}
