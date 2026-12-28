package io.github.hiroaaaa.ballsports.fabric;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker;
import io.github.hiroaaaa.ballsports.core.util.BuilderPreviewState;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.minecraft.server.level.ServerPlayer;
import io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

public final class BallSportsFabric implements ModInitializer {
    public static final String FABRIC_MOD_ID = "ballsports-liequan";

    @Override
    public void onInitialize() {
        FabricPlatform.registerPackets();
        BallSportsMod.init();
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) ->
                BuilderPreviewState.clearAndNotify(player));
        ServerPlayerEvents.AFTER_RESPAWN.register((previous, player, alive) ->
                BuilderPreviewState.clearAndNotify(player));
        EntityTrackingEvents.START_TRACKING.register((entity, observer) -> {
            if (entity instanceof ServerPlayer owner) {
                ModNetworking.sendPaddlePose(observer, owner, PaddlePoseTracker.get(owner));
            }
        });
        AttackEntityCallback.EVENT.register((player, level, hand, target, hit) ->
                ToyHammerItem.isToyHammer(player.getMainHandItem()) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseItemCallback.EVENT.register((player, level, hand) ->
                BallSportsServerConfig.isItemEnabled(player.getItemInHand(hand))
                        ? InteractionResult.PASS : denyUse(player, hand));
        UseBlockCallback.EVENT.register((player, level, hand, hit) ->
                BallSportsServerConfig.isItemEnabled(player.getItemInHand(hand))
                        && BallSportsServerConfig.isBlockEnabled(level.getBlockState(hit.getBlockPos()))
                        ? InteractionResult.PASS : denyUse(player, hand));
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) ->
                BallSportsServerConfig.isItemEnabled(player.getItemInHand(hand))
                        && BallSportsServerConfig.isBlockEnabled(level.getBlockState(pos))
                        ? InteractionResult.PASS : denyUse(player, hand));
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
                BallSportsServerConfig.isItemEnabled(player.getItemInHand(hand))
                        ? InteractionResult.PASS : denyUse(player, hand));
        AttackEntityCallback.EVENT.register((player, level, hand, target, hit) ->
                BallSportsServerConfig.isItemEnabled(player.getItemInHand(hand))
                        ? InteractionResult.PASS : denyUse(player, hand));
    }

    private static InteractionResult denyUse(Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer serverPlayer) {
            // A client without the policy may already have predicted a successful placement.
            Inventory inventory = serverPlayer.getInventory();
            int slot = hand == InteractionHand.MAIN_HAND ? inventory.getSelectedSlot() : Inventory.SLOT_OFFHAND;
            serverPlayer.connection.send(inventory.createInventoryUpdatePacket(slot));
        }
        player.sendOverlayMessage(Component.translatable("message.ballsports.config.disabled"));
        return InteractionResult.FAIL;
    }
}
