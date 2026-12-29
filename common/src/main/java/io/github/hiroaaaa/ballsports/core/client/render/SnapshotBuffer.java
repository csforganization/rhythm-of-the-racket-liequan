package io.github.hiroaaaa.ballsports.core.client.render;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** A short, client-only history of server poses. Packet arrival and local tick boundaries are independent. */
public final class SnapshotBuffer<T> {
    private static final int CAPACITY = 4;
    private static final double DELAY = 1.35;
    private final List<T> frames = new ArrayList<>(CAPACITY);
    private final int[] ticks = new int[CAPACITY];
    private final Supplier<T> factory;
    private int head, size, left, right;
    private double lastTime = Double.NaN, cursor, rate, fraction;
    private boolean received;

    public SnapshotBuffer(Supplier<T> factory) {
        this.factory = factory;
    }

    public void clear() {
        head = size = 0;
        lastTime = Double.NaN;
    }

    /** Returns a reusable slot to fill, or null if this update is already buffered. */
    public T append(int tick) {
        if (size > 0) {
            long gap = (long)tick - ticks[head];
            if (gap == 0) return null;
            if (gap < 0 || gap >= CAPACITY) clear();
        }
        if (size > 0) head = (head + 1) % CAPACITY;
        if (head == frames.size()) frames.add(factory.get());
        size = Math.min(size + 1, CAPACITY);
        ticks[head] = tick;
        received = true;
        return frames.get(head);
    }

    public void sample(double now) {
        if (size == 0) throw new IllegalStateException("Missing pose");
        double dt = now - lastTime;
        int latest = ticks[head];
        if (Double.isNaN(dt)) {
            int oldest = (head + CAPACITY + 1 - size) % CAPACITY;
            cursor = Math.max(ticks[oldest], latest - DELAY);
            rate = 1;
        } else if (dt < -.01 || dt > CAPACITY) {
            // A table that was out of view may still have the same last two packets.
            cursor = latest;
            rate = 1;
        } else {
            // Never rewind or run past a collision / change of direction that has not arrived.
            cursor = Math.min(latest, cursor + Math.max(0, dt) * rate);
            if (received && dt > 0) {
                double error = latest - DELAY - cursor;
                rate = 1 + Math.max(-.15, Math.min(.15, error * .12));
            }
        }
        lastTime = now;
        received = false;
        left = right = head;
        for (int n = 1; n < size && ticks[left] > cursor; n++) {
            right = left;
            left = (left + CAPACITY - 1) % CAPACITY;
        }
        fraction = left == right ? 1 : Math.max(0, (cursor - ticks[left]) / span());
    }

    public T from() { return frames.get(left); }
    public T to() { return frames.get(right); }
    public int span() { return ticks[right] - ticks[left]; }
    public double fraction() { return fraction; }
    public boolean atLatest() { return cursor >= ticks[head]; }
}
