package io.github.hiroaaaa.ballsports.sport.volleyball;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import io.github.hiroaaaa.ballsports.core.match.*;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballAiDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;

import net.minecraft.world.entity.player.Player;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyPracticeRules;
import net.minecraft.server.level.ServerLevel;

import java.util.UUID;

final class VolleyballAI {
    private VolleyballAI() {}

    static void play(ServerLevel world, ScoreboardBlockEntity b, VolleyCourt c, LivingEntity m,
                     MaidPingPongDifficulty level, VolleyballEntity ball) {
        play(world,b,c,m,level,ball,null,null,0);
    }

    static void play(ServerLevel world, ScoreboardBlockEntity b, VolleyCourt c, LivingEntity m,
                     MaidPingPongDifficulty level, VolleyballEntity ball, Entity teammate, Player opponent, int practiceSide) {
        boolean practice = b == null;
        UUID id = m.getUUID();
        int side = practice ? practiceSide : b.assignedSideSign(id);
        if (side*c.u(m.position())<0) {
            move(m,c,c.at(side*2,0,0),.2);
            return;
        }
        boolean serving = practice ? ball != null && ball.ownedBy(id) : id.equals(b.getCurrentServerUuid());
        VolleyballAiDifficulty ai = new VolleyballAiDifficulty(level);
        boolean active = practice || b.getPhase() == ScoreboardBlockEntity.PHASE_PLAYING;
        double end = c.rule.length*.5, edge = c.rule.width*.5-1;
        double lane = practice ? (teammate == null ? 0 : (m.getId()<teammate.getId() ? -1 : 1)*edge*.55)
                : b.isDoublesMode() ? (b.isSlotOne(id) ? -1 : 1)*edge*.55 : 0;
        Vec3 home = c.at(side*(serving && ball == null ? end+.65 : end*.55),0,lane);
        if (ball == null || !active) {
            face(m,c.center);
            move(m,c,home,ai.speed);
            if (!practice && active && serving && m.distanceToSqr(home)<1 && world.getGameTime()>=b.volley.pauseUntil) {
                net.minecraft.world.item.ItemStack stock = VolleySession.maids.serveBall(m,
                        stack -> MatchBallHelper.matchesSession(stack,b.getBlockPos(),b.getMatchSession()));
                if (!stock.isEmpty()) VolleyballEntity.toss(m,stock);
            }
            return;
        }
        face(m,ball.position());
        int elapsed = ball.tickCount-ball.lastHit;
        if (ball.shot()==Shot.TOSS) {
            if (!serving) move(m,c,home,ai.speed);
            if (serving && level.id>=3 && ball.tickCount==10) jump(m);
            if (serving && ball.tickCount>=14+ai.reaction/2)
                ball.hit(m,.95,Shot.SERVE,c.at(-side*end*.72,.2,-lane));
            return;
        }
        if (elapsed<ai.reaction || (id.equals(ball.hitter) && ball.shot()!=Shot.BLOCK)) {
            move(m,c,c.at(side*(ball.touches()==2 ? 1.6 : end*.45),0,lane),ai.speed);
            return;
        }
        Vec3 predicted = ball.receptionPoint(c);
        boolean block = level.id>=2 && ball.rally.side!=side && Math.abs(c.u(ball.position()))<2.6
                && ball.getY()>=c.center.y+c.rule.top-.15 && ball.shot()!=Shot.SERVE
                && side*(c.x ? ball.getDeltaMovement().x : ball.getDeltaMovement().z)>0 && ball.getDeltaMovement().y<=0;
        UUID partner = practice ? (teammate == null ? null : teammate.getUUID()) : b.getPartnerUuid(id);
        Entity mate = partner==null ? null : world.getEntity(partner);
        Vec3 reception = block ? ball.position() : predicted;
        boolean cover = mate != null && !VolleyPracticeRules.receives(m.distanceToSqr(reception),m.getId(),
                mate.distanceToSqr(reception),mate.getId(),id.equals(ball.hitter),partner.equals(ball.hitter),ball.shot()==Shot.BLOCK);
        if (cover || !block && (side*c.u(predicted)<0 || level.id>0 && (Math.abs(c.w(predicted))>edge+1.6
                || Math.abs(c.u(predicted))>end+.7))) {
            move(m,c,home,ai.speed);
            return;
        }
        double bias = ai.error*Math.sin(ball.getId()*17+ball.lastHit+m.getId());
        Vec3 intercept = c.at(side*(block ? .87 : Mth.clamp(side*c.u(predicted)+bias,.85,end+.4)),
                0,Mth.clamp(c.w(predicted)+bias,-edge-.65,edge+.65));
        move(m,c,intercept,ai.speed);
        double h = ball.getY()-c.center.y;
        boolean attack = Math.abs(c.u(m.position()))<=c.rule.approachDistance()
                && (block || ai.attacks(ball.getId(),ball.lastHit,m.getId()));
        if (attack && h>c.rule.top && h<5 && m.position().subtract(intercept).horizontalDistance()<1.15) jump(m);
        boolean spikeReach = attack && !m.onGround() && VolleyballMatchLogic.maidSpike(true, h - c.rule.top);
        if (!VolleyballMatchLogic.inHitRange(ball.getX() - m.getX(), ball.getY() - m.getEyeY(), ball.getZ() - m.getZ(), spikeReach)
                || ball.getDeltaMovement().y>.04 && !block
                || !block && c.u(ball.position())*side<0 || attack && m.onGround() && h>c.rule.top) return;
        int hits = ball.rally.side==side ? ball.touches() : 0;
        boolean pass = mate!=null && hits<2 && !block && m.getRandom().nextDouble()<ai.combination;
        double free = practice ? -c.w(opponent.position()) : 0;
        if (!practice) for (UUID opponentId : new UUID[]{b.getParticipantA(),b.getParticipantB(),b.getParticipantA2(),b.getParticipantB2()}) {
            if (opponentId!=null && b.assignedSideSign(opponentId)!=side && world.getEntity(opponentId)!=null)
                free -= c.w(world.getEntity(opponentId).position());
        }
        double depth = level.id>=3 && m.getRandom().nextDouble()<.12 ? .31 : .76;
        Vec3 target = pass ? c.at(side*(hits==0 ? c.rule.approachDistance() : 1.6),1.9,c.w(mate.position()))
                : c.at(-side*end*depth,.18,Math.copySign(edge*.81,free)+bias);
        Shot plan = block ? Shot.BLOCK : pass ? (hits==1 ? Shot.SET : Shot.BUMP) :
                attack && VolleyballMatchLogic.maidSpike(!m.onGround(),h-c.rule.top) ? Shot.SPIKE : Shot.BUMP;
        if (plan==Shot.SPIKE) {
            double net = side*c.u(ball.position());
            long seed = 31L*(31L*ball.getId()+ball.lastHit)+m.getId();
            int tier = ai.tier(seed,h-c.rule.top,net);
            double deep = tier<=4 ? .45 : .84;
            double w = c.w(ball.position());
            double laneTarget = Mth.clamp(c.w(target),-edge,edge);
            target = c.at(-side*end*deep,.13,laneTarget);
            double distance = target.subtract(ball.position()).horizontalDistance();
            double scale = distance/(net+end*deep);
            double limit = (net+end-.3)*scale;
            if (laneTarget!=w) {
                double sideline = Math.copySign(c.rule.width*.5-.25,laneTarget-w);
                limit = Math.min(limit,distance*(sideline-w)/(laneTarget-w));
            }
            for (;tier>=2;tier--) {
                VolleyballMatchLogic.Flight flight = VolleyballAiDifficulty.aim(tier,h,c.rule.top,net*scale,distance,limit);
                if (flight!=null) {
                    ball.hit(m,tier/9.0,plan,target,flight);
                    return;
                }
            }
            plan = Shot.BUMP;
        }
        ball.hit(m,.93,plan,target);
    }

