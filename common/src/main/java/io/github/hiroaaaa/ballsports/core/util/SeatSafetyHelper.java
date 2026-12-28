package io.github.hiroaaaa.ballsports.core.util;

import io.github.hiroaaaa.ballsports.card.CardLayout;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Ensures tabletop/mahjong/xiangqi seat entities never persist players in a riding state across
 * pause saves, autosaves, logout, world unload, or server stop, preventing spawn/chunk-load stalls
 * and extra teleports on rejoin while leaving match/table state intact so players can sit back down.
 */
public final class SeatSafetyHelper {
    public static final double FALLBACK_EXIT_RADIUS = 1.8D;
    public static final String CARD_SEAT_ID = "ballsports:card_seat";
    public static final String MAHJONG_SEAT_ID = "ballsports:mahjong_seat";
    public static final String XIANGQI_SEAT_ID = "ballsports:xiangqi_seat";

    private SeatSafetyHelper() {
    }

    public static boolean isModSeatEntity(Entity entity) {
        return entity instanceof CardSeatEntity
                || entity instanceof MahjongSeatEntity
                || entity instanceof XiangqiSeatEntity;
    }

    public static boolean isModSeatEntityId(String entityId) {
        return CARD_SEAT_ID.equals(entityId)
                || MAHJONG_SEAT_ID.equals(entityId)
                || XIANGQI_SEAT_ID.equals(entityId);
    }

    public static boolean shouldStripRootVehicleNbt(boolean emptyEntityTag, String entityId) {
        return emptyEntityTag || isModSeatEntityId(entityId);
    }

    public static boolean shouldSendDismountTeleport(boolean playerDisconnected, boolean disconnectingOrStopping) {
        return !playerDisconnected && !disconnectingOrStopping;
    }

    public static boolean shouldRunLoginSafetyDismount(boolean ridingModSeat) {
        return ridingModSeat;
    }

    public static ListTag toNbtDoubleList(double x, double y, double z) {
        ListTag list = new ListTag();
        list.add(DoubleTag.valueOf(x));
        list.add(DoubleTag.valueOf(y));
        list.add(DoubleTag.valueOf(z));
        return list;
    }

    /**
     * Rewrites serialized player NBT so a player saved while seated on a mod chair persists as
     * unmounted with zero RootVehicle, standing beside the table with zero motion/fall distance.
     */
    public static boolean applySavedStandState(CompoundTag playerTag, double x, double y, double z) {
        if (playerTag == null) {
            return false;
        }
        playerTag.remove("RootVehicle");
        playerTag.put("Pos", toNbtDoubleList(x, y, z));
        playerTag.put("Motion", toNbtDoubleList(0.0D, 0.0D, 0.0D));
        playerTag.putFloat("FallDistance", 0.0F);
        playerTag.putDouble(Entity.TAG_FALL_DISTANCE, 0.0D);
        return true;
    }

    /**
     * Strips empty or mod-seat RootVehicle tags from legacy player saves before login reattachment,
     * preventing EntityType load errors and unnecessary login-time dismount teleports.
     */
    public static boolean stripLegacySeatRootVehicle(CompoundTag playerTag) {
        if (playerTag == null || !playerTag.getCompound("RootVehicle").isPresent()) {
            return false;
        }
        CompoundTag rootVehicle = playerTag.getCompoundOrEmpty("RootVehicle");
        CompoundTag entityTag = rootVehicle.getCompound("Entity").isPresent()
                ? rootVehicle.getCompoundOrEmpty("Entity")
                : null;
        boolean emptyEntity = entityTag == null || entityTag.isEmpty();
        String id = entityTag != null && entityTag.getString("id").isPresent()
                ? entityTag.getStringOr("id", "")
                : "";
        if (!shouldStripRootVehicleNbt(emptyEntity, id)) {
            return false;
        }
        playerTag.remove("RootVehicle");
        return true;
    }

    /**
     * Computes a safe standing position for player NBT serialization without mutating the live
     * riding state, or returns null when the player is not seated on a mod seat entity.
     */
    public static Vec3 resolveSafePosForSerializedSeatedPlayer(Entity rider) {
        if (rider == null) {
            return null;
        }
        Entity vehicle = rider.getVehicle();
        if (!isModSeatEntity(vehicle)) {
            return null;
        }
        return findSafeStandPos(rider.level(), seatTablePos(vehicle), vehicle.position(), rider);
    }

    public static BlockPos seatTablePos(Entity seat) {
        if (seat instanceof CardSeatEntity) {
            return ((CardSeatEntity) seat).center();
        }
        if (seat instanceof MahjongSeatEntity) {
            return ((MahjongSeatEntity) seat).getTablePos();
        }
        if (seat instanceof XiangqiSeatEntity) {
            return ((XiangqiSeatEntity) seat).getTablePos();
        }
        return null;
    }

    public static void suppressDismountCallback(Entity seat) {
        if (seat instanceof CardSeatEntity) {
            ((CardSeatEntity) seat).suppressDismountCallback();
        } else if (seat instanceof MahjongSeatEntity) {
            ((MahjongSeatEntity) seat).suppressDismountCallback();
        } else if (seat instanceof XiangqiSeatEntity) {
            ((XiangqiSeatEntity) seat).suppressDismountCallback();
        }
    }

    /**
     * Pure helper for selecting the first safe stand-up candidate index.
     * Returns -1 when no candidate passes all safety predicates (caller uses fallback offset).
     */
    public static int selectSafeExitIndex(boolean[] loadedAndInBorder, boolean[] solidFloor,
                                          boolean[] emptyFluidsAndBody) {
        if (loadedAndInBorder == null || solidFloor == null || emptyFluidsAndBody == null) {
            return -1;
        }
        int len = Math.min(loadedAndInBorder.length, Math.min(solidFloor.length, emptyFluidsAndBody.length));
        for (int i = 0; i < len; i++) {
            if (loadedAndInBorder[i] && solidFloor[i] && emptyFluidsAndBody[i]) {
                return i;
            }
        }
        return -1;
    }

