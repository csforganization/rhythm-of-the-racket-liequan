package io.github.hiroaaaa.ballsports.xiangqi.world;

import net.minecraft.server.level.ServerLevel;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;

/**
 * 3x3 Xiangqi table outer-ring placeholder block delegating interactions and teardown
 * to the center XiangqiTableBlock.
 *
 * <p>The table facing lives on the part state so shape and light queries stay pure state
 * functions and never read the center block while a chunk is still loading.
 */
public class XiangqiTablePartBlock extends Block {

    public static final IntegerProperty DX = IntegerProperty.create("dx", 0, 2);
    public static final IntegerProperty DZ = IntegerProperty.create("dz", 0, 2);
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static final VoxelShape COMPACT_EMPTY_RIM = Block.box(0.0, 6.40, 0.0, 16.0, 8.32, 16.0);

    public XiangqiTablePartBlock(Properties settings) {
        super(settings);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(DX, 0).setValue(DZ, 0).setValue(FACING, Direction.SOUTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DX, DZ, FACING);
    }

    private static VoxelShape shapeForPart(BlockState state) {
        int ox = state.getValue(DX) - 1;
        int oz = state.getValue(DZ) - 1;
        Direction facing = state.hasProperty(FACING) ? state.getValue(FACING) : Direction.SOUTH;
        int seat = seatForOffset(ox + 1, oz + 1, facing);
        boolean ewTable = facing == Direction.EAST || facing == Direction.WEST;
        // Tabletop footprint: W=1.32 x D=1.40 x H=0.52 (strictly below board surface 0.535)
        double rx = ewTable ? (XiangqiVfx.TABLE_DEPTH * 0.5D) : (XiangqiVfx.TABLE_WIDTH * 0.5D);
        double rz = ewTable ? (XiangqiVfx.TABLE_WIDTH * 0.5D) : (XiangqiVfx.TABLE_DEPTH * 0.5D);
        double minX = Math.max(0.0D, 0.5D - rx - ox);
        double maxX = Math.min(1.0D, 0.5D + rx - ox);
        double minZ = Math.max(0.0D, 0.5D - rz - oz);
        double maxZ = Math.min(1.0D, 0.5D + rz - oz);
        VoxelShape shape = Shapes.empty();
        if (maxX > minX + 1.0E-4D && maxZ > minZ + 1.0E-4D) {
            shape = Shapes.box(minX, 0.40D, minZ, maxX, XiangqiVfx.TABLE_HEIGHT, maxZ);
        }
        if (seat >= 0) {
            Direction sideDir = seat == 0 ? facing.getOpposite() : facing;
            double cx = 0.5D + sideDir.getStepX() * XiangqiSeatEntity.SEAT_RADIUS - ox;
            double cz = 0.5D + sideDir.getStepZ() * XiangqiSeatEntity.SEAT_RADIUS - oz;
            double hw = ewTable ? 0.19D : 0.24D;
            double hd = ewTable ? 0.24D : 0.19D;
            double sMinX = Math.max(0.0D, cx - hw);
            double sMaxX = Math.min(1.0D, cx + hw);
            double sMinZ = Math.max(0.0D, cz - hd);
            double sMaxZ = Math.min(1.0D, cz + hd);
            if (sMaxX > sMinX + 1.0E-4D && sMaxZ > sMinZ + 1.0E-4D) {
                shape = Shapes.or(shape, Shapes.box(sMinX, 0.0D, sMinZ, sMaxX, 0.50D, sMaxZ));
            }
            double bx = cx + sideDir.getStepX() * 0.18D;
            double bz = cz + sideDir.getStepZ() * 0.18D;
            double bhw = ewTable ? 0.04D : 0.23D;
            double bhd = ewTable ? 0.23D : 0.04D;
            double bMinX = Math.max(0.0D, bx - bhw);
            double bMaxX = Math.min(1.0D, bx + bhw);
            double bMinZ = Math.max(0.0D, bz - bhd);
            double bMaxZ = Math.min(1.0D, bz + bhd);
            if (bMaxX > bMinX + 1.0E-4D && bMaxZ > bMinZ + 1.0E-4D) {
                shape = Shapes.or(shape, Shapes.box(bMinX, 0.50D, bMinZ, bMaxX, 0.92D, bMaxZ));
            }
        }
        return shape.isEmpty() ? COMPACT_EMPTY_RIM : shape;
    }

    public static int seatForOffset(int dx, int dz, Direction facing) {
        int ox = dx - 1;
        int oz = dz - 1;
        Direction dir = facing == null ? Direction.SOUTH : facing;
        Direction redSide = dir.getOpposite();
        if (ox == redSide.getStepX() && oz == redSide.getStepZ()) {
            return 0;
        }
        if (ox == dir.getStepX() && oz == dir.getStepZ()) {
            return 1;
        }
        return -1;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return shapeForPart(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return shapeForPart(state);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    public static BlockPos centerPosOf(BlockPos partPos, BlockState state) {
        int offsetX = state.getValue(DX) - 1;
        int offsetZ = state.getValue(DZ) - 1;
        return partPos.offset(-offsetX, 0, -offsetZ);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader world, BlockPos pos, BlockState state, boolean includeData) {
        return ModBlocks.XIANGQI_TABLE_ITEM != null
                ? new ItemStack(ModBlocks.XIANGQI_TABLE_ITEM)
                : ItemStack.EMPTY;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos center = centerPosOf(pos, state);
        Direction facing = Direction.SOUTH;
        if (!world.hasChunkAt(center)) return InteractionResult.PASS;
        BlockState centerState = world.getBlockState(center);
        if (centerState.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            facing = centerState.getValue(BlockStateProperties.HORIZONTAL_FACING);
        }
        int clickedSeat = seatForOffset(state.getValue(DX), state.getValue(DZ), facing);
        return XiangqiTableBlock.handleInteraction(world, center, player, hit.getLocation(), clickedSeat);
    }

    @Override
    public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        if (!world.isClientSide() && !XiangqiTableBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            boolean drop = player != null && !player.isCreative();
            XiangqiTableBlock.clearEntireTableFromPart(world, center, pos, drop);
        }
        return super.playerWillDestroy(world, pos, state, player);
    }

    @Override
    public void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean moved) {
        BlockState newState = world.getBlockState(pos);
        if (!state.is(newState.getBlock()) && !world.isClientSide() && !XiangqiTableBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            XiangqiTableBlock.clearEntireTableFromPart(world, center, pos, true);
        }
        super.affectNeighborsAfterRemoval(state, world, pos, moved);
    }
}
