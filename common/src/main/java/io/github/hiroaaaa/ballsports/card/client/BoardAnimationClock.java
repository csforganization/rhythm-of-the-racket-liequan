package io.github.hiroaaaa.ballsports.card.client;

/** One presentation clock per client world, shared by all visible boards. */
final class BoardAnimationClock {
    private double tick = Double.NaN;
    private double rate = 1;

    void reset() {
        tick = Double.NaN;
    }

    void freeze(long worldTick) {
        // Finish the last running tick once, even if the render fraction has wrapped.
        tick = Double.isNaN(tick) ? worldTick : tick + rate;
        rate = 0;
    }

    void advance(long worldTick) {
        double next = tick + rate;
        double error = worldTick - next;
        if (Double.isNaN(next) || Math.abs(error) > 10) {
            tick = worldTick;
            rate = 1;
            return;
        }
        // The server periodically corrects world time. Slew towards it without
        // skipping or replaying the part of the animation between two frames.
        tick = next;
        rate = 1 + Math.max(-.08, Math.min(.08, error / 10));
    }

    double sample(long worldTick, float partial) {
        return Double.isNaN(tick) ? worldTick + (double)partial : tick + rate * partial;
    }

    static double estateAge(double now, long start) {
        // Monopoly snapshots store the low 32 bits of both event timestamps.
        long whole = (long)now;
        return (int)(whole - start) + (now - whole);
    }
}
