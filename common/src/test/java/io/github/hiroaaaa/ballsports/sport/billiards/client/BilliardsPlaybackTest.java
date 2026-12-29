package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMotionPayload;
import net.minecraft.core.BlockPos;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BilliardsPlaybackTest {
    private static final TableDimensions DIMS = TableDimensions.STANDARD_CHINESE_EIGHT_BALL;
    private final BallState cue = new BallState(BallId.CUE_BALL, 0, 0);
    private final BallState target = new BallState(BallId.BALL_1, .15, 0);
    private final List<BallState> balls = Arrays.asList(cue, target);
    private final BilliardsPlayback playback = new BilliardsPlayback();

    @Test void contactKeepsTheReceivingBallStillAndBothCentersSeparated() {
        double diameter = DIMS.ballRadius() * 2;
        cue.setVelocity(4, 0);
        target.setPosition(.1 + diameter, 0);
        playback.receive(balls, 0, 2, 12, true);
        playback.sample(0);
        cue.setPosition(.1, 0);
        cue.stop();
        target.setPosition(.2 + diameter, 0);
        target.setVelocity(4, 0);
        playback.receive(balls, 0, 2, 13, true);
        for (int i = 0; i <= 12; i++) {
            playback.sample(i / 12.0);
            assertTrue(playback.pose(cue, DIMS));
            double x = playback.x;
            assertTrue(playback.pose(target, DIMS));
            assertTrue(playback.x - x >= diameter - 1e-8);
            if (i < 6) assertEquals(.1 + diameter, playback.x, 1e-8);
            else assertEquals(.1, x, 1e-8);
        }
        assertEquals(.2 + diameter, playback.x, 1e-8);
        assertEquals(.1, cue.x());
        assertEquals(.2 + diameter, target.x());
    }

    @Test void realCollisionAndCushionSamplesStayCloseToThePhysicsPath() {
        for (boolean rail : new boolean[]{false, true}) {
            cue.placeOnTable(rail ? DIMS.halfLength() - DIMS.ballRadius() - .091 : 0, .3);
            cue.setVelocity(4, 0);
            target.placeOnTable(.091 + DIMS.ballRadius() * 2, .3);
            List<BallState> reference = Arrays.asList(cue.copy(), target.copy());
            List<BallState> client = Arrays.asList(cue.copy(), target.copy());
            BilliardsPlayback view = new BilliardsPlayback();
            for (int sample = 0; sample <= 1; sample++) {
                if (sample > 0) BilliardsPhysics.step(balls, DIMS, .05);
                BilliardsMotionPayload packet = BilliardsMotionPayload.capture(BlockPos.ZERO,
                        5, 7, balls, Collections.emptyList());
                assertTrue(packet.apply(client, new ArrayList<>()));
                view.receive(client, 5, 7, sample, true);
            }
            view.sample(0);
            assertTrue(rail ? cue.vx() < 0 : target.vx() > 3);
            // Sample the same substep boundaries as the server for this 4 m/s shot.
            int steps = (int)Math.ceil(4 * .05 / (.25 * DIMS.ballRadius()));
            for (int i = 1; i <= steps; i++) {
                BilliardsPhysics.step(reference, DIMS, .05 / steps);
                view.sample(i / (double)steps);
                assertTrue(view.pose(client.get(0), DIMS));
                double x = view.x;
                assertEquals(reference.get(0).x(), x, .004, "cue at " + i);
                assertTrue(x <= DIMS.halfLength() - DIMS.ballRadius() + .001);
                assertTrue(view.pose(client.get(1), DIMS));
                assertEquals(reference.get(1).x(), view.x, .004, "target at " + i);
                if (!rail) assertTrue(view.x - x > DIMS.ballRadius() * 2 - .001);
            }
        }
    }

    @Test void interruptedShotCannotCarryMotionIntoTheNextOne() {
        cue.setVelocity(1, 0);
        playback.receive(balls, 3, 2, 12, true);
        playback.sample(11);
        cue.setPosition(.05, 0);
        playback.receive(balls, 3, 2, 13, true);
        playback.sample(11.4);
        playback.pose(cue, DIMS);
        assertEquals(.02, playback.x, 1e-7);
        cue.placeOnTable(-.5, 0);
        cue.setVelocity(0, 2);
        playback.receive(balls, 3, 3, 14, true);
        playback.sample(11.5);
        assertTrue(playback.pose(cue, DIMS));
        assertEquals(-.5, playback.x);
        target.markPocketed(BallState.OFF_TABLE);
        playback.receive(balls, 3, 3, 15, true);
        playback.sample(11.6);
        assertFalse(playback.pose(target, DIMS));
    }

    @Test void reboundReachesTheRailEvenWhenTheEndpointsCoincide() {
        double edge = DIMS.halfWidth() - DIMS.ballRadius();
        cue.setPosition(.4, edge - .1);
        cue.setVelocity(0, 4);
        playback.receive(balls, 1, 4, 90, true);
        playback.sample(10);
        cue.setVelocity(0, -4);
        playback.receive(balls, 1, 4, 91, true);
        playback.sample(10.5);
        assertTrue(playback.pose(cue, DIMS));
        assertEquals(edge, playback.z, 1e-7);
        playback.sample(10.5);
        playback.pose(cue, DIMS);
        assertEquals(edge, playback.z, 1e-7);
        playback.sample(12);
        playback.pose(cue, DIMS);
        assertEquals(cue.z(), playback.z, 1e-7);
    }

    @Test void lastBallEntersItsOwnPocketOnceAndARerackCannotReplayIt() {
        PocketZone pocket = DIMS.pockets().get(5);
        target.setPosition(0, .58);
        target.setVelocity(0, 1.25);
        target.setSpinSide(38);
        Quaternionf atPocket = new Quaternionf().rotationY(38 * .05f);
        playback.receive(balls, 3, 19, 32, true);
        playback.sample(5);
        target.markPocketed(5);
        playback.receive(balls, 3, 19, 33, false);
        playback.sample(5.5);
        assertTrue(playback.pose(target, DIMS));
        assertTrue(playback.z > .58 && playback.z < pocket.z());
        assertTrue(playback.y < 0);
        playback.sample(7);
        assertFalse(playback.pose(target, DIMS));
        assertEquals(1, Math.abs(atPocket.dot(playback.trayRotation(target.id(), 0, -25))), 1e-6);
        Quaternionf onTray = new Quaternionf().rotationZ((float)Math.toRadians(-25));
        assertEquals(1, Math.abs(onTray.dot(playback.trayRotation(target.id(), 1, -25))), 1e-6);
        target.placeOnTable(.375, 0);
        playback.receive(balls, 4, 20, 34, false);
        playback.sample(7.1);
        assertTrue(playback.pose(target, DIMS));
        assertEquals(.375, playback.x);
        assertEquals(0, playback.z);
        assertEquals(1, playback.trayRotation(target.id(), 0, -25).w(), 1e-6);
    }

    @Test void fastSpinCanTurnMoreThanHalfARevolutionWithoutReversing() {
        cue.setSpinSide(180);
        playback.receive(balls, 0, 1, 0, true);
        playback.sample(0);
        cue.advanceRotation(.05);
        playback.receive(balls, 0, 1, 1, true);
        playback.sample(.5);
        playback.pose(cue, DIMS);
        assertEquals(Math.sin(2.25), playback.rotation.y(), 1e-5);
        assertEquals(Math.cos(2.25), playback.rotation.w(), 1e-5);
        assertEquals(1, playback.rotation.lengthSquared(), 1e-6);
    }

    @Test void compressedMotionRemainsSmoothForAllTableSizesWithUnevenArrivals() {
        for (BilliardsGameMode mode : BilliardsGameMode.values()) {
            TableDimensions dims = mode == BilliardsGameMode.SNOOKER ? TableDimensions.snooker() : DIMS;
            List<BallState> source = new BilliardsMatchEngine(mode, BilliardsMatchFormat.SINGLES, dims).balls();
            List<BallState> received = new ArrayList<>();
            for (BallState b : source) received.add(b.copy());
            BallState sourceCue = source.get(0);
            sourceCue.setVelocity(.46, 0);
            BilliardsPlayback view = new BilliardsPlayback();
            double last = -10;
            int updates = 0, rendered = 0;
            for (int i = 0; i < 180; i++) {
                int delivered = i / 6 + 1;
                if (delivered % 13 == 6) delivered--;
                while (updates < delivered) {
                    BilliardsPhysics.step(source, dims, .05);
                    BilliardsMotionPayload data = BilliardsMotionPayload.capture(BlockPos.ZERO,
                            3, 4, source, Collections.emptyList());
                    assertTrue(data.apply(received, new ArrayList<>()));
                    view.receive(received, 3, 4, ++updates, true);
                }
                view.sample(12_000_000 + i / 6.);
                assertTrue(view.pose(received.get(0), dims));
                assertTrue(view.x >= last && view.x <= received.get(0).x() + 1e-7, mode.name());
                if (view.x > last) rendered++;
                last = view.x;
                for (BallState ball : received) {
                    assertTrue(view.pose(ball, dims));
                    assertEquals(1, view.rotation.lengthSquared(), 1e-5);
                }
            }
            assertTrue(rendered > 155, mode + " moving frames " + rendered);
        }
    }
}
