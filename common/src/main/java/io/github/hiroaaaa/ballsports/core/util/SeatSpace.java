package io.github.hiroaaaa.ballsports.core.util;

import io.github.hiroaaaa.ballsports.card.CardTablePartBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTablePartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

public final class SeatSpace {
    public static final String BLOCKED = "message.ballsports.maid_seat_blocked";

    private SeatSpace() {}

    public static boolean clear(Entity rider, BlockPos center, Vec3 anchor) {
        Level world = rider.level();
        AABB body = rider.getBoundingBox().move(anchor.subtract(rider.position())).expandTowards(0, -0.125, 0);
        for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(body.minX, body.minY, body.minZ),
                                           BlockPos.containing(body.maxX, body.maxY, body.maxZ))) {
            if (!world.hasChunkAt(at) || !world.getWorldBorder().isWithinBounds(at)) return false;
            BlockState state = world.getBlockState(at);
            if (center.equals(at)
                    || state.getBlock() instanceof CardTablePartBlock && center.equals(CardTablePartBlock.centerPosOf(at, state))
                    || state.getBlock() instanceof MahjongTablePartBlock && center.equals(MahjongTablePartBlock.centerPosOf(at, state))
                    || state.getBlock() instanceof XiangqiTablePartBlock && center.equals(XiangqiTablePartBlock.centerPosOf(at, state))) continue;
            for (AABB box : state.getCollisionShape(world, at).toAabbs()) {
                if (body.intersects(box.move(at))) return false;
            }
        }
        return true;
    }

    public static void blocked(ServerLevel world, BlockPos center, Entity rider) {
        world.players().forEach(player -> {
            if (player.distanceToSqr(Vec3.atCenterOf(center)) <= 256)
                player.sendOverlayMessage(Component.translatable(BLOCKED));
        });
        com.mojang.logging.LogUtils.getLogger().warn("Maid seat unavailable at {}", center);
        if (rider == null || rider.isPassenger() || LoadedArea.space(world, rider, rider.getBoundingBox())) return;
        Vec3 best = null;
        double distance = Double.MAX_VALUE;
        for (BlockPos at : BlockPos.withinManhattan(rider.blockPosition(), 3, 2, 3)) {
            if (!world.hasChunkAt(at) || !world.getWorldBorder().isWithinBounds(at)
                    || !world.getBlockState(at.below()).isRedstoneConductor(world, at.below()) || !world.getFluidState(at).isEmpty()) continue;
            Vec3 dest = Vec3.atBottomCenterOf(at);
            if (rider.distanceToSqr(dest) < distance && LoadedArea.space(world, rider,
                    rider.getBoundingBox().move(dest.subtract(rider.position())))) {
                best = dest;
                distance = rider.distanceToSqr(dest);
            }
        }
        if (best != null) rider.snapTo(best.x, best.y, best.z, rider.getYRot(), rider.getXRot());
    }
}
