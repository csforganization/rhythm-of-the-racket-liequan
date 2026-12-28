package io.github.hiroaaaa.ballsports.sport.badminton.block;

import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * 羽毛球场中心核心锚点方块（位于 u=12, v=6）：放置时登记场地边界。
 */
public class BadmintonCoreBlock extends BadmintonCourtBlock {

	public BadmintonCoreBlock(Properties settings) {
		super(settings);
	}

	@Override
	public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
		super.onPlace(state, world, pos, oldState, notify);
		if (!world.isClientSide() && state.hasProperty(ALONG_X)) {
			BadmintonCourtGeometry.registerCourt(world, createSpec(pos, state.getValue(ALONG_X)));
		}
	}
}
