package io.github.hiroaaaa.ballsports.whacamole;

import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Server-side coordination, C2S packet validation, disconnect cleanup, and
 * soft-dependency maid bridge for Whac-A-Mole machines.
 */
public final class WhacAMoleServer {
    public interface MaidBridge {
        Entity findAvailableMaid(ServerLevel world, BlockPos machinePos, ServerPlayer requester);
        int getMaidDifficulty(Entity maid);
        boolean isMaidEntity(Entity entity);
        boolean isMaidValidForGame(Entity maid);
        void onMaidPrepare(Entity maid, Vec3 standPos, Vec3 lookTarget);
        void onMaidMoveToward(Entity maid, Vec3 standPos);
        void onMaidStopMove(Entity maid);
        void onMaidSwingArm(Entity maid);
        void onMaidRelease(Entity maid);
    }

    public static MaidBridge maidBridge = new MaidBridge() {
        @Override public Entity findAvailableMaid(ServerLevel world, BlockPos pos, ServerPlayer req) { return null; }
        @Override public int getMaidDifficulty(Entity maid) { return 2; }
        @Override public boolean isMaidEntity(Entity entity) { return false; }
        @Override public boolean isMaidValidForGame(Entity maid) { return false; }
        @Override public void onMaidPrepare(Entity maid, Vec3 standPos, Vec3 lookTarget) {}
        @Override public void onMaidMoveToward(Entity maid, Vec3 standPos) {}
        @Override public void onMaidStopMove(Entity maid) {}
        @Override public void onMaidSwingArm(Entity maid) {}
        @Override public void onMaidRelease(Entity maid) {}
    };

    private static final Set<WhacAMoleMachineBlockEntity> ACTIVE = Collections.newSetFromMap(
            new WeakHashMap<WhacAMoleMachineBlockEntity, Boolean>());
    private static boolean registered = false;

    private WhacAMoleServer() {
    }

    public static void track(WhacAMoleMachineBlockEntity be) {
        if (be != null && !be.isRemoved()) {
            ACTIVE.add(be);
        }
    }

    public static void untrack(WhacAMoleMachineBlockEntity be) {
        if (be != null) {
            ACTIVE.remove(be);
        }
    }

    public static boolean isMaidBoundToAnyMachine(UUID maidId) {
        if (maidId == null) {
            return false;
        }
        synchronized (ACTIVE) {
            for (WhacAMoleMachineBlockEntity be : ACTIVE) {
                if (be != null && !be.isRemoved() && be.isRunning() && maidId.equals(be.getMaidId())) {
                    return true;
                }
            }
        }
        return false;
    }

    public static WhacAMoleMachineBlockEntity findMachineForMaid(ServerLevel world, UUID maidId) {
        if (world == null || maidId == null) {
            return null;
        }
        synchronized (ACTIVE) {
            for (WhacAMoleMachineBlockEntity be : ACTIVE) {
                if (be != null && !be.isRemoved() && be.getLevel() == world
                        && be.isRunning() && maidId.equals(be.getMaidId())) {
                    return be;
                }
            }
        }
        return null;
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;

        BallSportsServices.PLATFORM.registerC2S(WhacAMoleNet.C2S_ACTION, (server, player, buf) -> {
            final BlockPos pos = buf.readBlockPos();
            final int holeIndex = buf.readByte();
            final int action = buf.readByte();
            buf.readBoolean(); // Legacy hammer hint. Both hands are checked on the server.
            return () -> handleAction(player, pos, holeIndex, action);
        });

        BallSportsServices.PLATFORM.registerServerPlayerDisconnect((server, player) -> {
            UUID pid = player.getUUID();
            synchronized (ACTIVE) {
                // Aborting a match removes both lanes from ACTIVE.
                for (WhacAMoleMachineBlockEntity be : ACTIVE.toArray(new WhacAMoleMachineBlockEntity[0])) {
                    if (be == null || be.isRemoved()) {
                        ACTIVE.remove(be);
                        continue;
                    }
                    if (be.hasParticipant(pid)) {
                        be.handleParticipantDisconnect(pid);
                    }
                }
            }
        });
    }

    static boolean hasEnabledGoldenHammer(ServerPlayer player) {
        return (ToyHammerItem.isGoldenHammer(player.getMainHandItem())
                || ToyHammerItem.isGoldenHammer(player.getOffhandItem()))
                && BallSportsServerConfig.isItemEnabled("toy_hammer_gold");
    }

    private static void handleAction(ServerPlayer player, BlockPos pos, int holeIndex, int action) {
        if (player == null || player.isSpectator() || player.isRemoved()) {
            return;
        }
        if (player.level() == null || !player.level().hasChunkAt(pos)) {
            return;
        }
        double distSq = player.distanceToSqr(Vec3.atCenterOf(pos));
        if (distSq > 36.0) {
            return;
        }
        BlockEntity be = player.level().getBlockEntity(pos);
        if (!(be instanceof WhacAMoleMachineBlockEntity) || !BallSportsServerConfig.isBlockEnabled(be.getBlockState())) {
            return;
        }
        WhacAMoleMachineBlockEntity machine = (WhacAMoleMachineBlockEntity) be;
        if (ToyHammerItem.isToyHammer(player.getMainHandItem())
                && !BallSportsServerConfig.isItemEnabled(player.getMainHandItem()) && action != WhacAMoleNet.ACTION_STOP) return;

        if (action == WhacAMoleNet.ACTION_CYCLE_MODE) {
            machine.cycleMode(player);
            return;
        }
        if (action == WhacAMoleNet.ACTION_STOP) {
            if (machine.hasParticipant(player.getUUID())) {
                machine.abortGame("message.ballsports.whac.aborted");
            }
            return;
        }
        if (action != WhacAMoleNet.ACTION_WHACK_OR_START) return;
        if (!machine.isRunning()) {
            machine.tryStartGame(player);
            return;
        }
        machine.handlePlayerWhack(player, holeIndex, hasEnabledGoldenHammer(player));
        player.swing(InteractionHand.MAIN_HAND, true);
    }
}
