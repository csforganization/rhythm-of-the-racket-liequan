package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig;
import io.github.hiroaaaa.ballsports.core.match.MatchStamina;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.core.util.StrokeType;
import io.github.hiroaaaa.ballsports.mahjong.client.MahjongGlobalSettingsScreen;
import io.github.hiroaaaa.ballsports.sport.badminton.entity.ShuttlecockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsSettingsScreen;
import io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import io.github.hiroaaaa.ballsports.sport.volleyball.VolleyballEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Client-only S2C packet receivers for core sports networking.
 * Isolated from {@link ModNetworking} so dedicated servers never load client classes.
 */
public final class ModClientNetworking {

	private ModClientNetworking() {
	}

	public static void register() {
		ModNetworking.setClientHandSupplier(() -> BallSportsClientState.hand().ordinal());
		WagerNotice.register();

		BallSportsServices.client().registerS2C(ModNetworking.POSE_CHANNEL, buf -> {
			UUID uuid = buf.readUUID();
			float tilt = buf.readFloat();
			float sideTilt = buf.readFloat();
			byte handId = buf.readByte();
			float swingPower = buf.readFloat();
			boolean autoHand = buf.readBoolean();
			byte strokeId = buf.readByte();
			float smashMeter = buf.readFloat();
			boolean smashActive = buf.readBoolean();
			float stamina = buf.isReadable() ? buf.readFloat() : MatchStamina.MAX_STAMINA;
			boolean staminaActive = buf.isReadable() && buf.readBoolean();
			byte badmintonHoldState = buf.isReadable() ? buf.readByte() : 0;
			boolean badmintonServeBackhand = !buf.isReadable() || buf.readBoolean();
			float badmintonHoldCharge = buf.isReadable() ? buf.readFloat() : 0.0F;
			int swingDurationTicks = buf.isReadable() ? buf.readVarInt() : ModNetworking.PINGPONG_SWING_TICKS;
			int hiddenServeTicks = buf.isReadable() ? buf.readVarInt() : 0;
			int charge = buf.isReadable() ? buf.readByte() : 0;
			Minecraft.getInstance().execute(() ->
					applyPose(uuid, tilt, sideTilt, PlayerHand.byId(handId), swingPower, autoHand,
							StrokeType.byId(strokeId), smashMeter, smashActive, stamina, staminaActive,
							badmintonHoldState, badmintonServeBackhand, badmintonHoldCharge, swingDurationTicks,
							hiddenServeTicks, charge));
		});

		BallSportsServices.client().registerS2C(ModNetworking.MOTION_CHANNEL, buf -> {
			int entityId = buf.readVarInt();
			double px = buf.readDouble();
			double py = buf.readDouble();
			double pz = buf.readDouble();
			double vx = buf.readDouble();
			double vy = buf.readDouble();
			double vz = buf.readDouble();
			float sx = buf.readFloat();
			float sy = buf.readFloat();
			float sz = buf.readFloat();
			boolean smashShot = buf.readBoolean();
			int revision = buf.readVarInt();
			float topSpin = buf.isReadable() ? buf.readFloat() : 0.0F;
			float sideSpin = buf.isReadable() ? buf.readFloat() : 0.0F;
			float wobbleAmp = buf.isReadable() ? buf.readFloat() : 0.0F;
			float sinkBias = buf.isReadable() ? buf.readFloat() : 0.0F;
			int flightAge = buf.isReadable() ? buf.readVarInt() : 0;
			Minecraft.getInstance().execute(() ->
					applyMotion(entityId, px, py, pz, vx, vy, vz, sx, sy, sz, smashShot, revision,
							topSpin, sideSpin, wobbleAmp, sinkBias, flightAge));
		});

		BallSportsServices.client().registerS2C(ModNetworking.VOLLEY_MOTION_CHANNEL, buf -> {
			int id = buf.readVarInt();
			Vec3 pos = Vec3.STREAM_CODEC.decode(buf), velocity = Vec3.STREAM_CODEC.decode(buf);
			boolean hold = buf.readBoolean();
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> {
				Entity ball = mc.level == null ? null : mc.level.getEntity(id);
				if (ball instanceof VolleyballEntity) ((VolleyballEntity)ball).acceptMotion(pos,velocity,hold);
			});
		});

