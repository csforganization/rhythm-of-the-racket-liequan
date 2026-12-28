package io.github.hiroaaaa.ballsports.whacamole;

import net.minecraft.server.level.ServerLevel;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleGeometry;
import io.github.hiroaaaa.ballsports.whacamole.core.MoleType;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacHoleState;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

/**
 * 3x3 arcade Whac-A-Mole machine block with rear LED marquee backboard and side hammer rack.
 */
public class WhacAMoleMachineBlock extends BaseEntityBlock {
    public static final MapCodec<WhacAMoleMachineBlock> CODEC = simpleCodec(WhacAMoleMachineBlock::new);

    private static final double CABINET_TOP = 0.63125;
    private static final VoxelShape BASE_SHAPE = Shapes.box(0.0, 0.0, 0.0375, 1.0, CABINET_TOP, 0.9625);
    private static final VoxelShape BACK_NORTH = Shapes.box(0.0375, CABINET_TOP, 0.7875, 0.9625, 1.4375, 0.95);
    private static final VoxelShape BACK_SOUTH = Shapes.box(0.0375, CABINET_TOP, 0.05, 0.9625, 1.4375, 0.2125);
    private static final VoxelShape BACK_EAST = Shapes.box(0.05, CABINET_TOP, 0.0375, 0.2125, 1.4375, 0.9625);
    private static final VoxelShape BACK_WEST = Shapes.box(0.7875, CABINET_TOP, 0.0375, 0.95, 1.4375, 0.9625);

    private static final VoxelShape SHAPE_NORTH = Shapes.or(BASE_SHAPE, BACK_NORTH);
    private static final VoxelShape SHAPE_SOUTH = Shapes.or(BASE_SHAPE, BACK_SOUTH);
    private static final VoxelShape SHAPE_EAST = Shapes.or(BASE_SHAPE, BACK_EAST);
    private static final VoxelShape SHAPE_WEST = Shapes.or(BASE_SHAPE, BACK_WEST);

    public WhacAMoleMachineBlock(Properties settings) {
        super(settings);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        VoxelShape cabinet = getCollisionShape(state, world, pos, context);
        // Only a player's pick ray needs the animated outline. Mesh, light and physics
        // queries must not look up a block entity or wait for a chunk.
        if (world instanceof Level && ((Level) world).isClientSide() && context instanceof EntityCollisionContext
                && ((EntityCollisionContext) context).getEntity() instanceof Player && !context.isPlacement()) {
            BlockEntity entity = LoadedBlocks.entity((Level) world, pos);
            if (entity instanceof WhacAMoleMachineBlockEntity) {
                return ((WhacAMoleMachineBlockEntity) entity).pickShape(cabinet);
            }
        }
        return cabinet;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        Direction f = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        if (f == Direction.SOUTH) return SHAPE_SOUTH;
        if (f == Direction.EAST) return SHAPE_EAST;
        if (f == Direction.WEST) return SHAPE_WEST;
        return SHAPE_NORTH;
    }

    // Vanilla sends the first intersection to the server. Bound each target to its
    // own cell so that both the aim ring and the click resolve the same hole.
    static VoxelShape withTargets(VoxelShape shape, int yaw, WhacHoleState[] holes) {
        for (int i = 0; i < holes.length; i++) {
            WhacHoleState hole = holes[i];
            if (!hole.isOccupied()) continue;
            float ext = hole.heightFactor(0.5F);
            if (ext <= 0.02F) continue;
            float scale = hole.squashScaleY(0.5F);
            double top = WhacAMoleGeometry.bottom(hole, ext)
                    + (WhacAMoleGeometry.bodyHeight(ext) + (hole.helmetOn ? 0.072 : 0)) * scale;
            double fuse = hole.type == MoleType.BOMB ? 0.11 * scale : 0;
            if (top + fuse <= CABINET_TOP) continue;
            double[] p = WhacAMoleGeometry.localToWorldOffset(
                    WhacAMoleGeometry.holeLocalX(i), WhacAMoleGeometry.holeLocalZ(i), yaw);
            double r = WhacAMoleGeometry.BODY_RADIUS + (hole.helmetOn ? 0.015 : 0.01);
            if (top > CABINET_TOP) {
                shape = Shapes.or(shape, Shapes.box(p[0]-r, CABINET_TOP, p[1]-r, p[0]+r, top, p[1]+r));
            }
            if (fuse > 0) {
                shape = Shapes.or(shape, Shapes.box(p[0]-0.032, Math.max(CABINET_TOP, top), p[1]-0.032,
                        p[0]+0.032, top+fuse, p[1]+0.032));
            }
        }
        return shape;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WhacAMoleMachineBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world, BlockState state, BlockEntityType<T> type) {
        return world.isClientSide() ? null : createTickerHelper(type, WhacAMole.MACHINE_TYPE, WhacAMoleMachineBlockEntity::tickServer);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        if (world.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        BlockEntity be = LoadedBlocks.entity(world, pos);
        if (!(be instanceof WhacAMoleMachineBlockEntity) || !(player instanceof ServerPlayer)) {
            return InteractionResult.PASS;
        }
        WhacAMoleMachineBlockEntity machine = (WhacAMoleMachineBlockEntity) be;
        ServerPlayer sp = (ServerPlayer) player;

        if (sp.isShiftKeyDown()) {
            machine.cycleMode(sp);
            return InteractionResult.SUCCESS;
        }
        if (!machine.isRunning()) {
            machine.tryStartGame(sp);
            return InteractionResult.SUCCESS;
        }
        Vec3 hitPos = hit.getLocation();
        int yawDeg = facingToYawDegrees(state.getValue(BlockStateProperties.HORIZONTAL_FACING));
        double[] local = WhacAMoleGeometry.worldOffsetToLocal(
                hitPos.x - pos.getX(), hitPos.z - pos.getZ(), yawDeg);
        int hole = WhacAMoleGeometry.pickHoleFromLocal(local[0], local[1]);
        if (hole < 0) {
            hole = WhacAMoleGeometry.nearestHoleInDeck(local[0], local[1]);
        }
        machine.handlePlayerWhack(sp, hole, WhacAMoleServer.hasEnabledGoldenHammer(sp));
        sp.swing(InteractionHand.MAIN_HAND, true);
        return InteractionResult.SUCCESS;
    }


    public static int facingToYawDegrees(Direction facing) {
        if (facing == Direction.EAST) return 90;
        if (facing == Direction.SOUTH) return 180;
        if (facing == Direction.WEST) return 270;
        return 0;
    }
}
