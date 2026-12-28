package io.github.hiroaaaa.ballsports.sport.volleyball;

import net.minecraft.core.UUIDUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.match.*;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.*;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

public final class VolleySession {
    public interface MaidBridge {
        boolean eligible(LivingEntity actor);
        boolean available(LivingEntity actor, boolean controlled);
        MaidPingPongDifficulty takeControl(LivingEntity actor);
        void release(LivingEntity actor);
        ItemStack serveBall(LivingEntity actor, java.util.function.Predicate<ItemStack> filter);
        ItemStack takeRealBall(LivingEntity actor);
        boolean give(LivingEntity actor, ItemStack ball);
    }

    public static MaidBridge maids;
    public static boolean isMaid(LivingEntity actor) { return maids != null && maids.eligible(actor); }

    private final ScoreboardBlockEntity board;
    private VolleyCourt court;
    private int a, b;
    private final VolleySessionHealth health = new VolleySessionHealth();
    public UUID live;
    public long pauseUntil;
    public final io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.Tracker voiceTracker =
            new io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.Tracker();
    private static final java.util.Map<ServerLevel, io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.Tracker> PRACTICE_TRACKERS =
            new java.util.WeakHashMap<ServerLevel, io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.Tracker>();

    public static io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.Tracker practiceTracker(ServerLevel world) {
        return PRACTICE_TRACKERS.computeIfAbsent(world, w -> new io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.Tracker());
    }
    private UUID owner;
    private ItemStack original = ItemStack.EMPTY;

    public VolleySession(ScoreboardBlockEntity board) { this.board = board; }

    public VolleyCourt court(ServerLevel world) {
        if (court == null) court = VolleyCourt.find(world, Vec3.atCenterOf(board.getBlockPos()));
        return court;
    }

    public boolean owns(ServerLevel world, Vec3 center) {
        return court(world) != null && court.center.equals(center);
    }

    public boolean canStart(ServerLevel world) {
        court = VolleyCourt.find(world, Vec3.atCenterOf(board.getBlockPos()));
        if (court == null || ScoreboardMatchRegistry.activeVolleyCourt(world,court.center) != null) return false;
        for (UUID id : roster()) {
            if (id != null && ScoreboardMatchRegistry.findActiveMatchForParticipant(world,id) != null) return false;
        }
        VolleyPractice.stop(world,court);
        for (VolleyballEntity ball : LoadedArea.entities(world, VolleyballEntity.class,net.minecraft.world.phys.AABB.ofSize(
                court.center,48,48,48), e -> !e.dead() && e.belongsTo(court))) ball.finishPractice();
        return true;
    }

    public UUID open(ServerLevel world, boolean red) {
        health.reset();
        a = preferred(world,board.getParticipantA(),board.getParticipantA2());
        b = preferred(world,board.getParticipantB(),board.getParticipantB2());
        return server(red,false);
    }

    private int preferred(ServerLevel world, UUID first, UUID second) {
        return second!=null && world.getEntity(second) instanceof Player
                && !(world.getEntity(first) instanceof Player) ? 1 : 0;
    }

    public UUID server(boolean red, boolean gain) {
        int slot = rotate(red,gain);
        return red ? (slot==0 ? board.getParticipantA() : board.getParticipantA2())
                : (slot==0 ? board.getParticipantB() : board.getParticipantB2());
    }

    private int rotate(boolean red, boolean gain) {
        if (red) return a = VolleyballMatchLogic.rotate(a,2,gain);
        return b = VolleyballMatchLogic.rotate(b,2,gain);
    }