		BallSportsServices.client().registerS2C(ModNetworking.SHUTTLE_MOTION_CHANNEL, buf -> {
			int entityId = buf.readVarInt();
			double px = buf.readDouble();
			double py = buf.readDouble();
			double pz = buf.readDouble();
			double vx = buf.readDouble();
			double vy = buf.readDouble();
			double vz = buf.readDouble();
			boolean smashShot = buf.readBoolean();
			int revision = buf.readVarInt();
			Minecraft.getInstance().execute(() ->
					applyShuttleMotion(entityId, px, py, pz, vx, vy, vz, smashShot, revision));
		});

		BallSportsServices.client().registerS2C(ModNetworking.ENTITY_ANIM_CHANNEL, buf -> {
			int entityId = buf.readVarInt();
			byte sportType = buf.readByte();
			byte handId = buf.readByte();
			byte strokeId = buf.readByte();
			float power = buf.readFloat();
			int swingDurationTicks = buf.readVarInt();
			int celebrationTicks = buf.readVarInt();
			Minecraft.getInstance().execute(() ->
					EntityAnimCache.applyPacket(
							entityId, sportType, handId, strokeId, power, swingDurationTicks, celebrationTicks));
		});

		BallSportsServices.client().registerS2C(ModNetworking.PINGPONG_HIT_VFX_CHANNEL, buf -> {
			double px = buf.readDouble();
			double py = buf.readDouble();
			double pz = buf.readDouble();
			byte vfxKind = buf.readByte();
			float hitPower = buf.readFloat();
			boolean hiddenServeCloud = buf.readBoolean();
			Minecraft.getInstance().execute(() ->
					applyPingPongHitParticles(px, py, pz, vfxKind, hitPower, hiddenServeCloud));
		});

