package io.github.hiroaaaa.ballsports.sport.billiards.block;

import net.minecraft.server.level.ServerLevel;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.ChatFormatting;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

/**
 * 5x3 multi-block Chinese 8-Ball table center block:
 * validates and places 14 surrounding placeholder blocks on placement,
 * tears down the entire footprint cleanly on break, and hosts BilliardsTableBlockEntity.
 */
public class BilliardsTableBlock extends BaseEntityBlock {

	public static final MapCodec<BilliardsTableBlock> CODEC = simpleCodec(BilliardsTableBlock::new);
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	private static final ThreadLocal<Boolean> CLEARING = ThreadLocal.withInitial(() -> Boolean.FALSE);

	public BilliardsTableBlock(Properties settings) {
		super(settings);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.EAST));
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	public static int halfSpanX(Direction facing) {
		return facing.getAxis() == Direction.Axis.X ? 2 : 1;
	}

	public static int halfSpanZ(Direction facing) {
		return facing.getAxis() == Direction.Axis.Z ? 2 : 1;
	}

	protected int getHalfSpanX(Direction facing) {
		return halfSpanX(facing);
	}

	protected int getHalfSpanZ(Direction facing) {
		return halfSpanZ(facing);
	}

	protected int getPartOffsetBase() {
		return 2;
	}

	protected Block getPartBlock() {
		return ModBlocks.BILLIARDS_TABLE_PART;
	}

	protected Item getTableItem() {
		return ModBlocks.BILLIARDS_TABLE_ITEM;
	}

	protected BlockState createPartState(Direction facing, int dx, int dz) {
		Block partBlock = getPartBlock();
		if (partBlock == null) {
			return null;
		}
		int base = getPartOffsetBase();
		return partBlock.defaultBlockState()
				.setValue(BilliardsTablePartBlock.DX, dx + base)
				.setValue(BilliardsTablePartBlock.DZ, dz + base)
				.setValue(BilliardsTablePartBlock.FACING, facing);
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		return BilliardsTableShapes.get(this instanceof SnookerTableBlock, state.getValue(FACING), 0, 0);
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		return getShape(state, world, pos, context);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Level world = ctx.getLevel();
		BlockPos center = ctx.getClickedPos();
		Direction facing = ctx.getHorizontalDirection().getClockWise();
		int hx = getHalfSpanX(facing);
		int hz = getHalfSpanZ(facing);
		for (int dx = -hx; dx <= hx; dx++) {
			for (int dz = -hz; dz <= hz; dz++) {
				BlockPos p = center.offset(dx, 0, dz);
				if (!world.hasChunkAt(p)) return null;
				if (!world.isInWorldBounds(p) || !world.getBlockState(p).canBeReplaced()) {
					return null;
				}
			}
		}
		return this.defaultBlockState().setValue(FACING, facing);
	}

	@Override
	public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
		super.setPlacedBy(world, pos, state, placer, itemStack);
		if (!world.isClientSide()) {
			placeSurroundingParts(world, pos, state);
		}
	}

	public static void placeSurroundingParts(Level world, BlockPos centerPos, BlockState centerState) {
		if (centerState == null || !(centerState.getBlock() instanceof BilliardsTableBlock)) {
			return;
		}
		BilliardsTableBlock tableBlock = (BilliardsTableBlock) centerState.getBlock();
		if (tableBlock.getPartBlock() == null) {
			return;
		}
		Direction facing = centerState.hasProperty(FACING) ? centerState.getValue(FACING) : Direction.EAST;
		int hx = tableBlock.getHalfSpanX(facing);
		int hz = tableBlock.getHalfSpanZ(facing);
		for (int dx = -hx; dx <= hx; dx++) {
			for (int dz = -hz; dz <= hz; dz++) {
				if (dx == 0 && dz == 0) {
					continue;
				}
				BlockPos p = centerPos.offset(dx, 0, dz);
				BlockState partState = tableBlock.createPartState(facing, dx, dz);
				if (partState != null) {
					StructureBuilderHelper.setBlockIfBreakable(world, p, partState, Block.UPDATE_ALL);
				}
			}
		}
	}

	/**
	 * Re-stamps the table facing onto every footprint part. Part shapes are pure state lookups,
	 * so parts saved before FACING existed (default EAST) are corrected here on the main thread.
	 */
	public static void syncPartFacings(Level world, BlockPos centerPos, BlockState centerState) {
		if (centerState == null || !(centerState.getBlock() instanceof BilliardsTableBlock)) {
			return;
		}
		BilliardsTableBlock tableBlock = (BilliardsTableBlock) centerState.getBlock();
		Direction facing = centerState.hasProperty(FACING) ? centerState.getValue(FACING) : Direction.EAST;
		int hx = tableBlock.getHalfSpanX(facing);
		int hz = tableBlock.getHalfSpanZ(facing);
		for (int dx = -hx; dx <= hx; dx++) {
			for (int dz = -hz; dz <= hz; dz++) {
				if (dx == 0 && dz == 0) {
					continue;
				}
				BlockPos p = centerPos.offset(dx, 0, dz);
				BlockState part = LoadedBlocks.stateIfLoaded(world, p);
				if (part == null) continue;
				BlockState synced = withPartFacing(part, facing);
				if (synced != part) {
					world.setBlock(p, synced, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			}
		}
	}

	private static BlockState withPartFacing(BlockState part, Direction facing) {
		if (part.getBlock() instanceof BilliardsTablePartBlock) {
			return part.getValue(BilliardsTablePartBlock.FACING) == facing
					? part
					: part.setValue(BilliardsTablePartBlock.FACING, facing);
		}
		if (part.getBlock() instanceof SnookerTablePartBlock) {
			return part.getValue(SnookerTablePartBlock.FACING) == facing
					? part
					: part.setValue(SnookerTablePartBlock.FACING, facing);
		}
		return part;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
		return handleInteraction(world, pos, player);
	}

	public static InteractionResult handleInteraction(Level world, BlockPos centerPos, Player player) {
		if (player == null) {
			return InteractionResult.PASS;
		}
		ItemStack held = player.getMainHandItem();
		if (player.isShiftKeyDown()) {
			if (world.isClientSide()) {
				return InteractionResult.SUCCESS;
			}
			if (!(player instanceof ServerPlayer)) {
				return InteractionResult.PASS;
			}
			ServerPlayer serverPlayer = (ServerPlayer) player;
			BlockEntity be = world.hasChunkAt(centerPos) ? world.getBlockEntity(centerPos) : null;
			if (!(be instanceof BilliardsTableBlockEntity)) {
				return InteractionResult.PASS;
			}
			BilliardsTableBlockEntity table = (BilliardsTableBlockEntity) be;
			if (!table.tryResetRack(serverPlayer)) {
				serverPlayer.sendOverlayMessage(
						Component.translatable(table.isSeriesLocked() ? "message.ballsports.scoreboard.billiards_use_board"
								: "message.ballsports.billiards.racking").withStyle(ChatFormatting.YELLOW));
				return InteractionResult.SUCCESS;
			}
			world.playSound(null, centerPos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.85F, 1.1F);
			if (!table.isPractice()) {
				serverPlayer.sendSystemMessage(
						Component.translatable("message.ballsports.billiards.racked").withStyle(ChatFormatting.GREEN));
			}
			return InteractionResult.SUCCESS;
		}
		if (held.getItem() instanceof BilliardsCueItem) {
			return InteractionResult.PASS;
		}
		if (world.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (!(player instanceof ServerPlayer)) {
			return InteractionResult.PASS;
		}
		ServerPlayer serverPlayer = (ServerPlayer) player;
		BlockEntity be = world.hasChunkAt(centerPos) ? world.getBlockEntity(centerPos) : null;
		if (!(be instanceof BilliardsTableBlockEntity)) {
			return InteractionResult.PASS;
		}
		BilliardsTableBlockEntity table = (BilliardsTableBlockEntity) be;
		BilliardsNetwork.sendOpenSettings(serverPlayer, centerPos, table);
		return InteractionResult.SUCCESS;
	}

	@Override
	public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
		if (!world.isClientSide()) {
			clearSurroundingParts(world, pos, state);
		}
		return super.playerWillDestroy(world, pos, state, player);
	}

	@Override
	public void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean moved) {
		clearSurroundingParts(world, pos, state);
		super.affectNeighborsAfterRemoval(state, world, pos, moved);
	}

	static boolean isClearing() {
		return Boolean.TRUE.equals(CLEARING.get());
	}

	static void clearEntireTableFromPart(Level world, BlockPos centerPos, BlockPos brokenPartPos, boolean dropItem) {
		clearEntireTableFromPart(world, centerPos, brokenPartPos, dropItem,
				2, ModBlocks.BILLIARDS_TABLE, ModBlocks.BILLIARDS_TABLE_PART, ModBlocks.BILLIARDS_TABLE_ITEM);
	}

	static void clearEntireTableFromPart(Level world,
										 BlockPos centerPos,
										 BlockPos brokenPartPos,
										 boolean dropItem,
										 int maxRadius,
										 Block centerBlock,
										 Block partBlock,
										 Item dropItemTarget) {
		if (world.isClientSide() || isClearing() || !world.hasChunkAt(centerPos) || !world.getBlockState(centerPos).is(centerBlock)) {
			return;
		}
		CLEARING.set(Boolean.TRUE);
		try {
			// The part's replacement callback follows onBreak, even for creative players.
			if (!world.setBlock(centerPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS)) {
				return;
			}
			if (dropItem && dropItemTarget != null) {
				Block.popResource(world, centerPos, new ItemStack(dropItemTarget));
			}
			for (int dx = -maxRadius; dx <= maxRadius; dx++) {
				for (int dz = -maxRadius; dz <= maxRadius; dz++) {
					BlockPos p = centerPos.offset(dx, 0, dz);
					if (!world.hasChunkAt(p)) continue;
					if (p.equals(brokenPartPos)) {
						continue;
					}
					BlockState st = world.getBlockState(p);
					if (belongsToTable(p, st, centerPos, partBlock)) {
						world.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
					}
				}
			}
		} finally {
			CLEARING.set(Boolean.FALSE);
		}
	}

	private static boolean belongsToTable(BlockPos pos, BlockState state, BlockPos center, Block partBlock) {
		if (partBlock == null || !state.is(partBlock)) {
			return false;
		}
		BlockPos owner = partBlock == ModBlocks.SNOOKER_TABLE_PART
				? SnookerTablePartBlock.centerPosOf(pos, state)
				: BilliardsTablePartBlock.centerPosOf(pos, state);
		return center.equals(owner);
	}

	private void clearSurroundingParts(Level world, BlockPos centerPos, BlockState state) {
		if (world.isClientSide() || isClearing()) {
			return;
		}
		int maxRadius = getPartOffsetBase();
		Block partBlock = getPartBlock();
		CLEARING.set(Boolean.TRUE);
		try {
			for (int dx = -maxRadius; dx <= maxRadius; dx++) {
				for (int dz = -maxRadius; dz <= maxRadius; dz++) {
					if (dx == 0 && dz == 0) {
						continue;
					}
					BlockPos p = centerPos.offset(dx, 0, dz);
					if (!world.hasChunkAt(p)) continue;
					if (belongsToTable(p, world.getBlockState(p), centerPos, partBlock)) {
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
		return new BilliardsTableBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world, BlockState state, BlockEntityType<T> type) {
		if (world.isClientSide()) {
			return null;
		}
		return createTickerHelper(type, ModBlocks.BILLIARDS_TABLE_BLOCK_ENTITY, BilliardsTableBlockEntity::serverTick);
	}
}
