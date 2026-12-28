package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

final class BilliardsTableShapes {
	private static final int OFFSET = 3;
	private static final int SPAN = 2 * OFFSET + 1;
	private static final VoxelShape[][][] POOL = build(TableDimensions.STANDARD_CHINESE_EIGHT_BALL);
	private static final VoxelShape[][][] SNOOKER = build(TableDimensions.STANDARD_SNOOKER);

	private BilliardsTableShapes() {
	}

	static VoxelShape get(boolean snooker, Direction facing, int dx, int dz) {
		return (snooker ? SNOOKER : POOL)[facing.ordinal()][dx + OFFSET][dz + OFFSET];
	}

	private static VoxelShape[][][] build(TableDimensions dims) {
		VoxelShape[][][] shapes = new VoxelShape[Direction.values().length][SPAN][SPAN];
		for (Direction facing : Direction.Plane.HORIZONTAL) {
			for (int dx = -OFFSET; dx <= OFFSET; dx++) {
				for (int dz = -OFFSET; dz <= OFFSET; dz++) {
					shapes[facing.ordinal()][dx + OFFSET][dz + OFFSET] = slice(dims, facing, dx, dz);
				}
			}
		}
		return shapes;
	}

	private static VoxelShape slice(TableDimensions dims, Direction facing, int dx, int dz) {
		int fx = facing.getStepX();
		int fz = facing.getStepZ();
		VoxelShape shape = Shapes.empty();
		for (BilliardsTableGeometry.Bounds box : BilliardsTableGeometry.collisionSlice(dims, fx, fz, dx, dz)) {
			shape = Shapes.joinUnoptimized(shape,
					Shapes.box(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ),
					BooleanOp.OR);
		}
		return shape.optimize();
	}
}
