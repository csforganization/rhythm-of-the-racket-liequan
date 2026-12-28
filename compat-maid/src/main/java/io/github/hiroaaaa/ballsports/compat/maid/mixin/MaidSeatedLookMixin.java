package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.core.util.TableMaidLook;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stabilizes seated table maids (Xiangqi, Card, Mahjong) so competing vanilla/TLM look goals
 * do not fight tabletop gaze pitch or cause constant vertical head-nodding jitter.
 */
@Mixin(value = EntityMaid.class, remap = false)
public abstract class MaidSeatedLookMixin {

    @Inject(method = "tick", at = @At("HEAD"))
    private void ballsports$clearCompetingTableLookBeforeTick(CallbackInfo ci) {
        EntityMaid maid = (EntityMaid) (Object) this;
        if (maid.level().isClientSide() || !isSeatedAtGameTable(maid)) {
            return;
        }
        maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
        maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void ballsports$stabilizeSeatedTableGaze(CallbackInfo ci) {
        EntityMaid maid = (EntityMaid) (Object) this;
        if (maid.level().isClientSide()) {
            return;
        }
        Entity vehicle = maid.getVehicle();
        if (vehicle instanceof XiangqiSeatEntity) {
            applyXiangqiGaze(maid, (XiangqiSeatEntity) vehicle);
        } else if (vehicle instanceof CardSeatEntity) {
            applyCardGaze(maid, (CardSeatEntity) vehicle);
        } else if (vehicle instanceof MahjongSeatEntity) {
            applyMahjongGaze(maid, (MahjongSeatEntity) vehicle);
        }
    }

    private static boolean isSeatedAtGameTable(EntityMaid maid) {
        Entity v = maid.getVehicle();
        return v instanceof XiangqiSeatEntity || v instanceof CardSeatEntity || v instanceof MahjongSeatEntity;
    }

    private static void applyXiangqiGaze(EntityMaid maid, XiangqiSeatEntity seat) {
        maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
        BlockPos pos = seat.getTablePos();
        Direction facing = Direction.SOUTH;
        BlockEntity be = pos != null && maid.level().hasChunkAt(pos) ? maid.level().getBlockEntity(pos) : null;
        if (be != null && be.getBlockState().hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            facing = be.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        }
        int seatIdx = seat.getSeatIndex();
        float seatYaw = XiangqiSeatEntity.seatFacingYaw(facing, seatIdx);
        float targetYaw = seatYaw;
        float targetPitch = TableMaidLook.DEFAULT_TABLE_PITCH_DEG;

        if (be instanceof XiangqiTableBlockEntity) {
            XiangqiTableBlockEntity table = (XiangqiTableBlockEntity) be;
            if (table.playing() && table.board().isOngoing() && table.board().turn().id == seatIdx) {
                targetPitch = TableMaidLook.ACTIVE_TABLE_PITCH_DEG;
                if (table.selectedSeat() == seatIdx && table.selectedCol() >= 0 && table.selectedRow() >= 0) {
                    double[] targetPos = XiangqiVfx.boardCellWorldPos(
                            pos.getX(), pos.getY(), pos.getZ(), facing, table.selectedCol(), table.selectedRow());
                    double dx = targetPos[0] - maid.getX();
                    double dz = targetPos[2] - maid.getZ();
                    if (dx * dx + dz * dz > 1.0E-4D) {
                        float lookYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                        targetYaw = TableMaidLook.clampSeatRelativeYaw(seatYaw, lookYaw, 18.0F);
                    }
                }
            }
        }
        applySmoothGaze(maid, seatYaw, targetYaw, targetPitch);
    }

    private static void applyCardGaze(EntityMaid maid, CardSeatEntity seat) {
        maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
        float seatYaw = seat.getYRot();
        float targetPitch = TableMaidLook.DEFAULT_TABLE_PITCH_DEG;
        CardTableBlockEntity table = seat.table();
        if (table != null && table.playing()) {
            int idx = table.seatOf(maid.getUUID());
            if (idx >= 0 && table.thinking(idx, 0) > 0) {
                targetPitch = TableMaidLook.ACTIVE_TABLE_PITCH_DEG;
            }
        }
        applySmoothGaze(maid, seatYaw, seatYaw, targetPitch);
    }

    private static void applyMahjongGaze(EntityMaid maid, MahjongSeatEntity seat) {
        maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
        float seatYaw = MahjongSeatEntity.seatFacingYaw(seat.getSeatIndex());
        applySmoothGaze(maid, seatYaw, seatYaw, TableMaidLook.DEFAULT_TABLE_PITCH_DEG);
    }

    private static void applySmoothGaze(EntityMaid maid, float seatYaw, float targetYaw, float targetPitch) {
        float nextYaw = TableMaidLook.stepYaw(maid.getYHeadRot(), targetYaw);
        float nextPitch = TableMaidLook.stepPitch(maid.getXRot(), targetPitch);
        maid.setYRot(seatYaw);
        maid.yBodyRot = seatYaw;
        maid.setYHeadRot(nextYaw);
        maid.setXRot(nextPitch);
    }
}
