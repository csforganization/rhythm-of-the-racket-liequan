package io.github.hiroaaaa.ballsports.core.match;

import net.minecraft.server.level.ServerLevel;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

/**
 * 乒乓球记分牌方块：放在球台旁，双方玩家点击界面内「准备」即可开启正式 11 分制计分赛。
 */
public class ScoreboardBlock extends BaseEntityBlock {

	public static final MapCodec<ScoreboardBlock> CODEC = simpleCodec(ScoreboardBlock::new);
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return CODEC;
	}

	private static final VoxelShape SHAPE_NS = Block.box(1.5, 0.0, 5.0, 14.5, 13.0, 11.0);
	private static final VoxelShape SHAPE_EW = Block.box(5.0, 0.0, 1.5, 11.0, 13.0, 14.5);

	public ScoreboardBlock(Properties settings) {
		super(settings);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return this.defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		Direction facing = state.getValue(FACING);
		return facing.getAxis() == Direction.Axis.X ? SHAPE_EW : SHAPE_NS;
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		return getShape(state, world, pos, context);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new ScoreboardBlockEntity(pos, state);
	}


	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player,
								 BlockHitResult hit) {
		if (!world.isClientSide() && player instanceof net.minecraft.server.level.ServerPlayer) {
			BlockEntity be = LoadedBlocks.entity(world, pos);
			if (be instanceof ScoreboardBlockEntity) {
				ScoreboardBlockEntity board = (ScoreboardBlockEntity) be;
				io.github.hiroaaaa.ballsports.core.platform.BallSportsServices.PLATFORM.openExtendedScreen(
						(net.minecraft.server.level.ServerPlayer) player,
						board,
						buf -> buf.writeBlockPos(pos));
			}
		}
		return InteractionResult.SUCCESS;
	}
}