    private static void face(LivingEntity m, Vec3 target) {
        Vec3 d = target.subtract(m.position());
        float yaw = (float)Math.toDegrees(Math.atan2(-d.x,d.z));
        m.setYRot(yaw);
        m.setYHeadRot(yaw);
        m.setYBodyRot(yaw);
    }

    private static void jump(LivingEntity m) {
        if (m.onGround()) m.setDeltaMovement(m.getDeltaMovement().x,.42,m.getDeltaMovement().z);
    }

    private static void move(LivingEntity m, VolleyCourt c, Vec3 target, double speed) {
        Vec3 p = m.position();
        // Clear both the post and the referee board before cutting across the centre line.
        if (c.u(p)*c.u(target)<0 || Math.abs(c.u(p))<.8 && Math.abs(c.w(p))>c.rule.width*.5) {
            double bypass = Math.copySign(c.rule.width*.5+1.5,c.w(p));
            double u = Math.abs(c.w(p))<Math.abs(bypass)-.3 ? c.u(p) : Math.copySign(1.5,c.u(target));
            target = c.at(u,0,bypass);
        }
        Vec3 d = target.subtract(p).multiply(1,0,1);
        Vec3 vel = d.normalize().scale(Math.min(speed,d.length()));
        m.setDeltaMovement(vel.x,m.getDeltaMovement().y,vel.z);
    }
}
