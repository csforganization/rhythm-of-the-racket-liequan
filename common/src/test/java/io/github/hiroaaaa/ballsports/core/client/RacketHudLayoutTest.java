package io.github.hiroaaaa.ballsports.core.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RubberType;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RacketHudLayoutTest {
    @Test
    void actionBarAndHeldItemClearTheScoreboardInBothGameModes() {
        for (int height : new int[] {240, 241, 400, 540, 1080}) {
            for (boolean survival : new boolean[] {true, false}) {
                int action = height - 68 - 4 + RacketHudLayout.textOffset(height, true, survival);
                int item = height - (survival ? 59 : 45) + RacketHudLayout.textOffset(height, false, survival);
                assertEquals(37, action);
                assertEquals(50, item);
            }
        }
    }

    @Test
    void fullDoublesAndChargingHintsLeaveRoomForTheCrosshairAndItem() {
        for (int height = 240; height <= 640; height++) {
            for (int base : new int[] {44, 54, 57, 67}) {
                for (int first : new int[] {49, 51}) {
                    int y = height - base;
                    for (int gap : new int[] {first, 11, 9, 10, 10}) {
                        int next = RacketHudLayout.hintY(height, y - gap);
                        assertTrue(next >= 60 && next <= y - gap);
                        assertTrue(next >= height / 2 + 12 || next + 10 <= height / 2 - 10);
                        y = next;
                    }
                }
            }
        }
    }

    @Test
    void focusedControlsClearStaminaWithoutReservingHiddenArmorRows() {
        for (int height : new int[] {240, 241, 270, 360, 540, 1080}) {
            for (boolean armor : new boolean[] {false, true}) {
                int bar = RacketHudLayout.staminaY(height, armor, true);
                assertEquals(height - 10, bar);
                assertTrue(RacketHudLayout.bottomAnchor(height, armor, true, true) <= bar - 12);
                assertEquals(height - 6, RacketHudLayout.bottomAnchor(height, armor, false, true));
                assertEquals(height - (armor ? 60 : 50), RacketHudLayout.staminaY(height, armor, false));
            }
        }
    }

    @Test
    void bothLanguagesIdentifyEveryRubberWithoutRepeatingTheFullItemName() throws IOException {
        for (String lang : new String[] {"zh_cn", "en_us"}) {
            byte[] bytes = Files.readAllBytes(Paths.get("src/main/resources/assets/ballsports/lang", lang + ".json"));
            JsonObject values = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
            Set<String> names = new HashSet<String>();
            for (RubberType type : RubberType.values()) {
                String name = values.get("hud.ballsports.rubber." + type.serializedName).getAsString();
                assertTrue(names.add(name) && !name.trim().isEmpty());
                assertTrue(name.length() < values.get(type.translationKey).getAsString().length());
            }
        }
    }
}
