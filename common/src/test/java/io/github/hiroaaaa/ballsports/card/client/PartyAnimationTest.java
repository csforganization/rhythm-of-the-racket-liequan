package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.MinigameCameraPreset;
import io.github.hiroaaaa.ballsports.card.PartyArena;
import io.github.hiroaaaa.ballsports.card.StarlightParty;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class PartyAnimationTest {
    private final PartyAnimation frame = new PartyAnimation();
    private final StarlightParty party = new StarlightParty();
    private final PartyArena arena = party.arena;
    private final PartyArena previous = new PartyArena();

    @Test void phaseProgressCannotReplayWhenLocalFractionsWrapBetweenPackets() {
        party.start(15, new Random(27));
        for (int phase : new int[]{StarlightParty.DICE, StarlightParty.WALK, StarlightParty.INTRO, StarlightParty.RETURN}) {
            party.phase = phase;
            double last = -1;
            for (int i = 0; i < 108; i++) {
                // First packet at 66% of a local tick. Several local frames straddle each packet.
                double now = 12_000_000.66 + i / 6.0;
                party.age = (i + (i % 25 == 6 ? -1 : 0)) / 6;
                frame.update(party, previous, now, false);
                assertEquals(i / 6.0, frame.age, 1e-7);
                assertTrue(frame.age > last);
                last = frame.age;
                frame.update(party, previous, now, false);
                assertEquals(last, frame.age, 0);
            }
        }
    }

    @Test void releasingTheDieKeepsItsHeadingThenSettlesWithoutSpinningBack() {
        double now = 12_000_000.27;
        party.phase = StarlightParty.ROLL;
        frame.update(party, previous, now, false);
        double idle = Math.IEEEremainder(frame.diceAngle(), 2 * Math.PI);
        party.phase = StarlightParty.DICE;
        frame.update(party, previous, now, false);
        assertEquals(idle, frame.diceAngle(), 1e-8);
        double angle = idle;
        for (int i = 1; i <= 108; i++) {
            party.age = i / 6;
            frame.update(party, previous, now + i / 6.0, false);
            assertTrue(frame.diceAngle() >= angle);
            angle = frame.diceAngle();
        }
        assertEquals(2 * Math.PI, angle, 1e-8);
    }

    @Test void aGapOrWorldTimeCorrectionCannotRewindTheSamePhase() {
        party.phase = StarlightParty.DICE;
        party.age = 3;
        frame.update(party, previous, 1.1, false);
        frame.update(party, previous, 1.7, false);
        frame.update(party, previous, 14, false);
        assertEquals(3.6, frame.age, 1e-8);
        frame.update(party, previous, 11, false);
        assertEquals(3.6, frame.age, 1e-8);
        party.age = 12;
        frame.update(party, previous, 35, false);
        assertEquals(12, frame.age);
    }

    @Test void jumpDoesNotPlayItsFirstTickTwice() {
        double previous = 12;
        for (int tick = 12; tick >= 0; tick--) {
            for (int frame = 0; frame < 8; frame++) {
                double ticks = PartyRenderer.countdown(tick == 12 ? 0 : tick + 1, tick, frame / 8., true);
                assertTrue(ticks <= previous && ticks >= 0);
                previous = ticks;
            }
        }
        assertEquals(0, PartyRenderer.countdown(1, 0, 1, true));
    }

    @Test void consecutiveStraightMovesKeepTheirSpeedOnlyAcrossUninterruptedTiles() {
        party.phase = StarlightParty.WALK;
        party.star = 10;
        double h = 1e-5;
        for (int tile = 1; tile <= 14; tile++) {
            party.from = tile - 1;
            party.pos[0] = tile;
            party.steps = 14 - tile;
            frame.update(party, previous, tile * 6., false);
            assertEquals(0, frame.walkProgress(0));
            assertEquals(1, frame.walkProgress(1));
            double start = frame.walkProgress(h) / h;
            double end = (1 - frame.walkProgress(1 - h)) / h;
            if (tile == 5) assertEquals(.8, start, 1e-4);
            if (tile == 1 || tile == 2 || tile == 8 || tile == 10 || tile == 13 || tile == 14)
                assertEquals(0, end, 1e-4);
            else assertEquals(.8, end, 1e-4);
            for (int i = 1; i <= 100; i++)
                assertTrue(frame.walkProgress(i / 100.) > frame.walkProgress((i - 1) / 100.));
        }
    }

    @Test void crossingAFrameBoundaryPreservesSubtickTimeForBothWalkingSpeeds() {
        for (boolean quick : new boolean[]{false, true}) for (double offset : new double[]{-.12, .34}) {
            int duration = quick ? 4 : 6;
            party.round++;
            party.phase = StarlightParty.WALK;
            party.from = 3;
            party.pos[0] = 4;
            party.steps = 5;
            party.age = duration - 1;
            frame.update(party, previous, 10, quick);
            frame.update(party, previous, 10.62 + offset, quick);
            assertEquals(duration, frame.walkTicks);
            double before = frame.walkProgress(frame.age / duration);
            party.from = 4;
            party.pos[0] = 5;
            party.steps--;
            party.age = 0;
            frame.update(party, previous, 11 + offset, quick);
            assertEquals(offset, frame.age, 1e-8);
            double step = 1 + frame.walkProgress(frame.age / duration) - before;
            assertTrue(step > .28 / duration && step < .41 / duration, "crossing distance " + step);
            frame.update(party, previous, 11 + offset, quick);
            assertEquals(offset, frame.age, 1e-8);
            frame.update(party, previous, 11.6, quick);
            assertEquals(.6, frame.age, 1e-8);
        }
    }

    @Test void consecutiveWalksRestartEvenIfFirstFrameOfANewStepIsMissed() {
        party.phase = StarlightParty.WALK;
        party.pos[0] = 2;
        party.from = 1;
        party.age = 1;
        frame.update(party, previous, 1, false);
        frame.update(party, previous, 1.8, false);
        assertEquals(1.8, frame.age, 1e-8);
        party.from = 2;
        party.pos[0] = 3;
        frame.update(party, previous, 2, false);
        assertEquals(1, frame.age);
    }

    @Test void racerCameraAndFiguresMoveTogetherAcrossLateAndBatchedPackets() {
        party.phase = StarlightParty.PLAY;
        arena.startGame(15, 1, PartyArena.RACE, new Random(2), 0, -1);
        double lastX = -450;
        int moving = 0;
        for (int i = 0; i < 500; i++) {
            int delivered = i / 6;
            if (delivered % 19 == 4) delivered--;
            while (arena.time < delivered) {
                previous.copyFrom(arena);
                arena.time++;
                for (int seat = 0; seat < 4; seat++) arena.x[seat] += 5;
            }
            frame.update(party, previous, 12_000_000.66 + i / 6.0, false);
            double x = frame.before().x[0] + (frame.after().x[0] - frame.before().x[0]) * frame.fraction();
            assertTrue(x >= lastX && x <= arena.x[0]);
            assertEquals(x * .00045, frame.track(MinigameCameraPreset.RACE), 1e-8);
            if (x > lastX) moving++;
            lastX = x;
        }
        assertTrue(moving > 460, "animated frames " + moving);
        arena.startGame(15, 2, PartyArena.REDLIGHT, new Random(11), 0, -1);
        frame.update(party, previous, 12_000_084.1, false);
        assertEquals(PartyArena.REDLIGHT, frame.before().game);
        assertEquals(0, frame.after().time);
        assertEquals(MinigameCameraPreset.REDLIGHT.track(arena), frame.track(MinigameCameraPreset.REDLIGHT));
    }

    @Test void allMinigamesKeepLiveInputsSeparateFromTheSampledArena() {
        for (int game = 0; game < PartyArena.GAME_COUNT; game++) {
            Random rng = new Random(4);
            party.phase = StarlightParty.PLAY;
            party.round++;
            arena.startGame(15, party.round, game, rng, 0, -1);
            for (int tick = 0; tick < 90; tick++) {
                frame.update(party, previous, tick, false);
                int captured = frame.after().x[1];
                previous.copyFrom(arena);
                if (arena.tick(rng, 15, 3)) break;
                assertEquals(captured, frame.after().x[1]);
                assertEquals(game, frame.before().game);
                assertTrue(frame.fraction() >= 0 && frame.fraction() <= 1);
            }
        }
    }
}
