package io.github.hiroaaaa.ballsports.sport.pingpong.block;

import net.minecraft.server.level.ServerLevel;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

/**
 * 巨型乒乓球台中心球网方块（高 0.90 格，立于台面之上，随整张巨型球台联动拆除）。
 */
public class GiantPingPongNetBlock extends Block {

	public static final BooleanProperty ALONG_X = BooleanProperty.create("along_x");
	/** 0 = 网身，1 = 负端网柱，2 = 正端网柱 */
	public static final IntegerProperty POST = IntegerProperty.create("post", 0, 2);

	private static final VoxelShape SHAPE_X = Block.box(6.5, 0.0, 0.0, 9.5, 14.4, 16.0);
	private static final VoxelShape SHAPE_Z = Block.box(0.0, 0.0, 6.5, 16.0, 14.4, 9.5);

	public GiantPingPongNetBlock(Properties settings) {
		super(settings);
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(ALONG_X, true)
				.setValue(POST, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(ALONG_X, POST);
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		return state.getValue(ALONG_X) ? SHAPE_X : SHAPE_Z;
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		return state.getValue(ALONG_X) ? SHAPE_X : SHAPE_Z;
	}

	@Override
	public void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean moved) {
		BlockState newState = world.getBlockState(pos);
		if (!newState.is(this)) {
			BlockPos below = pos.below();
			BlockState belowState = LoadedBlocks.stateOrAir(world, below);
			if (GiantPingPongTableBlock.isGiantTablePart(belowState)) {
				GiantPingPongTableBlock.clearTableParts(world, below, belowState, pos);
			}
		}
		super.affectNeighborsAfterRemoval(state, world, pos, moved);
	}
}
