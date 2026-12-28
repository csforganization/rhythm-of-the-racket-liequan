package io.github.hiroaaaa.ballsports.core.match;

/** Shared by the scoreboard, client hints and the doubles serve/receive order. */
final class ServiceRotation {
    private ServiceRotation() {}

    static boolean atDeuce(int a, int b, int target) {
        return a >= target - 1 && b >= target - 1;
    }

    static int pingPongServer(int initial, int a, int b, int target) {
        // At the first tie there have been target - 1 two-point service turns.
        // Keep their parity even when the configured target is even.
        int turns = atDeuce(a, b, target) ? a + b - (target - 1) : (a + b) / 2;
        return (initial + turns) & 1;
    }

    static int pingPongRemaining(int a, int b, int target) {
        return atDeuce(a, b, target) ? 1 : 2 - ((a + b) & 1);
    }

    static boolean rotateDoublesAfterPoint(int a, int b, int target) {
        return atDeuce(a, b, target) || ((a + b) & 1) == 0;
    }
}
