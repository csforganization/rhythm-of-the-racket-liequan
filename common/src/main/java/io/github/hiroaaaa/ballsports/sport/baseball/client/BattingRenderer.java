package io.github.hiroaaaa.ballsports.sport.baseball.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.hiroaaaa.ballsports.core.client.JointBend;
import io.github.hiroaaaa.ballsports.core.client.render.SportsGeometry;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.EnumSet;
import java.util.function.Consumer;

/** Both render passes use the same shoulder, elbow, wrist and grip in pitcher space.
 * Split the skin only for this draw, leaving shared vanilla model geometry intact. */
public final class BattingRenderer {
	private static final ModelPart.Cube[] SKIN = new ModelPart.Cube[16];
	private final Batting.Pose pose;
	private final boolean slim, leftHanded;
	private final double angle, weight;

	private BattingRenderer(AbstractClientPlayer player, float partial) {
		BattingClient view = BattingClient.view(player);
		slim = player.getSkin().model() == net.minecraft.world.entity.player.PlayerModelType.SLIM;
		weight = view == null ? 0 : view.blend(partial);
		leftHanded = view == null ? player.getMainArm() == HumanoidArm.LEFT : view.state.leftHanded;
		pose = view == null ? Batting.pose(0, 0, 0, 0, leftHanded) : view.pose(player, partial);
		float body = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
		angle = view == null ? 0 : Math.toRadians(Mth.wrapDegrees(body - view.state.forwardYaw()));
	}

	private V model(V v) {
		double c = Math.cos(angle), s = Math.sin(angle);
		return new V((-c*v.x+s*v.z)/0.9375, 1.501-v.y/0.9375, (-s*v.x-c*v.z)/0.9375);
	}

	public static Consumer<PlayerModel> snapshot(AbstractClientPlayer p, float partial) {
		BattingRenderer frame = new BattingRenderer(p, partial);
		JointBend.Arm right = !frame.leftHanded || frame.weight > 0 ? frame.reach(true) : null;
		JointBend.Arm left = frame.leftHanded || frame.weight > 0 ? frame.reach(false) : null;
		return model -> {
			frame.applyBody(model);
			JointBend.bind(model.root(), JointBend.ROOT);
			if (right != null) right.apply(model.rightArm, model.rightSleeve);
			if (left != null) left.apply(model.leftArm, model.leftSleeve);
		};
	}

	private JointBend.Arm reach(boolean right) {
		V[] joints = pose.arm(right, angle, weight);
		return new JointBend.Arm(pixel(joints[0]), pixel(joints[1]), pixel(joints[2]));
	}

	private Vector3f pixel(V point) {
		V v = model(point);
		return new Vector3f((float) v.x * 16, (float) v.y * 16, (float) v.z * 16);
	}

	private void applyBody(PlayerModel m) {
		double w = weight;
		if (w > 0) {
			float turn = (float) Math.toRadians(pose.turn);
			float down = (float) (pose.crouch * 16);
			m.body.yRot = turn;
			m.body.xRot = (float) (0.10*w);
			m.body.y = m.head.y = down;
			m.head.yRot = Mth.clamp(m.head.yRot, turn-1.54F, turn+1.54F);
			m.rightLeg.zRot = (float) (-0.24*w);
			m.leftLeg.zRot = -m.rightLeg.zRot;
			ModelPart rear = leftHanded ? m.leftLeg : m.rightLeg;
			ModelPart front = leftHanded ? m.rightLeg : m.leftLeg;
			rear.xRot = (float) (0.16*w + 0.26*pose.pivot);
			front.xRot = (float) (-0.16*w);
			rear.yRot = (float) ((leftHanded ? 0.73 : -0.73)*pose.pivot);
		}
	}

	private static final class Limb {
		final V a, b, c;
		final int index;

		Limb(V a, V b, V c, boolean right, boolean slim, boolean sleeve) {
			this.a = a;
			this.b = b;
			this.c = c;
			index = (right ? 0 : 2) + (slim ? 4 : 0) + (sleeve ? 8 : 0);
			if (SKIN[index] != null) return;
			int u = right ? 40 : sleeve ? 48 : 32;
			int v = right ? (sleeve ? 32 : 16) : 48;
			float width = slim ? 3 : 4, pad = sleeve ? 0.25F : 0;
			for (int i = 0; i < 2; i++) {
				SKIN[index+i] = new ModelPart.Cube(u, v+i*6, -width/2, 0, -2, width, 6, 4,
						pad, pad+0.3F, pad, false, 64, 64, EnumSet.allOf(Direction.class));
			}
		}

