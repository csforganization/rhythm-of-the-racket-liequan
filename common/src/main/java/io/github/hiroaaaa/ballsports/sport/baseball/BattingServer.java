package io.github.hiroaaaa.ballsports.sport.baseball;

import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballHitResult;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

public final class BattingServer {
	public static final Identifier INPUT = BallSportsMod.id("bat_input");
	public static final Identifier POSE = BallSportsMod.id("bat_pose");
	public static final int ENTER = 0, EXIT = 1, AIM = 2, SWING = 3;
	private static final Map<ServerPlayer, BattingServer> PLAYERS = new HashMap<>();

	private final Batting state = new Batting();
	private final Vec3 anchor, forward, right;
	private final Level world;
	private long swing = -100, lastUpdate = -100;
	private boolean resolved = true, dirty, queued;

	private BattingServer(ServerPlayer player) {
		state.enter(player.getYRot(), player.getInventory().getSelectedSlot(), player.getMainArm() == HumanoidArm.LEFT);
		world = player.level();
		anchor = player.position();
		forward = Vec3.directionFromRotation(0, state.forwardYaw());
		right = forward.cross(new Vec3(0, 1, 0));
	}

	public static Vec3 forward(Player player) {
		BattingServer pose = PLAYERS.get(player);
		return pose == null ? Vec3.directionFromRotation(0, player.getYRot()) : pose.forward;
	}

	public static boolean active(Player player) {
		BattingServer stance = PLAYERS.get(player);
		return stance != null && player instanceof ServerPlayer && stance.valid((ServerPlayer) player);
	}

	public static boolean safe(Player player) {
		return player.isAlive() && player.onGround() && !player.isPassenger() && !player.isShiftKeyDown()
				&& !player.isSpectator() && !player.isSleeping() && !player.isInWater()
				&& !player.isInLava() && !player.getAbilities().flying && player.hurtTime == 0
				&& player.getMainHandItem().is(Baseball.BAT) && BallSportsServerConfig.isItemEnabled(Baseball.BAT);
	}

	private boolean valid(ServerPlayer player) {
		return state.check(world == player.level() && safe(player) && player.distanceToSqr(anchor) < 0.09
						&& state.leftHanded == (player.getMainArm() == HumanoidArm.LEFT),
				player.getInventory().getSelectedSlot());
	}

