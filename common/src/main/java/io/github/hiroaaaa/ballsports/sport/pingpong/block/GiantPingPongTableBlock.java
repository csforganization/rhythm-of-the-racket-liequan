package io.github.hiroaaaa.ballsports.sport.pingpong.block;


import net.minecraft.server.level.ServerLevel;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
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
 * 巨型乒乓球台 —— <b>19 宽 × 31 长真实多方块结构</b>（由紧凑分块角色拼接渲染，杜绝单方块超大模型远景剔除闪烁）。
 *
 * <p>尺寸：宽 19 格（v = 0..18）× 长 31 格（u = 0..30）× 台面高 1.0 格；
 * 正中 u = 15 上方放置一层 0.90 格高的 {@link GiantPingPongNetBlock}。</p>
 */
public class GiantPingPongTableBlock extends Block {

	public static final int LENGTH = 31;
	public static final int WIDTH = 19;
	public static final int CENTER_U = LENGTH / 2; // 15
	public static final int CENTER_V = WIDTH / 2;  // 9
	public static final double TOP_Y = 1.0;
	public static final double NET_HEIGHT = 0.90;

	public static final BooleanProperty ALONG_X = BooleanProperty.create("along_x");
	/** 沿长边分区：0=负端线(u=0), 1=负半台内(1..14), 2=中线(u=15), 3=正半台内(16..29), 4=正端线(u=30) */
	public static final IntegerProperty U_BAND = IntegerProperty.create("u_band", 0, 4);
	/** 沿宽边分区：0=左侧线(v=0), 1=台内(1..17), 2=右侧线(v=18) */
	public static final IntegerProperty V_BAND = IntegerProperty.create("v_band", 0, 2);
	/** 仅四角与沿 31 格长边均匀分布的支撑位启用台腿，其余底部完全镂空。 */
	public static final BooleanProperty HAS_LEG = BooleanProperty.create("has_leg");

	private static final VoxelShape TOP_SLAB_SHAPE = Block.box(0.0, 12.0, 0.0, 16.0, 16.0, 16.0);
	private static final VoxelShape LEG_PILLAR_SHAPE = Shapes.or(
			TOP_SLAB_SHAPE, Block.box(2.0, 0.0, 2.0, 14.0, 12.0, 14.0));
	private static final ThreadLocal<Boolean> CLEARING = ThreadLocal.withInitial(() -> Boolean.FALSE);

	public GiantPingPongTableBlock(Properties settings) {
		super(settings);
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(ALONG_X, true)
				.setValue(U_BAND, 2)
				.setValue(V_BAND, 1)
				.setValue(HAS_LEG, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(ALONG_X, U_BAND, V_BAND, HAS_LEG);
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		return state.hasProperty(HAS_LEG) && state.getValue(HAS_LEG) ? LEG_PILLAR_SHAPE : TOP_SLAB_SHAPE;
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		return state.hasProperty(HAS_LEG) && state.getValue(HAS_LEG) ? LEG_PILLAR_SHAPE : TOP_SLAB_SHAPE;
	}

	@Override
	public VoxelShape getOcclusionShape(BlockState state) {
		return Shapes.empty();
	}

	@Override
	public boolean skipRendering(BlockState state, BlockState adjacentState, Direction direction) {
		if (direction.getAxis().isHorizontal() && isGiantTablePart(adjacentState)) {
			return true;
		}
		return super.skipRendering(state, adjacentState, direction);
	}

	public static boolean hasLegFor(int u, int v) {
		return (v == 0 || v == WIDTH - 1)
				&& (u == 0 || u == 10 || u == 20 || u == LENGTH - 1);
	}

	public static int uBandFor(int u) {
		if (u == 0) {
			return 0;
		}
		if (u < CENTER_U) {
			return 1;
		}
		if (u == CENTER_U) {
			return 2;
		}
		if (u < LENGTH - 1) {
			return 3;
		}
		return 4;
	}

	public static int vBandFor(int v) {
		if (v == 0) {
			return 0;
		}
		if (v < WIDTH - 1) {
			return 1;
		}
		return 2;
	}

	public static BlockPos posFor(BlockPos origin, boolean alongX, int u, int v) {
		return alongX ? origin.offset(u, 0, v) : origin.offset(v, 0, u);
	}

	public static BlockPos originFromCenter(BlockPos centerPos, boolean alongX) {
		return alongX ? centerPos.offset(-CENTER_U, 0, -CENTER_V) : centerPos.offset(-CENTER_V, 0, -CENTER_U);
	}

	public static Vec3 centerOfTable(BlockPos corePos, boolean alongX) {
		BlockPos origin = originFromCenter(corePos, alongX);
		return alongX
				? new Vec3(origin.getX() + LENGTH * 0.5, origin.getY() + TOP_Y, origin.getZ() + WIDTH * 0.5)
				: new Vec3(origin.getX() + WIDTH * 0.5, origin.getY() + TOP_Y, origin.getZ() + LENGTH * 0.5);
	}

	public static TableGeometry.TableSpec createSpec(BlockPos corePos, boolean alongX) {
		return TableGeometry.giantSpec(corePos, centerOfTable(corePos, alongX), alongX);
	}

	/** 摆放整张 19×31 巨型乒乓球台与上方 0.90 格球网（点击点作为中线核心），使用轻量更新标志减少卡顿。 */
	public static void placeWholeTable(Level world, BlockPos corePos, boolean alongX, int setFlags) {
		BlockPos origin = originFromCenter(corePos, alongX);
		for (int u = 0; u < LENGTH; u++) {
			int ub = uBandFor(u);
			for (int v = 0; v < WIDTH; v++) {
				int vb = vBandFor(v);
				BlockPos p = posFor(origin, alongX, u, v);
				Block targetBlock = (u == CENTER_U && v == CENTER_V)
						? ModBlocks.GIANT_PINGPONG_CORE
						: ModBlocks.GIANT_PINGPONG_TABLE;
				StructureBuilderHelper.setBlockIfBreakable(world, p, targetBlock.defaultBlockState()
						.setValue(ALONG_X, alongX)
						.setValue(U_BAND, ub)
						.setValue(V_BAND, vb)
						.setValue(HAS_LEG, hasLegFor(u, v)), setFlags);
				if (u == CENTER_U) {
					int post = v == 0 ? 1 : (v == WIDTH - 1 ? 2 : 0);
					StructureBuilderHelper.setBlockIfBreakable(world, p.above(), ModBlocks.GIANT_PINGPONG_NET.defaultBlockState()
							.setValue(GiantPingPongNetBlock.ALONG_X, alongX)
							.setValue(GiantPingPongNetBlock.POST, post), setFlags);
				}
			}
		}
		TableGeometry.registerGiantTable(world, createSpec(corePos, alongX));
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Direction facing = ctx.getHorizontalDirection();
		boolean alongX = facing.getAxis() == Direction.Axis.X;
		BlockPos clicked = ctx.getClickedPos();
		BlockPos origin = originFromCenter(clicked, alongX);
		Level world = ctx.getLevel();

		for (int u = 0; u < LENGTH; u++) {
			for (int v = 0; v < WIDTH; v++) {
				BlockPos p = posFor(origin, alongX, u, v);
				if (!world.hasChunkAt(p)) return null;
				if (!world.isInWorldBounds(p) || !world.getBlockState(p).canBeReplaced()) {
					return null;
				}
				if (u == CENTER_U) {
					BlockPos np = p.above();
					if (!world.isInWorldBounds(np) || !world.getBlockState(np).canBeReplaced()) {
						return null;
					}
				}
			}
		}

		return this.defaultBlockState()
				.setValue(ALONG_X, alongX)
				.setValue(U_BAND, 2)
				.setValue(V_BAND, 1);
	}

	@Override
	public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
		super.setPlacedBy(world, pos, state, placer, itemStack);
		if (world.isClientSide()) {
			return;
		}
		boolean alongX = state.getValue(ALONG_X);
		placeWholeTable(world, pos, alongX, Block.UPDATE_ALL);
		if (placer instanceof ServerPlayer) {
			BallSportsAdvancements.grant((ServerPlayer) placer, "place_table");
		}
	}

