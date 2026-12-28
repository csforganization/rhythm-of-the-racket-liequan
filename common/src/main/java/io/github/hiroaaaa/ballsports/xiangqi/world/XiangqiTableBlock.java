package io.github.hiroaaaa.ballsports.xiangqi.world;

import net.minecraft.server.level.ServerLevel;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

/**
 * 3x3 multi-block Chinese Chess table center block with walnut wood pedestal,
 * embedded yellow wooden board, and two opposing rideable seats.
 */
public class XiangqiTableBlock extends BaseEntityBlock {

    public static final MapCodec<XiangqiTableBlock> CODEC = simpleCodec(XiangqiTableBlock::new);
    public static final VoxelShape TABLE_SHAPE = Shapes.or(
            Block.box(3.0, 0.0, 3.0, 13.0, 6.40, 13.0),
            Block.box(0.0, 6.40, 0.0, 16.0, 8.32, 16.0)
    );
    private static final ThreadLocal<Boolean> CLEARING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public XiangqiTableBlock(Properties settings) {
        super(settings);
        this.registerDefaultState(this.stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return TABLE_SHAPE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return TABLE_SHAPE;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level world = ctx.getLevel();
        BlockPos center = ctx.getClickedPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos p = center.offset(dx, 0, dz);
                if (!world.hasChunkAt(p)) return null;
                if (!world.isInWorldBounds(p) || !world.getWorldBorder().isWithinBounds(p) || !world.getBlockState(p).canBeReplaced()) {
                    return null;
                }
            }
        }
        return this.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, ctx.getHorizontalDirection());
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
        super.setPlacedBy(world, pos, state, placer, itemStack);
        if (!world.isClientSide()) {
            placeParts(world, pos);
        }
    }

    public static void placeParts(Level world, BlockPos pos) {
        Block partBlock = ModBlocks.XIANGQI_TABLE_PART;
        if (partBlock == null) {
            return;
        }
        if (!world.hasChunkAt(pos)) return;
        BlockState centerState = world.getBlockState(pos);
        Direction facing = centerState.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? centerState.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.SOUTH;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos p = pos.offset(dx, 0, dz);
                if (!world.hasChunkAt(p) || !world.getBlockState(p).canBeReplaced()) {
                    continue;
                }
                BlockState partState = partBlock.defaultBlockState()
                        .setValue(XiangqiTablePartBlock.DX, dx + 1)
                        .setValue(XiangqiTablePartBlock.DZ, dz + 1)
                        .setValue(XiangqiTablePartBlock.FACING, facing);
                world.setBlock(p, partState, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    /**
     * Re-stamps the table facing onto every footprint part, repairing saves written before the
     * part state carried FACING (default SOUTH). Runs on the main thread.
     */
    public static void syncPartFacings(Level world, BlockPos pos, BlockState centerState) {
        if (centerState == null || !(centerState.getBlock() instanceof XiangqiTableBlock)) {
            return;
        }
        Direction facing = centerState.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? centerState.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.SOUTH;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos p = pos.offset(dx, 0, dz);
                if (!world.hasChunkAt(p)) {
                    continue;
                }
                BlockState part = world.getBlockState(p);
                if (!(part.getBlock() instanceof XiangqiTablePartBlock)) {
                    continue;
                }
                if (part.getValue(XiangqiTablePartBlock.FACING) == facing) {
                    continue;
                }
                world.setBlock(p, part.setValue(XiangqiTablePartBlock.FACING, facing), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        return handleInteraction(world, pos, player, hit.getLocation(), -1);
    }

    public static InteractionResult handleInteraction(Level world, BlockPos centerPos, Player player, Vec3 hitPos) {
        return handleInteraction(world, centerPos, player, hitPos, -1);
    }

    public static InteractionResult handleInteraction(Level world,
                                               BlockPos centerPos,
                                               Player player,
                                               Vec3 hitPos,
                                               int clickedSeat) {
        if (world == null || player == null) {
            return InteractionResult.PASS;
        }
        BlockEntity be = world.hasChunkAt(centerPos) ? world.getBlockEntity(centerPos) : null;
        if (!(be instanceof XiangqiTableBlockEntity)) {
            return InteractionResult.PASS;
        }
        XiangqiTableBlockEntity table = (XiangqiTableBlockEntity) be;
        if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty()) {
            if (world.isClientSide() && XiangqiTableBlockEntity.openSettings != null) {
                XiangqiTableBlockEntity.openSettings.accept(table);
            }
            return InteractionResult.SUCCESS;
        }
        if (table.seatOf(player.getUUID()) < 0 && table.allMaids()) {
            if (world.isClientSide() && XiangqiTableBlockEntity.openGame != null) {
                XiangqiTableBlockEntity.openGame.accept(table);
            }
            return InteractionResult.SUCCESS;
        }
        if (!world.isClientSide() && player instanceof ServerPlayer) {
            table.join((ServerPlayer) player, hitPos, clickedSeat);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean moved) {
        clearSurroundingParts(world, pos);
        super.affectNeighborsAfterRemoval(state, world, pos, moved);
    }

    static boolean isClearing() {
        return Boolean.TRUE.equals(CLEARING.get());
    }

    static void clearEntireTableFromPart(Level world, BlockPos centerPos, BlockPos brokenPartPos, boolean dropItem) {
        if (world.isClientSide() || isClearing() || !world.hasChunkAt(centerPos) || !world.getBlockState(centerPos).is(ModBlocks.XIANGQI_TABLE)) {
            return;
        }
        CLEARING.set(Boolean.TRUE);
        try {
            if (!world.setBlock(centerPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS)) {
                return;
            }
            if (dropItem && ModBlocks.XIANGQI_TABLE_ITEM != null) {
                Block.popResource(world, centerPos, new ItemStack(ModBlocks.XIANGQI_TABLE_ITEM));
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = centerPos.offset(dx, 0, dz);
                    if (!world.hasChunkAt(p)) continue;
                    if (p.equals(brokenPartPos)) {
                        continue;
                    }
                    BlockState st = world.getBlockState(p);
                    if (st.is(ModBlocks.XIANGQI_TABLE_PART)
                            && XiangqiTablePartBlock.centerPosOf(p, st).equals(centerPos)) {
                        world.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                    }
                }
            }
        } finally {
            CLEARING.set(Boolean.FALSE);
        }
    }

    private static void clearSurroundingParts(Level world, BlockPos centerPos) {
        if (world.isClientSide() || isClearing()) {
            return;
        }
        CLEARING.set(Boolean.TRUE);
        try {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockPos p = centerPos.offset(dx, 0, dz);
                    if (!world.hasChunkAt(p)) continue;
                    BlockState part = world.getBlockState(p);
                    if (part.is(ModBlocks.XIANGQI_TABLE_PART)
                            && XiangqiTablePartBlock.centerPosOf(p, part).equals(centerPos)) {
                        world.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                    }
                }
            }
        } finally {
            CLEARING.set(Boolean.FALSE);
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new XiangqiTableBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world, BlockState state, BlockEntityType<T> type) {
        if (world.isClientSide()) {
            return null;
        }
        return createTickerHelper(type, ModBlocks.XIANGQI_TABLE_BLOCK_ENTITY, XiangqiTableBlockEntity::serverTick);
    }
}
