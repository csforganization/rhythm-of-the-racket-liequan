package io.github.hiroaaaa.ballsports.sport.volleyball;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.WeakHashMap;

public final class VolleyDive {
    private static final Map<Player,VolleyDive> DIVES = new WeakHashMap<>();
    private final int start;
    private final Vec3 direction;
    private final Shot shot;
    private boolean saved, cancelled;

    private VolleyDive(Player p, int side, int forward) {
        start = p.tickCount;
        shot = side > 0 ? Shot.DIVE_LEFT : Shot.DIVE_RIGHT;
        Vec3 look = Vec3.directionFromRotation(0,p.getYRot());
        direction = new Vec3(look.z*side,0,-look.x*side).add(look.scale(.35*Integer.signum(forward))).normalize();
    }

    static void begin(Player p, int side, int forward) {
        VolleyDive old = DIVES.get(p);
        int remaining = old == null ? 0 : old.start + VolleyballMatchLogic.DIVE + VolleyballMatchLogic.RECOVERY - p.tickCount;
        if (p.isPassenger() || p.getAbilities().flying || VolleyballMatchLogic.dive(true,true,p.onGround(),
                remaining,true,side>0,side<0)==0) return;
        VolleyDive dive = new VolleyDive(p,side,forward);
        DIVES.put(p,dive);
        ModNetworking.broadcastEntityAnim((ServerLevel)p.level(),p,(byte)(10+dive.shot.ordinal()),null,null,1,12,0);
    }

    static void cancel(Player p) {
        VolleyDive dive = DIVES.get(p);
        if (dive!=null) dive.cancelled = true;
    }

    public static void tick(Player p) {
        VolleyDive dive = DIVES.get(p);
        if (dive == null) return;
        int t = p.tickCount-dive.start;
        if (t >= VolleyballMatchLogic.DIVE + VolleyballMatchLogic.RECOVERY) {
            DIVES.remove(p);
            return;
        }
        if (dive.cancelled || t >= VolleyballMatchLogic.DIVE || !p.isAlive() || p.isPassenger()) return;
        VolleyballEntity ball = VolleyballEntity.nearby(p);
        if (ball == null) return;
        // Vanilla player movement resolves the swept collision box against walls and the net.
        Vec3 step = dive.direction.scale(.62*Math.pow(.86,t));
        if (!LoadedArea.space(p.level(), p,p.getBoundingBox().expandTowards(step))) step = Vec3.ZERO;
        p.setDeltaMovement(step.x,t <= 1 ? .12 : Math.max(-.24,.2-.08*t),step.z);
        p.hurtMarked = true;
        if (t%3==0) ((ServerLevel)p.level()).sendParticles(
                LoadedBlocks.stateOrAir(p.level(), p.blockPosition().below()).is(io.github.hiroaaaa.ballsports.core.registry.ModBlocks.BEACH_SAND)
                        ? new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,net.minecraft.world.level.block.Blocks.SAND.defaultBlockState())
                        : ParticleTypes.POOF,p.getX(),p.getY()+.08,p.getZ(),2,.15,.03,.15,.01);
    }

    static void contact(VolleyballEntity ball) {
        if (DIVES.isEmpty() || ball.shot()==Shot.TOSS || ball.tickCount-ball.lastHit<4) return;
        for (Map.Entry<Player,VolleyDive> entry : DIVES.entrySet()) {
            Player p = entry.getKey();
            VolleyDive d = entry.getValue();
            if (d.cancelled || d.saved || p.tickCount-d.start >= VolleyballMatchLogic.DIVE || p.level()!=ball.level()
                    || p.isPassenger() || !ball.active(p)) continue;
            Vec3 delta = ball.position().subtract(p.position());
            if (!VolleyballMatchLogic.inDiveSaveRange(delta.x, delta.y, delta.z, d.direction.x, d.direction.z)) continue;
            if (!p.hasLineOfSight(ball)) continue;
            ball.hit(p,.85,d.shot,null);
            if (ball.dead() || ball.lastHit==ball.tickCount) { d.saved = true; return; }
        }
    }
}
