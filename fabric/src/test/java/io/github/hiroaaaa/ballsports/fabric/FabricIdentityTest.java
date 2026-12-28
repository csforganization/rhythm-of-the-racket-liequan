package io.github.hiroaaaa.ballsports.fabric;

import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class FabricIdentityTest {
    @Test
    void loaderLookupUsesThePackagedIdAndRejectsTheLegacyMod() throws IOException {
        try (var stream = BallSportsFabric.class.getResourceAsStream("/fabric.mod.json")) {
            assertNotNull(stream);
            var metadata = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals("ballsports-liequan", BallSportsFabric.FABRIC_MOD_ID);
            assertEquals(BallSportsFabric.FABRIC_MOD_ID, metadata.get("id").getAsString());
            assertEquals("*", metadata.getAsJsonObject("breaks").get("ballsports").getAsString());
        }
    }

    @Test
    void worldAndMaidKeysKeepTheirOriginalNamespace() {
        assertEquals("ballsports:pingpong_table", BallSportsMod.id("pingpong_table").toString());
        assertEquals("ballsports:ball_sports", BallSportsMod.id("ball_sports").toString());
    }
}
