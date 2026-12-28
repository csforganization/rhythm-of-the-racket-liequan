package io.github.hiroaaaa.ballsports.core.net;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * MC 1.21+ 跨加载器通用自定义载荷包：复用原有 (channel, PacketByteBuf) 二进制协议。
 */
public final class BallSportsRawPayload implements CustomPacketPayload {

	public static final CustomPacketPayload.Type<BallSportsRawPayload> ID =
			new CustomPacketPayload.Type<>(BallSportsMod.id("raw_packet"));

	public static final StreamCodec<FriendlyByteBuf, BallSportsRawPayload> CODEC = codec(1 << 20);
    public static final StreamCodec<FriendlyByteBuf, BallSportsRawPayload> SERVERBOUND_CODEC = codec(32_767);

    private static StreamCodec<FriendlyByteBuf, BallSportsRawPayload> codec(int maxLength) {
        return StreamCodec.ofMember(
					(value, buf) -> {
						buf.writeIdentifier(value.channel());
						buf.writeByteArray(value.data());
					},
					buf -> new BallSportsRawPayload(buf.readIdentifier(), buf.readByteArray(maxLength))
			);
    }

	private final Identifier channel;
	private final byte[] data;

	public BallSportsRawPayload(Identifier channel, byte[] data) {
		this.channel = channel;
		this.data = data;
	}

	public Identifier channel() {
		return this.channel;
	}

	public byte[] data() {
		return this.data;
	}

	/** Only decoding is fallible here. Gameplay may run synchronously on the server thread. */
	public Runnable decodeServerAction(Function<FriendlyByteBuf, Runnable> decoder) {
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
		try {
			return decoder.apply(buf);
		} catch (RuntimeException ex) {
			// VarInt and collection lengths can fail without a Netty DecoderException.
			BallSportsMod.LOGGER.debug("Ignoring malformed client packet {}", channel, ex);
			return null;
		} finally {
			buf.release();
		}
	}

	public void consumeClient(Consumer<FriendlyByteBuf> receiver) {
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
		try {
			receiver.accept(buf);
		} finally {
			buf.release();
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return ID;
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj) {
			return true;
		}
		if (!(obj instanceof BallSportsRawPayload)) {
			return false;
		}
		BallSportsRawPayload other = (BallSportsRawPayload) obj;
		return Objects.equals(this.channel, other.channel) && Arrays.equals(this.data, other.data);
	}

	@Override
	public int hashCode() {
		int h = Objects.hashCode(this.channel);
		return 31 * h + Arrays.hashCode(this.data);
	}
}
