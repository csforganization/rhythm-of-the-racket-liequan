package io.github.hiroaaaa.ballsports.card;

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
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

public class CardTableBlock extends BaseEntityBlock {

    public static final MapCodec<CardTableBlock> CODEC = simpleCodec(CardTableBlock::new);
    private static final ThreadLocal<Boolean> CLEARING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    /** Seat layout mirrored onto the block state so shape queries never read the block entity. */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<CardLayout> LAYOUT = EnumProperty.create("layout", CardLayout.class);
    public static final IntegerProperty SEATS = IntegerProperty.create("seats", 2, 8);

    public CardTableBlock(Properties settings) {
        super(settings);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(LAYOUT, CardLayout.SQUARE)
                .setValue(SEATS, 4));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LAYOUT, SEATS);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return CardShapes.forState(state, 0, 0);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return CardShapes.forState(state, 0, 0);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level world = ctx.getLevel();
        BlockPos center = ctx.getClickedPos();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockPos p = center.offset(dx, 0, dz);
                if (!world.hasChunkAt(p)) return null;
                if (!world.isInWorldBounds(p) || !world.getWorldBorder().isWithinBounds(p) || !world.getBlockState(p).isAir()) {
                    return null;
                }
            }
        }
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
        super.setPlacedBy(world, pos, state, placer, itemStack);
        if (world.isClientSide()) {
            return;
        }
        placeParts(world, pos);
    }

    static void placeParts(Level world, BlockPos pos) {
        if (!world.hasChunkAt(pos)) return;
        BlockState center = world.getBlockState(pos);
        if (!(center.getBlock() instanceof CardTableBlock)) {
            return;
        }
        applyParts(world, pos, center.getValue(FACING), center.getValue(LAYOUT), center.getValue(SEATS));
    }

    /**
     * Mirrors the live seat layout onto the center state and every footprint part. Shape queries
     * are pure state lookups, so legacy saves (whose parts carry the default layout) are repaired
     * here on the main thread instead of being probed from chunk workers.
     */
    static void syncShapeState(Level world, BlockPos pos, CardTableBlockEntity table) {
        if (!world.hasChunkAt(pos)) return;
        BlockState center = world.getBlockState(pos);
        if (!(center.getBlock() instanceof CardTableBlock)) {
            return;
        }
        CardLayout layout = table.rules.layout();
        int seats = table.rules.seats();
        BlockState synced = center.setValue(LAYOUT, layout).setValue(SEATS, seats);
        if (synced != center) {
            world.setBlock(pos, synced, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        applyParts(world, pos, center.getValue(FACING), layout, seats);
    }

    private static void applyParts(Level world, BlockPos pos, Direction front, CardLayout layout, int seats) {
        Block partBlock = ModBlocks.CARD_TABLE_PART;
        if (partBlock == null) {
            return;
        }
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos p = pos.offset(dx, 0, dz);
                if (!world.hasChunkAt(p)) continue;
                BlockState existing = world.getBlockState(p);
                if (existing.is(partBlock)) {
                    if (!CardTablePartBlock.centerPosOf(p, existing).equals(pos)) continue;
                    BlockState repaired = existing
                        .setValue(CardTablePartBlock.FACING, front)
                        .setValue(CardTablePartBlock.LAYOUT, layout)
                        .setValue(CardTablePartBlock.SEATS, seats);
                    if (repaired != existing) world.setBlock(p, repaired, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    continue;
                }
                if (!existing.isAir()) continue;
                BlockState partState = partBlock.defaultBlockState()
                    .setValue(CardTablePartBlock.DX, dx == -2 ? 4 : dx + 1)
                    .setValue(CardTablePartBlock.DZ, dz == -2 ? 4 : dz + 1)
                    .setValue(CardTablePartBlock.FACING, front)
                    .setValue(CardTablePartBlock.LAYOUT, layout)
                    .setValue(CardTablePartBlock.SEATS, seats);
                world.setBlock(p, partState, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        return interact(world, pos, player,hit);
    }

    static InteractionResult interact(Level world, BlockPos pos, Player player,BlockHitResult hit) {
        if (!player.isShiftKeyDown()) {
            BlockEntity be=LoadedBlocks.entity(world, pos);
            if (be instanceof CardTableBlockEntity) {
                CardTableBlockEntity table=(CardTableBlockEntity)be;
                boolean seated=table.seat(player.getUUID())>=0;
                if (table.board()) {
                    if (world.isClientSide() && CardTableBlockEntity.openSettings!=null)
                        CardTableBlockEntity.openSettings.accept(table);
                    return InteractionResult.SUCCESS;
                }
                boolean settings=!seated && !table.playing() && table.isFullAllMaids();
                if (world.isClientSide()) {
                    if (settings) {
                        if (CardTableBlockEntity.openSettings!=null) CardTableBlockEntity.openSettings.accept(table);
                    } else if (CardTableBlockEntity.openGame!=null) {
                        CardTableBlockEntity.openGame.accept(table);
                    }
                } else if (player instanceof net.minecraft.server.level.ServerPlayer) {
                    if (seated || !table.playing() && !settings) {
                        table.join((net.minecraft.server.level.ServerPlayer)player,hit.getLocation());
                    }
                }
            }
            return InteractionResult.SUCCESS;
        }
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (world.isClientSide() && CardTableBlockEntity.openSettings != null) {
            BlockEntity be = LoadedBlocks.entity(world, pos);
            if (be instanceof CardTableBlockEntity) CardTableBlockEntity.openSettings.accept((CardTableBlockEntity) be);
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
        if (world.isClientSide() || isClearing() || !world.hasChunkAt(centerPos) || !(world.getBlockState(centerPos).getBlock() instanceof CardTableBlock)) {
            return;
        }
        CLEARING.set(Boolean.TRUE);
        try {
            // The part's replacement callback follows onBreak, even for creative players.
            Block anchor=world.getBlockState(centerPos).getBlock();
            if (!world.setBlock(centerPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS)) {
                return;
            }
            if (dropItem && ModBlocks.CARD_TABLE_ITEM != null) {
                Block.popResource(world, centerPos, new ItemStack(anchor));
            }
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos p = centerPos.offset(dx, 0, dz);
                    if (!world.hasChunkAt(p)) continue;
                    if (p.equals(brokenPartPos)) {
                        continue;
                    }
                    BlockState st = world.getBlockState(p);
                    if (st.getBlock() instanceof CardTablePartBlock && CardTablePartBlock.centerPosOf(p, st).equals(centerPos)) {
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
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockPos p = centerPos.offset(dx, 0, dz);
                    if (!world.hasChunkAt(p)) continue;
                    BlockState part = world.getBlockState(p);
                    if (part.getBlock() instanceof CardTablePartBlock && CardTablePartBlock.centerPosOf(p, part).equals(centerPos)) {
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
        return new CardTableBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world, BlockState state, BlockEntityType<T> type) {
        if (world.isClientSide()) {
            return null;
        }
        return createTickerHelper(type, ModBlocks.CARD_TABLE_BLOCK_ENTITY, CardTableBlockEntity::serverTick);
    }
}
