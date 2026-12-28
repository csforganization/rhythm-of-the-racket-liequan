package io.github.hiroaaaa.ballsports.mahjong.world;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.server.level.ServerLevel;
import io.github.hiroaaaa.ballsports.core.util.GameData;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

/**
 * 通用隐形麻将座位实体（兼容 PlayerEntity 与任何 LivingEntity / 车万女仆）。
 * 位于 3x3 麻将桌四边外侧居中位置，自动朝向桌面中心。
 */
public class MahjongSeatEntity extends Entity {

    private static final EntityDataAccessor<BlockPos> TABLE_POS =
        SynchedEntityData.defineId(MahjongSeatEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Integer> SEAT_INDEX =
        SynchedEntityData.defineId(MahjongSeatEntity.class, EntityDataSerializers.INT);

    private boolean suppressingDismountCallback = false;
    private boolean retiring;

    public MahjongSeatEntity(EntityType<? extends MahjongSeatEntity> type, Level world) {
        super(type, world);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setInvisible(true);
        this.setInvulnerable(true);
    }

    public static MahjongSeatEntity create(EntityType<? extends MahjongSeatEntity> type,
                                           Level world,
                                           BlockPos tablePos,
                                           int seatIndex) {
        MahjongSeatEntity seat = new MahjongSeatEntity(type, world);
        seat.setTablePos(tablePos);
        seat.setSeatIndex(seatIndex);
        Vec3 pos = seatWorldPos(tablePos, seatIndex);
        float yaw = seatFacingYaw(seatIndex);
        seat.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
        seat.setYHeadRot(yaw);
        return seat;
    }

    /**
     * 计算指定座位的世界坐标（位于 3x3 桌边外侧居中）。
     */
    public static Vec3 seatWorldPos(BlockPos tableCenter, int seatIndex) {
        double cx = tableCenter.getX() + 0.5;
        double cy = tableCenter.getY() + MahjongTableLayout.SEAT_ENTITY_OFFSET_Y;
        double cz = tableCenter.getZ() + 0.5;
        double r = MahjongTableLayout.SEAT_RADIUS;
        switch (seatIndex & 3) {
            case 0:
                return new Vec3(cx, cy, cz + r); // 南边（+Z），面朝北
            case 1:
                return new Vec3(cx + r, cy, cz); // 东边（+X），面朝西
            case 2:
                return new Vec3(cx, cy, cz - r); // 北边（-Z），面朝南
            case 3:
                return new Vec3(cx - r, cy, cz); // 西边（-X），面朝东
            default:
                return new Vec3(cx, cy, cz + r);
        }
    }

    public static float seatFacingYaw(int seatIndex) {
        switch (seatIndex & 3) {
            case 0:
                return 180.0F; // 面朝 -Z
            case 1:
                return 90.0F;  // 面朝 -X
            case 2:
                return 0.0F;   // 面朝 +Z
            case 3:
                return -90.0F; // 面朝 +X
            default:
                return 180.0F;
        }
    }

    // Never serialize seat anchor into chunk NBT; serialize only non-player riders as root entities.
    @Override
    public boolean shouldBeSaved() {
        Entity rider = getFirstPassenger();
        return io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.shouldSerializeSeatEntity(
                rider, rider instanceof net.minecraft.world.entity.player.Player);
    }

    @Override
    public boolean save(ValueOutput tag) {
        return saveAsPassenger(tag);
    }

    @Override
    public boolean saveAsPassenger(ValueOutput tag) {
        Entity rider = getFirstPassenger();
        return io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.shouldSerializeSeatEntity(
                rider, rider instanceof net.minecraft.world.entity.player.Player)
                && rider.saveAsPassenger(tag);
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity rider) {
        return io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.findSafeStandPos(
                level(), getTablePos(), position(), rider);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(TABLE_POS, BlockPos.ZERO);
        builder.define(SEAT_INDEX, 0);
    }

    public BlockPos getTablePos() {
        return this.entityData.get(TABLE_POS);
    }

    public void setTablePos(BlockPos pos) {
        this.entityData.set(TABLE_POS, pos == null ? BlockPos.ZERO : pos);
    }

    public int getSeatIndex() {
        return this.entityData.get(SEAT_INDEX);
    }

    public void setSeatIndex(int seatIndex) {
        this.entityData.set(SEAT_INDEX, seatIndex & 3);
    }

    @Override
    public void tick() {
        if (!level().isClientSide() && !level().hasChunkAt(blockPosition())) return;
        super.tick();
        if (!this.level().isClientSide()) {
            if (retiring) {
                discard();
                return;
            }
            BlockPos tablePos = getTablePos();
            if (tablePos == null || !this.level().hasChunkAt(tablePos)) {
                return;
            }
            BlockEntity be = this.level().getBlockEntity(tablePos);
            if (!(be instanceof MahjongTableBlockEntity)) {
                this.discard();
                return;
            }
            if (!this.isVehicle()) {
                ((MahjongTableBlockEntity) be).onSeatEntityEmpty(getSeatIndex(), this.getId());
                this.discard();
                return;
            }
            Entity first = this.getFirstPassenger();
            if (!(first instanceof LivingEntity) || !first.isAlive()) {
                ((MahjongTableBlockEntity) be).onSeatEntityEmpty(getSeatIndex(), this.getId());
                this.discard();
            }
        }
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scaleFactor) {
        double yOffset = 0.0D;
        if (MahjongMaidBridge.tryIsMaid(passenger)) {
            yOffset = MahjongMaidBridge.tryGetMaidSeatYOffset(passenger);
        }
        return new Vec3(0.0D, yOffset * scaleFactor, 0.0D);
    }

    public void suppressDismountCallback() {
        this.suppressingDismountCallback = true;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return !retiring && this.getPassengers().isEmpty();
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!this.level().isClientSide()) {
            if (!this.suppressingDismountCallback) {
                BlockPos tablePos = getTablePos();
                BlockEntity be = (tablePos != null && this.level().hasChunkAt(tablePos))
                        ? this.level().getBlockEntity(tablePos)
                        : null;
                if (be instanceof MahjongTableBlockEntity) {
                    ((MahjongTableBlockEntity) be).onOccupantDismounted(getSeatIndex(), passenger.getUUID());
                }
            }
            // ServerPlayer sends the final passenger list after this callback. Retire the seat in tick().
            retiring = true;
        }
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        CompoundTag nbt = GameData.read(input);
        if (nbt.contains("TableX")) {
            setTablePos(new BlockPos(nbt.getIntOr("TableX", 0), nbt.getIntOr("TableY", 0), nbt.getIntOr("TableZ", 0)));
        }
        if (nbt.contains("SeatIdx")) {
            setSeatIndex(nbt.getIntOr("SeatIdx", 0));
        }
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        CompoundTag nbt = new CompoundTag();
        BlockPos p = getTablePos();
        nbt.putInt("TableX", p.getX());
        nbt.putInt("TableY", p.getY());
        nbt.putInt("TableZ", p.getZ());
        nbt.putInt("SeatIdx", getSeatIndex());
        GameData.write(output, nbt);
    }

    @Override
    public boolean hurtServer(ServerLevel world, DamageSource source, float amount) {
        return false;
    }
}
