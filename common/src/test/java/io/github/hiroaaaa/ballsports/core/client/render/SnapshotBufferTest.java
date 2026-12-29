package io.github.hiroaaaa.ballsports.core.client.render;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SnapshotBufferTest {
    private final SnapshotBuffer<int[]> samples = new SnapshotBuffer<>(() -> new int[1]);

    private double position(double now) {
        samples.sample(now);
        return samples.from()[0] + samples.span() * samples.fraction();
    }

    @Test void aPauseDuplicateOrLongGapCannotReplayACompletedSegment() {
        samples.append(70)[0] = 70;
        assertEquals(70, position(20));
        samples.append(71)[0] = 71;
        assertEquals(70.5, position(20.5));
        assertNull(samples.append(71));
        for (int i = 0; i < 240; i++) assertEquals(70.5, position(20.5));
        assertEquals(71, position(22));
        assertEquals(71, position(200));
        assertEquals(71, position(201));
        assertTrue(samples.atLatest());
        samples.append(190)[0] = 190;
        assertEquals(190, position(201.1));
        samples.append(0)[0] = 0;
        assertEquals(0, position(201.2));
    }

    @Test void firstBatchedFramesStartAtTheOldestAvailablePoseWithoutAStall() {
        samples.append(9)[0] = 9;
        samples.append(10)[0] = 10;
        assertEquals(9, position(20));
        assertEquals(9.1, position(20.1), 1e-7);
        samples.clear();
        samples.append(17)[0] = 17;
        assertEquals(17, position(21));
    }

    @Test void jitterAcrossTheTickBoundaryDoesNotGrowTheBufferOrReverseMovement() {
        Set<int[]> slots = new HashSet<>();
        int next = 0;
        double last = 0;
        for (int frame = 0; frame < 3000; frame++) {
            double time = frame / 7.2;
            int delivered = (int)(time + .32 * Math.sin(time * 1.5));
            while (next <= delivered) {
                int[] entry = samples.append(next);
                slots.add(entry);
                entry[0] = next++;
            }
            double x = position(time + 12_000_000);
            assertTrue(x >= last && x <= delivered);
            assertTrue(delivered - x < 2);
            assertEquals(x, position(time + 12_000_000));
            last = x;
        }
        assertEquals(4, slots.size());
    }
}
