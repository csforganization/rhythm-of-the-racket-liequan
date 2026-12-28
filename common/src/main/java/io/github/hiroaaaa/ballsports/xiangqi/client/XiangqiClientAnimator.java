package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.BlockPos;

/**
 * Third-person seated Xiangqi arm reach & piece-placement poses for both players and maids.
 */
public final class XiangqiClientAnimator {

    private XiangqiClientAnimator() {
    }

    public static boolean posePlayer(Player player, PlayerModel model, float tickDelta) {
        if (player == null || model == null || !(player.getVehicle() instanceof XiangqiSeatEntity)) {
            return false;
        }
        XiangqiSeatEntity seatEnt = (XiangqiSeatEntity) player.getVehicle();
        BlockPos tablePos = seatEnt.getTablePos();
        if (tablePos == null || player.level() == null) {
            return false;
        }
        BlockEntity be = LoadedBlocks.entity(player.level(), tablePos);
        if (!(be instanceof XiangqiTableBlockEntity)) {
            return false;
        }
        XiangqiTableBlockEntity table = (XiangqiTableBlockEntity) be;
        int seat = table.seatOf(player.getUUID());
        if (seat < 0) {
            return false;
        }
        long now = player.level().getGameTime();
        float reach = computeReachWeight(table, seat, now, tickDelta);
        float placeDip = computePlaceDip(table, seat, now, tickDelta);
        float lateral = computeLateralAim(table, seat);

        // Relaxed seated hands near lap, extending smoothly toward the board when lifting or placing a piece
        model.leftArm.xRot = -0.62F + 0.02F * (float) Math.sin((player.tickCount + tickDelta) * 0.09D);
        model.leftArm.yRot = 0.18F;
        model.rightArm.xRot = -0.64F - 0.56F * reach + 0.28F * placeDip;
        model.rightArm.yRot = -0.18F + lateral * (0.28F * reach);
        model.body.xRot = 0.06F + 0.07F * reach;
        return true;
    }

    public static EntityAnimCache.BonePose sampleMaid(LivingEntity entity) {
        if (entity == null || !(entity.getVehicle() instanceof XiangqiSeatEntity) || entity.level() == null) {
            return null;
        }
        XiangqiSeatEntity seatEnt = (XiangqiSeatEntity) entity.getVehicle();
        BlockPos tablePos = seatEnt.getTablePos();
        if (tablePos == null) {
            return null;
        }
        BlockEntity be = LoadedBlocks.entity(entity.level(), tablePos);
        if (!(be instanceof XiangqiTableBlockEntity)) {
            return null;
        }
        XiangqiTableBlockEntity table = (XiangqiTableBlockEntity) be;
        int seat = table.seatOf(entity.getUUID());
        if (seat < 0) {
            return null;
        }
        long now = entity.level().getGameTime();
        float reach = computeReachWeight(table, seat, now, 0.5F);
        float placeDip = computePlaceDip(table, seat, now, 0.5F);
        float lateral = computeLateralAim(table, seat);
        if (reach <= 0.02F && placeDip <= 0.02F) {
            return null;
        }
        EntityAnimCache.BonePose pose = new EntityAnimCache.BonePose();
        pose.rightArmRotX = -0.58F * reach + 0.30F * placeDip;
        pose.rightArmRotY = lateral * 0.25F * reach;
        pose.rightArmRotZ = 0.08F * reach;
        pose.rightForeArmRotX = -0.25F * reach + 0.18F * placeDip;
        pose.leftArmRotX = -0.14F * reach;
        pose.bodyRotX = 0.06F * reach;
        return pose;
    }

    private static float computeReachWeight(XiangqiTableBlockEntity table, int seat, long now, float tickDelta) {
        if (table.selectedSeat() == seat && table.selectedCol() >= 0) {
            float t = table.selectLiftProgress(now, tickDelta);
            return t * t * (3.0F - 2.0F * t);
        }
        if (table.gestureSeat() == seat && table.gesturePlacing()) {
            float p = table.gestureProgress(now, tickDelta);
            if (p < 1.0F) {
                return 1.0F - p * p;
            }
        }
        return 0.0F;
    }

    private static float computePlaceDip(XiangqiTableBlockEntity table, int seat, long now, float tickDelta) {
        if (table.gestureSeat() == seat && table.gesturePlacing()) {
            float p = table.gestureProgress(now, tickDelta);
            if (p < 1.0F) {
                return (float) Math.sin(p * Math.PI);
            }
        }
        return 0.0F;
    }

    private static float computeLateralAim(XiangqiTableBlockEntity table, int seat) {
        int col = table.selectedSeat() == seat && table.selectedCol() >= 0
                ? table.selectedCol()
                : (table.gestureSeat() == seat ? table.gestureCol() : 4);
        if (col < 0) {
            return 0.0F;
        }
        float norm = (col - 4.0F) / 4.0F;
        return seat == 0 ? norm : -norm;
    }
}
