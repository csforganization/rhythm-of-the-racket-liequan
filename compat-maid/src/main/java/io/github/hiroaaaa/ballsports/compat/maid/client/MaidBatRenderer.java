package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.github.tartaricacid.touhoulittlemaid.client.model.bedrock.EntityMaidModel;
import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.gecko.GeckoMaidRenderData;
import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.state.EntityMaidRenderState;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.render.built.GeoLocatorType;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.MaidBatPose;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.OverlayTexture;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class MaidBatRenderer {
	private MaidBatRenderer() {}

	private static void chain(PoseStack m, BedrockPart bone) {
		if (bone.getParent() != null) chain(m,bone.getParent());
		bone.translateAndRotate(m);
	}

	static V palmOffset(EntityMaidModel model, boolean right) {
		HumanoidArm arm = right ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
		if (!model.hasArmPositioningModel(arm)) return new V(right ? 1 : -1,-7.5,0).scale(1.0/16);
		PoseStack local = new PoseStack();
		model.translateToPositioningHand(arm,local);
		Vector3f p = local.last().pose().transformPosition(new Vector3f(0,0.0625F,-0.125F));
		return new V(-p.x,-p.y,-p.z);
	}

	private static V palm(EntityMaidModel model, boolean right) {
		BedrockPart arm = right ? model.getRightArm() : model.getLeftArm();
		if (arm == null) return null;
		PoseStack hand = new PoseStack();
		chain(hand,arm);
		V offset = palmOffset(model,right);
		Vector3f p = hand.last().pose().transformPosition(new Vector3f((float)-offset.x,(float)-offset.y,(float)-offset.z));
		return new V(-p.x,1.5-p.y,-p.z);
	}

	public static void bedrock(EntityMaidRenderState state, EntityMaidModel model, PoseStack m, SubmitNodeCollector nodes) {
		MaidSportsFrame frame = MaidSportsFrame.of(state);
		draw(state,frame.bat,palm(model,!frame.carryLeft),frame.bat.carrying ? null : palm(model,false),false,m,nodes);
	}

	private static V palm(GeckoMaidRenderData data, GeoLocatorType type, PoseStack root, Matrix4f inverse) {
		// Some models expose several outfit locators for a single hand.
		V[] result = new V[1];
		data.visit(type,root,hand -> {
			if (result[0] != null) return;
			Vector3f p = hand.last().pose().getTranslation(new Vector3f());
			inverse.transformPosition(p);
			if (p.isFinite()) result[0] = new V(p.x,p.y,-p.z);
		});
		return result[0];
	}

	public static void gecko(EntityMaidRenderState state, GeckoMaidRenderData data, PoseStack m, SubmitNodeCollector nodes) {
		MaidSportsFrame frame = MaidSportsFrame.of(state);
		// External locators may use their own stack. Supply the same root to both paths
		// and remove that root exactly once before resolving the grip in model space.
		Matrix4f inverse = new Matrix4f(m.last().pose()).invert();
		if (!inverse.isFinite()) return;
		V main = palm(data,frame.carryLeft ? GeoLocatorType.LEFT_HAND : GeoLocatorType.RIGHT_HAND,m,inverse);
		V other = frame.bat.carrying ? null : palm(data,GeoLocatorType.LEFT_HAND,m,inverse);
		if (frame.showcase != null) {
			if (main == null) main = frame.showcase.missingPalm(frame.carryLeft);
			if (other == null && !frame.bat.carrying) other = frame.showcase.missingPalm(true);
		}
		draw(state,frame.bat,main,other,true,m,nodes);
	}

	private static void draw(EntityMaidRenderState state, MaidBatPose pose, V right, V left, boolean geo,
			PoseStack m, SubmitNodeCollector nodes) {
		if (right == null) return;
		// Bedrock layers inherit the flipped living-model axes. Gecko layers use a feet origin.
		int sign = geo ? 1 : -1;
		V grip = right, n = pose.axis;
		MaidSportsFrame frame = MaidSportsFrame.of(state);
		if (frame.carryLeft) n = new V(-n.x,n.y,n.z);
		if (left != null) {
			V span = right.add(left.scale(-1));
			if (span.length() < 0.25 && span.unit().dot(n) > 0.75) {
				grip = left.add(span.scale(0.5));
				n = span.unit();
			}
		}
		m.pushPose();
		try {
			m.translate(sign*grip.x,geo ? grip.y : 1.5-grip.y,-grip.z);
			m.mulPose(new Quaternionf().rotationTo(0,1,0,(float)n.x*sign,(float)n.y*sign,(float)-n.z));
			float scale = "geckolib:winefox_mini".equals(state.modelId) ? 0.42F : MaidBatPose.SCALE;
			if (frame.externalBatScale > 0) scale = frame.externalBatScale;
			m.scale(scale,scale,scale);
			m.translate(0,9.0/16,0);
			frame.batItem.submit(m, nodes, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
		} finally {
			m.popPose();
		}
	}
}
