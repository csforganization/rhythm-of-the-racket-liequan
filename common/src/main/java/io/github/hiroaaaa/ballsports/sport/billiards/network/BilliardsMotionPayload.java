package io.github.hiroaaaa.ballsports.sport.billiards.network;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.nio.ByteBuffer;
import java.util.List;

/** Absolute visual sample. The server keeps double precision and the full rules and shot history. */
public final class BilliardsMotionPayload implements CustomPacketPayload {
    public static final Type<BilliardsMotionPayload> ID = new Type<>(BallSportsMod.id("billiards_motion_v1"));
    private static final int POCKET = 32, ROLL = 64, AIR = 128;
    private static final int MAX_BYTES = 1 + BallId.TOTAL_COUNT * (13 + 12 + 4 + 1);
    public static final StreamCodec<FriendlyByteBuf, BilliardsMotionPayload> CODEC = StreamCodec.ofMember(
            (sample, buf) -> {
                buf.writeBlockPos(sample.pos);
                buf.writeVarInt(sample.rack);
                buf.writeVarInt(sample.shot);
                buf.writeByteArray(sample.data);
            },
            buf -> new BilliardsMotionPayload(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(),
                    buf.readByteArray(MAX_BYTES)));

    public final BlockPos pos;
    public final int rack;
    public final int shot;
    private final byte[] data;

    private BilliardsMotionPayload(BlockPos pos, int rack, int shot, byte[] data) {
        this.pos = pos;
        this.rack = rack;
        this.shot = shot;
        this.data = data;
    }

    @Override public Type<BilliardsMotionPayload> type() { return ID; }

    public static BilliardsMotionPayload capture(BlockPos pos, int rack, int shot,
                                                   List<BallState> balls, List<BallId> tray) {
        ByteBuffer buf = ByteBuffer.allocate(MAX_BYTES);
        buf.put((byte) balls.size());
        for (int i = 0; i < balls.size(); i++) {
            BallState b = balls.get(i);
            if (b.isPocketed()) {
                buf.put((byte) (b.id().number | POCKET)).put((byte) b.pocketId());
                continue;
            }
            boolean roll = b.vx() != 0 || b.vz() != 0 || b.spinTop() != 0 || b.spinSide() != 0;
            boolean air = b.y() != 0 || b.vy() != 0;
            buf.put((byte) (b.id().number | (roll ? ROLL : 0) | (air ? AIR : 0)));
            // Table-local coordinates cover +/-4 m with less than 0.062 mm rounding error.
            pair(buf, b.x(), b.z(), 8192);
            pair(buf, b.rotationX(), b.rotationY(), 32767);
            pair(buf, b.rotationZ(), b.rotationW(), 32767);
            if (roll) {
                pair(buf, b.vx(), b.vz(), 1024);
                pair(buf, b.spinDirX(), b.spinDirZ(), 32767);
                pair(buf, b.spinTop(), b.spinSide(), 32);
            }
            if (air) pair(buf, b.y(), b.vy(), 1024);
        }
        for (int i = 0; i < tray.size(); i++) buf.put((byte) tray.get(i).number);
        return new BilliardsMotionPayload(pos.immutable(), rack, shot,
                java.util.Arrays.copyOf(buf.array(), buf.position()));
    }

    private static void pair(ByteBuffer target, double a, double b, int scale) {
        target.putShort((short) Math.round(Math.max(-32767, Math.min(32767, a * scale))));
        target.putShort((short) Math.round(Math.max(-32767, Math.min(32767, b * scale))));
    }

    /** Validate the whole frame before changing any client state, including the ordered tray. */
    private boolean matches(List<BallState> balls) {
        if (data.length == 0 || data[0] != balls.size()) return false;
        int offset = 1, pockets = 0;
        for (int i = 0; i < balls.size(); i++) {
            if (offset >= data.length) return false;
            int flags = data[offset++] & 255;
            int id = flags & 31;
            if (id != balls.get(i).id().number) return false;
            if ((flags & POCKET) != 0) {
                if ((flags & (ROLL | AIR)) != 0 || offset >= data.length) return false;
                int pocket = data[offset++];
                if (pocket != BallState.OFF_TABLE && (pocket < 0 || pocket > 5)) return false;
                if (pocket >= 0 && id != 0) pockets |= 1 << id;
            } else {
                offset += 12 + ((flags & ROLL) != 0 ? 12 : 0) + ((flags & AIR) != 0 ? 4 : 0);
            }
        }
        if (offset > data.length) return false;
        while (offset < data.length) {
            int id = data[offset++];
            if (id < 1 || id >= BallId.TOTAL_COUNT || (pockets & (1 << id)) == 0) return false;
            pockets &= ~(1 << id);
        }
        return pockets == 0;
    }

    public boolean apply(List<BallState> balls, List<BallId> tray) {
        if (!matches(balls)) return false;
        ByteBuffer buf = ByteBuffer.wrap(data);
        buf.get();
        for (int i = 0; i < balls.size(); i++) {
            BallState b = balls.get(i);
            int flags = buf.get() & 255;
            if ((flags & POCKET) != 0) {
                b.markPocketed(buf.get());
                continue;
            }
            b.placeOnTable(buf.getShort() / 8192.0, buf.getShort() / 8192.0);
            b.setRotation(buf.getShort(), buf.getShort(), buf.getShort(), buf.getShort());
            if ((flags & ROLL) != 0) {
                b.setVelocity(buf.getShort() / 1024.0, buf.getShort() / 1024.0);
                b.setSpinDirection(buf.getShort(), buf.getShort());
                b.setSpinTop(buf.getShort() / 32.0);
                b.setSpinSide(buf.getShort() / 32.0);
            }
            if ((flags & AIR) != 0) b.setVerticalMotion(buf.getShort() / 1024.0, buf.getShort() / 1024.0);
        }
        tray.clear();
        while (buf.hasRemaining()) tray.add(BallId.byNumber(buf.get()));
        return true;
    }
}
