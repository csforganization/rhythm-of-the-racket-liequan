package io.github.hiroaaaa.ballsports.fabric.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import io.github.hiroaaaa.ballsports.core.client.BallSportsSettingsScreen;

/** Only loaded by Mod Menu on clients that have it installed. */
public final class BallSportsModMenu implements ModMenuApi {
    @Override public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return BallSportsSettingsScreen::new;
    }
}
