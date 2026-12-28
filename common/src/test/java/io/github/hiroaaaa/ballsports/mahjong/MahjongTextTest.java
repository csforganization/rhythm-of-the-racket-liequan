package io.github.hiroaaaa.ballsports.mahjong;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongTile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MahjongTextTest {
    private static final String PREFIX = "hud.ballsports.mahjong.";

    @Test
    void eachTileAndWindHasADistinctLabelPerLanguage() throws IOException {
        for (String language : new String[] {"zh_cn", "en_us"}) {
            byte[] bytes = Files.readAllBytes(Paths.get("src/main/resources/assets/ballsports/lang", language + ".json"));
            JsonObject values = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
            Set<String> tiles = new HashSet<String>();
            for (MahjongTile tile : MahjongTile.values()) {
                String key = PREFIX + "tile." + tile.name().toLowerCase(Locale.ROOT);
                assertTrue(values.has(key), key);
                String name = values.get(key).getAsString();
                assertTrue(tiles.add(name), language + " " + name);
                if ("zh_cn".equals(language)) assertEquals(tile.getDisplayName(), name);
            }
            for (String kind : new String[] {"wind", "round", "seat"}) {
                Set<String> names = new HashSet<String>();
                for (int i = 0; i < 4; i++) {
                    String key = PREFIX + kind + "." + i;
                    assertTrue(values.has(key), key);
                    assertTrue(names.add(values.get(key).getAsString()), key);
                }
            }
        }
    }
}
