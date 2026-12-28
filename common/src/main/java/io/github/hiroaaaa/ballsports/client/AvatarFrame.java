package io.github.hiroaaaa.ballsports.client;

import io.github.hiroaaaa.ballsports.core.client.BallSportsModelPose;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.hiroaaaa.ballsports.card.client.RoundScreen;
import io.github.hiroaaaa.ballsports.core.client.render.SportsGeometry;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingRenderer;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsClientAnimator;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;
import io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClientAnimator;
import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiClientAnimator;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.function.Consumer;

/**
 * Layers and the main model pass may run setupAnim several times. Advance the swing
 * once during extraction and transport only this player's pose to both passes.
 */
public final class AvatarFrame {
    public interface Access {
        AvatarFrame ballsports$getFrame();
        void ballsports$setFrame(AvatarFrame frame);
    }

    private final Consumer<PlayerModel> body;
    private final Hand right;
    private final Hand left;

    private AvatarFrame(Consumer<PlayerModel> body, Hand right, Hand left) {
        this.body = body;
        this.right = right;
        this.left = left;
    }

    public static AvatarFrame extract(AbstractClientPlayer player, AvatarRenderState state, float partial, PlayerModel model) {
        BallSportsModelPose.noteMixinHit();
        BallSportsModelPose.PoseState pose = BallSportsModelPose.stateFor(player.getUUID());
        Consumer<PlayerModel> body = null;
        model.setupAnim(state);
        if (VolleyClient.apply(player, model) || RoundScreen.pose(player, model, partial)
                || XiangqiClientAnimator.posePlayer(player, model, partial)
                || WhacAMoleClientAnimator.posePlayer(player, model, partial)
                || BilliardsClientAnimator.tryApplyPlayerModelPose(player, model, partial)) {
            body = snapshot(model);
        } else if (player.getMainHandItem().is(Baseball.BAT)) {
            body = BattingRenderer.snapshot(player, partial);
        } else {
            BallSportsModelPose.updateAndStep(pose, player, partial);
            if (!pose.isRest()) {
                BallSportsModelPose.PoseState copy = pose.snapshot();
                body = target -> BallSportsModelPose.applyToModel(copy, target);
            }
        }
        if (body == null && !(player.getMainHandItem().getItem() instanceof BilliardsCueItem)
                && !(player.getOffhandItem().getItem() instanceof BilliardsCueItem)) return null;
        Hand right = extractHand(player, state.rightHandItemStack, HumanoidArm.RIGHT, partial, state.lightCoords);
        Hand left = extractHand(player, state.leftHandItemStack, HumanoidArm.LEFT, partial, state.lightCoords);
        return new AvatarFrame(body, right, left);
    }

    private static Consumer<PlayerModel> snapshot(PlayerModel model) {
        PartPose head = model.head.storePose(), body = model.body.storePose();
        PartPose rightArm = model.rightArm.storePose(), leftArm = model.leftArm.storePose();
        PartPose rightLeg = model.rightLeg.storePose(), leftLeg = model.leftLeg.storePose();
        return target -> {
            target.head.loadPose(head);
            target.body.loadPose(body);
            target.rightArm.loadPose(rightArm);
            target.leftArm.loadPose(leftArm);
            target.rightLeg.loadPose(rightLeg);
            target.leftLeg.loadPose(leftLeg);
        };
    }

    private static Hand extractHand(AbstractClientPlayer player, ItemStack stack, HumanoidArm arm, float partial, int light) {
        if (stack == null || stack.isEmpty()) return null;
        PoseStack pose = new PoseStack();
        if (player.getMainHandItem().is(Baseball.BAT)) {
            SportsGeometry bat = new SportsGeometry();
            if (BattingRenderer.third(player, stack, arm, pose, bat, light, partial)) return new Hand(null, bat);
        }
        ItemDisplayContext mode = arm == HumanoidArm.LEFT
                ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        if (HeldItemPose.apply(player, stack, mode, pose, partial)) return new Hand(null, null);
        return new Hand(new Matrix4f(pose.last().pose()), null);
    }

    public void apply(PlayerModel model) {
        if (body != null) body.accept(model);
    }

    public Hand hand(HumanoidArm arm) {
        return arm == HumanoidArm.RIGHT ? right : left;
    }

    public static final class Hand {
        private final Matrix4f wrist;
        private final SportsGeometry bat;

        Hand(Matrix4f wrist, SportsGeometry bat) {
            this.wrist = wrist;
            this.bat = bat;
        }

        public boolean replace(PoseStack matrices, SubmitNodeCollector collector) {
            if (bat != null) bat.submit(matrices, collector);
            return wrist == null;
        }

        public void transform(PoseStack matrices) {
            if (wrist != null) matrices.mulPose(wrist);
        }
    }
}
