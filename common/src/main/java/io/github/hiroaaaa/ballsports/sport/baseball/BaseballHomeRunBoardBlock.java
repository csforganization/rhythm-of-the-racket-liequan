package io.github.hiroaaaa.ballsports.sport.baseball;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;

public final class BaseballHomeRunBoardBlock extends Block {
	public BaseballHomeRunBoardBlock(Properties settings) {
		super(settings);
		registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(BlockStateProperties.LIT);
	}

	public static void flash(ServerLevel world, BlockPos pos) {
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-2,-1,-2), pos.offset(2,1,2))) {
			if (!world.hasChunkAt(p)) continue;
			BlockState state = world.getBlockState(p);
			if (!state.is(Baseball.BOARD)) continue;
			world.setBlock(p, state.setValue(BlockStateProperties.LIT, true), Block.UPDATE_CLIENTS);
			world.scheduleTick(p.immutable(), Baseball.BOARD, 20);
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
		if (world.hasChunkAt(pos)) world.setBlock(pos, state.setValue(BlockStateProperties.LIT, false), Block.UPDATE_CLIENTS);
	}
}
