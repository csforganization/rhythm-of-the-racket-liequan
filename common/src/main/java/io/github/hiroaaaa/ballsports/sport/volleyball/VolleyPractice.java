package io.github.hiroaaaa.ballsports.sport.volleyball;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.core.match.MatchBallHelper;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyPracticeRules;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import static io.github.hiroaaaa.ballsports.sport.volleyball.VolleyCourt.RULE;

/** Server-thread court ownership. Only IDs survive between ticks, never entity or world references. */
public final class VolleyPractice {
    private static final Map<ServerLevel,Map<Vec3,VolleyPractice>> GAMES = new WeakHashMap<>();
    private final VolleyCourt court;
    private final UUID player;
    private final int side;
    private final List<UUID> team = new ArrayList<>();
    private final Set<UUID> withdrawn = new HashSet<>();
    private UUID ballId;
    private int idle;

    private VolleyPractice(VolleyCourt court, Player player) {
        this.court = court;
        this.player = player.getUUID();
        side = court.u(player.position()) < 0 ? 1 : -1;
    }

    public static boolean controls(LivingEntity actor) {
        if (!(actor.level() instanceof ServerLevel)) return false;
        Map<Vec3,VolleyPractice> games = GAMES.get(actor.level());
        if (games != null) for (VolleyPractice game : games.values())
            if (game.team.contains(actor.getUUID())) return true;
        return false;
    }

    static void begin(ServerLevel world, VolleyCourt court, LivingEntity owner, VolleyballEntity ball) {
        Map<Vec3,VolleyPractice> games = GAMES.computeIfAbsent(world,w -> new HashMap<>());
        VolleyPractice game = games.get(court.center);
        if (owner instanceof Player) {
            if (game != null) game.release(world);
            game = new VolleyPractice(court,(Player)owner);
            games.put(court.center,game);
        }
        if (game != null) {
            game.ballId = ball.getUUID();
            game.idle = 0;
        }
    }

    public static void tick(MinecraftServer server) {
        boolean enabled = BallSportsServerConfig.isItemEnabled("volleyball");
        for (ServerLevel world : server.getAllLevels()) {
            Map<Vec3,VolleyPractice> games = GAMES.computeIfAbsent(world,w -> new HashMap<>());
            for (VolleyPractice game : new ArrayList<>(games.values()))
                if (!enabled || !game.update(world)) stop(world,game.court);
            if (!enabled || server.getTickCount()%20 != 0) continue;
            // A maid with real stock can initiate practice even before a player has tossed.
            for (Player p : world.players()) {
                if (!ready(world,p)) continue;
                for (Mob maid : LoadedArea.entities(world, Mob.class,p.getBoundingBox().inflate(RULE.length+4,4,RULE.length+4), e -> !controls(e) && VolleySession.maids.available(e,false))) {
                    if (stock(maid).isEmpty()) continue;
                    VolleyCourt court = VolleyCourt.find(world,p.position());
                    if (court == null || !court.near(p.position()) || !court.near(maid.position())
                            || games.containsKey(court.center) || court.u(p.position())*court.u(maid.position())>=0
                            || ScoreboardMatchRegistry.activeVolleyCourt(world,court.center)!=null) continue;
                    VolleyPractice game = new VolleyPractice(court,p);
                    VolleySession.maids.takeControl(maid);
                    game.team.add(maid.getUUID());
                    games.put(court.center,game);
                    break;
                }
            }
        }
    }

    private static boolean ready(ServerLevel world, Player p) {
        return p.isAlive() && !p.isSpectator() && !p.isPassenger()
                && ScoreboardMatchRegistry.findActiveMatchForParticipant(world,p.getUUID()) == null;
    }

    private static ItemStack stock(LivingEntity actor) {
        return VolleySession.maids.serveBall(actor,stack -> !MatchBallHelper.isMatchBall(stack));
    }

    private boolean update(ServerLevel world) {
        Entity human = world.getEntity(player);
        if (!(human instanceof Player) || !ready(world,(Player)human)
                || !VolleyPracticeRules.retain(court.near(human.position()),court.intact(world),
                ScoreboardMatchRegistry.activeVolleyCourt(world,court.center)!=null,idle)) return false;
        Entity entity = ballId == null ? null : world.getEntity(ballId);
        VolleyballEntity ball = entity instanceof VolleyballEntity && !((VolleyballEntity)entity).dead()
                ? (VolleyballEntity)entity : null;
        if (ball == null) idle++;
        for (Iterator<UUID> it=team.iterator();it.hasNext();) {
            UUID id = it.next();
            Entity member = world.getEntity(id);
            if (!(member instanceof LivingEntity) || !court.near(member.position())
                    || !VolleySession.maids.available((LivingEntity)member,true)) {
                it.remove();
                withdrawn.add(id);
                if (member instanceof LivingEntity) releaseActor((LivingEntity)member);
            }
        }
        if (ball != null && team.size()<2 && (ball.tickCount<=1 || ball.tickCount%5==0)) {
            double span = court.rule.length+10;
            List<Mob> candidates = LoadedArea.entities(world, Mob.class, AABB.ofSize(court.center,span,10,span),
                    e -> !withdrawn.contains(e.getUUID()) && !controls(e) && court.near(e.position())
                            && side*court.u(e.position())>.4 && VolleySession.maids.available(e,false));
            candidates.sort(Comparator.comparingDouble(e -> e.distanceToSqr(court.at(side*court.rule.length*.25,0,0))));
            for (Mob e : candidates) {
                if (team.size()==2) break;
                team.add(e.getUUID());
            }
        }
        for (UUID id : team) {
            LivingEntity actor = (LivingEntity)world.getEntity(id);
            Entity mate = team.size()<2 ? null : world.getEntity(team.get(0).equals(id) ? team.get(1) : team.get(0));
            VolleyballAI.play(world,null,court,actor,VolleySession.maids.takeControl(actor),ball,mate,(Player)human,side);
            if (ball == null && idle >= VolleyPracticeRules.REST && side*court.u(actor.position())>court.rule.approachDistance()) {
                ItemStack stack = stock(actor);
                if (!VolleyPracticeRules.canToss(ScoreboardMatchRegistry.activeVolleyCourt(world,court.center)!=null,
                        ball!=null,stack.getCount(),MatchBallHelper.isMatchBall(stack))) continue;
                ItemStack taken = VolleySession.maids.takeRealBall(actor);
                if (taken.isEmpty()) continue;
                if (VolleyballEntity.toss(actor,taken)) break;
                VolleySession.give(world,id,taken,actor.position());
            }
        }
        return true;
    }

    private static void releaseActor(LivingEntity actor) {
        if (ScoreboardMatchRegistry.findActiveMatchForParticipant(actor.level(),actor.getUUID()) == null)
            VolleySession.maids.release(actor);
    }

    private void release(ServerLevel world) {
        for (UUID id : team) {
            Entity e = world.getEntity(id);
            if (e instanceof LivingEntity) releaseActor((LivingEntity)e);
        }
        team.clear();
    }

    static void stop(ServerLevel world, VolleyCourt court) {
        Map<Vec3,VolleyPractice> games = GAMES.get(world);
        VolleyPractice game = games == null ? null : games.remove(court.center);
        if (game == null) return;
        game.release(world);
        Entity e = game.ballId == null ? null : world.getEntity(game.ballId);
        if (e instanceof VolleyballEntity) ((VolleyballEntity)e).finishPractice();
    }
}
