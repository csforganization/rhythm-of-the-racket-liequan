package io.github.hiroaaaa.ballsports.core.net;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class BallSportsRawPayloadTest {
    private static final Identifier CHANNEL = BallSportsMod.id("paddle_action");

    @Test
    void roundTripsBothDirectionsIncludingEmptyMessages() {
        roundTrip(BallSportsRawPayload.SERVERBOUND_CODEC, 0);
        roundTrip(BallSportsRawPayload.SERVERBOUND_CODEC, 32_767);
        roundTrip(BallSportsRawPayload.CODEC, 1 << 20);
    }

    private static void roundTrip(StreamCodec<FriendlyByteBuf, BallSportsRawPayload> codec, int size) {
        byte[] data = new byte[size];
        new Random(25).nextBytes(data);
        BallSportsRawPayload payload = new BallSportsRawPayload(CHANNEL, data);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buf, payload);
            BallSportsRawPayload decoded = codec.decode(buf);
            assertEquals(payload, decoded);
            assertEquals(BallSportsRawPayload.ID, decoded.type());
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }

    @Test
    void serverboundMessagesHaveTheSmallerSizeLimit() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeIdentifier(CHANNEL);
            buf.writeByteArray(new byte[32_768]);
            assertThrows(DecoderException.class, () -> BallSportsRawPayload.SERVERBOUND_CODEC.decode(buf));
            buf.readerIndex(0);
            assertEquals(32_768, BallSportsRawPayload.CODEC.decode(buf).data().length);
        } finally {
            buf.release();
        }
    }

    @Test
    void truncatedAndInvalidVariableLengthFramesAreDroppedAndReleased() {
        AtomicReference<FriendlyByteBuf> buffer = new AtomicReference<>();
        assertNull(new BallSportsRawPayload(CHANNEL, new byte[2]).decodeServerAction(buf -> {
            buffer.set(buf);
            buf.readInt();
            return () -> fail("Truncated frame");
        }));
        assertEquals(0, buffer.get().refCnt());
        byte[] invalid = {-1, -1, -1, -1, -1, -1};
        assertNull(new BallSportsRawPayload(CHANNEL, invalid).decodeServerAction(buf -> {
            buf.readVarInt();
            return () -> fail("Invalid VarInt");
        }));
    }

    @Test
    void validActionsRunAfterReleaseAndGameplayFailuresRemainVisible() {
        AtomicReference<FriendlyByteBuf> buffer = new AtomicReference<>();
        AtomicInteger received = new AtomicInteger();
        BallSportsRawPayload packet = new BallSportsRawPayload(CHANNEL, new byte[] {0, 0, 0, 42});
        Runnable action = packet.decodeServerAction(buf -> {
            buffer.set(buf);
            int value = buf.readInt();
            return () -> received.set(value);
        });
        assertEquals(0, buffer.get().refCnt());
        assertEquals(0, received.get());
        assertNotNull(action);
        action.run();
        assertEquals(42, received.get());
        Runnable failed = packet.decodeServerAction(buf -> () -> { throw new IllegalStateException(); });
        assertThrows(IllegalStateException.class, failed::run);
    }

    @Test
    void clientErrorsRemainVisibleAndTheBufferIsReleased() {
        AtomicReference<FriendlyByteBuf> buffer = new AtomicReference<>();
        BallSportsRawPayload packet = new BallSportsRawPayload(CHANNEL, new byte[] {1});
        assertThrows(IllegalStateException.class, () -> packet.consumeClient(buf -> {
            buffer.set(buf);
            throw new IllegalStateException();
        }));
        assertEquals(0, buffer.get().refCnt());
    }
}