		void submit(PoseStack m, SportsGeometry buffers, RenderType type, int light) {
			for (int i = 0; i < 2; i++) {
				V start = i == 0 ? a : b, end = i == 0 ? b : c;
				V delta = end.add(start.scale(-1));
				m.pushPose();
				align(m, start, delta);
				m.scale(1, (float) (delta.length()*16/6), 1);
				ModelPart.Cube cube = SKIN[index+i];
				buffers.mesh(m, type, (pose, vertices) -> cube.compile(pose, vertices, light, OverlayTexture.NO_OVERLAY, -1));
				m.popPose();
			}
		}
	}

	private static void align(PoseStack m, V origin, V direction) {
		m.translate(origin.x, origin.y, origin.z);
		V n = direction.unit();
		m.mulPose(new Quaternionf().rotationTo(0, 1, 0, (float) n.x, (float) n.y, (float) n.z));
	}

	private static void bat(AbstractClientPlayer p, ItemStack stack, PoseStack m,
			SportsGeometry buffers, int light, V grip, V axis, float scale) {
		m.pushPose();
		align(m, grip, axis);
		// The wrapped grip is centered at model Y=-1, the barrel stamp at Y=17.5.
		m.scale(scale, scale, scale);
		m.translate(0, 9.0/16, 0);
		buffers.item(m, stack, p.level(), light);
		m.popPose();
	}

	public static boolean third(LivingEntity entity, ItemStack stack, HumanoidArm arm, PoseStack m,
			SportsGeometry buffers, int light, float partial) {
		if (!(entity instanceof AbstractClientPlayer) || !entity.getMainHandItem().is(Baseball.BAT)) return false;
		AbstractClientPlayer p = (AbstractClientPlayer) entity;
		if (arm != p.getMainArm()) return BattingClient.view(p) != null;
		if (!stack.is(Baseball.BAT)) return false;
		BattingRenderer frame = new BattingRenderer(p, partial);
		V grip = frame.model(frame.pose.grip);
		bat(p, stack, m, buffers, light, grip, frame.model(frame.pose.sweet).add(grip.scale(-1)), 0.775F);
		return true;
	}

	public static boolean firstStance(AbstractClientPlayer p, float partial, PoseStack matrices,
			SubmitNodeCollector collector, int light) {
		// The release blend still uses both hands. Idle carrying leaves the off hand available.
		return p.getMainHandItem().is(Baseball.BAT) && BattingClient.view(p) != null
				&& first(p, InteractionHand.MAIN_HAND, partial, matrices, collector, light);
	}

	public static boolean first(AbstractClientPlayer p, InteractionHand hand, float partial, PoseStack matrices,
			SubmitNodeCollector collector, int light) {
		if (!p.getMainHandItem().is(Baseball.BAT)) return false;
		BattingClient view = BattingClient.view(p);
		if (hand != InteractionHand.MAIN_HAND) return view != null;
		BattingRenderer frame = new BattingRenderer(p, partial);
		SportsGeometry buffers = new SportsGeometry();
		PoseStack m = new PoseStack();
		m.pushPose();
		// Keep the rear shoulder inside the first-person near plane.
		m.translate(frame.leftHanded ? -0.045 : 0.045, -0.18, -0.79);
		if (view != null) {
			float look = Mth.wrapDegrees(p.getYRot() - view.state.forwardYaw());
			m.mulPose(Axis.YP.rotationDegrees(look * 0.52F));
		}
		m.scale(0.68F, 0.68F, 0.68F);
		m.translate(0, -1.42, 0);
		if (!p.isInvisible()) {
			RenderType type = RenderTypes.entityCutout(p.getSkin().body().texturePath());
			for (int i = 0; i < (view == null ? 1 : 2); i++) {
				boolean right = (i == 0) != frame.leftHanded;
				V[] joints = frame.pose.arm(right, frame.angle, frame.weight);
				V a = camera(joints[0]), b = camera(joints[1]), c = camera(joints[2]);
				new Limb(a,b,c,right,frame.slim,false).submit(m, buffers, type, light);
				if (p.isModelPartShown(right ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE)) {
					new Limb(a,b,c,right,frame.slim,true).submit(m, buffers, type, light);
				}
			}
		}
		bat(p, p.getMainHandItem(), m, buffers, light, camera(frame.pose.grip), camera(frame.pose.axis), 0.727F);
		m.popPose();
		buffers.submit(matrices, collector);
		return true;
	}

	private static V camera(V v) { return new V(v.x, v.y, -v.z); }
}
