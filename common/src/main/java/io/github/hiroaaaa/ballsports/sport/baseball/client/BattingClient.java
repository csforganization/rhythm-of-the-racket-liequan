package io.github.hiroaaaa.ballsports.sport.baseball.client;

import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.BattingServer;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class BattingClient {
	private static final Map<UUID, BattingClient> VIEWS = new HashMap<>();
	private static boolean held;
	private java.util.List<BaseballEntity> nearby = java.util.Collections.emptyList();
	final Batting state = new Batting();
	private long swing = -100, lastSwing = -100, received;
	private boolean queued;
	private float oldX, oldY, weight, oldWeight;

	private BattingClient() {}

	public static void register() {
		PitchingScreen.register();
		PitchGuide.register();
		MaidBaseballAnimation.register();
		BallSportsServices.client().registerS2C(BattingServer.POSE, buf -> {
			UUID id = buf.readUUID();
			boolean active = buf.readBoolean();
			float yaw = active ? buf.readFloat() : 0;
			float x = active ? buf.readFloat() : 0;
			float y = active ? buf.readFloat() : 0;
			long start = active ? buf.readLong() : -100;
			long now = active ? buf.readLong() : 0;
			boolean left = active && buf.isReadable() && buf.readBoolean();
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> {
				if (mc.level == null || mc.player == null) return;
				boolean self = id.equals(mc.player.getUUID());
				BattingClient view = VIEWS.computeIfAbsent(id, key -> new BattingClient());
				if (!active) {
					view.state.active = false;
					return;
				}
				if (self && !view.state.active) return;
				view.received = mc.level.getGameTime();
				view.state.active = true;
				view.state.bodyLockYaw = yaw;
				view.state.leftHanded = left;
				if (!self) {
					view.state.aimX = x;
					view.state.aimY = y;
				}
				if (view.lastSwing != start && now - start < Batting.END) {
					view.lastSwing = start;
					if (!self || view.received - view.swing >= Batting.END) view.swing = view.received - (now - start);
				}
			});
		});
		BallSportsServices.client().registerEndClientTick(BattingClient::tick);
		BallSportsServices.client().registerClientDisconnect(() -> {
			VIEWS.clear();
			PitchingScreen.cancelRequest();
			held = false;
		});
	}

	static BattingClient view(Player player) {
		return VIEWS.get(player.getUUID());
	}

	private static BattingClient local() {
		Player p = Minecraft.getInstance().player;
		BattingClient v = p == null ? null : view(p);
		return v != null && v.state.active ? v : null;
	}

	public static boolean active() { return local() != null; }

	public static void leaveForMenu(Minecraft mc) {
		BattingClient v = local();
		if (v != null && v.state.leaveForMenu(true, mc.gui.screen() != null)) v.send(BattingServer.EXIT);
	}

	public static boolean use(Minecraft mc) {
		if (mc.player == null || mc.gui.screen() != null) return false;
		if (!active() && PitchingScreen.request(mc)) return false;
		if (!mc.player.getMainHandItem().is(Baseball.BAT)) return false;
		if (held) return true;
		held = true;
		if (active()) local().exit();
		else if (BattingServer.safe(mc.player)) {
			BattingClient v = new BattingClient();
			v.state.enter(mc.player.getYRot(), mc.player.getInventory().getSelectedSlot(),
					mc.player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT);
			v.received = mc.level.getGameTime();
			VIEWS.put(mc.player.getUUID(), v);
			v.send(BattingServer.ENTER);
		} else {
			mc.player.sendOverlayMessage(Component.translatable(BallSportsServerConfig.isItemEnabled(Baseball.BAT)
					? "baseball.ballsports.stand" : "message.ballsports.config.disabled"));
		}
		return true;
	}

	private void send(int op) {
		BallSportsServices.PLATFORM.sendToServer(BattingServer.INPUT, buf -> {
			buf.writeByte(op);
			buf.writeFloat(state.aimX);
			buf.writeFloat(state.aimY);
		});
	}

	private void exit() {
		state.active = false;
		send(BattingServer.EXIT);
	}

	public static boolean attack(Minecraft mc) {
		BattingClient v = local();
		if (v == null) return false;
		long now = mc.level.getGameTime();
		long age = now - v.swing;
		if (age >= Batting.END) v.swing(now);
		else if (age >= Batting.END - Batting.BUFFER) v.queued = true;
		return true;
	}

	private void swing(long now) {
		queued = false;
		swing = now;
		send(BattingServer.SWING);
	}

	public static Input keyboard(Input input) {
		BattingClient v = local();
		if (v == null) return input;
		Minecraft mc = Minecraft.getInstance();
		if (input.shift() || mc.gui.screen() != null) {
			v.exit();
			return input;
		}
		if (mc.level.getGameTime() - v.swing >= Batting.CONTACT_END) {
			float x = v.state.aimX, y = v.state.aimY;
			v.state.steer((input.right() ? 1 : 0) - (input.left() ? 1 : 0),
					(input.forward() ? 1 : 0) - (input.backward() ? 1 : 0));
			if (x != v.state.aimX || y != v.state.aimY) v.send(BattingServer.AIM);
		}
		return Input.EMPTY;
	}

	public static void clampLook() {
		BattingClient v = local();
		if (v == null) return;
		Player p = Minecraft.getInstance().player;
		float yaw = v.state.head(p.getYRot());
		p.setYRot(yaw);
		p.yRotO = v.state.head(p.yRotO);
		p.setYHeadRot(yaw);
		p.setXRot(Mth.clamp(p.getXRot(), -55, 60));
	}

	private static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null) return;
		if (!mc.options.keyUse.isDown()) held = false;
		BattingClient self = local();
		if (self != null) {
			if (!self.state.check(BattingServer.safe(mc.player) && mc.gui.screen() == null,
					mc.player.getInventory().getSelectedSlot())) self.exit();
			else {
				long now = mc.level.getGameTime();
				if (self.queued && now - self.swing >= Batting.END) self.swing(now);
				clampLook();
				if (!mc.gui.hud.isHidden()) {
					self.nearby = LoadedArea.entities(mc.level, BaseballEntity.class,
							mc.player.getBoundingBox().inflate(24), ball -> true);
					for (BaseballEntity ball : self.nearby) PitchGuide.prepare(ball, mc);
				} else {
					self.nearby = java.util.Collections.emptyList();
				}
				mc.player.setDeltaMovement(0, mc.player.getDeltaMovement().y, 0);
			}
		}
		VIEWS.entrySet().removeIf(entry -> {
			BattingClient v = entry.getValue();
			Player p = mc.level.getPlayerByUUID(entry.getKey());
			if (mc.level.getGameTime() - v.received > 45 && v.state.active) {
				if (p == mc.player) v.exit();
				else v.state.active = false;
			}
			v.oldWeight = v.weight;
			v.weight = Mth.clamp(v.weight + (v.state.active ? 0.25F : -0.2F), 0, 1);
			if (p != null && v.weight > 0 && p.getMainHandItem().is(Baseball.BAT)) {
				float yaw = v.state.bodyLockYaw;
				p.yBodyRotO = v.state.active ? yaw : Mth.rotLerp(v.oldWeight, p.getYRot(), yaw);
				p.yBodyRot = v.state.active ? yaw : Mth.rotLerp(v.weight, p.getYRot(), yaw);
			}
			v.oldX += (v.state.aimX - v.oldX) * 0.7F;
			v.oldY += (v.state.aimY - v.oldY) * 0.7F;
			return !v.state.active && v.weight == 0;
		});
	}

	Batting.Pose pose(Player player, float partial) {
		double tick = player.level().getGameTime() - swing + partial;
		float lerp = tick >= 0 && tick < Batting.END ? 1 : partial;
		return Batting.pose(Mth.lerp(lerp, oldX, state.aimX), Mth.lerp(lerp, oldY, state.aimY),
				tick, state.active && tick >= 0 && tick <= Batting.CONTACT_END ? Math.max(blend(partial), Batting.smooth(tick)) : blend(partial), state.leftHanded);
	}

	double blend(float partial) { return Batting.smooth(Mth.lerp(partial, oldWeight, weight)); }

	private void controls(GuiGraphicsExtractor ctx, Minecraft mc, int cx, int top, int rw, float partial, double arrival) {
		Component keys = Component.translatable("baseball.ballsports.stance",
				mc.options.keyUp.getTranslatedKeyMessage(), mc.options.keyDown.getTranslatedKeyMessage(),
				mc.options.keyLeft.getTranslatedKeyMessage(), mc.options.keyRight.getTranslatedKeyMessage(),
				mc.options.keyAttack.getTranslatedKeyMessage(), mc.options.keyUse.getTranslatedKeyMessage());
		int y = 8;
		for (FormattedCharSequence line : mc.font.split(keys, ctx.guiWidth() - 16)) {
			ctx.text(mc.font, line, (ctx.guiWidth() - mc.font.width(line)) / 2, y, 0xFFFFFFFF);
			y += 11;
		}
		double age = mc.level.getGameTime() - swing + partial;
		boolean recovering = age < Batting.END;
		boolean prompt = arrival >= 1 && arrival <= Batting.CONTACT_END;
		int color = recovering ? 0xFFFFC770 : prompt ? 0xFF65FF93 : 0xFF80E9FF;
		String status = queued ? "queued" : recovering ? (age < Batting.CONTACT_END ? "swing" : "recover")
				: prompt ? "now" : arrival > Batting.CONTACT_END && Double.isFinite(arrival) ? "incoming" : "ready";
		Component text = Component.translatable("baseball.ballsports.timing." + status);
		int half = Math.max(rw, (mc.font.width(text) + 1) / 2 + 4);
		ctx.fill(cx-half-1, top-23, cx+half+1, top-5, 0xC00B172B);
		ctx.centeredText(mc.font, text, cx, top-21, color);
		double progress = recovering ? age / Batting.END : Double.isFinite(arrival) ? 1 - (arrival - Batting.CONTACT) / 12 : 0;
		ctx.fill(cx-rw, top-10, cx+rw, top-7, 0xFF36405A);
		ctx.fill(cx-rw, top-10, cx-rw + (int)(2*rw*Mth.clamp(progress, 0, 1)), top-7, color);
	}

	public static void hud(GuiGraphicsExtractor ctx, float partial) {
		Minecraft mc = Minecraft.getInstance();
		BattingClient v = local();
		if (v == null || mc.gui.hud.isHidden() || mc.gui.screen() != null) return;
		int h = mc.getWindow().getGuiScaledHeight(), w = mc.getWindow().getGuiScaledWidth();
		int rh = Math.min(46, Math.min((h - 96) / 3, w / 10));
		if (rh < 8) return;
		int rw = Math.round(rh * 0.81F), cx = v.state.leftHanded ? w - w / 4 : w / 4, cy = Math.min(h / 2, h - 80 - rh);
		ctx.fill(cx-rw, cy-rh, cx+rw, cy+rh, 0x45100819);
		ctx.outline(cx-rw, cy-rh, rw*2+1, rh*2+1, 0xCBFFFFFF);
		ctx.fill(cx-rw-2, cy-rh, cx-rw+1, cy-rh+rh/2, 0xFFFF304C);
		ctx.fill(cx+rw-1, cy+rh-rh/2, cx+rw+2, cy+rh, 0xFFFF304C);
		ctx.fill(cx-rw, cy, cx+rw, cy+1, 0x44FFFFFF);
		ctx.fill(cx, cy-rh, cx+1, cy+rh, 0x44FFFFFF);
		Vec3 f = Vec3.directionFromRotation(0, v.state.forwardYaw());
		Vec3 r = f.cross(new Vec3(0, 1, 0));
		double center = v.state.zoneCenter();
		PitchGuide.preview(ctx,cx,cy,rw,rh,center);
		double arrival = Double.POSITIVE_INFINITY;
		for (int i = 0; i < v.nearby.size(); i++) {
			BaseballEntity ball = v.nearby.get(i);
			if (ball.isRemoved() || ball.level() != mc.level || !ball.intendedFor(mc.player)) continue;
			double speed = -ball.getDeltaMovement().dot(f);
			if (speed <= 0 || ball.guideId() < 0 && speed < 7.0 / 20) continue;
			Vec3 rel = ball.getPosition(partial).subtract(mc.player.position()).add(0, 0.09, 0);
			double z = rel.dot(f);
			if (z < Batting.PLATE || Math.abs(rel.dot(r) - center) > 2) continue;
			int bx = cx + Math.round(rw * Batting.limit((float) ((rel.dot(r) - center) / Batting.WIDTH)));
			int by = cy - Math.round(rh * Batting.limit((float) ((rel.y - 1.1) / Batting.HEIGHT)));
			double remaining = PitchGuide.remaining(ball, ctx, cx, cy, rw, rh, center, partial);
			if (!Double.isFinite(remaining)) remaining = (z - Batting.PLATE) / speed;
			if (remaining < 0) continue;
			arrival = Math.min(arrival, remaining);
			int size = remaining <= Batting.CONTACT_END ? 3 : 2;
			ctx.fill(bx-size, by-size, bx+size+1, by+size+1, size == 3 ? 0xFFFFD456 : 0xFFFFFFFF);
		}
		v.controls(ctx, mc, cx, cy-rh, rw, partial, arrival);
		int x = cx + Math.round(rw * v.state.aimX), y = cy - Math.round(rh * v.state.aimY);
		ctx.outline(x-5, y-4, 11, 9, 0xFFFA2647);
		ctx.fill(x-7, y, x-2, y+1, 0xFFFFFFFF);
		ctx.fill(x+3, y, x+8, y+1, 0xFFFFFFFF);
	}
}
