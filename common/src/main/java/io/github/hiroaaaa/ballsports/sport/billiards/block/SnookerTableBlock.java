package io.github.hiroaaaa.ballsports.sport.billiards.block;

import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.item.Item;
import net.minecraft.core.Direction;

/**
 * 7x5 full-size Snooker tournament table center block:
 * hosts 34 placeholder blocks and defaults to Snooker rules (22 small-radius balls).
 */
public class SnookerTableBlock extends BilliardsTableBlock {

	public static final MapCodec<SnookerTableBlock> CODEC = simpleCodec(SnookerTableBlock::new);

	public SnookerTableBlock(Properties settings) {
		super(settings);
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return CODEC;
	}

	@Override
	protected int getHalfSpanX(Direction facing) {
		return facing.getAxis() == Direction.Axis.X ? 3 : 2;
	}

	@Override
	protected int getHalfSpanZ(Direction facing) {
		return facing.getAxis() == Direction.Axis.Z ? 3 : 2;
	}

	@Override
	protected int getPartOffsetBase() {
		return 3;
	}

	@Override
	protected Block getPartBlock() {
		return ModBlocks.SNOOKER_TABLE_PART;
	}

	@Override
	protected Item getTableItem() {
		return ModBlocks.SNOOKER_TABLE_ITEM;
	}

	@Override
	protected BlockState createPartState(Direction facing, int dx, int dz) {
		Block partBlock = getPartBlock();
		if (partBlock == null) {
			return null;
		}
		return partBlock.defaultBlockState()
				.setValue(SnookerTablePartBlock.DX, dx + 3)
				.setValue(SnookerTablePartBlock.DZ, dz + 3)
				.setValue(SnookerTablePartBlock.FACING, facing);
	}
}
