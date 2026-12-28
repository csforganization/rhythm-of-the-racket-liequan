package io.github.hiroaaaa.ballsports.core.match;

import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ParticipantNamesTest {
    private String translation(String value) {
        return assertInstanceOf(TranslatableContents.class,
                ParticipantNames.component(value).getContents()).getKey();
    }

    @Test
    void twoModelsWithOneDefaultNameHaveDistinctClientTranslations() {
        String shared = "model.geckolib.winefox.name";
        assertEquals("name.ballsports.wine_fox", translation(
                ParticipantNames.modelName("geckolib:winefox", shared, shared)));
        assertEquals("name.ballsports.snow_fox", translation(
                ParticipantNames.modelName("geckolib:winefox_blue", shared, shared)));
    }

    @Test
    void preserveTypeNameOverridesOnBuiltInModels() {
        assertEquals("雪球", ParticipantNames.modelName("geckolib:winefox_blue", "", "雪球"));
        String key = "model.custom_pack.fox.name";
        assertEquals(key, translation(ParticipantNames.modelName("geckolib:winefox", key, key)));
    }

    @Test
    void onlyModelTranslationsArePassedThrough() {
        String key = "model.pack.north_star.name";
        String name = ParticipantNames.modelName("pack:north_star", key, key);
        assertEquals(key, translation(name));
        assertEquals("north star", ParticipantNames.display(name));
        assertEquals("Mika", ParticipantNames.modelName("pack:mika", "message.test", "Mika"));
    }

    @Test
    void playerAndCustomNamesAreLiteralEvenWhenTheyResembleKeys() {
        for (String value : new String[]{"玩家 996", "model.geckolib.winefox.name", "[bs]snow_fox", "[bs][bs]maid"}) {
            assertEquals(value, ParticipantNames.display(ParticipantNames.literal(value)));
        }
    }

    @Test
    void namesFitExistingNetworkLimitsWithoutSplittingSurrogates() {
        String stem = "a".repeat(63);
        assertEquals(stem, ParticipantNames.bounded(stem + "🎾"));
        assertEquals("name.ballsports.maid", translation(ParticipantNames.bounded(
                ParticipantNames.modelName("pack:long", "model.pack." + stem + ".name", "long"))));
    }
}