    public void save(CompoundTag tag, HolderLookup.Provider lookup) {
        tag.putLong("VolleyPause",pauseUntil);
        tag.putInt("VolleyA",a);
        tag.putInt("VolleyB",b);
        if (live != null) tag.store("VolleyLive", UUIDUtil.CODEC, live);
        if (!original.isEmpty()) {
            tag.store("VolleyOwner", UUIDUtil.CODEC, owner);
            tag.store("VolleyOriginal", ItemStack.OPTIONAL_CODEC, lookup.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), original);
        }
    }

    public void load(CompoundTag tag, HolderLookup.Provider lookup) {
        pauseUntil = tag.getLongOr("VolleyPause", 0L);
        a = tag.getIntOr("VolleyA", 0);
        b = tag.getIntOr("VolleyB", 0);
        live = tag.read("VolleyLive", UUIDUtil.CODEC).orElse(null);
        if (tag.read("VolleyOwner", UUIDUtil.CODEC).isPresent()) {
            owner = tag.read("VolleyOwner", UUIDUtil.CODEC).orElse(null);
            original = tag.read("VolleyOriginal", ItemStack.OPTIONAL_CODEC, lookup.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE)).orElse(ItemStack.EMPTY);
        }
    }

    // Keep one real stake on the board. Only revocable session balls circulate between servers.
    public void reserve(LivingEntity actor) {
        if (deposited()) return;
        ItemStack stack = actor instanceof Player ? actor.getMainHandItem() : maids.takeRealBall(actor);
        if (actor instanceof Player && !(stack.getItem() instanceof VolleyballItem)) stack = actor.getOffhandItem();
        if (!(stack.getItem() instanceof VolleyballItem) || MatchBallHelper.isMatchBall(stack)) return;
        UUID player = actor.getUUID();
        owner = player;
        original = stack.split(1);
        board.setChanged();
    }

    public boolean deposited() { return !original.isEmpty(); }

    private UUID[] roster() {
        return new UUID[]{board.getParticipantA(),board.getParticipantB(),board.getParticipantA2(),board.getParticipantB2()};
    }

    public boolean tick(ServerLevel world) {
        VolleyCourt c = court(world);
        boolean loaded = c != null && c.isLoaded(world);
        if (!health.tickCourt(c != null, loaded, loaded && c.intact(world))) return false;
        if (!loaded) return true;

        Entity ball = live == null ? null : world.getEntity(live);
        boolean wrongType = ball != null && !(ball instanceof VolleyballEntity);
        boolean deadBall = ball instanceof VolleyballEntity && ((VolleyballEntity) ball).dead();
        if (health.shouldRecoverBall(live != null, ball != null, wrongType, deadBall)) {
            live = null;
            pauseUntil = world.getGameTime() + 16;
            ball = null;
        }
        VolleyballEntity liveBall = health.isWaitingForBallRecovery() || wrongType || deadBall
                ? null : (VolleyballEntity) ball;

        UUID[] seats = roster();
        boolean[] maidSeats = {board.isAIsMaid(), board.isBIsMaid(), board.isA2IsMaid(), board.isB2IsMaid()};
        for (int i = 0; i < seats.length; i++) {
            if (!board.isMatchActiveOrIntermission()) break;
            UUID id = seats[i];
            if (id == null) {
                health.tickSeat(i, false, false, true);
                continue;
            }
            Entity e = world.getEntity(id);
            boolean playerPresent = e instanceof Player && e.isAlive();
            boolean maidPresent = !playerPresent && e instanceof LivingEntity && e.isAlive() && isMaid((LivingEntity) e);
            boolean maidSeat = maidSeats[i] || (!playerPresent && maidPresent);
            if (!health.tickSeat(i, true, maidSeat, playerPresent || maidPresent)) return false;
            if (maidPresent && !health.isWaitingForBallRecovery()) {
                LivingEntity maid = (LivingEntity) e;
                VolleyballAI.play(world, board, c, maid, maids.takeControl(maid), liveBall);
            }
        }
        return true;
    }

    public void close(ServerLevel world) {
        if (world == null) return;
        if (live != null && world.getEntity(live) instanceof VolleyballEntity) world.getEntity(live).discard();
        live = null;
        court = null;
        a = b = 0;
        health.reset();
        pauseUntil = 0;
        voiceTracker.reset();
        if (maids != null) for (UUID id : roster()) {
            if (id != null && world.getEntity(id) instanceof LivingEntity)
                maids.release((LivingEntity)world.getEntity(id));
        }
        if (!original.isEmpty()) {
            ItemStack stack = original;
            original = ItemStack.EMPTY;
            give(world,owner,stack,Vec3.atCenterOf(board.getBlockPos()).add(0,1,0));
        }
    }

    public static void give(ServerLevel world, UUID id, ItemStack stack, Vec3 fallback) {
        Entity e = world.getEntity(id);
        if (e == null) e = world.getServer().getPlayerList().getPlayer(id);
        if (e instanceof Player && e.isAlive()) {
            Player player = (Player)e;
            player.getInventory().add(stack);
            if (!VolleyballState.mustDrop(stack.getCount())) return;
            player.sendOverlayMessage(Component.translatable("volley.full"));
            player.drop(stack,false);
            return;
        } else if (e instanceof LivingEntity && e.isAlive() && maids != null) {
            if (maids.give((LivingEntity)e,stack)) return;
            fallback = e.position();
        }
        world.addFreshEntity(new ItemEntity(world,fallback.x,fallback.y,fallback.z,stack));
    }
}
