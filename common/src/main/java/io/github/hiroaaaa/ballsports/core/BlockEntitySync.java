package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

public final class BlockEntitySync {
    private BlockEntitySync() {}

    /** Share one client snapshot among trackers without notifying block models or neighbors. */
    public static void send(BlockEntity entity) {
        send(entity, null, null);
    }

    /** Each connection may support a different payload version. Build each format at most once. */
    public static void send(BlockEntity entity, CustomPacketPayload.Type<?> type, Supplier<CustomPacketPayload> snapshot) {
        if (!(entity.getLevel() instanceof ServerLevel)) return;
        ServerLevel world = (ServerLevel) entity.getLevel();
        java.util.List<ServerPlayer> players = world.getChunkSource().chunkMap
                .getPlayers(ChunkPos.containing(entity.getBlockPos()), false);
        Packet<?> full = null;
        ClientboundCustomPayloadPacket compact = null;
        for (ServerPlayer player : players) {
            if (player.hasDisconnected()) continue;
            if (type != null && BallSportsServices.PLATFORM.canSendPayload(player, type)) {
                if (compact == null) compact = new ClientboundCustomPayloadPacket(snapshot.get());
                player.connection.send(compact, null);
            } else {
                if (full == null) full = entity.getUpdatePacket();
                if (full != null) player.connection.send(full, null);
            }
        }
    }
}
