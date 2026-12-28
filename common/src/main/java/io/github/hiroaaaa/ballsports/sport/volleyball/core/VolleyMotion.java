package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import net.minecraft.world.phys.Vec3;
import static io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.*;

public final class VolleyMotion {
    public Vec3 previous, position, velocity;
    private Vec3 tracked;
    private float prevSpin, spin;

    public void track(Vec3 target) {
        tracked = target;
    }

    public float spin(float delta) {
        return prevSpin+(spin-prevSpin)*delta;
    }

    public void tick(Vec3 start, Vec3 motion, Shot shot, boolean bouncing, boolean hold, double wind) {
        previous = position = start;
        prevSpin = spin;
        spin += shot==Shot.SPIKE ? 49 : shot==Shot.SET ? 9 : shot==Shot.SERVE ? 2 : 6;
        if (tracked!=null) {
            position = start.distanceToSqr(tracked)>9 ? tracked : start.lerp(tracked,.35);
            tracked = null;
        }
        velocity = motion;
        if (hold) return;
        int steps = substeps(motion.length());
        Vec3 step = motion.scale(1.0/steps);
        for (int i=0;i<steps;i++) position = position.add(step);
        velocity = motion.scale(bouncing ? .94 : DRAG).add(bouncing ? 0 : wind,-GRAVITY,0);
    }
}
