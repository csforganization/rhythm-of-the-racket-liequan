package io.github.hiroaaaa.ballsports.compat.maid;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidCheckRateTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.collect.ImmutableMap;
import io.github.hiroaaaa.ballsports.card.CardBindings;
import io.github.hiroaaaa.ballsports.card.CardLayout;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

public final class MaidCardBehavior extends MaidCheckRateTask {
    private final CardLayout.Approach approach=new CardLayout.Approach();

    static void register() {
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_UNLOAD.register((removed, level) -> {
            if (removed instanceof EntityMaid && removed.getRemovalReason() == Entity.RemovalReason.KILLED) {
                CardBindings.died(level, removed.getUUID());
            }
        });
    }

    public MaidCardBehavior() {
        super(ImmutableMap.of(),Integer.MAX_VALUE,Integer.MAX_VALUE);
        setMaxCheckRate(1);
    }

    @Override protected boolean timedOut(long time) { return false; }

    @Override protected boolean checkExtraStartConditions(ServerLevel world,EntityMaid maid) {
        return super.checkExtraStartConditions(world,maid) && canStillUse(world,maid,world.getGameTime());
    }

    @Override protected boolean canStillUse(ServerLevel world,EntityMaid maid,long time) {
        return maid.isAlive() && MaidSportsMovement.hasSportsTask(maid)
                && MaidSportsMovement.atCards(maid);
    }

    @Override protected void stop(ServerLevel world,EntityMaid maid,long time) {
        setNextCheckTickCount(0);
        approach.reset();
        maid.getNavigation().stop();
        if (maid.getVehicle() instanceof CardSeatEntity) {
            maid.stopRiding();
        }
        MaidSportsMovement.release(maid);
    }

    @Override protected void tick(ServerLevel world,EntityMaid maid,long time) {
        CardTableBlockEntity table=CardBindings.find(world,maid.getUUID());
        if (table==null) return;
        MaidSportsMovement.playing(maid);
        maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
        if (maid.getVehicle() instanceof CardSeatEntity) {
            maid.getNavigation().stop();
            approach.reset();
            return;
        }
        Vec3 goal=table.chairPos(maid.getUUID());
        if (goal==null) return;
        if (maid.isMaidInSittingPose()) maid.setInSittingPose(false);
        Vec3 center=Vec3.atBottomCenterOf(table.getBlockPos());
        Vec3 here=maid.position().subtract(center);
        double distance=maid.position().distanceTo(goal);
        if (distance<.85) {
            maid.getNavigation().stop();
            float yaw=(float)Math.toDegrees(Math.atan2(here.x,-here.z));
            maid.setYRot(yaw);
            maid.yBodyRot=yaw;
            maid.setYHeadRot(yaw);
            maid.getLookControl().setLookAt(center.x,center.y+1,center.z);
            approach.reset();
            return;
        }
        // Approach along the outside of the chair backs before closing the last gap.
        double angle=Math.atan2(here.x,-here.z);
        Vec3 offset=goal.subtract(center);
        double delta=Math.IEEEremainder(Math.atan2(offset.x,-offset.z)-angle,2*Math.PI);
        Vec3 target=goal;
        if (Math.abs(delta)>.34 && here.horizontalDistance()<4) {
            double step=angle+Math.copySign(.48,delta);
            target=center.add(3.15*Math.sin(step),0,-3.15*Math.cos(step));
        }
        if (maid.position().distanceTo(target)<1.55) {
            maid.getNavigation().stop();
            maid.getMoveControl().setWantedPosition(target.x,target.y,target.z,.54);
        } else if (time%10==0 || maid.getNavigation().isDone() && time%4==0) {
            maid.getNavigation().moveTo(target.x,target.y,target.z,.86);
        }
        if (approach.needsRecovery(distance)) {
            BlockPos floor=BlockPos.containing(goal).below();
            if (world.hasChunkAt(floor) && world.getBlockState(floor).isRedstoneConductor(world,floor)
                    && world.getWorldBorder().isWithinBounds(floor) && world.getFluidState(floor.above()).isEmpty()
                    && LoadedArea.space(world, maid,maid.getBoundingBox().move(goal.subtract(maid.position())))) {
                maid.getNavigation().stop();
                maid.teleportTo(goal.x,goal.y,goal.z);
            }
        }
    }
}
