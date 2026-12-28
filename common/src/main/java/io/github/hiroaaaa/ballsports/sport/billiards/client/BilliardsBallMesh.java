package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.hiroaaaa.ballsports.core.client.render.SportsGeometry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class BilliardsBallMesh {
	static final RenderType LAYER = RenderTypes.entityCutoutCull(
			BallSportsMod.id("textures/entity/billiards_balls.png"));
	private static final int LATITUDES = 20;
	private static final int LONGITUDES = 32;
	private static final int COLUMNS = 4;
	private static final int ROWS = 5;
	private static final int TILE_WIDTH = 256;
	private static final int TILE_HEIGHT = 128;
	private static final int SNOOKER_TILE = 16;
	private static final int[] SNOOKER_COLORS = {
			0xE6B520, 0x177343, 0x883B20, 0x2257B7, 0xE66891, 0x17171C
	};
	private static final Quaternionf LABEL_UP = Axis.ZP.rotationDegrees(55.0F);
	private static final Vector3f[][] SPHERE = buildSphere();

	private BilliardsBallMesh() {
	}

	static void draw(PoseStack matrices, SportsGeometry geometry, int light, BallId id,
					 BilliardsGameMode mode, float radius, int step) {
		matrices.pushPose();
		matrices.mulPose(LABEL_UP);
		geometry.mesh(matrices, LAYER, (pose, vc) -> drawBall(pose, vc, light, id, mode, radius, step));
		matrices.popPose();
	}

	private static void drawBall(PoseStack.Pose entry, VertexConsumer vc, int light, BallId id,
								  BilliardsGameMode mode, float radius, int step) {
		Vector3f vertex = new Vector3f();
		Vector3f transformed = new Vector3f();
		int tile = id.number;
		int rgb = 0xFFFFFF;
		if (mode == BilliardsGameMode.SNOOKER && !id.isCueBall()) {
			tile = SNOOKER_TILE;
			rgb = id.isSnookerRed() ? 0xBD2027 : SNOOKER_COLORS[id.number - BallId.SNOOKER_YELLOW.number];
		}
		float u = (tile % COLUMNS * TILE_WIDTH + 0.5F) / (COLUMNS * TILE_WIDTH);
		float v = (tile / COLUMNS * TILE_HEIGHT + 0.5F) / (ROWS * TILE_HEIGHT);
		float du = (TILE_WIDTH - 1.0F) / (COLUMNS * TILE_WIDTH * LONGITUDES);
		float dv = (TILE_HEIGHT - 1.0F) / (ROWS * TILE_HEIGHT * LATITUDES);

		for (int lat = 0; lat < LATITUDES; lat += step) {
			float v0 = v + lat * dv;
			float v1 = v0 + step * dv;
			for (int lon = 0; lon < LONGITUDES; lon += step) {
				float u0 = u + lon * du;
				float u1 = u0 + step * du;
				emit(vc, entry, vertex, transformed, light, radius, SPHERE[lat][lon], u0, v0, rgb);
				emit(vc, entry, vertex, transformed, light, radius, SPHERE[lat + step][lon], u0, v1, rgb);
				emit(vc, entry, vertex, transformed, light, radius, SPHERE[lat + step][lon + step], u1, v1, rgb);
				emit(vc, entry, vertex, transformed, light, radius, SPHERE[lat][lon + step], u1, v0, rgb);
			}
		}
	}

	private static void emit(VertexConsumer vc, PoseStack.Pose entry, Vector3f vertex, Vector3f transformed,
							 int light, float radius, Vector3f normal, float u, float v, int rgb) {
		entry.pose().transformPosition(normal.x * radius, normal.y * radius, normal.z * radius, vertex);
		entry.transformNormal(normal.x, normal.y, normal.z, transformed);
		vc.addVertex(vertex.x, vertex.y, vertex.z, 0xFF000000 | rgb, u, v, OverlayTexture.NO_OVERLAY, light,
				transformed.x, transformed.y, transformed.z);
	}

	private static Vector3f[][] buildSphere() {
		Vector3f[][] sphere = new Vector3f[LATITUDES + 1][LONGITUDES + 1];
		for (int lat = 0; lat <= LATITUDES; lat++) {
			double theta = Math.PI * (0.5 - lat / (double) LATITUDES);
			for (int lon = 0; lon <= LONGITUDES; lon++) {
				double phi = -2.0 * Math.PI * ((lon / (double) LONGITUDES) - 0.25);
				sphere[lat][lon] = new Vector3f((float) (Math.cos(theta) * Math.cos(phi)),
						(float) Math.sin(theta), (float) (Math.cos(theta) * Math.sin(phi)));
			}
		}
		return sphere;
	}
}
