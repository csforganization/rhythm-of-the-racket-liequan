package io.github.hiroaaaa.ballsports.core.match;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServiceRotationTest {
    @Test
    void allTargetsKeepSinglesAndDoublesInStepThroughRepeatedTies() {
        for (int target = 5; target <= 50; target++) {
            for (int initial = 0; initial <= 1; initial++) {
                int server = initial;
                int left = 2;
                int a = 0;
                int b = 0;
                for (int point = 0; point < 2 * target + 12; point++) {
                    String state = "target " + target + ", " + a + "-" + b;
                    assertEquals(server, ServiceRotation.pingPongServer(initial, a, b, target), state);
                    assertEquals(left, ServiceRotation.pingPongRemaining(a, b, target), state);
                    if ((point & 1) == 0) a++; else b++;
                    boolean changed = --left == 0;
                    if (changed) {
                        server ^= 1;
                        left = b < target - 1 ? 2 : 1;
                    }
                    assertEquals(changed, ServiceRotation.rotateDoublesAfterPoint(a, b, target), state);
                }
            }
        }
    }

    @Test
    void deuceNeedsBothSidesAtGamePoint() {
        assertFalse(ServiceRotation.atDeuce(4, 3, 5));
        assertTrue(ServiceRotation.atDeuce(4, 4, 5));
        assertTrue(ServiceRotation.atDeuce(4, 5, 5));
        assertFalse(ServiceRotation.atDeuce(10, 10, 21));
        assertFalse(ServiceRotation.atDeuce(20, 19, 21));
        assertTrue(ServiceRotation.atDeuce(20, 20, 21));
        assertEquals(2, ServiceRotation.pingPongRemaining(10, 10, 21));
        assertFalse(ServiceRotation.rotateDoublesAfterPoint(10, 11, 21));
    }

    @Test
    void standardGameStillAlternatesFromTenAll() {
        assertEquals(1, ServiceRotation.pingPongServer(0, 10, 9, 11));
        assertEquals(0, ServiceRotation.pingPongServer(0, 10, 10, 11));
        assertEquals(1, ServiceRotation.pingPongServer(0, 10, 11, 11));
        assertEquals(0, ServiceRotation.pingPongServer(0, 11, 11, 11));
        assertEquals(1, ServiceRotation.pingPongRemaining(10, 10, 11));
    }
}