		BallSportsServices.client().registerS2C(ModNetworking.MATCH_CONFIG_SYNC_CHANNEL, buf -> {
			byte[] payload = new byte[buf.readableBytes()];
			buf.readBytes(payload);
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> {
				if (!BallSportsServerConfig.canClientViewServerConfig()) return;
				FriendlyByteBuf copy = new FriendlyByteBuf(Unpooled.wrappedBuffer(payload));
				try {
					BallSportsMatchConfig.readAllFromBuf(copy);
				} finally {
					copy.release();
				}
				if (mc.gui.screen() instanceof ServerSettingsScreen) {
					((ServerSettingsScreen) mc.gui.screen()).refreshFromSync();
				} else if (mc.gui.screen() instanceof SportSettingsScreen) {
					((SportSettingsScreen) mc.gui.screen()).refreshFromSync();
				} else if (mc.gui.screen() instanceof BallSportsSettingsScreen) {
					((BallSportsSettingsScreen) mc.gui.screen()).refreshFromSync();
				} else if (mc.gui.screen() instanceof MahjongGlobalSettingsScreen) {
					((MahjongGlobalSettingsScreen) mc.gui.screen()).refreshFromSync();
				} else if (mc.gui.screen() instanceof BilliardsSettingsScreen) {
					((BilliardsSettingsScreen) mc.gui.screen()).refreshGlobalDifficulty(BallSportsMatchConfig.getBilliardsMaidDifficulty());
				}
			});
		});

		BallSportsServices.client().registerS2C(ModNetworking.SERVER_CONFIG_SYNC_CHANNEL, buf -> {
			byte[] payload = new byte[buf.readableBytes()];
			buf.readBytes(payload);
			Minecraft.getInstance().execute(() -> {
				if (!BallSportsServerConfig.canClientViewServerConfig()) return;
				FriendlyByteBuf copy = new FriendlyByteBuf(Unpooled.wrappedBuffer(payload));
				try {
					BallSportsServerConfig.readFromBuf(copy);
					Screen screen = Minecraft.getInstance().gui.screen();
					if (screen instanceof ServerSettingsScreen) ((ServerSettingsScreen) screen).refreshFromSync();
				} finally {
					copy.release();
				}
			});
		});

		BallSportsServices.client().registerS2C(ModNetworking.SERVER_CONFIG_ACCESS_CHANNEL, buf -> {
			boolean allowed = buf.isReadable() && buf.readBoolean();
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> {
				boolean previous = BallSportsServerConfig.canClientViewServerConfig();
				BallSportsServerConfig.setClientMayViewServerConfig(allowed);
				if (!allowed && !mc.hasSingleplayerServer()) {
					BallSportsServerConfig.clearPolicy();
					if (previous) BallSportsMatchConfig.reloadFromDisk();
				}
				if (previous == allowed) return;
				if (mc.gui.screen() instanceof ServerSettingsScreen) {
					((ServerSettingsScreen) mc.gui.screen()).refreshFromSync();
				} else if (mc.gui.screen() instanceof SportSettingsScreen) {
					((SportSettingsScreen) mc.gui.screen()).refreshFromSync();
				} else if (mc.gui.screen() instanceof BallSportsSettingsScreen) {
					((BallSportsSettingsScreen) mc.gui.screen()).refreshFromSync();
				} else if (mc.gui.screen() instanceof MahjongGlobalSettingsScreen) {
					((MahjongGlobalSettingsScreen) mc.gui.screen()).refreshFromSync();
				} else if (mc.gui.screen() instanceof BilliardsSettingsScreen) {
					((BilliardsSettingsScreen) mc.gui.screen()).refreshConfigAccess(allowed);
				}
			});
		});
	}

	private static void applyPose(UUID uuid, float tilt, float sideTilt, PlayerHand hand,
								  float swingPower, boolean autoHand, StrokeType stroke,
								  float smashMeter, boolean smashActive,
								  float stamina, boolean staminaActive,
								  byte badmintonHoldState, boolean badmintonServeBackhand,
								  float badmintonHoldCharge, int swingDurationTicks,
								  int hiddenServeTicks, int charge) {
		PaddlePoseCache.update(
				uuid, tilt, sideTilt, hand, swingPower, autoHand, stroke,
				badmintonHoldState, badmintonServeBackhand, badmintonHoldCharge, swingDurationTicks,
				hiddenServeTicks);
		PaddlePoseCache.get(uuid).setCharge(charge);

		Minecraft client = Minecraft.getInstance();
		if (client.player != null && client.player.getUUID().equals(uuid)) {
			if (autoHand && swingPower > 0.0F) {
				BallSportsClientState.applyServerAutoHand(hand);
			}
			BallSportsClientState.markSynced(tilt, sideTilt, hand);
			BallSportsClientState.updateSmashState(smashMeter, smashActive);
			BallSportsClientState.updateStaminaState(stamina, staminaActive);
		}
	}

	private static void applyShuttleMotion(int entityId, double px, double py, double pz,
										   double vx, double vy, double vz,
										   boolean smashShot, int revision) {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null) {
			return;
		}
		Entity entity = client.level.getEntity(entityId);
		if (entity instanceof ShuttlecockEntity) {
			((ShuttlecockEntity) entity).applyAuthoritativeMotion(px, py, pz, vx, vy, vz, smashShot, revision);
		}
	}

	private static void applyMotion(int entityId, double px, double py, double pz,
									double vx, double vy, double vz,
									float sx, float sy, float sz,
									boolean smashShot, int revision,
									float topSpin, float sideSpin, float wobbleAmp,
									float sinkBias, int flightAge) {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null) {
			return;
		}
		Entity entity = client.level.getEntity(entityId);
		if (entity instanceof PingPongBallEntity) {
			PingPongBallEntity ball = (PingPongBallEntity) entity;
			ball.applyAuthoritativeMotion(px, py, pz, vx, vy, vz, new Vec3(sx, sy, sz), smashShot, revision,
					topSpin, sideSpin, wobbleAmp, sinkBias, flightAge);
		}
	}

	private static void applyPingPongHitParticles(double px, double py, double pz,
												  byte vfxKind, float hitPower, boolean hiddenServeCloud) {
		if (!BallSportsClientSettings.isPingPongHitParticlesEnabled()) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.level == null) {
			return;
		}
		PingPongBallEntity.spawnClientHitParticles(client.level, px, py, pz, vfxKind, hitPower, hiddenServeCloud);
	}
}
