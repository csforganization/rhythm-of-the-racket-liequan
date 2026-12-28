package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.state.EntityMaidRenderState;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.hiroaaaa.ballsports.card.client.AirClient;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSeatHeight;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.client.HeldItemPose;
import io.github.hiroaaaa.ballsports.core.util.SeatGeometry;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.client.MaidBaseballAnimation;
import io.github.hiroaaaa.ballsports.sport.baseball.core.MaidBatPose;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsClientAnimator;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClientAnimator;
import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiClientAnimator;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/** Sample on the client thread before the maid starts her asynchronous Gecko animation task. */
public final class MaidSportsFrame {
    public interface Access {
        MaidSportsFrame ballsports$getSports();
        void ballsports$setSports(MaidSportsFrame frame);
    }

    final EntityAnimCache.BonePose pose;
    final MaidBatPose bat;
    final ItemStackRenderState batItem;
    float externalBatScale;
    ShowcaseBatPose showcase;
    final boolean pitching, throwsLeft;
    final boolean carryLeft;
    private final boolean offhandBat;
    final float lift;
    final float seat;
    private final Hand right, left;

    private MaidSportsFrame(EntityAnimCache.BonePose pose, MaidBatPose bat, ItemStackRenderState batItem,
                            boolean carryLeft, boolean offhandBat, boolean pitching, boolean throwsLeft,
                            float lift, float seat, Hand right, Hand left) {
        this.pose = pose;
        this.bat = bat;
        this.batItem = batItem;
        this.carryLeft = carryLeft;
        this.offhandBat = offhandBat;
        this.pitching = pitching;
        this.throwsLeft = throwsLeft;
        this.lift = lift;
        this.seat = seat;
        this.right = right;
        this.left = left;
    }

    public static MaidSportsFrame of(EntityMaidRenderState state) {
        return ((Access) state).ballsports$getSports();
    }

    public static MaidSportsFrame extract(EntityMaid maid, ItemModelResolver resolver, float partial) {
        EntityAnimCache.BonePose pose = MaidBaseballAnimation.sample(maid);
        boolean pitching = pose != null && Baseball.holdsPitch(maid);
        if (pose == null) pose = WhacAMoleClientAnimator.sampleMaid(maid);
        if (pose == null) pose = BilliardsClientAnimator.sampleMaid(maid);
        if (pose == null) pose = AirClient.pose(maid);
        if (pose == null) pose = XiangqiClientAnimator.sampleMaid(maid);
        if (pose == null) pose = EntityAnimCache.sample(maid.getId());
        float seat = Float.NaN;
        if ("geckolib:winefox_mini".equals(maid.getModelId()) && MaidSeatHeight.atTable(maid)) {
            seat = (float) SeatGeometry.miniRootPixels(MaidSeatHeight.scale(maid));
        }
        MaidBatPose bat = null;
        ItemStackRenderState batItem = null;
        boolean offhandBat = !maid.getMainHandItem().is(Baseball.BAT) && maid.getOffhandItem().is(Baseball.BAT);
        if (offhandBat || maid.getMainHandItem().is(Baseball.BAT)) {
            bat = offhandBat ? MaidBatPose.carry() : MaidBaseballAnimation.bat(maid);
            batItem = new ItemStackRenderState();
            resolver.updateForLiving(batItem, offhandBat ? maid.getOffhandItem() : maid.getMainHandItem(), ItemDisplayContext.NONE, maid);
        }
        Hand right = hand(maid, HumanoidArm.RIGHT, partial);
        Hand left = hand(maid, HumanoidArm.LEFT, partial);
        if (pose == null && bat == null && right == null && left == null && Float.isNaN(seat)) return null;
        boolean carryLeft = bat != null && bat.carrying && (maid.getMainArm() == HumanoidArm.LEFT) != offhandBat;
        return new MaidSportsFrame(pose, bat, batItem, carryLeft, offhandBat, pitching, pitching && Baseball.throwsLeft(maid),
                MaidBaseballAnimation.leg(maid), seat, right, left);
    }

    public boolean hasBonePose() {
        return pose != null || bat != null || !Float.isNaN(seat);
    }

    public boolean rendersBat(EntityMaidRenderState state, ItemStackRenderState item) {
        return bat != null && !item.isEmpty() && (item != state.getMainHandItemState()) == offhandBat;
    }

    private static Hand hand(EntityMaid maid, HumanoidArm arm, float partial) {
        ItemStack stack = maid.getMainArm() == arm ? maid.getMainHandItem() : maid.getOffhandItem();
        if (!(stack.getItem() instanceof BadmintonRacketItem) && !(stack.getItem() instanceof BilliardsCueItem)
                && !PingPongPaddleItem.isPingPongPaddle(stack)) return null;
        ItemDisplayContext mode = arm == HumanoidArm.LEFT
                ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        PoseStack wrist = new PoseStack();
        boolean hidden = HeldItemPose.apply(maid, stack, mode, wrist, partial);
        return new Hand(hidden ? null : new Matrix4f(wrist.last().pose()));
    }

    public boolean hidden(HumanoidArm arm) {
        // Both palms are on the handle. Restore the off-hand item when carrying again.
        if (bat != null && !bat.carrying) return true;
        Hand hand = arm == HumanoidArm.RIGHT ? right : left;
        return hand != null && hand.wrist == null;
    }

    public void transform(HumanoidArm arm, PoseStack matrices) {
        Hand hand = arm == HumanoidArm.RIGHT ? right : left;
        if (hand != null && hand.wrist != null) matrices.mulPose(hand.wrist);
    }

    private static final class Hand {
        final Matrix4f wrist;

        Hand(Matrix4f wrist) {
            this.wrist = wrist;
        }
    }
}
