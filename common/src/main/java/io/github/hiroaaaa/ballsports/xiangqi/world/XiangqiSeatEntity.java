package io.github.hiroaaaa.ballsports.xiangqi.world;

import net.minecraft.world.damagesource.DamageSource;
import io.github.hiroaaaa.ballsports.core.util.GameData;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.SeatSpace;
import io.github.hiroaaaa.ballsports.core.registry.ModEntities;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

/**
 * Invisible rideable seat entity for the two opposing sides (0 = Red, 1 = Black)
 * of the 3x3 Xiangqi table, oriented according to the table's horizontal facing.
 */
public final class XiangqiSeatEntity extends Entity {

    public static final double SEAT_RADIUS = 1.16D;
    public static final double SEAT_Y_OFFSET = 0.50D;
    public static final float INITIAL_LOOK_PITCH = 42.0F;

    private static final EntityDataAccessor<BlockPos> TABLE_POS =
            SynchedEntityData.defineId(XiangqiSeatEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Integer> SEAT_INDEX =
            SynchedEntityData.defineId(XiangqiSeatEntity.class, EntityDataSerializers.INT);

    private boolean suppressingDismountCallback;
    private boolean retiring;

    public XiangqiSeatEntity(EntityType<? extends XiangqiSeatEntity> type, Level world) {
        super(type, world);
        this.noPhysics = true;
        this.setSilent(true);
        this.setNoGravity(true);
        this.setInvisible(true);
        this.setInvulnerable(true);
    }

    public static Vec3 seatWorldPos(BlockPos tablePos, Direction facing, int seatIndex) {
        Direction dir = facing == null ? Direction.SOUTH : facing;
        // Seat 0 (Red) sits behind facing (+dir.getOpposite() so looking toward facing), Seat 1 (Black) opposite
        Direction seatSide = (seatIndex & 1) == 0 ? dir.getOpposite() : dir;
        double cx = tablePos.getX() + 0.5D + seatSide.getStepX() * SEAT_RADIUS;
        double cy = tablePos.getY() + SEAT_Y_OFFSET;
        double cz = tablePos.getZ() + 0.5D + seatSide.getStepZ() * SEAT_RADIUS;
        return new Vec3(cx, cy, cz);
    }

    public static float seatFacingYaw(Direction tableFacing, int seatIndex) {
        Direction dir = tableFacing == null ? Direction.SOUTH : tableFacing;
        Direction lookDir = (seatIndex & 1) == 0 ? dir : dir.getOpposite();
        switch (lookDir) {
            case SOUTH: return 0.0F;
            case WEST: return 90.0F;
            case NORTH: return 180.0F;
            case EAST: return -90.0F;
            default: return 0.0F;
        }
    }

    static boolean mount(XiangqiTableBlockEntity table, int seatIndex, Entity rider) {
        if (rider == null || table == null || table.getLevel() == null) {
            return false;
        }
        if (!table.getLevel().hasChunkAt(table.getBlockPos()) || !LoadedArea.seat(table.getLevel(), rider,
                seatWorldPos(table.getBlockPos(), table.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING), seatIndex))) return false;
        if (!(rider instanceof Player) && !SeatSpace.clear(rider, table.getBlockPos(), seatWorldPos(table.getBlockPos(), table.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING), seatIndex))) return false;
        if (rider.getVehicle() instanceof XiangqiSeatEntity) {
            XiangqiSeatEntity current = (XiangqiSeatEntity) rider.getVehicle();
            if (current.getTablePos().equals(table.getBlockPos())) {
                relocate(table, seatIndex, rider);
                return true;
            }
            return false;
        } else if (rider.isPassenger()) {
            return false;
        }
        if (rider.level() instanceof ServerLevel && XiangqiTableBlockEntity.maidBridge != null) {
            XiangqiTableBlockEntity.maidBridge.prepareMaidForSeat((ServerLevel) rider.level(), rider.getUUID());
        }
        Direction facing = table.getBlockState().hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? table.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING)
                : Direction.SOUTH;
        XiangqiSeatEntity seat = new XiangqiSeatEntity(ModEntities.XIANGQI_SEAT, rider.level());
        seat.setTablePos(table.getBlockPos());
        seat.setSeatIndex(seatIndex);
        Vec3 pos = seatWorldPos(table.getBlockPos(), facing, seatIndex);
        float yaw = seatFacingYaw(facing, seatIndex);
        seat.snapTo(pos.x, pos.y, pos.z, yaw, INITIAL_LOOK_PITCH);
        if (!rider.level().addFreshEntity(seat)) {
            return false;
        }
        if (rider.startRiding(seat, true, false)) {
            if (!(rider instanceof Player)) {
                rider.snapTo(pos.x, pos.y, pos.z, yaw, INITIAL_LOOK_PITCH);
                rider.setYHeadRot(yaw);
                rider.setYBodyRot(yaw);
            }
            rider.setYRot(yaw);
            rider.setYHeadRot(yaw);
            rider.setYBodyRot(yaw);
            rider.setXRot(INITIAL_LOOK_PITCH);
            if (rider instanceof ServerPlayer) {
                ((ServerPlayer) rider).connection.teleport(pos.x, pos.y, pos.z, yaw, INITIAL_LOOK_PITCH);
                XiangqiTableBlockEntity.sendSeatView((ServerPlayer) rider, table.getBlockPos(), seatIndex, yaw, INITIAL_LOOK_PITCH);
            }
            return true;
        }
        seat.discard();
        return false;
    }

    static void relocate(XiangqiTableBlockEntity table, int seatIndex, Entity rider) {
        if (rider != null && rider.getVehicle() instanceof XiangqiSeatEntity) {
            XiangqiSeatEntity seat = (XiangqiSeatEntity) rider.getVehicle();
            if (seat.getTablePos().equals(table.getBlockPos())) {
                seat.setSeatIndex(seatIndex);
                Direction facing = table.getBlockState().hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                        ? table.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING)
                        : Direction.SOUTH;
                Vec3 p = seatWorldPos(table.getBlockPos(), facing, seatIndex);
                if (!LoadedArea.seat(table.getLevel(), rider, p)) return;
                float yaw = seatFacingYaw(facing, seatIndex);
                seat.snapTo(p.x, p.y, p.z, yaw, INITIAL_LOOK_PITCH);
                rider.setYRot(yaw);
                rider.setYHeadRot(yaw);
                rider.setYBodyRot(yaw);
                rider.setXRot(INITIAL_LOOK_PITCH);
                if (rider instanceof ServerPlayer) {
                    XiangqiTableBlockEntity.sendSeatView((ServerPlayer) rider, table.getBlockPos(), seatIndex, yaw, INITIAL_LOOK_PITCH);
                }
            }
        }
    }

    // Never serialize seat anchor into chunk NBT; serialize only non-player riders as root entities.
    @Override
    public boolean shouldBeSaved() {
        Entity rider = getFirstPassenger();
        return io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.shouldSerializeSeatEntity(
                rider, rider instanceof Player);
    }

    @Override
    public boolean save(ValueOutput tag) {
        return saveAsPassenger(tag);
    }

    @Override
    public boolean saveAsPassenger(ValueOutput tag) {
        Entity rider = getFirstPassenger();
        return io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.shouldSerializeSeatEntity(
                rider, rider instanceof Player)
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

    public void setSeatIndex(int idx) {
        this.entityData.set(SEAT_INDEX, idx & 1);
    }

    public void suppressDismountCallback() {
        this.suppressingDismountCallback = true;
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
            if (!(be instanceof XiangqiTableBlockEntity)) {
                this.discard();
                return;
            }
            if (!this.isVehicle() || !(getFirstPassenger() instanceof LivingEntity) || !getFirstPassenger().isAlive()) {
                ((XiangqiTableBlockEntity) be).onSeatEmpty(getSeatIndex());
                this.discard();
            }
        }
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scaleFactor) {
        double yOffset = 0.0D;
        if (XiangqiTableBlockEntity.maidBridge != null && XiangqiTableBlockEntity.maidBridge.isMaidEntity(passenger)) {
            yOffset = XiangqiTableBlockEntity.maidBridge.getMaidSeatYOffset(passenger);
        }
        return new Vec3(0.0D, yOffset * scaleFactor, 0.0D);
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return !retiring && this.getPassengers().isEmpty();
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!this.level().isClientSide()) {
            if (!suppressingDismountCallback) {
                BlockPos tablePos = getTablePos();
                BlockEntity be = (tablePos != null && this.level().hasChunkAt(tablePos))
                        ? this.level().getBlockEntity(tablePos)
                        : null;
                if (be instanceof XiangqiTableBlockEntity && passenger != null) {
                    ((XiangqiTableBlockEntity) be).onOccupantDismounted(getSeatIndex(), passenger.getUUID());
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
