package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.Monopoly;
import org.junit.jupiter.api.Test;

import static io.github.hiroaaaa.ballsports.card.client.BoardAnimationClock.estateAge;
import static org.junit.jupiter.api.Assertions.*;

class BoardAnimationClockTest {
    @Test void frameFractionsRemainVisibleAfterLongWorldUptime() {
        long worldTick=12_000_000L;
        BoardAnimationClock clock=new BoardAnimationClock();
        clock.advance(worldTick);
        float legacy=(float)(worldTick+.25f);
        assertEquals((float)worldTick,legacy);
        assertEquals(worldTick+.25,clock.sample(worldTick,.25f),1e-7);
    }

    @Test void frameFractionsSurviveWorldUptimeAndSnapshotRollover() {
        for (long start : new long[]{0, 12_000_000, Integer.MAX_VALUE - 8L, (1L << 32) + 80}) {
            Monopoly server = new Monopoly();
            server.start(15, start);
            server.changed = start - 2;
            Monopoly client = new Monopoly();
            client.restore(server.snapshot());
            BoardAnimationClock clock = new BoardAnimationClock();
            double last = -1;
            for (int tick = 0; tick < 24; tick++) {
                clock.advance(start + tick);
                for (int frame = 0; frame < 6; frame++) {
                    float partial = frame / 6f;
                    double time = clock.sample(start + tick, partial);
                    double age = estateAge(time, client.since);
                    assertTrue(age > last);
                    assertEquals(tick + frame / 6.0, age, 1e-6);
                    assertEquals(age + 2, estateAge(time, client.changed), 1e-6);
                    last = age;
                }
            }
        }
    }

    @Test void smallClockCorrectionsNeverReplayOrSkipAnimationFrames() {
        BoardAnimationClock clock = new BoardAnimationClock();
        long start = 12_000_000;
        double previous = start - .125;
        for (int tick = 0; tick < 220; tick++) {
            long server = start + tick + (tick < 20 ? 0 : tick < 40 ? -1 : tick < 60 ? 2 : 0);
            clock.advance(server);
            for (int frame = 0; frame < 8; frame++) {
                double now = clock.sample(server, frame / 8f);
                assertEquals(.125, now - previous, .010001);
                previous = now;
            }
        }
        assertEquals(start + 220, previous + .125, 1e-5);
    }

    @Test void freezingCompletesJustOneTickAndResumesAtTheSameInstant() {
        BoardAnimationClock clock = new BoardAnimationClock();
        clock.freeze(1000);
        assertEquals(1000, clock.sample(1000, .7f));
        clock.advance(1000);
        clock.advance(1002);
        double end = clock.sample(1002, 1);
        for (int i = 0; i < 30; i++) {
            clock.freeze(1002);
            assertEquals(end, clock.sample(1002, 0));
            assertEquals(end, clock.sample(1002, 1));
        }
        clock.advance(1003);
        assertEquals(end, clock.sample(1003, 0));
        assertTrue(clock.sample(1003, .2f) > end);
    }

    @Test void repeatedFramesAndPausesDoNotAdvanceTimeOrRetainAnotherWorld() {
        BoardAnimationClock clock = new BoardAnimationClock();
        clock.advance(1000);
        clock.advance(1002);
        double paused = clock.sample(1002, .5f);
        for (int frame = 0; frame < 200; frame++) assertEquals(paused, clock.sample(1002, .5f));
        double end = clock.sample(1002, 1);
        clock.advance(1003);
        assertEquals(end, clock.sample(1003, 0));
        clock.reset();
        assertEquals(20_000_000.25, clock.sample(20_000_000, .25f));
        clock.advance(20_000_000);
        assertEquals(20_000_000.25, clock.sample(20_000_000, .25f));
        clock.advance(100);
        assertEquals(100.5, clock.sample(100, .5f));
    }
}