    public static double[] fallbackStandCoords(double tableCenterX, int tableY, double tableCenterZ,
                                               double seatX, double seatZ, double fallbackRadius) {
        double dx = seatX - tableCenterX;
        double dz = seatZ - tableCenterZ;
        double horiz = Math.hypot(dx, dz);
        double dirX;
        double dirZ;
        if (horiz > 1e-4) {
            dirX = dx / horiz;
            dirZ = dz / horiz;
        } else {
            dirX = 0.0D;
            dirZ = 1.0D;
        }
        double r = Math.max(fallbackRadius, horiz + 0.45D);
        return new double[]{tableCenterX + dirX * r, tableY + 0.05D, tableCenterZ + dirZ * r};
    }

    public static Vec3 findSafeStandPos(Level world, BlockPos tablePos, Vec3 seatPos, Entity rider) {
        BlockPos originPos = tablePos != null ? tablePos : BlockPos.containing(seatPos);
        Vec3 origin = Vec3.atBottomCenterOf(originPos);
        Vec3 dir = seatPos.subtract(origin);
        double angle = Math.atan2(dir.x, -dir.z);
        double baseHoriz = Math.max(1.0D, dir.horizontalDistance());
        if (world != null && rider != null) {
            int[] layers = new int[]{0, 1, -1, 2};
            for (int li = 0; li < layers.length; li++) {
                int layer = layers[li];
                for (int n = 0; n < 96; n++) {
                    double a = CardLayout.exitAngle(angle, n);
                    double r = baseHoriz + 0.96D + (n / 32) * 0.8D;
                    Vec3 p = origin.add(Math.sin(a) * r, layer, -Math.cos(a) * r);
                    BlockPos floor = BlockPos.containing(p).below();
                    if (world.hasChunkAt(floor)
                            && world.getWorldBorder().isWithinBounds(floor)
                            && world.getBlockState(floor).isRedstoneConductor(world, floor)
                            && world.getFluidState(floor.above()).isEmpty()
                            && world.getFluidState(floor.above(2)).isEmpty()
                            && LoadedArea.space(world, rider, rider.getDimensions(Pose.STANDING).makeBoundingBox(p))) {
                        return p;
                    }
                }
            }
        }
        double[] fb = fallbackStandCoords(origin.x, originPos.getY(), origin.z,
                seatPos.x, seatPos.z, FALLBACK_EXIT_RADIUS);
        Vec3 fallback = new Vec3(fb[0], fb[1], fb[2]);
        return LoadedArea.seat(world, rider, fallback) ? fallback : rider.position();
    }

    public static boolean dismountEntitySafely(Entity rider, boolean suppressCallback) {
        return dismountEntitySafely(rider, suppressCallback, true);
    }

    public static boolean dismountEntitySafely(Entity rider, boolean suppressCallback, boolean sendTeleport) {
        if (rider == null) {
            return false;
        }
        Entity vehicle = rider.getVehicle();
        if (!isModSeatEntity(vehicle)) {
            return false;
        }
        BlockPos tablePos = seatTablePos(vehicle);
        Vec3 seatPos = vehicle.position();
        Vec3 oldPos = rider.position();
        Vec3 safePos = findSafeStandPos(rider.level(), tablePos, seatPos, rider);
        if (suppressCallback) {
            suppressDismountCallback(vehicle);
        }
        // ServerPlayer sends the final passenger list during stopRiding().
        rider.stopRiding();
        if (!vehicle.isRemoved() && !vehicle.isVehicle()) {
            vehicle.discard();
        }
        rider.setPos(safePos.x, safePos.y, safePos.z);
        rider.xo = safePos.x;
        rider.yo = safePos.y;
        rider.zo = safePos.z;
        rider.xOld = safePos.x;
        rider.yOld = safePos.y;
        rider.zOld = safePos.z;
        rider.setDeltaMovement(Vec3.ZERO);
        rider.fallDistance = 0.0F;
        if (rider instanceof ServerPlayer) {
            ServerPlayer sp = (ServerPlayer) rider;
            if (shouldSendDismountTeleport(sp.hasDisconnected(), !sendTeleport) && sp.connection != null) {
                ChunkPos oldChunk = ChunkPos.containing(BlockPos.containing(oldPos));
                ChunkPos newChunk = ChunkPos.containing(BlockPos.containing(safePos));
                if (!oldChunk.equals(newChunk) && sp.level() instanceof ServerLevel) {
                    ((ServerLevel) sp.level()).getChunkSource().chunkMap.move(sp);
                }
                sp.connection.teleport(safePos.x, safePos.y, safePos.z, sp.getYRot(), sp.getXRot());
            }
        }
        return true;
    }

    public static int dismountAllSeatedPlayersInWorld(ServerLevel world) {
        if (world == null) {
            return 0;
        }
        int count = 0;
        List<ServerPlayer> players = world.players();
        for (int i = 0; i < players.size(); i++) {
            ServerPlayer player = players.get(i);
            if (dismountEntitySafely(player, true, false)) {
                count++;
            }
        }
        return count;
    }

    public static boolean shouldSerializeSeatEntity(Entity firstPassenger, boolean passengerIsPlayer) {
        return firstPassenger != null && !passengerIsPlayer;
    }

    public static boolean isStandingClearOfSeat(Entity rider) {
        return !(rider instanceof LivingEntity) || !isModSeatEntity(rider.getVehicle());
    }
}
