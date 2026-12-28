package io.github.hiroaaaa.ballsports.fabric.client;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClient;
import io.github.hiroaaaa.ballsports.core.client.BallSportsHud;
import io.github.hiroaaaa.ballsports.core.client.GameHudFocus;
import io.github.hiroaaaa.ballsports.core.client.RacketHudLayout;
import io.github.hiroaaaa.ballsports.core.client.PaddlePoseCache;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.player.AbstractClientPlayer;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.card.client.EstateScreen;
import io.github.hiroaaaa.ballsports.card.client.CardScreen;
import io.github.hiroaaaa.ballsports.card.client.RoundScreen;
import io.github.hiroaaaa.ballsports.mahjong.client.MahjongActionPopupScreen;
import io.github.hiroaaaa.ballsports.mahjong.client.MahjongWageringScreen;
import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiRoundScreen;
import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiSettingsScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import io.github.hiroaaaa.ballsports.card.client.CardArmRenderer;

public final class BallSportsFabricClient implements ClientModInitializer {
    private boolean racketRows;

    @Override public void onInitializeClient() {
        ((FabricClientPlatform) BallSportsServices.client()).registerPackets();
        PictureInPictureRendererRegistry.register(context -> new CardArmRenderer<>(CardArmRenderer.Left.class));
        PictureInPictureRendererRegistry.register(context -> new CardArmRenderer<>(CardArmRenderer.Right.class));
        BallSportsClient.init();
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            Screen screen = Minecraft.getInstance().gui.screen();
            if (screen instanceof XiangqiSettingsScreen settings) settings.wagerNotice.receive(message);
            else if (screen instanceof CardScreen cards) cards.wagerNotice.receive(message);
            else if (screen instanceof MahjongWageringScreen mahjong) mahjong.wagerNotice.receive(message);
        });
        LevelExtractionEvents.AFTER_BLOCK_OUTLINE_EXTRACTION.register((context, hit) -> {
            // Only discard the drawing for this frame. Picking still needs the exact hit on each mole.
            var level = context.levelState();
            if (level.blockOutlineRenderState != null && GameHudFocus.active(Minecraft.getInstance())) {
                level.blockOutlineRenderState = null;
            }
        });
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof AbstractClientPlayer) PaddlePoseCache.forget(entity.getUUID());
        });
        // Action buttons occupy the hotbar area. Keep health, hunger and other survival alerts.
        for (var element : java.util.List.of(VanillaHudElements.HOTBAR, VanillaHudElements.INFO_BAR,
                VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.HELD_ITEM_TOOLTIP)) {
            HudElementRegistry.replaceElement(element, original -> (graphics, ticks) -> {
                Screen screen = Minecraft.getInstance().gui.screen();
                if (!(screen instanceof RoundScreen || screen instanceof EstateScreen || screen instanceof XiangqiRoundScreen
                        || screen instanceof MahjongActionPopupScreen)) original.extractRenderState(graphics, ticks);
            });
        }
        // Check for a nearby volleyball once per tick instead of scanning twice per rendered frame.
        ClientTickEvents.END_CLIENT_TICK.register(client -> racketRows = BallSportsHud.hasRacketControls(client.player)
                && !client.player.isPassenger() && !VolleyClient.active());
        for (var element : java.util.List.of(VanillaHudElements.OVERLAY_MESSAGE, VanillaHudElements.HELD_ITEM_TOOLTIP)) {
            boolean action = element.equals(VanillaHudElements.OVERLAY_MESSAGE);
            HudElementRegistry.replaceElement(element, original -> (graphics, ticks) -> {
                Minecraft client = Minecraft.getInstance();
                if (!racketRows || client.gameMode == null) {
                    original.extractRenderState(graphics, ticks);
                    return;
                }
                renderShifted(original, graphics, ticks, RacketHudLayout.textOffset(
                        graphics.guiHeight(), action, client.gameMode.canHurtPlayer()));
            });
        }
        // The mahjong prompts span several rows. Group survival indicators above the table.
        for (var element : java.util.List.of(VanillaHudElements.ARMOR_BAR, VanillaHudElements.HEALTH_BAR,
                VanillaHudElements.FOOD_BAR, VanillaHudElements.AIR_BAR, VanillaHudElements.MOUNT_HEALTH)) {
            HudElementRegistry.replaceElement(element, original -> (graphics, ticks) -> {
                Minecraft client = Minecraft.getInstance();
                if (!(client.gui.screen() instanceof MahjongActionPopupScreen)) {
                    original.extractRenderState(graphics, ticks);
                    return;
                }
                renderShifted(original, graphics, ticks, 68 - graphics.guiHeight());
            });
        }
    }

    private static void renderShifted(HudElement original, GuiGraphicsExtractor graphics, DeltaTracker ticks, int dy) {
        graphics.pose().pushMatrix();
        try {
            graphics.pose().translate(0, dy);
            original.extractRenderState(graphics, ticks);
        } finally {
            graphics.pose().popMatrix();
        }
    }
}
