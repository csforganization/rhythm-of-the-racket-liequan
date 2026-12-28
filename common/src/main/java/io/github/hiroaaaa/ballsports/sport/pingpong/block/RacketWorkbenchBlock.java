package io.github.hiroaaaa.ballsports.sport.pingpong.block;

import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RacketWorkbenchScreenHandler;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/**
 * Racket Workbench block for assembling blades and rubbers into dual-sided custom paddles
 * and swapping forehand/backhand rubbers with live physics preview.
 */
public class RacketWorkbenchBlock extends Block {

	public static final MapCodec<RacketWorkbenchBlock> CODEC = simpleCodec(RacketWorkbenchBlock::new);
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	private static final Component TITLE = Component.translatable("container.ballsports.racket_workbench");

	public RacketWorkbenchBlock(Properties settings) {
		super(settings);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected MapCodec<? extends Block> codec() {
		return CODEC;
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
	protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player,
								 BlockHitResult hit) {
		if (!world.isClientSide() && player instanceof ServerPlayer) {
			ServerPlayer serverPlayer = (ServerPlayer) player;
			BallSportsServices.PLATFORM.openExtendedScreen(
					serverPlayer,
					new SimpleMenuProvider(
							(syncId, inv, p) -> new RacketWorkbenchScreenHandler(
									syncId, inv, ContainerLevelAccess.create(world, pos)),
							TITLE),
					buf -> buf.writeBlockPos(pos));
		}
		return InteractionResult.SUCCESS;
	}
}
