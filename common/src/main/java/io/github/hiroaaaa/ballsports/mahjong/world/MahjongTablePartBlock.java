package io.github.hiroaaaa.ballsports.mahjong.world;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;

/**
 * 3x3 麻将桌外围 8 格占位方块：
 * 按方位构建紧贴机台边缘与四向实体麻将椅的真实轮廓碰撞箱，并统一委托中心主块处理交互。
 */
public class MahjongTablePartBlock extends Block {

    public static final IntegerProperty DX = IntegerProperty.create("dx", 0, 2);
    public static final IntegerProperty DZ = IntegerProperty.create("dz", 0, 2);

    private static final VoxelShape[][] SHAPES_BY_OFFSET = new VoxelShape[3][3];

    static {
        // 南侧豪华大沙发 (dx=1, dz=2)：桌面过梁 [0..7.68]，坐垫 Y [0..10.64]，左右扶手 Y [10.64..13.20] 留出 [2.75..13.25] 落座空隙，靠背 [17.8..21.6]
        SHAPES_BY_OFFSET[1][2] = Shapes.or(
            Block.box(0.0, 13.44, 0.0, 16.0, 15.60, 7.68),
            Block.box(0.0, 11.12, 0.0, 16.0, 13.44, 5.12),
            Block.box(0.0, 0.0, 7.8, 16.0, 10.64, 21.4),
            Block.box(0.0, 10.64, 8.3, 2.75, 13.20, 21.4),
            Block.box(13.25, 10.64, 8.3, 16.0, 13.20, 21.4),
            Block.box(0.0, 10.64, 17.8, 16.0, 23.76, 21.6)
        );
        // 东侧豪华大沙发 (dx=2, dz=1)
        SHAPES_BY_OFFSET[2][1] = Shapes.or(
            Block.box(0.0, 13.44, 0.0, 7.68, 15.60, 16.0),
            Block.box(0.0, 11.12, 0.0, 5.12, 13.44, 16.0),
            Block.box(7.8, 0.0, 0.0, 21.4, 10.64, 16.0),
            Block.box(8.3, 10.64, 0.0, 21.4, 13.20, 2.75),
            Block.box(8.3, 10.64, 13.25, 21.4, 13.20, 16.0),
            Block.box(17.8, 10.64, 0.0, 21.6, 23.76, 16.0)
        );
        // 北侧豪华大沙发 (dx=1, dz=0)
        SHAPES_BY_OFFSET[1][0] = Shapes.or(
            Block.box(0.0, 13.44, 8.32, 16.0, 15.60, 16.0),
            Block.box(0.0, 11.12, 10.88, 16.0, 13.44, 16.0),
            Block.box(0.0, 0.0, -5.4, 16.0, 10.64, 8.2),
            Block.box(0.0, 10.64, -5.4, 2.75, 13.20, 7.7),
            Block.box(13.25, 10.64, -5.4, 16.0, 13.20, 7.7),
            Block.box(0.0, 10.64, -5.6, 16.0, 23.76, -1.8)
        );
        // 西侧豪华大沙发 (dx=0, dz=1)
        SHAPES_BY_OFFSET[0][1] = Shapes.or(
            Block.box(8.32, 13.44, 0.0, 16.0, 15.60, 16.0),
            Block.box(10.88, 11.12, 0.0, 16.0, 13.44, 16.0),
            Block.box(-5.4, 0.0, 0.0, 8.2, 10.64, 16.0),
            Block.box(-5.4, 10.64, 0.0, 7.7, 13.20, 2.75),
            Block.box(-5.4, 10.64, 13.25, 7.7, 13.20, 16.0),
            Block.box(-5.6, 10.64, 0.0, -1.8, 23.76, 16.0)
        );
        // 四角仅保留桌面外框与机箱护角
        SHAPES_BY_OFFSET[2][2] = Shapes.or(
            Block.box(0.0, 13.44, 0.0, 7.68, 15.60, 7.68),
            Block.box(0.0, 11.12, 0.0, 5.12, 13.44, 5.12)
        );
        SHAPES_BY_OFFSET[0][2] = Shapes.or(
            Block.box(8.32, 13.44, 0.0, 16.0, 15.60, 7.68),
            Block.box(10.88, 11.12, 0.0, 16.0, 13.44, 5.12)
        );
        SHAPES_BY_OFFSET[2][0] = Shapes.or(
            Block.box(0.0, 13.44, 8.32, 7.68, 15.60, 16.0),
            Block.box(0.0, 11.12, 10.88, 5.12, 13.44, 16.0)
        );
        SHAPES_BY_OFFSET[0][0] = Shapes.or(
            Block.box(8.32, 13.44, 8.32, 16.0, 15.60, 16.0),
            Block.box(10.88, 11.12, 10.88, 16.0, 13.44, 16.0)
        );
        SHAPES_BY_OFFSET[1][1] = MahjongTableBlock.TABLE_SHAPE;
    }

    public MahjongTablePartBlock(Properties settings) {
        super(settings);
        this.registerDefaultState(this.stateDefinition.any().setValue(DX, 0).setValue(DZ, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DX, DZ);
    }

    private static VoxelShape shapeForState(BlockState state) {
        int dx = state.getValue(DX);
        int dz = state.getValue(DZ);
        if (dx >= 0 && dx <= 2 && dz >= 0 && dz <= 2) {
            VoxelShape s = SHAPES_BY_OFFSET[dx][dz];
            if (s != null) {
                return s;
            }
        }
        return MahjongTableBlock.TABLE_SHAPE;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return shapeForState(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return shapeForState(state);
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
        return io.github.hiroaaaa.ballsports.core.registry.ModBlocks.MAHJONG_TABLE_ITEM != null
            ? new ItemStack(io.github.hiroaaaa.ballsports.core.registry.ModBlocks.MAHJONG_TABLE_ITEM)
            : ItemStack.EMPTY;
    }

    public static int seatForOffset(int dx, int dz) {
        if (dx == 1 && dz == 2) {
            return 0;
        }
        if (dx == 2 && dz == 1) {
            return 1;
        }
        if (dx == 1 && dz == 0) {
            return 2;
        }
        if (dx == 0 && dz == 1) {
            return 3;
        }
        return -1;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos center = centerPosOf(pos, state);
        int clickedSeat = seatForOffset(state.getValue(DX), state.getValue(DZ));
        return MahjongTableBlock.handleInteraction(world, center, player, hit.getLocation(), false, clickedSeat);
    }

    @Override
    public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        if (!world.isClientSide() && !MahjongTableBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            boolean drop = player != null && !player.isCreative();
            MahjongTableBlock.clearEntireTableFromPart(world, center, pos, drop);
        }
        return super.playerWillDestroy(world, pos, state, player);
    }

    @Override
    public void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean moved) {
        BlockState newState = world.getBlockState(pos);
        if (!state.is(newState.getBlock()) && !world.isClientSide() && !MahjongTableBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            MahjongTableBlock.clearEntireTableFromPart(world, center, pos, true);
        }
        super.affectNeighborsAfterRemoval(state, world, pos, moved);
    }
}
