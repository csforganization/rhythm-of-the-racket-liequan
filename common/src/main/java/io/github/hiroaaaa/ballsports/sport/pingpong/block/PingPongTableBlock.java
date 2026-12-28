package io.github.hiroaaaa.ballsports.sport.pingpong.block;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

/**
 * 乒乓球台 —— <b>3×5 格多方块结构</b>（放置一次成型，拆任一格整台同步拆除）。
 *
 * <p>尺寸：宽 3 格（v = 0..2）× 长 5 格（u = 0..4）× 高 0.75 格，正中 u = 2 中线处是 0.15 格高的球网。
 * 因为原版方块模型 JSON 只允许坐标在 [-16, 32]（最多跨 3 格），5 格长的台面由两个锚点方块
 * （u=1, v=1 绘制 u=0..2.5 的 [-16, 24]；u=3, v=1 绘制 u=2.5..5.0 的 [-8, 32]）无缝拼接，
 * 其余 13 格提供完整 3×5 碰撞箱与球网（u=2）碰撞，保证球落在台面任意角落都能精确弹起。</p>
 */
public class PingPongTableBlock extends Block {

	/** 长边格数（5 格）与宽边格数（3 格） */
	public static final int LENGTH = 5;
	public static final int WIDTH = 3;
	/** 台面高度（格）：真实球台 76cm */
	public static final double TOP_Y = 0.75;
	/** 球网高出台面多少（格）：真实 15.25cm，这里取 15cm */
	public static final double NET_HEIGHT = 0.15;

	/** true = 长边（5 格）沿 X 轴铺开；false = 沿 Z 轴铺开 */
	public static final BooleanProperty ALONG_X = BooleanProperty.create("along_x");
	/** 沿长边的分块索引 0..4 */
	public static final IntegerProperty U = IntegerProperty.create("u", 0, LENGTH - 1);
	/** 沿宽边的分块索引 0..2 */
	public static final IntegerProperty V = IntegerProperty.create("v", 0, WIDTH - 1);

	private static final VoxelShape BASE_SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 12.0, 16.0);
	private static final VoxelShape SHAPE_X_NET = Shapes.or(
			BASE_SHAPE, Block.box(7.4, 12.0, 0.0, 8.6, 14.4, 16.0));
	private static final VoxelShape SHAPE_Z_NET = Shapes.or(
			BASE_SHAPE, Block.box(0.0, 12.0, 7.4, 16.0, 14.4, 8.6));

	private static final ThreadLocal<Boolean> CLEARING = ThreadLocal.withInitial(() -> Boolean.FALSE);

	public PingPongTableBlock(Properties settings) {
		super(settings);
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(ALONG_X, true)
				.setValue(U, 2)
				.setValue(V, 1));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(ALONG_X, U, V);
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		return shapeFor(state);
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		return shapeFor(state);
	}

	private static VoxelShape shapeFor(BlockState state) {
		if (state.getValue(U) == 2) {
			return state.getValue(ALONG_X) ? SHAPE_X_NET : SHAPE_Z_NET;
		}
		return BASE_SHAPE;
	}

	/** 由任意一块球台方块推算出整张 3×5 球台的原点 (u=0, v=0)。 */
	public static BlockPos originOf(BlockPos pos, BlockState state) {
		boolean alongX = state.getValue(ALONG_X);
		int u = state.getValue(U);
		int v = state.getValue(V);
		return alongX ? pos.offset(-u, 0, -v) : pos.offset(-v, 0, -u);
	}

	/** 由 (u=0, v=0) 原点与 (u, v) 得到对应方块坐标。 */
	public static BlockPos posFor(BlockPos origin, boolean alongX, int u, int v) {
		return alongX ? origin.offset(u, 0, v) : origin.offset(v, 0, u);
	}

	/** 返回整张 3×5 球台台面的精确几何中心。 */
	public static Vec3 tableCenter(BlockPos pos, BlockState state) {
		BlockPos origin = originOf(pos, state);
		boolean alongX = state.getValue(ALONG_X);
		return alongX
				? new Vec3(origin.getX() + 2.5, origin.getY() + TOP_Y, origin.getZ() + 1.5)
				: new Vec3(origin.getX() + 1.5, origin.getY() + TOP_Y, origin.getZ() + 2.5);
	}

	/**
	 * 放置：长边（5 格）沿着玩家面朝的方向铺开，点击点作为正中格子 (u=2, v=1)，且整片 3×5 格均需可替换。
	 */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Direction facing = ctx.getHorizontalDirection();
		boolean alongX = facing.getAxis() == Direction.Axis.X;
		int anchorU = 2;
		int anchorV = 1;

		BlockPos clicked = ctx.getClickedPos();
		BlockPos origin = alongX
				? clicked.offset(-anchorU, 0, -anchorV)
				: clicked.offset(-anchorV, 0, -anchorU);
		Level world = ctx.getLevel();

		for (int u = 0; u < LENGTH; u++) {
			for (int v = 0; v < WIDTH; v++) {
				BlockPos p = posFor(origin, alongX, u, v);
				if (!world.hasChunkAt(p)) return null;
				if (!world.isInWorldBounds(p) || !world.getBlockState(p).canBeReplaced()) {
					return null;
				}
			}
		}

		return this.defaultBlockState()
				.setValue(ALONG_X, alongX)
				.setValue(U, anchorU)
				.setValue(V, anchorV);
	}

	@Override
	public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
		super.setPlacedBy(world, pos, state, placer, itemStack);
		if (world.isClientSide()) {
			return;
		}
		BlockPos origin = originOf(pos, state);
		boolean alongX = state.getValue(ALONG_X);
		int selfU = state.getValue(U);
		int selfV = state.getValue(V);
		for (int u = 0; u < LENGTH; u++) {
			for (int v = 0; v < WIDTH; v++) {
				if (u == selfU && v == selfV) {
					continue;
				}
				BlockPos p = posFor(origin, alongX, u, v);
				if (!world.hasChunkAt(p)) continue;
				world.setBlock(p, state.setValue(U, u).setValue(V, v), Block.UPDATE_ALL);
			}
		}
		if (placer instanceof net.minecraft.server.level.ServerPlayer) {
			io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(
					(net.minecraft.server.level.ServerPlayer) placer, "place_table");
		}
	}

	@Override
	public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
		clearOtherParts(world, pos, state);
		return super.playerWillDestroy(world, pos, state, player);
	}

	@Override
	public void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean moved) {
		BlockState newState = world.getBlockState(pos);
		if (!state.is(newState.getBlock())) {
			clearOtherParts(world, pos, state);
		}
		super.affectNeighborsAfterRemoval(state, world, pos, moved);
	}

	private static void clearOtherParts(Level world, BlockPos pos, BlockState state) {
		if (world.isClientSide() || CLEARING.get()) {
			return;
		}
		CLEARING.set(Boolean.TRUE);
		try {
			io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.notifyVenueBroken(
					world, tableCenter(pos, state), 10.0);
			BlockPos origin = originOf(pos, state);
			io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.forgetFreePlayTable(world, origin);
			boolean alongX = state.getValue(ALONG_X);
			for (int u = 0; u < LENGTH; u++) {
				for (int v = 0; v < WIDTH; v++) {
					BlockPos p = posFor(origin, alongX, u, v);
					if (!world.hasChunkAt(p)) continue;
					if (p.equals(pos)) {
						continue;
					}
					if (world.getBlockState(p).is(state.getBlock())) {
						world.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
					}
				}
			}
		} finally {
			CLEARING.set(Boolean.FALSE);
		}
	}
}
