package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.client.render.SnapshotBuffer;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import org.joml.Quaternionf;

import java.util.List;

/** One playback cursor for the entire rack, including both sides of a contact. */
final class BilliardsPlayback {
    private static final class Pose {
        double x, y, z, vx, vz, wx, wy, wz;
        final Quaternionf rotation = new Quaternionf();
        int pocket;
        boolean resting;

        void set(BallState ball) {
            x = ball.x();
            y = ball.y();
            z = ball.z();
            vx = ball.vx();
            vz = ball.vz();
            wx = ball.angularX();
            wy = ball.angularY();
            wz = ball.angularZ();
            rotation.set((float)ball.rotationX(), (float)ball.rotationY(),
                    (float)ball.rotationZ(), (float)ball.rotationW());
            pocket = ball.pocketId();
            resting = vx == 0 && vz == 0 && y == 0 && ball.vy() == 0 && wx == 0 && wy == 0 && wz == 0;
        }
    }

    private final SnapshotBuffer<Pose[]> samples = new SnapshotBuffer<>(() -> new Pose[BallId.TOTAL_COUNT]);
    private final Quaternionf[] pocketTurns = new Quaternionf[BallId.TOTAL_COUNT];
    private int rack, shot, sequence, count;
    private boolean playing, finishing;
    private final Quaternionf correction = new Quaternionf();
    final Quaternionf rotation = new Quaternionf();
    double x, y, z;

    void receive(List<BallState> balls, int rack, int shot, int sequence, boolean moving) {
        if (this.rack != rack || this.shot != shot || count != balls.size()) {
            samples.clear();
            if (this.rack != rack || count != balls.size()) java.util.Arrays.fill(pocketTurns, null);
            this.rack = rack;
            this.shot = shot;
            count = balls.size();
            playing = finishing = false;
        }
        if ((!moving && !playing) || ((playing || finishing) && this.sequence == sequence)) return;
        finishing = !moving;
        playing = moving;
        this.sequence = sequence;
        Pose[] frame = samples.append(sequence);
        if (frame == null) return;
        for (int i = 0; i < balls.size(); i++) {
            BallState ball = balls.get(i);
            int id = ball.id().number;
            if (frame[id] == null) frame[id] = new Pose();
            frame[id].set(ball);
        }
    }

    void sample(double now) {
        if (!playing && !finishing) return;
        samples.sample(now);
        if (finishing && samples.atLatest()) {
            finishing = false;
            samples.clear();
        }
    }

    /** False once the ball has left the cloth. The tray takes over on that same frame. */
    boolean pose(BallState ball, TableDimensions dims) {
        if (!playing && !finishing) {
            if (ball.isPocketed()) return false;
            x = ball.x();
            y = ball.y();
            z = ball.z();
            rotation.set((float)ball.rotationX(), (float)ball.rotationY(),
                    (float)ball.rotationZ(), (float)ball.rotationW());
            return true;
        }
        int id = ball.id().number;
        Pose a = samples.from()[id], b = samples.to()[id];
        double u = samples.fraction();
        if (a.pocket != -1) return false;
        if (b.pocket == -1) pocketTurns[id] = null;
        if (a == b || (a.resting && b.resting && b.pocket == -1 && a.x == b.x && a.z == b.z
                && a.rotation.equals(b.rotation))) {
            x = a.x;
            y = a.y;
            z = a.z;
            rotation.set(a.rotation);
            return true;
        }
        double dt = BilliardsPhysics.TABLE_TICK_SECONDS * samples.span();
        if (b.pocket != -1) {
            if (b.pocket < 0 || b.pocket >= dims.pockets().size()) return false;
            PocketZone pocket = dims.pockets().get(b.pocket);
            x = a.x + (pocket.x() - a.x) * u;
            z = a.z + (pocket.z() - a.z) * u;
            y = a.y * (1 - u) - u * u * (dims.ballRadius() + .02 / BilliardsCueGeometry.BLOCKS_PER_METER);
            spin(rotation, a, dt * u);
            if (id != 0 && pocketTurns[id] == null) {
                pocketTurns[id] = new Quaternionf();
                spin(pocketTurns[id], a, dt);
            }
            return true;
        }
        double dx = b.x - a.x, dz = b.z - a.z;
        x = a.x + dx * u;
        z = a.z + dz * u;
        y = a.y + (b.y - a.y) * u;
        if (a.y > 0 || b.y > 0) y += .5 * BilliardsPhysics.GRAVITY * dt * dt * u * (1 - u);

        // Infer the instant of an impulse from displacement and the two endpoint velocities.
        // The triangular correction vanishes at both samples, including after a rail rebound.
        double ix = (a.vx - b.vx) * dt, iz = (a.vz - b.vz) * dt;
        double impulse = ix * ix + iz * iz;
        if (samples.span() == 1 && impulse > .0001) {
            double contact = ((dx - b.vx * dt) * ix + (dz - b.vz * dt) * iz) / impulse;
            if (contact > 0 && contact < 1) {
                double correction = Math.min(u, contact) - u * contact;
                x += ix * correction;
                z += iz * correction;
            }
        }
        // Preserve full turns at break speed. Resolve the small angular error at the next sample.
        spin(rotation, a, dt * u);
        spin(correction, b, dt * (u - 1));
        rotation.slerp(correction, (float)u);
        return true;
    }

    /** Continue from the pocket pose and finish aligned with the tilted tray. */
    Quaternionf trayRotation(BallId ball, float progress, float tiltDegrees) {
        rotation.rotationZ((float)Math.toRadians((tiltDegrees - 720) * progress));
        Quaternionf entry = pocketTurns[ball.number];
        if (entry != null) rotation.mul(correction.identity().slerp(entry, 1 - progress));
        return rotation;
    }

    private static void spin(Quaternionf result, Pose pose, double dt) {
        if (dt == 0 || (pose.wx == 0 && pose.wy == 0 && pose.wz == 0)) {
            result.set(pose.rotation);
        } else {
            result.identity().integrate((float)dt, (float)pose.wx, (float)pose.wy, (float)pose.wz)
                    .mul(pose.rotation);
        }
    }
}
