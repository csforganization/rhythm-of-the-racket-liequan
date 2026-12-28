package io.github.hiroaaaa.ballsports.sport.volleyball;

import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.damagesource.DamageSource;
import io.github.hiroaaaa.ballsports.core.util.GameData;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.match.*;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.core.registry.*;
import io.github.hiroaaaa.ballsports.core.match.NetPlane.Result;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.*;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;


import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;

import net.minecraft.network.chat.Component;

import net.minecraft.world.level.Level;
import java.util.UUID;
import static io.github.hiroaaaa.ballsports.sport.volleyball.VolleyCourt.RULE;

public final class VolleyballEntity extends Entity {
    public static final double DRAG = VolleyballMatchLogic.DRAG, GRAVITY = VolleyballMatchLogic.GRAVITY;
    private static final EntityDataAccessor<Integer> SERVER = SynchedEntityData.defineId(VolleyballEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> BOARD = SynchedEntityData.defineId(VolleyballEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> STATUS = SynchedEntityData.defineId(VolleyballEntity.class, EntityDataSerializers.INT);
    final VolleyballMatchLogic rally = new VolleyballMatchLogic();
    private final VolleyballState state = new VolleyballState();
    private UUID owner, session;
    private BlockPos boardPos;
    private ItemStack original = ItemStack.EMPTY;
    private VolleyCourt court;
    private final VolleyMotion prediction = new VolleyMotion();
    private boolean crossed, spent;
    private int bounce, hold;
    int lastHit;
    UUID hitter;

    public VolleyballEntity(EntityType<? extends VolleyballEntity> type, Level world) {
        super(type,world);
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) { builder.define(STATUS,0); builder.define(BOARD,0L); builder.define(SERVER,-1); }
    private double wind() {
        return (entityData.get(STATUS) & 256) != 0 ? VolleyCourt.BEACH.windAccel : RULE.windAccel;
    }

    private static final Shot[] SHOTS = Shot.values();
    private Vec3 projectedFrom, projectedVelocity, reception;
    private double projectedHeight, projectedWind;

    // All defenders share this projection, including after a mid-tick deflection.
    Vec3 receptionPoint(VolleyCourt area) {
        Vec3 start = position(), velocity = getDeltaMovement();
        double height = area.center.y + 1.65, wind = area.rule.windAccel;
        if (start.equals(projectedFrom) && velocity.equals(projectedVelocity)
                && height == projectedHeight && wind == projectedWind) return reception;
        projectedFrom = start;
        projectedVelocity = velocity;
        projectedHeight = height;
        projectedWind = wind;
        double x = start.x, y = start.y, z = start.z;
        double vx = velocity.x, vy = velocity.y, vz = velocity.z;
        for (int t = 0; t < 50; t++) {
            x += vx;
            y += vy;
            z += vz;
            if (vy < 0 && y < height) break;
            vx = vx * DRAG + wind;
            vy = vy * DRAG - GRAVITY;
            vz *= DRAG;
        }
        reception = new Vec3(x, y, z);
        return reception;
    }

    public Shot shot() { return SHOTS[entityData.get(STATUS) & 7]; }
    public int touches() { return entityData.get(STATUS) >> 3 & 7; }
    public boolean dead() { return entityData.get(STATUS) < 0 || isRemoved(); }

    boolean belongsTo(VolleyCourt area) {
        return court != null && area != null && area.center.equals(court.center);
    }

    public boolean servedBy(Player player) { return entityData.get(SERVER) == player.getId(); }

    boolean ownedBy(UUID id) { return id.equals(owner); }

    void finishPractice() {
        if (session == null && !dead()) end(-rally.side,"timeout",false);
    }

    public static boolean toss(LivingEntity actor, ItemStack stack) {
        if (!actor.isAlive() || actor.isSpectator() || !stack.is(ModItems.VOLLEYBALL)) return false;
        ServerLevel world = (ServerLevel)actor.level();
        UUID uid = actor.getUUID();
        ScoreboardBlockEntity b = ScoreboardMatchRegistry.findActiveMatchForParticipant(world,uid);
        if (b != null && (!b.isVolley() || !VolleyballMatchLogic.canServe(uid,b.getCurrentServerUuid(),
                b.getPhase()==ScoreboardBlockEntity.PHASE_PLAYING,b.volley.live!=null,b.volley.pauseUntil-world.getGameTime()))) return false;
        boolean token = MatchBallHelper.isMatchBall(stack);
        if (token && (b == null || !MatchBallHelper.matchesSession(stack,b.getBlockPos(),b.getMatchSession()))) return false;
        VolleyCourt c = b == null ? VolleyCourt.find(world,actor.position()) : b.volley.court(world);
        if (b != null && (c == null || c.u(actor.position())*b.assignedSideSign(uid) < .65)) return false;
        if (c != null && !c.near(actor.position())) {
            if (b != null) return false;
            c = null;
        }
        if (b == null && c != null) {
            ScoreboardBlockEntity match = ScoreboardMatchRegistry.activeVolleyCourt(world,c.center);
            if (match != null && match.isVolley()) return false;
        }
        if (b != null && !token) return false;
        if (b == null && !(actor instanceof Player) && (c == null || !VolleyPractice.controls(actor))) return false;
        final VolleyCourt area = c;
        if (!LoadedArea.entities(world, VolleyballEntity.class,actor.getBoundingBox().inflate(32),
                e -> !e.dead() && (uid.equals(e.owner) || e.belongsTo(area))).isEmpty()) return false;
        VolleyballEntity ball = new VolleyballEntity(ModEntities.VOLLEYBALL,world);
        ball.owner = uid;
        ball.entityData.set(SERVER,actor.getId());
        ball.court = c;
        ball.rally.side = b != null ? b.assignedSideSign(uid) : c != null && c.u(actor.position()) < 0 ? -1 : 1;
        if (b != null) {
            ball.boardPos = b.getBlockPos();
            ball.entityData.set(BOARD,ball.boardPos.asLong());
            ball.session = b.getMatchSession();
        }
        Vec3 dir = Vec3.directionFromRotation(0,actor.getYRot());
        ball.setPos(actor.position().add(0,1.45,0).add(dir.scale(.52)));
        ball.setDeltaMovement(0,.46,0);
        if (!LoadedArea.loaded(world, ball.getBoundingBox()) || !world.addFreshEntity(ball)) return false;
        if (b == null) ball.original = stack.split(1);
        else {
            ScoreboardMatchRegistry.reclaimEntityMatchBalls(actor,b.getBlockPos(),b.getMatchSession(),false,0);
            b.volley.live = ball.getUUID();
            b.setChanged();
        }
        ball.animate(actor,Shot.TOSS);
        if (b == null && c != null && VolleySession.maids != null)
            VolleyPractice.begin(world,c,actor,ball);
        return true;
    }

    private ScoreboardBlockEntity board() {
        return session == null ? null : ScoreboardMatchRegistry.getLoadedActiveBoard(level(),boardPos,session);
    }

    public boolean active(Player player) {
        if (dead() || player.isSpectator() || !player.isAlive()) return false;
        if (level().isClientSide() && court == null && (entityData.get(STATUS) & 64) != 0) {
            court = VolleyCourt.find(level(),player.position());
        }
        boolean match = (entityData.get(STATUS) & 128) != 0;
        ScoreboardBlockEntity b = match ? ScoreboardMatchRegistry.findActiveMatchForParticipant(level(),player.getUUID()) : null;
        boolean onCourt = court != null ? court.near(player.position())
                : servedBy(player) && distanceToSqr(player) < 144;
        return state.active(onCourt,
                !match || b != null && b.isVolley() && (level().isClientSide()
                        ? b.getBlockPos().equals(BlockPos.of(entityData.get(BOARD))) : b == board()));
    }

    public static VolleyballEntity nearby(Player player) {
        VolleyballEntity best = null;
        for (VolleyballEntity ball : LoadedArea.entities(player.level(), VolleyballEntity.class,
                player.getBoundingBox().inflate(30), e -> e.active(player))) {
            if (best == null || ball.distanceToSqr(player) < best.distanceToSqr(player)) best = ball;
        }
        return best;
    }

    public static void swing(Player player, int tier, int action, int forward) {
        if (action==VolleyballMatchLogic.CANCEL_DIVE) {
            VolleyDive.cancel(player);
            return;
        }
        VolleyballEntity ball = nearby(player);
        if (ball == null || tier < 1 || tier > 9) return;
        if (action==2 || action==3) VolleyDive.begin(player,action==2 ? 1 : -1,forward);
        else if (action==0 || action==1) ball.hit(player,tier/9.0,action==1 ? Shot.SPIKE : null,null);
    }

    public boolean spikeReady(LivingEntity actor) {
        return !actor.onGround() || getY() > actor.getY()+RULE.top;
    }

    void hit(LivingEntity actor, double power, Shot requested, Vec3 target) {
        hit(actor,power,requested,target,null);
    }

    void hit(LivingEntity actor, double power, Shot requested, Vec3 target, VolleyballMatchLogic.Flight planned) {
        boolean save = requested==Shot.DIVE_LEFT || requested==Shot.DIVE_RIGHT;
        if (dead() || !save && !VolleyballMatchLogic.inHitRange(
                getX() - actor.getX(), getY() - actor.getEyeY(), getZ() - actor.getZ(), requested == Shot.SPIKE)) return;
        ScoreboardBlockEntity b = board();
        UUID uid = actor.getUUID();
        int team = b != null ? b.assignedSideSign(uid) : court == null ? -rally.side : court.u(actor.position()) < 0 ? -1 : 1;
        boolean serve = shot() == Shot.TOSS;
        if (serve && !uid.equals(owner) || team == 0 || session != null && b == null) return;
        if (serve) team = rally.side;
        boolean player = actor instanceof Player;
        double height = getY() - (court == null ? actor.getY() : court.center.y) - RULE.top;
        double actorSide = court == null ? 0 : team*court.u(actor.position());
        double ballSide = court == null ? 0 : team*court.u(position());
        Vec3 motion = getDeltaMovement();
        boolean block = court != null && VolleyballMatchLogic.canBlock(shot(),team != rally.side,
                !actor.onGround() && actor.getY()>court.center.y,actorSide,ballSide,height,team*(court.x ? motion.x : motion.z),motion.y);
        Shot type = save ? requested : player
                ? VolleyballMatchLogic.playerShot(requested==Shot.SPIKE,serve,block,getY()>actor.getEyeY()+.18)
                : serve ? Shot.SERVE : block && (requested==Shot.BLOCK || requested==Shot.SPIKE) ? Shot.BLOCK
                : requested==Shot.BLOCK ? Shot.BUMP : requested;
        if (!VolleyballMatchLogic.legalContact(type,actorSide,ballSide,block)) return;
        if (type != Shot.BLOCK && !VolleyballMatchLogic.ready(serve,tickCount-lastHit)) return;
        if (!player && type == Shot.SPIKE && (planned==null || !VolleyballMatchLogic.maidSpike(!actor.onGround(),height)))
            type = Shot.BUMP;
        String fault = rally.contact(uid,team,type);
        if (fault != null && court != null) { end(-team,fault,false); return; }
        crossed = court != null && ballSide <= 0;
        lastHit = tickCount;
        hitter = uid;
        if (save && court != null) target = court.at(team*2,.3,0);
        Vec3 aim = target == null ? actor.getViewVector(1) : target.subtract(position());
        Vec3 dir = new Vec3(aim.x,0,aim.z).normalize();
        double speed = .25 + .36*power;
        double lift = .44 + .12*power;
        if (type == Shot.SERVE) {
            speed = .4 + .42*power;
            lift = .29 + .16*power + .16*aim.normalize().y;
            if (!actor.onGround()) { speed += .12; lift -= .06; }
        } else if (type == Shot.SET) {
            speed *= .65;
            lift += .08;
        } else if (type == Shot.SPIKE) {
            if (player) dir = Vec3.directionFromRotation(0,actor.getYRot());
            VolleyballMatchLogic.Flight flight = player ? VolleyballMatchLogic.spike(power,actor.getXRot(),height) : planned;
            speed = flight.speed;
            lift = flight.lift;
            hold = 1;
        } else if (type == Shot.BLOCK) {
            Vec3 incoming = getDeltaMovement();
            Vec3 normal = court.at(-team,0,0).subtract(court.center);
            dir = normal.add(incoming.multiply(.4,0,.4)).add(dir.scale(.2)).normalize();
            speed = .16 + .55*incoming.horizontalDistance();
            lift = getDeltaMovement().y < -.18 ? .24 : -.08;
        }
        if (target != null && type != Shot.BLOCK && type != Shot.SPIKE) {
            double ticks = save ? 31 : type == Shot.SERVE ? 27 : type == Shot.SET ? 29 : 25;
            double travel = (1-Math.pow(DRAG,ticks))/(1-DRAG);
            speed = Math.min(speed,aim.horizontalDistance()/travel);
            lift = Mth.clamp((aim.y+GRAVITY*(ticks-travel)/(1-DRAG))/travel,-.65,.65);
        }
        setDeltaMovement(dir.scale(speed).add(0,lift,0));
        syncMotion();
        animate(actor,type);
        if (!player && VolleySession.isMaid(actor) && level() instanceof ServerLevel) {
            ServerLevel sw = (ServerLevel) level();
            io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.Tracker tracker =
                    b != null ? b.volley.voiceTracker : VolleySession.practiceTracker(sw);
            io.github.hiroaaaa.ballsports.core.match.MaidNewVoice voice = null;
            double chance = 0.0;
            if (type == Shot.SERVE) {
                if (court != null && court.rule == VolleyCourt.BEACH) {
                    voice = io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_BEACH_SERVE;
                    chance = 0.70;
                } else {
                    voice = sw.getRandom().nextBoolean()
                            ? io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_SERVE_1
                            : io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_SERVE_2;
                    chance = 0.45;
                }
            } else if (type == Shot.BUMP) {
                voice = io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_RECEIVE;
                chance = 0.30;
            } else if (type == Shot.SET) {
                voice = io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_SET;
                chance = 0.30;
            } else if (type == Shot.SPIKE) {
                voice = sw.getRandom().nextBoolean()
                        ? io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_SPIKE_1
                        : io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_SPIKE_2;
                chance = 0.55;
            } else if (type == Shot.BLOCK) {
                voice = io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_BLOCK;
                chance = 0.80;
            } else if (type == Shot.DIVE_LEFT || type == Shot.DIVE_RIGHT) {
                voice = io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_DIVE;
                chance = 0.80;
            }
            if (voice != null && sw.getRandom().nextDouble() < chance) {
                java.util.List<UUID> participants = b != null
                        ? b.collectParticipantUuids()
                        : java.util.Arrays.asList(owner, hitter);
                io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.emit(sw, actor, voice, tracker, false, true, participants);
            }
        }
        if (actor instanceof net.minecraft.server.level.ServerPlayer && (type == Shot.SERVE || type == Shot.SPIKE)) {
            io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(
                    (net.minecraft.server.level.ServerPlayer) actor, "volleyball_first_action");
        }
        boolean spike = type == Shot.SPIKE;
        playSound(spike ? SoundEvents.FIREWORK_ROCKET_BLAST : SoundEvents.SNOWBALL_THROW,.62F,spike ? 1.2F+.45F*(float)power : .8F);
        int count = 8 + (int)(12*power);
        if (spike) for (int i=0;i<count;i++) {
            double t = 2*Math.PI*i/count;
            ((ServerLevel)level()).sendParticles(ParticleTypes.CLOUD,getX()+.42*Math.cos(t),getY(),getZ()+.42*Math.sin(t),1,0,0,0,.02);
        }
    }

    private void animate(LivingEntity actor, Shot type) {
        entityData.set(STATUS,type.ordinal() | Math.min(3,rally.touches)<<3 | (court == null ? 0 : 64) | (session == null ? 0 : 128)
                | (court != null && court.rule == VolleyCourt.BEACH ? 256 : 0));
        if (type==Shot.DIVE_LEFT || type==Shot.DIVE_RIGHT) {
            ((ServerLevel)level()).sendParticles(ParticleTypes.CLOUD,getX(),getY(),getZ(),6,.2,.08,.2,.03);
            return;
        }
        ModNetworking.broadcastEntityAnim((ServerLevel)level(),actor,(byte)(10+type.ordinal()),null,null,1,10,0);
    }

    private void syncMotion() {
        needsSync = true;
        ModNetworking.broadcastVolleyMotion(this,hold>0);
    }

    public float spin(float delta) { return prediction.spin(delta); }

    public void acceptMotion(Vec3 pos, Vec3 velocity, boolean pause) {
        prediction.track(pos);
        setDeltaMovement(velocity);
        hold = pause ? 1 : 0;
    }

    private final InterpolationHandler tracking = new InterpolationHandler(this) {
        @Override
        public void interpolateTo(Vec3 target, float yaw, float pitch) {
            receivePosition(target, yaw, pitch);
        }
    };

    @Override
    public InterpolationHandler getInterpolation() {
        return tracking;
    }

    private void receivePosition(Vec3 incoming, float yaw, float pitch) {
        if (level().isClientSide()) prediction.track(incoming);
        else this.snapTo(incoming, yaw, pitch);
    }

    @Override
    public void tick() {
        if (!level().isClientSide() && !level().hasChunkAt(blockPosition())) return;
        super.tick();
        if (level().isClientSide()) {
            prediction.tick(position(),getDeltaMovement(),shot(),dead(),hold>0,wind());
            hold = 0;
            setPos(prediction.position);
            setDeltaMovement(prediction.velocity);
            if (shot() == Shot.SPIKE && !dead()) level().addParticle(ParticleTypes.CLOUD,getX(),getY(),getZ(),0,0,0);
            return;
        }
        if (spent) {
            if (--bounce <= 0) discard();
            else {
                setPos(position().add(getDeltaMovement()));
                setDeltaMovement(getDeltaMovement().scale(.94).add(0,-GRAVITY,0));
            }
            return;
        }
        ScoreboardBlockEntity b = session == null ? null : board();
        if (session != null && (b == null || !getUUID().equals(b.volley.live))) { discard(); return; }
        if (hold > 0) { hold--; return; }
        if (court != null && session != null && court.isLoaded(level()) && !court.intact(level())) {
            b.resetMatch();
            return;
        }
        if (VolleyballMatchLogic.rallyTimedOut(tickCount, lastHit) || getY() < level().getMinY()+1
                || session == null && court != null && court.isLoaded(level()) && !court.intact(level())) {
            end(-rally.side,"timeout",false);
            return;
        }
        Vec3 velocity = getDeltaMovement();
        int steps = VolleyballMatchLogic.substeps(velocity.length());
        for (int i=0;i<steps;i++) {
            VolleyDive.contact(this);
            if (spent || lastHit==tickCount) return;
            Vec3 p = position(), q = p.add(velocity.scale(1.0/steps));
            if (court != null) {
                Vec3 a = p.subtract(court.center), d = q.subtract(court.center);
                Result cross = court.rule.sweep(court.x,0,a.x,a.y,a.z,d.x,d.y,d.z);
                if (cross == Result.UNDER) { end(-rally.side,"under",false); return; }
                if (cross == Result.MESH) {
                    setDeltaMovement(-velocity.x*.24, Math.min(-.08,velocity.y*.25),-velocity.z*.24);
                    syncMotion();
                    playSound(SoundEvents.WOOL_HIT,.55F,.7F);
                    return;
                }
                if (cross == Result.OVER && court.u(p) != 0) {
                    crossed = court.u(q)*rally.side <= 0;
                    if (crossed && Math.min(a.y,d.y)<RULE.top+.1) {
                        velocity = velocity.multiply(.91,.85,.91);
                        setDeltaMovement(velocity);
                        syncMotion();
                        playSound(SoundEvents.WOOL_HIT,.4F,1.3F);
                    }
                }
            }
            BlockPos block = BlockPos.containing(q.add(0,-.13,0));
            net.minecraft.world.level.block.state.BlockState s = LoadedBlocks.stateOrAir(level(), block);
            if (!s.is(ModBlocks.VOLLEY_NET) && !s.getCollisionShape(level(),block).isEmpty()) {
                boolean floor = court != null && block.getY() == court.center.y-1 && velocity.y < 0;
                double t = floor ? Mth.clamp((court.center.y+.13-p.y)/(q.y-p.y),0,1) : 1;
                Vec3 impact = p.lerp(q,t);
                boolean in = floor && court.rule.inside(court.u(impact),court.w(impact));
                int winner = VolleyballMatchLogic.landing(rally.side,crossed,in,court == null ? 0 : court.u(impact));
                setPos(impact);
                end(winner,shot()==Shot.TOSS ? "miss" : in ? "land" : "out",velocity.y < 0);
                return;
            }
            setPos(q);
        }
        setDeltaMovement(velocity.scale(DRAG).add(wind(),-GRAVITY,0));
    }

    private void end(int winner, String reason, boolean ground) {
        ScoreboardBlockEntity b = board();
        UUID recipient = state.finish(owner,b == null ? null : b.getCurrentServerUuid());
        if (recipient == null) return;
        spent = true;
        entityData.set(STATUS,entityData.get(STATUS) | Integer.MIN_VALUE);
        ServerLevel world = (ServerLevel)level();
        if (b != null) {
            b.awardPointBySideSign(getUUID(),winner,"volley."+reason,shot()==Shot.SPIKE && winner==rally.side);
        } else if (!original.isEmpty()) {
            VolleySession.give(world,recipient,original,position());
            original = ItemStack.EMPTY;
            Entity server = world.getEntity(owner);
            if (server instanceof Player) ((Player)server).sendOverlayMessage(Component.translatable("volley."+reason));
        }
        if (!ground) { discard(); return; }
        playSound(SoundEvents.SLIME_BLOCK_FALL,.55F,1.25F);
        if (shot()==Shot.SPIKE || court != null && court.rule == VolleyCourt.BEACH) {
            net.minecraft.world.level.block.state.BlockState surface = LoadedBlocks.stateOrAir(level(), blockPosition().below());
            world.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,surface),
                    getX(),getY(),getZ(),12,.3,.04,.3,.04);
        }
        double up = Math.min(.24,-getDeltaMovement().y*.38);
        bounce = Math.max(1,(int)(2*up/GRAVITY));
        setDeltaMovement(getDeltaMovement().multiply(.18,0,.18).add(0,up,0));
        syncMotion();
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        CompoundTag tag = new CompoundTag();
        if (!original.isEmpty()) {
            tag.store("Owner", UUIDUtil.CODEC, owner);
            tag.store("Ball", ItemStack.OPTIONAL_CODEC, level().registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), original);
        }
        GameData.write(output, tag);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        CompoundTag tag = GameData.read(input);
        // A reloaded practice ball is dead. Match inventory is held by the persistent board.
        if (!tag.read("Owner", UUIDUtil.CODEC).isPresent()) { spent = true; return; }
        owner = tag.read("Owner", UUIDUtil.CODEC).orElse(null);
        original = tag.read("Ball", ItemStack.OPTIONAL_CODEC, level().registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE)).orElse(ItemStack.EMPTY);
        tickCount = VolleyballMatchLogic.RALLY_IDLE_TIMEOUT_TICKS + 1;
    }

    @Override
    public boolean hurtServer(ServerLevel world, DamageSource source, float amount) {
        return false;
    }
}
