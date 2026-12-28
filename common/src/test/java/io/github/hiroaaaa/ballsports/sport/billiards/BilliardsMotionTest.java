package io.github.hiroaaaa.ballsports.sport.billiards;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMotionPayload;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BilliardsMotionTest {
    private static final BlockPos POS = new BlockPos(-300, -55, 218);

    @Test void fullRacksPreserveFlightRotationAndPocketsWithoutSharingTheLiveTable() {
        for (BilliardsGameMode mode : BilliardsGameMode.values()) {
            BilliardsMatchEngine engine = new BilliardsMatchEngine(mode, BilliardsMatchFormat.DOUBLES,
                    mode == BilliardsGameMode.SNOOKER ? TableDimensions.snooker() : TableDimensions.STANDARD_CHINESE_EIGHT_BALL);
            List<BallState> source = engine.balls();
            List<BallState> target = new ArrayList<>();
            for (BallState ball : source) target.add(new BallState(ball.id(), -1, -1));
            List<BallId> tray = Arrays.asList(source.get(3).id(), source.get(2).id());
            source.get(2).markPocketed(4);
            source.get(3).markPocketed(0);
            source.get(4).markPocketed(BallState.OFF_TABLE);
            BallState cue = source.get(0);
            cue.setPosition(-1.70234, 0.48219);
            cue.setVelocity(-10.41, 2.136);
            cue.setVerticalMotion(0.321, -0.245);
            cue.setSpinTop(-310.26);
            cue.setSpinSide(211.37);
            cue.setSpinDirection(-2, 3);
            cue.setRotation(1, -2, 3, -4);
            BallState original = cue.copy();
            BilliardsMotionPayload frame = BilliardsMotionPayload.capture(POS, 11, 74, source, tray);
            cue.markPocketed(5);
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                BilliardsMotionPayload.CODEC.encode(buf, frame);
                assertTrue(buf.readableBytes() < 450);
                frame = BilliardsMotionPayload.CODEC.decode(buf);
                assertFalse(buf.isReadable());
            } finally {
                buf.release();
            }
            assertEquals(POS, frame.pos);
            assertEquals(11, frame.rack);
            assertEquals(74, frame.shot);
            List<BallId> received = new ArrayList<>();
            assertTrue(frame.apply(target, received));
            assertEquals(tray, received);
            for (int i = 0; i < source.size(); i++) {
                BallState a = i == 0 ? original : source.get(i);
                BallState b = target.get(i);
                assertEquals(a.id(), b.id());
                assertEquals(a.pocketId(), b.pocketId());
                if (a.isPocketed()) continue;
                assertEquals(a.x(), b.x(), 0.000062);
                assertEquals(a.z(), b.z(), 0.000062);
                assertEquals(a.y(), b.y(), 0.0005);
                assertEquals(a.vx(), b.vx(), 0.0005);
                assertEquals(a.vz(), b.vz(), 0.0005);
                assertEquals(a.vy(), b.vy(), 0.0005);
                assertEquals(a.rotationX(), b.rotationX(), 0.00004);
                assertEquals(a.rotationY(), b.rotationY(), 0.00004);
                assertEquals(a.rotationZ(), b.rotationZ(), 0.00004);
                assertEquals(a.rotationW(), b.rotationW(), 0.00004);
                assertEquals(a.angularX(), b.angularX(), 0.03);
                assertEquals(a.angularY(), b.angularY(), 0.03);
                assertEquals(a.angularZ(), b.angularZ(), 0.03);
            }
            assertTrue(BilliardsMotionPayload.capture(POS, 11, 74, source, tray).apply(target, received));
            assertEquals(5, target.get(0).pocketId());
            assertEquals(0, target.get(0).speed());
        }
    }

    @Test void missingTrayTailDoesNotMoveTheCueOrLoseThePreviousTray() {
        BallState object = new BallState(BallId.BALL_1, 0, 0);
        object.markPocketed(4);
        BilliardsMotionPayload sample = BilliardsMotionPayload.capture(POS, 3, 9,
                Arrays.asList(new BallState(BallId.CUE_BALL, 0, 0), object), new ArrayList<BallId>());
        BallState cue = new BallState(BallId.CUE_BALL, -1, 0);
        BallState untouched = new BallState(BallId.BALL_1, 1, 0);
        List<BallId> tray = new ArrayList<BallId>(Arrays.asList(BallId.BALL_1));
        assertFalse(sample.apply(Arrays.asList(cue, untouched), tray));
        assertEquals(-1, cue.x());
        assertFalse(untouched.isPocketed());
        assertEquals(Arrays.asList(BallId.BALL_1), tray);
    }

    @Test void incompleteSamplesAndDifferentRacksDoNotPartiallyChangeTheView() {
        BallState cue = new BallState(BallId.CUE_BALL, 0.5, 0.5);
        BallState object = new BallState(BallId.BALL_1, 0, 0);
        List<BallState> target = Arrays.asList(cue, object);
        List<BallId> tray = new ArrayList<>();
        BilliardsMotionPayload sample = BilliardsMotionPayload.capture(POS, 0, 0,
                Arrays.asList(new BallState(BallId.CUE_BALL, 0, 0), new BallState(BallId.BALL_2, 0, 0)), tray);
        assertFalse(sample.apply(target, tray));
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeBlockPos(POS);
            buf.writeVarInt(0);
            buf.writeVarInt(0);
            buf.writeByteArray(new byte[]{2, 0, 1});
            assertFalse(BilliardsMotionPayload.CODEC.decode(buf).apply(target, tray));
        } finally {
            buf.release();
        }
        assertFalse(BilliardsMotionPayload.capture(POS, 0, 0, target, Arrays.asList(BallId.BALL_1)).apply(target, tray));
        assertEquals(0.5, cue.x());
        assertTrue(tray.isEmpty());
    }
}
