package io.github.hiroaaaa.ballsports.sport.pingpong.block;

import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.core.BlockPos;

/**
 * 巨型乒乓球台几何中心锚点方块（仅放在 u=15, v=9 一格），用于在存档重载与区块加载时以 O(1) 恢复球台登记。
 */
public class GiantPingPongCoreBlock extends GiantPingPongTableBlock implements EntityBlock {

	public GiantPingPongCoreBlock(Properties settings) {
		super(settings);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new GiantTableBlockEntity(pos, state);
	}
}
