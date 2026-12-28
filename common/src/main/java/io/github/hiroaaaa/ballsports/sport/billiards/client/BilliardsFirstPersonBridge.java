package io.github.hiroaaaa.ballsports.sport.billiards.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.hiroaaaa.ballsports.core.client.render.SportsGeometry;
import net.minecraft.client.model.geom.ModelLayers;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

final class BilliardsFirstPersonBridge {
	private static ModelPart classic;
	private static ModelPart slim;

	private BilliardsFirstPersonBridge() {
	}

	static void render(PoseStack matrices, SportsGeometry vertices, int light, BilliardsCuePose pose) {
		Minecraft client = Minecraft.getInstance();
		AbstractClientPlayer player = client.player;
		if (player == null || client.getCameraEntity() != player || !client.options.getCameraType().isFirstPerson()) {
			return;
		}
		boolean slimSkin = player.getSkin().model() == net.minecraft.world.entity.player.PlayerModelType.SLIM;
		ModelPart model;
		if (slimSkin) {
			if (slim == null) {
				slim = client.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM);
			}
			model = slim;
		} else {
			if (classic == null) {
				classic = client.getEntityModels().bakeLayer(ModelLayers.PLAYER);
			}
			model = classic;
		}
		VertexConsumer skin = vertices.getBuffer(RenderTypes.entityTranslucent(player.getSkin().body().texturePath()));
		boolean leftGrip = player.getMainArm() == HumanoidArm.LEFT;
		renderArm(matrices, skin, light, model, player, pose, !leftGrip, true);
		renderArm(matrices, skin, light, model, player, pose, leftGrip, false);
	}

	private static void renderArm(PoseStack matrices, VertexConsumer skin, int light, ModelPart model,
								  AbstractClientPlayer player, BilliardsCuePose pose,
								  boolean left, boolean bridge) {
		String side = left ? "left" : "right";
		Vec3 hand = pose.hand(bridge, left);
		Vec3 towardsHand = new Vec3(Math.cos(pose.yaw), -0.75, Math.sin(pose.yaw))
				.add(pose.side.scale(left ? 0.58 : -0.58)).normalize();
		Quaternionf alignment = new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F,
				(float) towardsHand.x, (float) towardsHand.y, (float) towardsHand.z);

		matrices.pushPose();
		matrices.translate(hand.x, hand.y, hand.z);
		matrices.mulPose(alignment);
		matrices.scale(0.56F, 0.70F, 0.50F);
		// Align the end of the vanilla arm cuboid with the selected grip point.
		matrices.translate(left ? -0.375F : 0.375F, -0.75F, 0.0F);
		ModelPart arm = model.getChild(side + "_arm");
		arm.getChild(side + "_sleeve").visible = player.isModelPartShown(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE);
		arm.render(matrices, skin, light, OverlayTexture.NO_OVERLAY);
		matrices.popPose();
	}
}