	public static void register() {
		BallSportsServices.PLATFORM.registerC2S(INPUT, (server, player, buf) -> {
			int op = buf.readUnsignedByte();
			float x = buf.readFloat(), y = buf.readFloat();
			return () -> handle(player, op, x, y);
		});
		BallSportsServices.PLATFORM.registerServerPlayerDisconnect((server, player) -> PLAYERS.remove(player));
		BallSportsServices.PLATFORM.registerEndServerTick(server -> {
			Iterator<Map.Entry<ServerPlayer, BattingServer>> it = PLAYERS.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<ServerPlayer, BattingServer> entry = it.next();
				ServerPlayer player = entry.getKey();
				BattingServer stance = entry.getValue();
				if (!stance.valid(player)) {
					it.remove();
					broadcast(player, null);
				} else stance.tick(player);
			}
		});
	}

	private static void handle(ServerPlayer player, int op, float x, float y) {
		BattingServer stance = PLAYERS.get(player);
		if (op == EXIT || (stance != null && !stance.valid(player))) {
			PLAYERS.remove(player);
			broadcast(player, null);
			return;
		}
		if (op == ENTER) {
			if (stance == null && safe(player)) {
				stance = new BattingServer(player);
				PLAYERS.put(player, stance);
				BaseballPitchingMachineBlockEntity machine = BaseballPitchingMachineBlockEntity.nearest(player.level(), player.position());
				if (machine != null) machine.hint(player, stance.forward);
			}
			broadcast(player, stance);
			return;
		}
		if (stance == null || (op != AIM && op != SWING) || !Float.isFinite(x) || !Float.isFinite(y)) return;
		long now = stance.world.getGameTime();
		long age = now - stance.swing;
		if (age < Batting.CONTACT_END || op == SWING && age < Batting.END - Batting.BUFFER) return;
		stance.state.aimX = Batting.limit(x);
		stance.state.aimY = Batting.limit(y);
		stance.dirty = true;
		if (op == SWING) {
			// Network jitter can deliver a locally ready swing a few ticks early.
			if (age < Batting.END) stance.queued = true;
			else stance.startSwing(player, now);
		}
	}

	private void startSwing(ServerPlayer player, long now) {
		queued = false;
		swing = now;
		resolved = false;
		broadcast(player, this);
	}

	private void tick(ServerPlayer player) {
		player.setSprinting(false);
		player.setDeltaMovement(0, player.getDeltaMovement().y, 0);
		if (player.distanceToSqr(anchor) > 0.0001) player.teleportTo(anchor.x, anchor.y, anchor.z);
		player.yBodyRot = player.yBodyRotO = state.bodyLockYaw;
		player.setYRot(state.head(player.getYRot()));
		player.setYHeadRot(player.getYRot());
		long now = world.getGameTime();
		if (queued && now - swing >= Batting.END) startSwing(player, now);
		if (!resolved && now - swing >= Batting.CONTACT_END) {
			resolved = true;
			feedback(player, BaseballHitResult.Kind.SWING_MISS);
		}
		if (dirty || now - lastUpdate >= 15) broadcast(player, this);
	}

	private static void broadcast(ServerPlayer player, BattingServer stance) {
		BallSportsServices.PLATFORM.sendToTracking(player, player, POSE, buf -> {
			buf.writeUUID(player.getUUID());
			buf.writeBoolean(stance != null);
			if (stance != null) {
				buf.writeFloat(stance.state.bodyLockYaw);
				buf.writeFloat(stance.state.aimX);
				buf.writeFloat(stance.state.aimY);
				buf.writeLong(stance.swing);
				buf.writeLong(stance.world.getGameTime());
				buf.writeBoolean(stance.state.leftHanded);
			}
		});
		if (stance != null) {
			stance.dirty = false;
			stance.lastUpdate = stance.world.getGameTime();
		}
	}

	public static boolean contact(BaseballEntity ball, Vec3 start, Vec3 delta, int step, BaseballPhysics.Flight flight) {
		for (Map.Entry<ServerPlayer, BattingServer> entry : PLAYERS.entrySet()) {
			BattingServer stance = entry.getValue();
			ServerPlayer player = entry.getKey();
			if (stance.resolved || stance.world != ball.level() || !ball.intendedFor(player) || ball.distanceToSqr(player) > 9
					|| !stance.valid(player)) continue;
			// Level time has already advanced. The first substep begins at the previous tick.
			double tick = stance.world.getGameTime() - stance.swing - 1 + (double) step / BaseballPhysics.STEPS;
			V a = stance.local(start.subtract(stance.anchor));
			V b = a.add(stance.local(delta));
			Batting.Contact hit = ball.guideId() == player.getId()
					? stance.state.plateContact(a, b, tick, 1.0 / BaseballPhysics.STEPS)
					: stance.state.sweep(a, b, tick, 1.0 / BaseballPhysics.STEPS);
			if (hit == null || !player.hasLineOfSight(ball)) continue;
			V spin = stance.local(new Vec3(flight.spin.x, flight.spin.y, flight.spin.z));
			BaseballHitResult result = BaseballPhysics.hit(hit.horizontal, hit.height, stance.state.leftHanded ? -hit.timing : hit.timing,
					flight.velocity.length(), spin.x, spin.y);
			if (result.kind == BaseballHitResult.Kind.SWING_MISS) continue;
			stance.resolved = true;
			ball.applyHit(player, result, stance.forward);
			if (result.kind == BaseballHitResult.Kind.HOME_RUN) {
				player.sendOverlayMessage(Component.translatable("baseball.ballsports.sweet").withStyle(ChatFormatting.GOLD));
			} else feedback(player, result.kind);
			return true;
		}
		return false;
	}

	private V local(Vec3 v) {
		return new V(v.dot(right), v.y, v.dot(forward));
	}

	private static void feedback(ServerPlayer player, BaseballHitResult.Kind kind) {
		player.sendOverlayMessage(Component.translatable("baseball.ballsports.hit." + kind.name().toLowerCase(Locale.ROOT))
				.withStyle(kind == BaseballHitResult.Kind.HOME_RUN ? ChatFormatting.GOLD : ChatFormatting.WHITE));
	}
}
