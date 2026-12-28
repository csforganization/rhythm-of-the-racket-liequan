package io.github.hiroaaaa.ballsports.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidCheckRateTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.collect.ImmutableMap;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiBindings;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Brain task keeping bound Touch Little Maid entities seated at their Xiangqi table
 * seat, gazing cleanly at the chessboard and releasing cleanly if unbound or switched off task.
 */
public final class MaidXiangqiBehavior extends MaidCheckRateTask {

    public MaidXiangqiBehavior() {
        super(ImmutableMap.of(), Integer.MAX_VALUE, Integer.MAX_VALUE);
        setMaxCheckRate(1);
    }

    @Override
    protected boolean timedOut(long time) {
        return false;
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel world, EntityMaid maid) {
        return super.checkExtraStartConditions(world, maid) && canStillUse(world, maid, world.getGameTime());
    }

    @Override
    protected boolean canStillUse(ServerLevel world, EntityMaid maid, long time) {
        return maid.isAlive() && MaidSportsMovement.hasSportsTask(maid) && MaidSportsMovement.atXiangqi(maid);
    }

    @Override
    protected void stop(ServerLevel world, EntityMaid maid, long time) {
        setNextCheckTickCount(0);
        maid.getNavigation().stop();
        if (maid.getVehicle() instanceof XiangqiSeatEntity) {
            maid.stopRiding();
        }
        XiangqiTableBlockEntity table = XiangqiBindings.find(world, maid.getUUID());
        if (table != null && !table.playing()) {
            int seat = table.seatOf(maid.getUUID());
            if (seat >= 0 && table.isMaidSeat(seat)) {
                table.unbindMaid(seat);
            }
        }
        MaidSportsMovement.release(maid);
    }

    @Override
    protected void tick(ServerLevel world, EntityMaid maid, long time) {
        XiangqiTableBlockEntity table = XiangqiBindings.find(world, maid.getUUID());
        if (table == null) {
            return;
        }
        int seat = table.seatOf(maid.getUUID());
        if (seat < 0) {
            return;
        }
        MaidSportsMovement.playing(maid);
        maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);

        BlockPos pos = table.getBlockPos();
        if (maid.isPassenger() && maid.getVehicle() instanceof XiangqiSeatEntity) {
            maid.getNavigation().stop();
            return;
        }

        if (maid.isMaidInSittingPose()) {
            maid.setInSittingPose(false);
        }
        Vec3 chair = table.chairPos(seat);
        double distSq = maid.distanceToSqr(chair);
        if (distSq <= 1.6D) {
            maid.getNavigation().stop();
        } else if (time % 10 == 0 || maid.getNavigation().isDone() && time % 4 == 0) {
            maid.getNavigation().moveTo(chair.x, chair.y, chair.z, 0.86D);
        }
    }
}
