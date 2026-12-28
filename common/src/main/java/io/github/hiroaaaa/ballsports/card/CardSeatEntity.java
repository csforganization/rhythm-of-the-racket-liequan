package io.github.hiroaaaa.ballsports.card;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.SeatSpace;
import io.github.hiroaaaa.ballsports.core.registry.ModEntities;
import io.github.hiroaaaa.ballsports.core.util.TableMaidLook;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge;


import net.minecraft.world.entity.player.Player;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

public final class CardSeatEntity extends Entity {
    private static final EntityDataAccessor<BlockPos> CENTER=SynchedEntityData.defineId(CardSeatEntity.class,EntityDataSerializers.BLOCK_POS);
    private boolean suppressingDismountCallback;

    public CardSeatEntity(EntityType<? extends CardSeatEntity> type,Level world) {
        super(type,world);
        noPhysics=true;
        setSilent(true);
        setNoGravity(true);
        setInvisible(true);
        setInvulnerable(true);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { builder.define(CENTER,BlockPos.ZERO); }
    @Override protected void addAdditionalSaveData(ValueOutput output) {}
    @Override protected void readAdditionalSaveData(ValueInput input) {}

    // A mounted mob is skipped by chunk storage. Serialize the rider as the root, never the anchor.
    @Override public boolean shouldBeSaved() {
        Entity rider=getFirstPassenger();
        return io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.shouldSerializeSeatEntity(
                rider, rider instanceof Player);
    }

    @Override public boolean save(ValueOutput tag) { return saveAsPassenger(tag); }

    @Override public boolean saveAsPassenger(ValueOutput tag) {
        Entity rider=getFirstPassenger();
        return io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.shouldSerializeSeatEntity(
                rider, rider instanceof Player) && rider.saveAsPassenger(tag);
    }

    public BlockPos center() { return entityData.get(CENTER); }

    public CardTableBlockEntity table() {
        BlockPos pos=center();
        if (pos==null || !level().hasChunkAt(pos)) return null;
        Object be=level().getBlockEntity(pos);
        return be instanceof CardTableBlockEntity?(CardTableBlockEntity)be:null;
    }

    static boolean mount(CardTableBlockEntity table,int index,Entity rider) {
        if (rider==null || table==null || table.getLevel()==null) return false;
        if (!table.getLevel().hasChunkAt(table.getBlockPos()) || !LoadedArea.seat(table.getLevel(),rider,table.chair(index,0))) return false;
        if (!(rider instanceof Player) && !SeatSpace.clear(rider, table.getBlockPos(), table.chair(index,0))) return false;
        if (rider.getVehicle() instanceof CardSeatEntity) {
            CardSeatEntity current=(CardSeatEntity)rider.getVehicle();
            if (current.table()==table) {
                current.follow(table,index,rider,false);
                return true;
            }
            return false;
        } else if (rider.isPassenger()) {
            return false;
        }
        if (rider.level() instanceof ServerLevel) {
            BilliardsMaidBridge.tryPrepareMaidForSeat((ServerLevel)rider.level(),rider.getUUID());
        }
        Vec3 p=table.chair(index,0);
        Vec3 dir=p.subtract(Vec3.atBottomCenterOf(table.getBlockPos()));
        float yaw=(float)Math.toDegrees(Math.atan2(dir.x,-dir.z));
        CardSeatEntity seat=new CardSeatEntity(ModEntities.CARD_SEAT,rider.level());
        seat.entityData.set(CENTER,table.getBlockPos());
        seat.snapTo(p.x,p.y,p.z,yaw,0.0F);
        if (!rider.level().addFreshEntity(seat)) return false;
        if (rider.startRiding(seat, true, false)) {
            if (!(rider instanceof Player)) {
                rider.snapTo(p.x,p.y,p.z,yaw,TableMaidLook.DEFAULT_TABLE_PITCH_DEG);
                rider.setYHeadRot(yaw);
                rider.setYBodyRot(yaw);
            }
            seat.follow(table,index,rider,true);
            return true;
        }
        seat.discard();
        return false;
    }

    static void relocate(CardTableBlockEntity table,int index,Entity rider) {
        if (rider!=null && rider.getVehicle() instanceof CardSeatEntity) {
            CardSeatEntity seat=(CardSeatEntity)rider.getVehicle();
            if (seat.table()==table) seat.follow(table,index,rider,false);
        }
    }

    /** Internal release: drop the rider without reporting it as a player-initiated dismount. */
    public void suppressDismountCallback() {
        this.suppressingDismountCallback = true;
    }

    static void release(Entity rider) {
        if (rider==null) return;
        if (rider.getVehicle() instanceof CardSeatEntity) {
            ((CardSeatEntity)rider.getVehicle()).suppressDismountCallback();
        }
        rider.stopRiding();
    }

    private void follow(CardTableBlockEntity table,int index,Entity rider,boolean first) {
        Vec3 p=table.chair(index,0);
        if (!LoadedArea.seat(level(),rider,p)) return;
        Vec3 dir=p.subtract(Vec3.atBottomCenterOf(center()));
        float yaw=(float)Math.toDegrees(Math.atan2(dir.x,-dir.z));
        boolean moved=first || distanceToSqr(p)>1e-8;
        setPos(p);
        setYRot(yaw);
        if (moved || !(rider instanceof Player)) {
            rider.setYRot(yaw);
            rider.setYHeadRot(yaw);
            rider.setYBodyRot(yaw);
            if (rider instanceof Player) {
                rider.setXRot(TableMaidLook.DEFAULT_TABLE_PITCH_DEG);
            } else {
                float targetPitch = table.thinking(index, 0) > 0
                        ? TableMaidLook.ACTIVE_TABLE_PITCH_DEG
                        : TableMaidLook.DEFAULT_TABLE_PITCH_DEG;
                rider.setXRot(TableMaidLook.stepPitch(rider.getXRot(), targetPitch));
            }
            if (first && rider instanceof ServerPlayer)
                ((ServerPlayer)rider).connection.teleport(p.x,p.y,p.z,yaw,TableMaidLook.DEFAULT_TABLE_PITCH_DEG);
        }
    }

    @Override public void tick() {
        if (!level().isClientSide() && !level().hasChunkAt(blockPosition())) return;
        super.tick();
        if (level().isClientSide()) return;
        Entity rider=getFirstPassenger();
        // An unloaded anchor is not evidence that the table was broken.
        if (rider!=null && rider.isAlive() && !level().hasChunkAt(center())) return;
        CardTableBlockEntity table=table();
        if (table!=null && rider!=null && rider.isAlive()) {
            int seat=table.seatOf(rider.getUUID());
            if (seat>=0) {
                follow(table,seat,rider,false);
                return;
            }
        }
        ejectPassengers();
        discard();
    }

    @Override protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().isEmpty();
    }

