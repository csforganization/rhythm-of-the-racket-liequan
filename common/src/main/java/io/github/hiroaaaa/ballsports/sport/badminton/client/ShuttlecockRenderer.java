package io.github.hiroaaaa.ballsports.sport.badminton.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.badminton.entity.ShuttlecockEntity;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.hiroaaaa.ballsports.core.client.render.SportsGeometry;
import io.github.hiroaaaa.ballsports.core.client.render.SportsEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import com.mojang.math.Axis;

/**
 * 羽毛球 3D 实体渲染器：
 * - 前段软木球头半球（始终面向飞行速度方向）；
 * - 后段 12 片羽毛张开的镂空锥形裙摆，清晰呈现羽毛球飞行翻转姿态。
 */
public class ShuttlecockRenderer extends SportsEntityRenderer<ShuttlecockEntity> {

	private static final Identifier TEXTURE = BallSportsMod.id("textures/entity/shuttlecock.png");
	private static final int FEATHER_SEGMENTS = 12;
	private static final java.util.Map<ShuttlecockEntity, float[]> LAST_VALID_ANGLES =
			java.util.Collections.synchronizedMap(new java.util.WeakHashMap<ShuttlecockEntity, float[]>());

	public ShuttlecockRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.11F;
		this.shadowStrength = 0.25F;
	}

	@Override
	public boolean shouldRender(ShuttlecockEntity entity, net.minecraft.client.renderer.culling.Frustum frustum,
								double x, double y, double z) {
		return entity != null && entity.shouldRender(x, y, z);
	}

	@Override
	public void render(ShuttlecockEntity entity, float yaw, float tickDelta, PoseStack matrices,
					   SportsGeometry vertexConsumers, int light) {
		matrices.pushPose();
		matrices.translate(0.0, 0.12, 0.0);

		float rawPrevYaw = Float.isFinite(entity.yRotO) ? entity.yRotO : entity.getYRot();
		float rawCurYaw = Float.isFinite(entity.getYRot()) ? entity.getYRot() : rawPrevYaw;
		float rawPrevPitch = Float.isFinite(entity.xRotO) ? entity.xRotO : entity.getXRot();
		float rawCurPitch = Float.isFinite(entity.getXRot()) ? entity.getXRot() : rawPrevPitch;

		float lerpYaw = Mth.rotLerp(tickDelta, rawPrevYaw, rawCurYaw);
		float lerpPitch = Mth.lerp(tickDelta, rawPrevPitch, rawCurPitch);
		float[] cached = LAST_VALID_ANGLES.get(entity);
		if (!Float.isFinite(lerpYaw) || !Float.isFinite(lerpPitch)) {
			if (cached != null) {
				lerpYaw = cached[0];
				lerpPitch = cached[1];
			} else {
				lerpYaw = 0.0F;
				lerpPitch = 0.0F;
			}
		} else {
			if (cached == null) {
				LAST_VALID_ANGLES.put(entity, new float[]{lerpYaw, lerpPitch});
			} else {
				cached[0] = lerpYaw;
				cached[1] = lerpPitch;
			}
		}
		matrices.mulPose(Axis.YP.rotationDegrees(-lerpYaw));
		matrices.mulPose(Axis.XP.rotationDegrees(Mth.clamp(lerpPitch, -89.5F, 89.5F)));

		PoseStack.Pose entry = matrices.last();
		VertexConsumer vc = vertexConsumers.getBuffer(RenderTypes.entityCutout(TEXTURE));
		int fullBright = LightCoordsUtil.FULL_BRIGHT;

		// 1. 软木球头（z = +0.02 .. +0.10 指向飞行方向，强制满亮度绘制确保高远与阴影处清晰可见）
		float corkR = 0.048F;
		float zNose = 0.105F;
		float zCorkBase = 0.02F;
		for (int i = 0; i < 8; i++) {
			double a0 = 2.0 * Math.PI * i / 8;
			double a1 = 2.0 * Math.PI * (i + 1) / 8;
			float x0 = corkR * (float) Math.cos(a0);
			float y0 = corkR * (float) Math.sin(a0);
			float x1 = corkR * (float) Math.cos(a1);
			float y1 = corkR * (float) Math.sin(a1);

			// 球头侧面斜锥到鼻尖
			emitQuad(vc, entry,
					x0, y0, zCorkBase,
					x1, y1, zCorkBase,
					0.0F, 0.0F, zNose,
					0.0F, 0.0F, zNose,
					0.0F, 0.0F, 0.45F, 0.45F, fullBright);
			// 球头底部封底
			emitQuad(vc, entry,
					0.0F, 0.0F, zCorkBase,
					x1, y1, zCorkBase,
					x0, y0, zCorkBase,
					0.0F, 0.0F, zCorkBase,
					0.0F, 0.0F, 0.45F, 0.45F, fullBright);
		}

		// 2. 羽毛锥裙（z = +0.02 -> z = -0.17 向后张开）
		float rInner = 0.045F;
		float rOuter = 0.135F;
		float zTail = -0.175F;
		for (int i = 0; i < FEATHER_SEGMENTS; i++) {
			double a0 = 2.0 * Math.PI * i / FEATHER_SEGMENTS;
			double a1 = 2.0 * Math.PI * (i + 0.72) / FEATHER_SEGMENTS;
			float c0 = (float) Math.cos(a0);
			float s0 = (float) Math.sin(a0);
			float c1 = (float) Math.cos(a1);
			float s1 = (float) Math.sin(a1);

			emitQuad(vc, entry,
					rInner * c0, rInner * s0, zCorkBase,
					rInner * c1, rInner * s1, zCorkBase,
					rOuter * c1, rOuter * s1, zTail,
					rOuter * c0, rOuter * s0, zTail,
					0.55F, 0.05F, 0.95F, 0.95F, fullBright);
		}

		matrices.popPose();
	}

	private static void emitQuad(VertexConsumer vc, PoseStack.Pose entry,
								 float x0, float y0, float z0,
								 float x1, float y1, float z1,
								 float x2, float y2, float z2,
								 float x3, float y3, float z3,
								 float u0, float v0, float u1, float v1,
								 int light) {
		float ax = x1 - x0, ay = y1 - y0, az = z1 - z0;
		float bx = x3 - x0, by = y3 - y0, bz = z3 - z0;
		float nx = ay * bz - az * by;
		float ny = az * bx - ax * bz;
		float nz = ax * by - ay * bx;
		float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (len > 1.0e-5F) {
			nx /= len;
			ny /= len;
			nz /= len;
		} else {
			nx = 0.0F;
			ny = 1.0F;
			nz = 0.0F;
		}
		vc.addVertex(entry, x0, y0, z0).setColor(255, 255, 255, 255).setUv(u0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, nx, ny, nz);
		vc.addVertex(entry, x1, y1, z1).setColor(255, 255, 255, 255).setUv(u1, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, nx, ny, nz);
		vc.addVertex(entry, x2, y2, z2).setColor(255, 255, 255, 255).setUv(u1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, nx, ny, nz);
		vc.addVertex(entry, x3, y3, z3).setColor(255, 255, 255, 255).setUv(u0, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, nx, ny, nz);
	}
}
