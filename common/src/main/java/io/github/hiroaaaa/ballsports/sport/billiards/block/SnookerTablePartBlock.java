package io.github.hiroaaaa.ballsports.sport.billiards.block;

import net.minecraft.server.level.ServerLevel;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;

/**
 * Outer placeholder blocks for the 7x5 Snooker Table footprint.
 * Delegates interaction and linked teardown back to the center Snooker table block.
 *
 * <p>Like the pool table parts, the slice shape is resolved from DX/DZ + FACING on the part
 * state itself, so light and shape queries never touch the anchor block off-thread.
 */
public class SnookerTablePartBlock extends Block {

	public static final IntegerProperty DX = IntegerProperty.create("dx", 0, 6);
	public static final IntegerProperty DZ = IntegerProperty.create("dz", 0, 6);
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

	public SnookerTablePartBlock(Properties settings) {
		super(settings.dynamicShape());
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(DX, 3).setValue(DZ, 3).setValue(FACING, Direction.EAST));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(DX, DZ, FACING);
	}

	/** Pure state lookup: the table facing is part of the block state. */
	public static VoxelShape shapeFor(BlockState state) {
		return BilliardsTableShapes.get(true, state.getValue(FACING), state.getValue(DX) - 3, state.getValue(DZ) - 3);
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		return shapeFor(state);
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		return shapeFor(state);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	public static BlockPos centerPosOf(BlockPos partPos, BlockState state) {
		int offsetX = state.getValue(DX) - 3;
		int offsetZ = state.getValue(DZ) - 3;
		return partPos.offset(-offsetX, 0, -offsetZ);
	}

	@Override
	public ItemStack getCloneItemStack(LevelReader world, BlockPos pos, BlockState state, boolean includeData) {
		return ModBlocks.SNOOKER_TABLE_ITEM != null
				? new ItemStack(ModBlocks.SNOOKER_TABLE_ITEM)
				: ItemStack.EMPTY;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
		return BilliardsTableBlock.handleInteraction(world, centerPosOf(pos, state), player);
	}

	@Override
	public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
		if (!world.isClientSide() && !BilliardsTableBlock.isClearing()) {
			BlockPos center = centerPosOf(pos, state);
			boolean drop = player != null && !player.isCreative();
			BilliardsTableBlock.clearEntireTableFromPart(world, center, pos, drop,
					3, ModBlocks.SNOOKER_TABLE, ModBlocks.SNOOKER_TABLE_PART, ModBlocks.SNOOKER_TABLE_ITEM);
		}
		return super.playerWillDestroy(world, pos, state, player);
	}

	@Override
	public void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean moved) {
		BlockState newState = world.getBlockState(pos);
		if (!state.is(newState.getBlock()) && !world.isClientSide() && !BilliardsTableBlock.isClearing()) {
			BlockPos center = centerPosOf(pos, state);
			BilliardsTableBlock.clearEntireTableFromPart(world, center, pos, true,
					3, ModBlocks.SNOOKER_TABLE, ModBlocks.SNOOKER_TABLE_PART, ModBlocks.SNOOKER_TABLE_ITEM);
		}
		super.affectNeighborsAfterRemoval(state, world, pos, moved);
	}
}