	@Override
	public void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean moved) {
		BlockState newState = world.getBlockState(pos);
		if (!isGiantTablePart(newState)) {
			clearTableParts(world, pos, state, pos);
		}
		super.affectNeighborsAfterRemoval(state, world, pos, moved);
	}

	public static boolean isGiantTablePart(BlockState state) {
		return state != null && (state.is(ModBlocks.GIANT_PINGPONG_TABLE) || state.is(ModBlocks.GIANT_PINGPONG_CORE));
	}

	static void clearTableParts(Level world, BlockPos tablePos, BlockState oldState, BlockPos brokenPos) {
		if (world == null || world.isClientSide() || CLEARING.get()) {
			return;
		}
		TableGeometry.TableSpec spec = TableGeometry.findGiantTableContaining(world, tablePos);
		BlockPos corePos = spec != null ? spec.anchor : findOriginFallbackCore(world, tablePos, oldState);
		boolean alongX = spec != null ? spec.alongX : (oldState != null && oldState.hasProperty(ALONG_X) ? oldState.getValue(ALONG_X) : true);
		if (corePos == null) {
			return;
		}
		CLEARING.set(Boolean.TRUE);
		try {
			Vec3 center = spec != null ? spec.center : Vec3.atCenterOf(corePos);
			io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.forgetFreePlayTable(world, corePos);
			io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.notifyVenueBroken(world, center, 36.0);
			BlockPos origin = originFromCenter(corePos, alongX);
			for (int u = 0; u < LENGTH; u++) {
				for (int v = 0; v < WIDTH; v++) {
					BlockPos p = posFor(origin, alongX, u, v);
					if (!world.hasChunkAt(p)) continue;
					if (!p.equals(brokenPos) && isGiantTablePart(world.getBlockState(p))) {
						world.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
					if (u == CENTER_U) {
						BlockPos np = p.above();
						if (!np.equals(brokenPos) && world.getBlockState(np).is(ModBlocks.GIANT_PINGPONG_NET)) {
							world.setBlock(np, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
						}
					}
				}
			}
			TableGeometry.unregisterGiantTable(world, corePos);
		} finally {
			CLEARING.set(Boolean.FALSE);
		}
	}

	private static BlockPos findOriginFallbackCore(Level world, BlockPos pos, BlockState state) {
		if (state != null && state.is(ModBlocks.GIANT_PINGPONG_CORE)) {
			return pos;
		}
		boolean alongX = state != null && state.hasProperty(ALONG_X) ? state.getValue(ALONG_X) : true;
		for (int du = -CENTER_U; du <= CENTER_U; du++) {
			for (int dv = -CENTER_V; dv <= CENTER_V; dv++) {
				BlockPos candidate = posFor(pos, alongX, du, dv);
				if (!world.hasChunkAt(candidate)) continue;
				BlockState core = world.getBlockState(candidate);
				if (core.is(ModBlocks.GIANT_PINGPONG_CORE) && core.getValue(ALONG_X) == alongX) return candidate;
			}
		}
		return null;
	}
}
