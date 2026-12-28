package io.github.hiroaaaa.ballsports.mahjong.world;

import net.minecraft.server.level.ServerLevel;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.util.TableSeatPicker;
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
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

/**
 * 3x3 多方块麻将桌中心主块：
 * - 碰撞箱高度 14px (0.875 格)；
 * - 放置时校验周围 3x3 区域并自动铺设 8 个占位块；
 * - 任意一块破坏时联动拆除整桌，仅掉落 1 个麻将桌物品；
 * - 负责持有 MahjongTableBlockEntity 与驱动服务端 Tick。
 */
public class MahjongTableBlock extends BaseEntityBlock {

    public static final MapCodec<MahjongTableBlock> CODEC = simpleCodec(MahjongTableBlock::new);
    public static final VoxelShape TABLE_SHAPE = Shapes.or(
        Block.box(2.0, 0.0, 2.0, 14.0, 11.12, 14.0),
        Block.box(0.0, 11.12, 0.0, 16.0, 15.60, 16.0)
    );
    private static final ThreadLocal<Boolean> CLEARING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public MahjongTableBlock(Properties settings) {
        super(settings);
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
                if (!world.isInWorldBounds(p) || !world.getBlockState(p).canBeReplaced()) {
                    return null;
                }
            }
        }
        return this.defaultBlockState();
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
        super.setPlacedBy(world, pos, state, placer, itemStack);
        if (world.isClientSide()) {
            return;
        }
        Block partBlock = ModBlocks.MAHJONG_TABLE_PART;
        if (partBlock == null) {
            return;
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos p = pos.offset(dx, 0, dz);
                if (!world.hasChunkAt(p)) continue;
                BlockState partState = partBlock.defaultBlockState()
                    .setValue(MahjongTablePartBlock.DX, dx + 1)
                    .setValue(MahjongTablePartBlock.DZ, dz + 1);
                world.setBlock(p, partState, Block.UPDATE_ALL);
            }
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        return handleInteraction(world, pos, player, hit.getLocation(), true, -1);
    }

    public static InteractionResult handleInteraction(Level world,
                                               BlockPos centerPos,
                                               Player player,
                                               Vec3 hitPos,
                                               boolean clickedCenter) {
        return handleInteraction(world, centerPos, player, hitPos, clickedCenter, -1);
    }

    public static InteractionResult handleInteraction(Level world,
                                               BlockPos centerPos,
                                               Player player,
                                               Vec3 hitPos,
                                               boolean clickedCenter,
                                               int clickedSeat) {
        if (world.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer)) {
            return InteractionResult.PASS;
        }
        ServerPlayer serverPlayer = (ServerPlayer) player;
        BlockEntity be = world.hasChunkAt(centerPos) ? world.getBlockEntity(centerPos) : null;
        if (!(be instanceof MahjongTableBlockEntity)) {
            return InteractionResult.PASS;
        }
        MahjongTableBlockEntity table = (MahjongTableBlockEntity) be;
        if (player.isShiftKeyDown()) {
            // Shift + 右键：打开轻量规则/座位配置面板
            table.openControlScreen(serverPlayer);
            return InteractionResult.SUCCESS;
        }
        int existingSeat = table.findSeatOf(player.getUUID());
        if (clickedCenter) {
            // 右键桌面中央 / 骰盅按键：绝不自动将未入座玩家坐上沙发；下注窗口期内可重开下注界面，其余按开局/下一局流转
            if (table.isWageringWindowActive() && existingSeat >= 0 && table.needsWagerConfirmation(existingSeat)) {
                table.openWageringScreenForPlayer(serverPlayer);
            } else if (table.getGame().getPhase() == io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase.INIT) {
                if (table.guardStart(serverPlayer)) {
                    table.triggerDiceStart(existingSeat >= 0 ? existingSeat : 0);
                }
            } else if (table.getGame().isRoundOver()) {
                if (table.guardStart(serverPlayer)) {
                    if (table.getRuleSettings().isWageringEnabled() && !table.isWageringMatchActive()) {
                        table.triggerDiceStart(existingSeat >= 0 ? existingSeat : 0);
                    } else {
                        table.triggerNextRoundWithAnim(existingSeat >= 0 ? existingSeat : 0);
                    }
                }
            } else if (existingSeat < 0 && table.isAllFourMaids()) {
                table.openControlScreen(serverPlayer);
            }
            return InteractionResult.SUCCESS;
        }
        if (existingSeat < 0 && table.isAllFourMaids()) {
            table.openControlScreen(serverPlayer);
            return InteractionResult.SUCCESS;
        }
        if (clickedSeat >= 0 && clickedSeat < 4) {
            if (existingSeat < 0) {
                boolean[] occupied = new boolean[4];
                for (int s = 0; s < 4; s++) {
                    occupied[s] = table.isSeatOccupied(s);
                }
                TableSeatPicker.Result pick = TableSeatPicker.pickExplicitSeat(clickedSeat, occupied);
                if (pick.status != TableSeatPicker.Status.SIT || table.trySeatAtSpecificSeat(serverPlayer, pick.seatIndex) < 0) {
                    String msgKey = pick.status == TableSeatPicker.Status.FULL
                        ? "message.ballsports.mahjong.table_full"
                        : "message.ballsports.mahjong.seat_occupied";
                    serverPlayer.sendOverlayMessage(
                        net.minecraft.network.chat.Component.translatable(msgKey)
                            .withStyle(net.minecraft.ChatFormatting.RED));
                }
                return InteractionResult.SUCCESS;
            }
            if (existingSeat != clickedSeat && table.isSeatOccupied(clickedSeat)) {
                serverPlayer.sendOverlayMessage(
                    net.minecraft.network.chat.Component.translatable("message.ballsports.mahjong.seat_occupied")
                        .withStyle(net.minecraft.ChatFormatting.RED));
            }
            return InteractionResult.SUCCESS;
        }
        if (existingSeat < 0 && hitPos != null) {
            double[] sx = new double[4];
            double[] sz = new double[4];
            boolean[] occupied = new boolean[4];
            for (int s = 0; s < 4; s++) {
                Vec3 sp = MahjongSeatEntity.seatWorldPos(centerPos, s);
                sx[s] = sp.x;
                sz[s] = sp.z;
                occupied[s] = table.isSeatOccupied(s);
            }
            TableSeatPicker.Result pick = TableSeatPicker.pickByHitPosition(
                hitPos.x, hitPos.z,
                centerPos.getX() + 0.5D, centerPos.getZ() + 0.5D,
                player.getX(), player.getZ(),
                sx, sz, occupied, 0.30D);
            if (pick.status == TableSeatPicker.Status.SIT) {
                table.trySeatAtSpecificSeat(serverPlayer, pick.seatIndex);
            } else {
                String msgKey = pick.status == TableSeatPicker.Status.FULL
                    ? "message.ballsports.mahjong.table_full"
                    : "message.ballsports.mahjong.seat_occupied";
                serverPlayer.sendOverlayMessage(
                    net.minecraft.network.chat.Component.translatable(msgKey)
                        .withStyle(net.minecraft.ChatFormatting.RED));
            }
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
        if (world.isClientSide() || isClearing() || !world.hasChunkAt(centerPos) || !world.getBlockState(centerPos).is(ModBlocks.MAHJONG_TABLE)) {
            return;
        }
        CLEARING.set(Boolean.TRUE);
        try {
            // The part's replacement callback follows onBreak, even for creative players.
            if (!world.setBlock(centerPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS)) {
                return;
            }
            if (dropItem && ModBlocks.MAHJONG_TABLE_ITEM != null) {
                Block.popResource(world, centerPos, new ItemStack(ModBlocks.MAHJONG_TABLE_ITEM));
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = centerPos.offset(dx, 0, dz);
                    if (!world.hasChunkAt(p)) continue;
                    if (p.equals(brokenPartPos)) {
                        continue;
                    }
                    BlockState st = world.getBlockState(p);
                    if (st.is(ModBlocks.MAHJONG_TABLE_PART) && MahjongTablePartBlock.centerPosOf(p, st).equals(centerPos)) {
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
                    if (world.getBlockState(p).is(ModBlocks.MAHJONG_TABLE_PART)) {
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
        return new MahjongTableBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world, BlockState state, BlockEntityType<T> type) {
        if (world.isClientSide()) {
            return null;
        }
        return createTickerHelper(type, ModBlocks.MAHJONG_TABLE_BLOCK_ENTITY, MahjongTableBlockEntity::serverTick);
    }
}
