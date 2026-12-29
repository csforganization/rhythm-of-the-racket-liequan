package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.BoardHud;
import io.github.hiroaaaa.ballsports.card.BoardMotion;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.MinigameCameraPreset;
import io.github.hiroaaaa.ballsports.card.PartyArena;
import io.github.hiroaaaa.ballsports.card.StarlightParty;
import io.github.hiroaaaa.ballsports.core.client.render.SnapshotBuffer;

import java.util.Map;
import java.util.WeakHashMap;

/** Shared by the camera, the table and seated avatars during extraction of one frame. */
public final class PartyAnimation {
    private static final Map<StarlightParty, PartyAnimation> TABLES = new WeakHashMap<>();
    private final SnapshotBuffer<PartyArena> poses = new SnapshotBuffer<>(PartyArena::new);
    private int phase = -1, turn, round, from, destination, lastAge;
    private int game = -1, mask, latest;
    private double lastTime, diceStart;
    private boolean walkIn, walkOut;
    int walkTicks;
    double age;

    public static PartyAnimation sample(CardTableBlockEntity table, StarlightParty party, float partial) {
        PartyAnimation frame = TABLES.computeIfAbsent(party, key -> new PartyAnimation());
        frame.update(party, table.previousArena, AirClient.boardTime(table, partial),
                party.phase == StarlightParty.WALK && table.quick(party.turn));
        return frame;
    }

    void update(StarlightParty party, PartyArena previous, double now, boolean quick) {
        double elapsed = now - lastTime;
        boolean restart = round != party.round || turn != party.turn;
        boolean interrupted = elapsed < -.01 || elapsed > 4;
        boolean newStep = party.phase == StarlightParty.WALK &&
                (from != party.from || destination != party.pos[party.turn]);
        if (restart || phase != party.phase || newStep || party.age < lastAge) {
            double priorAge = age;
            age = party.age;
            if (party.phase == StarlightParty.DICE) {
                diceStart = !restart && phase == StarlightParty.ROLL
                        ? Math.IEEEremainder((now - age) * .13, 2 * Math.PI) : 0;
            } else if (party.phase == StarlightParty.WALK) {
                walkIn = !restart && phase == StarlightParty.WALK && walkOut && destination == party.from;
                // A packet can announce the next tile slightly before or after the visual crossing.
                if (walkIn && !interrupted) {
                    double carry = Math.min(0, priorAge - walkTicks) + Math.max(0, elapsed);
                    age = Math.max(party.age - .35, Math.min(party.age + .65, carry));
                }
                walkTicks = BoardHud.delay(6, quick);
                int tile = party.pos[party.turn];
                // Only a straight, uninterrupted perimeter move can carry speed into the next tile.
                walkOut = party.steps > 0 && party.from < 32 && tile < 32 && (tile & 7) != 0
                        && tile != 1 && tile != 17 && tile != party.star && StarlightParty.TILES.charAt(tile) != 'S';
            }
        } else if (interrupted) {
            age = Math.max(age, party.age);
        } else {
            // Phase age is server-relative. A local fractional tick can wrap before the next packet.
            age = Math.max(party.age - .35, Math.min(party.age + 1.35, age + Math.max(0, elapsed)));
        }
        lastTime = now;
        lastAge = party.age;
        turn = party.turn;
        from = party.from;
        destination = party.pos[turn];
        phase = party.phase;
        round = party.round;
        if (phase < StarlightParty.INTRO || phase > StarlightParty.RETURN) {
            game = -1;
            return;
        }
        PartyArena arena = party.arena;
        if (restart || interrupted || game != arena.game || mask != arena.mask || arena.time < latest) {
            poses.clear();
            game = arena.game;
            mask = arena.mask;
            latest = -1;
        }
        if (arena.time != latest) {
            // Two packets can be processed between frames. Keep the intermediate turn or jump.
            if (latest >= 0 && previous.game == game && previous.mask == mask && previous.time > latest
                    && previous.time + 1 == arena.time) poses.append(previous.time).copyFrom(previous);
            poses.append(arena.time).copyFrom(arena);
            latest = arena.time;
        }
        poses.sample(now);
    }

    double walkProgress(double t) {
        double in = walkIn ? .8 : 0, out = walkOut ? .8 : 0;
        if (t < 0) return t * in;
        return BoardMotion.ease(t) + t * (1 - t) * ((1 - t) * in - t * out);
    }

    double diceAngle() {
        if (phase == StarlightParty.ROLL) return lastTime * .13;
        // Keep the idle heading and angular velocity on release, then settle face forward.
        double t = Math.min(1, age / 14);
        return diceStart + (2 * Math.PI - diceStart) * BoardMotion.ease(t) + 14 * .13 * t * (1-t) * (1-t);
    }

    public double blend(StarlightParty party) {
        return MinigameCameraPreset.blend(party, (float)(age - party.age));
    }

    public double track(MinigameCameraPreset preset) {
        double a = preset.track(before());
        return a + (preset.track(after()) - a) * fraction();
    }

    PartyArena before() { return poses.from(); }
    PartyArena after() { return poses.to(); }
    double fraction() { return poses.fraction(); }
}
