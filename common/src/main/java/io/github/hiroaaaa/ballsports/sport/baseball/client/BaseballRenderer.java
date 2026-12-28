package io.github.hiroaaaa.ballsports.sport.baseball.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.hiroaaaa.ballsports.core.client.render.SportsGeometry;
import io.github.hiroaaaa.ballsports.core.client.render.SportsEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

public final class BaseballRenderer extends SportsEntityRenderer<BaseballEntity> {
	private static final Identifier TEXTURE = BallSportsMod.id("textures/entity/baseball.png");

	public BaseballRenderer(EntityRendererProvider.Context context) {
		super(context);
		shadowRadius = 0.09F;
	}

	@Override
	public void render(BaseballEntity ball, float yaw, float partial, PoseStack matrices,
			SportsGeometry consumers, int light) {
		matrices.pushPose();
		matrices.translate(0, 0.09, 0);
		PitchGuide guide = PitchGuide.visible(ball,partial);
		if (guide != null) guide.world(matrices.last(),consumers,ball.getPosition(partial));
		Vec3 axis = ball.spin().normalize();
		if (axis.lengthSqr() > 0) {
			matrices.mulPose(new Quaternionf().rotationAxis((float) ball.phase(partial),
					(float) axis.x, (float) axis.y, (float) axis.z));
		}
		VertexConsumer buffer = consumers.getBuffer(RenderTypes.entitySolid(TEXTURE));
		for (int row = 0; row < 10; row++) {
			for (int col = 0; col < 20; col++) {
				vertex(buffer, matrices.last(), col, row, light);
				vertex(buffer, matrices.last(), col + 1, row, light);
				vertex(buffer, matrices.last(), col + 1, row + 1, light);
				vertex(buffer, matrices.last(), col, row + 1, light);
			}
		}
		matrices.popPose();
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose entry, int col, int row, int light) {
		float u = col / 20F;
		float v = row / 10F;
		double radius = Math.sin(Math.PI * v);
		float x = (float) (radius * Math.cos(2 * Math.PI * u));
		float y = (float) Math.cos(Math.PI * v);
		float z = (float) (radius * Math.sin(2 * Math.PI * u));
		buffer.addVertex(entry, x * 0.09F, y * 0.09F, z * 0.09F).setColor(255, 255, 255, 255)
				.setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, x, y, z);
	}
}
