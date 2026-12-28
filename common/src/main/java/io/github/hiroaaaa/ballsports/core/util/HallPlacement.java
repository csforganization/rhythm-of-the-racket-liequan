package io.github.hiroaaaa.ballsports.core.util;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

public final class HallPlacement {
	private final ServerLevel world;
	private final int flags;
	private final List<BlockPos> connections = new ArrayList<>();

	public HallPlacement(ServerLevel world, int flags) {
		this.world = world;
		this.flags = flags;
	}

	public void set(BlockPos pos, BlockState state) {
		if (!StructureBuilderHelper.setBlockIfBreakable(world, pos, state, flags)) {
			return;
		}
		if (needsConnections(state)) {
			connections.add(pos.immutable());
		}
	}

	private static boolean needsConnections(BlockState state) {
		Block block = state.getBlock();
		return block instanceof IronBarsBlock || block instanceof FenceBlock || block instanceof WallBlock;
	}

	public void finish() {
		// Default states bypass placement context. Resolve each surviving block against the completed hall.
		for (BlockPos pos : connections) {
			if (!LoadedArea.loaded(world, new net.minecraft.world.phys.AABB(pos).inflate(1, 0, 1))) continue;
			BlockState state = world.getBlockState(pos);
			if (needsConnections(state)) {
				BlockState connected = Block.updateFromNeighbourShapes(state, world, pos);
				if (state != connected) {
					world.setBlock(pos, connected, Block.UPDATE_ALL);
				}
			}
		}
	}
}
