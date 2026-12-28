package io.github.hiroaaaa.ballsports.sport.baseball.client;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.baseball.BaseballPitchingMachineBlockEntity;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.hiroaaaa.ballsports.core.client.render.SportsGeometry;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** Render both views from the same release. Network positions are interpolated and lag the simulation. */
final class PitchGuide {
	private static final Map<BaseballEntity, PitchGuide> CACHE = new WeakHashMap<>();
	private static final Map<BlockPos, PitchGuide> PREVIEWS = new HashMap<>();
	private final Vec3 forward, right, feet;
	private long expires;
	private double flightTicks = Double.POSITIVE_INFINITY;
	private final List<Vec3> arc = new ArrayList<>();

	static void register() {
		BallSportsServices.client().registerS2C(BaseballPitchingMachineBlockEntity.PREVIEW, buf -> {
			BlockPos pos = buf.readBlockPos();
			int count = buf.readVarInt();
			if (count < 0 || count > 76) return;
			List<Vec3> samples = new ArrayList<>(count);
			for (int i=0;i<count;i++) samples.add(new Vec3(buf.readDouble(),buf.readDouble(),buf.readDouble()));
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> {
				PREVIEWS.remove(pos);
				if (count == 0 || mc.level == null || !BattingClient.active()) return;
				Batting state = BattingClient.view(mc.player).state;
				PitchGuide guide = new PitchGuide(Vec3.directionFromRotation(0,state.forwardYaw()),mc.player.position());
				guide.arc.addAll(samples);
				guide.expires = mc.level.getGameTime()+70;
				PREVIEWS.put(pos,guide);
			});
		});
		BallSportsServices.client().registerClientDisconnect(PREVIEWS::clear);
		BallSportsServices.client().registerEndClientTick(mc -> {
			if (mc.level == null || !BattingClient.active()) PREVIEWS.clear();
			else PREVIEWS.values().removeIf(guide -> mc.level.getGameTime() >= guide.expires);
		});
	}

	static void preview(GuiGraphicsExtractor ctx, int cx, int cy, int rw, int rh, double center) {
		if (!BallSportsClientSettings.baseballTrajectory(false)) return;
		for (PitchGuide guide : PREVIEWS.values()) guide.hud(ctx,cx,cy,rw,rh,center);
	}

	private PitchGuide(Vec3 f, Vec3 player) {
		forward = f;
		right = f.cross(new Vec3(0,1,0));
		feet = player;
	}

	private PitchGuide(BaseballEntity ball, Vec3 f, Vec3 player) {
		this(f,player);
		Vec3 origin = ball.releasePoint().subtract(feet);
		double distance = origin.dot(f) - Batting.PLATE;
		V axis = new V(-f.x,0,-f.z);
		Practice.Crossing crossing = Practice.predict(ball.releaseFlight(),axis,distance);
		if (crossing == null) return;
		flightTicks = crossing.ticks;
		for (V v : Practice.trace(ball.releaseFlight(), axis, distance))
			arc.add(origin.add(v.x,v.y,v.z));
	}

	static void prepare(BaseballEntity ball, Minecraft mc) {
		if (ball.guideId() != mc.player.getId()) return;
		Batting state = BattingClient.view(mc.player).state;
		Vec3 f = Vec3.directionFromRotation(0, state.forwardYaw());
		Vec3 feet = mc.player.position();
		PitchGuide guide = CACHE.get(ball);
		if (guide == null || !guide.forward.equals(f) || feet.distanceToSqr(guide.feet) > 0.0001) {
			guide = new PitchGuide(ball,f,feet);
			CACHE.put(ball, guide);
		}
	}

	static double remaining(BaseballEntity ball, GuiGraphicsExtractor ctx, int cx, int cy, int rw, int rh,
			double center, float partial) {
		Minecraft mc = Minecraft.getInstance();
		PitchGuide guide = CACHE.get(ball);
		if (guide == null || ball.guideId() != mc.player.getId() || guide.arc.isEmpty()) return Double.POSITIVE_INFINITY;
		// Release and input travel in opposite directions. Account for the round trip
		// only in the cue, never in the server's hit test.
		net.minecraft.client.multiplayer.PlayerInfo info = mc.player.connection.getPlayerInfo(mc.player.getUUID());
		double delay = info == null ? 0 : Math.max(0, Math.min(4, info.getLatency() / 50.0));
		double remaining = guide.flightTicks - ball.tickCount - partial - delay;
		if (remaining >= 0 && PREVIEWS.isEmpty() && BallSportsClientSettings.baseballTrajectory(false))
			guide.hud(ctx,cx,cy,rw,rh,center);
		return remaining;
	}

	static PitchGuide visible(BaseballEntity ball, float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (!BallSportsClientSettings.baseballTrajectory(true) || mc.player == null || ball.guideId() != mc.player.getId() || mc.gui.screen() != null
				|| mc.gui.hud.isHidden() || !BattingClient.active()) return null;
		Batting state = BattingClient.view(mc.player).state;
		Vec3 f = Vec3.directionFromRotation(0, state.forwardYaw());
		Vec3 feet = mc.player.position();
		if (mc.player.getViewVector(partial).dot(f) < 0.5
				|| ball.getPosition(partial).subtract(feet).dot(f) <= Batting.PLATE) return null;
		PitchGuide guide = CACHE.get(ball);
		if (guide == null || !guide.forward.equals(f) || feet.distanceToSqr(guide.feet) > 0.0001) return null;
		return guide.arc.isEmpty() ? null : guide;
	}

	void world(PoseStack.Pose matrix, SportsGeometry buffers, Vec3 position) {
		VertexConsumer lines = buffers.getBuffer(RenderTypes.lines());
		Vec3 center = position.subtract(feet).add(0,0.09,0);
		Vec3 previous = Vec3.ZERO;
		for (int i=1; i<arc.size(); i++) {
			Vec3 next = arc.get(i).subtract(center);
			if (next.dot(forward) >= 0) continue;
			Vec3 tangent = next.subtract(previous).normalize();
			if (tangent.lengthSqr() == 0) continue;
			int alpha = 68 + 116*i/arc.size();
			for (int end = 0; end < 2; end++) {
				Vec3 p = end == 0 ? previous : next;
				lines.addVertex(matrix,(float)p.x,(float)p.y,(float)p.z).setColor(102,235,255,alpha)
						.setNormal(matrix,(float)tangent.x,(float)tangent.y,(float)tangent.z);
			}
			previous = next;
		}
	}

	private void hud(GuiGraphicsExtractor ctx, int cx, int cy, int rw, int rh, double center) {
		int x = cx, y = cy;
		for (int i=0; i<arc.size(); i++) {
			Vec3 p = arc.get(i);
			double scale = 1 / (1 + 0.32*Math.max(0, p.dot(forward)-Batting.PLATE));
			int nx = cx + Math.round(rw*Batting.limit((float)((p.dot(right)-center)*scale/Batting.WIDTH)));
			int ny = cy - Math.round(rh*Batting.limit((float)((p.y-1.10)*scale/Batting.HEIGHT)));
			int pixels = Math.max(Math.abs(nx-x),Math.abs(ny-y));
			if (i > 0) for (int j=1; j<=pixels; j++) {
				int px = x+(nx-x)*j/pixels, py = y+(ny-y)*j/pixels;
				ctx.fill(px,py,px+2,py+2,0x9967E8FF);
			}
			x = nx;
			y = ny;
		}
		for (int i=0; i<28; i++) {
			double angle = i*Math.PI/14;
			int px = x+(int)Math.round(5*Math.cos(angle)), py = y+(int)Math.round(5*Math.sin(angle));
			ctx.fill(px,py,px+2,py+2,0xFF67E8FF);
		}
	}
}
