package io.github.hiroaaaa.ballsports.sport.badminton.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;

/**
 * 羽毛球场中线 1.80 格高镂空球网（两格叠加：下层留空 0.75 格，网面占 0.75~1.80 格，外侧带立柱）。
 */
public class BadmintonNetBlock extends Block {

	public static final BooleanProperty ALONG_X = BadmintonCourtBlock.ALONG_X;
	/** 0 = 网面, 1 = 负侧网柱(v=0), 2 = 正侧网柱(v=12) */
	public static final IntegerProperty POST = IntegerProperty.create("post", 0, 2);
	/** false = 下格(y 0..1), true = 上格(y 0..0.80) */
	public static final BooleanProperty UPPER = BooleanProperty.create("upper");

	private static final double BOTTOM = BadmintonCourtBlock.NET_BOTTOM * 16.0;
    private static final double TOP = (BadmintonCourtBlock.NET_HEIGHT - 1.0) * 16.0;
    private static final VoxelShape LOWER_NET_X = Block.box(7.0, BOTTOM, 0.0, 9.0, 16.0, 16.0);
	private static final VoxelShape LOWER_NET_Z = Block.box(0.0, BOTTOM, 7.0, 16.0, 16.0, 9.0);
	private static final VoxelShape UPPER_NET_X = Block.box(7.0, 0.0, 0.0, 9.0, TOP, 16.0);
	private static final VoxelShape UPPER_NET_Z = Block.box(0.0, 0.0, 7.0, 16.0, TOP, 9.0);
	private static final VoxelShape POST_LOWER = Block.box(6.5, 0.0, 6.5, 9.5, 16.0, 9.5);
	private static final VoxelShape POST_UPPER = Block.box(6.5, 0.0, 6.5, 9.5, 13.5, 9.5);

	private static final VoxelShape[] POST_NET = {
			Shapes.or(LOWER_NET_Z, POST_LOWER), Shapes.or(LOWER_NET_X, POST_LOWER),
			Shapes.or(UPPER_NET_Z, POST_UPPER), Shapes.or(UPPER_NET_X, POST_UPPER)
	};

	public BadmintonNetBlock(Properties settings) {
		super(settings);
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(ALONG_X, true)
				.setValue(POST, 0)
				.setValue(UPPER, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(ALONG_X, POST, UPPER);
	}

	private static VoxelShape shapeFor(BlockState state) {
		boolean alongX = state.getValue(ALONG_X);
		boolean upper = state.getValue(UPPER);
		int post = state.getValue(POST);
		VoxelShape net = upper ? (alongX ? UPPER_NET_X : UPPER_NET_Z) : (alongX ? LOWER_NET_X : LOWER_NET_Z);
		if (post == 0) {
			return net;
		}
		return POST_NET[(upper ? 2 : 0) + (alongX ? 1 : 0)];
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
	public VoxelShape getOcclusionShape(BlockState state) {
		return Shapes.empty();
	}

	@Override
	public void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean moved) {
		if (!world.getBlockState(pos).is(this)) {
			BadmintonCourtBlock.clearWholeCourtFromAnyPart(world, pos, state);
		}
		super.affectNeighborsAfterRemoval(state, world, pos, moved);
	}
}