    // Row occupancy is owned by the table: a rider leaving on its own must clear the seat at once,
    // otherwise the chair keeps a stale occupant UUID and refuses the next right-click.
    @Override protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (level().isClientSide()) return;
        if (!suppressingDismountCallback && passenger!=null) {
            CardTableBlockEntity table=table();
            if (table!=null) table.onOccupantDismounted(passenger.getUUID());
        }
        // ServerPlayer sends the final passenger list after this callback. Retire the seat in tick().
    }

    @Override public boolean isPickable() {
        return false;
    }

    @Override public boolean isPushable() {
        return false;
    }

    @Override protected Vec3 getPassengerAttachmentPoint(Entity passenger,EntityDimensions dimensions,float scale) {
        double yOffset=BilliardsMaidBridge.tryIsMaid(passenger)
                ? BilliardsMaidBridge.tryGetMaidSeatYOffset(passenger)
                : 0.0D;
        return new Vec3(0.0D,yOffset*scale,0.0D);
    }

    @Override public Vec3 getDismountLocationForPassenger(LivingEntity rider) {
        Level w=level();
        Vec3 origin=Vec3.atBottomCenterOf(center());
        Vec3 dir=position().subtract(origin);
        double angle=Math.atan2(dir.x,-dir.z);
        for (int layer:new int[]{0,1,-1,2}) for (int n=0;n<96;n++) {
            double a=CardLayout.exitAngle(angle,n);
            double r=dir.horizontalDistance()+.96+n/32*.8;
            Vec3 p=origin.add(Math.sin(a)*r,layer,-Math.cos(a)*r);
            BlockPos floor=BlockPos.containing(p).below();
            if (w.hasChunkAt(floor) && w.getWorldBorder().isWithinBounds(floor)
                    && w.getBlockState(floor).isRedstoneConductor(w,floor) && w.getFluidState(floor.above()).isEmpty()
                    && w.getFluidState(floor.above(2)).isEmpty()
                    && LoadedArea.space(w, rider,rider.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(p))) return p;
        }
        return position();
    }

    @Override
    public boolean hurtServer(ServerLevel world, DamageSource source, float amount) {
        return false;
    }
}
