package io.github.hiroaaaa.ballsports.sport.badminton.block;

import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

/**
 * 标准羽毛球场多方块地胶（13 宽 × 25 长真实场地）：
 * - 平铺于地面层（完整 1×1 方块高度，跑动/跳杀无台阶绊脚），自带单打边线、双打边线、发球线与中线白线；
 * - 正中 u = 12 处自动架设 2 格复合结构（总高 1.80 格）的镂空羽毛球网与两侧网柱。
 */
public class BadmintonCourtBlock extends Block {

	public static final int LENGTH = 25;
	public static final int WIDTH = 13;
	public static final int CENTER_U = LENGTH / 2; // 12
	public static final int CENTER_V = WIDTH / 2;  // 6
	public static final double TOP_Y = 1.0;
	public static final double NET_BOTTOM = 12.0 / 16.0;
	public static final double NET_HEIGHT = 1.80;

	public static final BooleanProperty ALONG_X = BooleanProperty.create("along_x");
	/**
	 * 沿长轴分区（u = 0..24）：
	 * 0=负底线(u=0,-12.5), 1=负双打后发球线(u=1,-11.0), 2=负中后场(u=2..8,带中线),
	 * 3=负前发球线(u=9,-3.5), 4=网前无中线区(u=10..11,13..14), 5=球网中位(u=12,无地面白线),
	 * 6=正前发球线(u=15,+3.5), 7=正中后场(u=16..22,带中线), 8=正双打后发球线(u=23,+11.0), 9=正底线(u=24,+12.5)
	 */
	public static final IntegerProperty U_BAND = IntegerProperty.create("u_band", 0, 9);
	/** 沿宽轴分区：0=左双打外线(v=0,|w|=6.5), 1=左单打线(v=1,|w|=5.5), 2=中线(v=6,w=0), 3=右单打线(v=11,|w|=5.5), 4=右双打外线(v=12,|w|=6.5), 5=常规区 */
	public static final IntegerProperty V_BAND = IntegerProperty.create("v_band", 0, 5);

	private static final ThreadLocal<Boolean> CLEARING = ThreadLocal.withInitial(() -> Boolean.FALSE);

	public BadmintonCourtBlock(Properties settings) {
		super(settings);
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(ALONG_X, true)
				.setValue(U_BAND, 5)
				.setValue(V_BAND, 5));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(ALONG_X, U_BAND, V_BAND);
	}

	public static int uBandFor(int u) {
		if (u == 0) {
			return 0;
		}
		if (u == 1) {
			return 1;
		}
		if (u >= 2 && u <= 8) {
			return 2;
		}
		if (u == 9) {
			return 3;
		}
		if (u == 10 || u == 11 || u == 13 || u == 14) {
			return 4;
		}
		if (u == CENTER_U) {
			return 5;
		}
		if (u == 15) {
			return 6;
		}
		if (u >= 16 && u <= 22) {
			return 7;
		}
		if (u == 23) {
			return 8;
		}
		return 9;
	}

	public static int vBandFor(int v) {
		if (v == 0) {
			return 0;
		}
		if (v == 1) {
			return 1;
		}
		if (v == CENTER_V) {
			return 2;
		}
		if (v == WIDTH - 2) {
			return 3;
		}
		if (v == WIDTH - 1) {
			return 4;
		}
		return 5;
	}

	public static BlockPos posFor(BlockPos origin, boolean alongX, int u, int v) {
		return alongX ? origin.offset(u, 0, v) : origin.offset(v, 0, u);
	}

	public static BlockPos originFromCenter(BlockPos centerPos, boolean alongX) {
		return alongX ? centerPos.offset(-CENTER_U, 0, -CENTER_V) : centerPos.offset(-CENTER_V, 0, -CENTER_U);
	}

	public static Vec3 centerOfCourt(BlockPos corePos, boolean alongX) {
		BlockPos origin = originFromCenter(corePos, alongX);
		return alongX
				? new Vec3(origin.getX() + LENGTH * 0.5, origin.getY() + TOP_Y, origin.getZ() + WIDTH * 0.5)
				: new Vec3(origin.getX() + WIDTH * 0.5, origin.getY() + TOP_Y, origin.getZ() + LENGTH * 0.5);
	}

	public static BadmintonCourtGeometry.CourtSpec createSpec(BlockPos corePos, boolean alongX) {
		return new BadmintonCourtGeometry.CourtSpec(corePos, centerOfCourt(corePos, alongX), alongX);
	}

	public static void placeWholeCourt(Level world, BlockPos corePos, boolean alongX, int setFlags) {
		BlockPos origin = originFromCenter(corePos, alongX);
		for (int u = 0; u < LENGTH; u++) {
			int ub = uBandFor(u);
			for (int v = 0; v < WIDTH; v++) {
				int vb = vBandFor(v);
				BlockPos p = posFor(origin, alongX, u, v);
				if (!world.hasChunkAt(p)) continue;
				Block target = (u == CENTER_U && v == CENTER_V)
						? ModBlocks.BADMINTON_CORE
						: ModBlocks.BADMINTON_COURT;
				io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper.setBlockIfBreakable(
						world, p, target.defaultBlockState()
						.setValue(ALONG_X, alongX)
						.setValue(U_BAND, ub)
						.setValue(V_BAND, vb), setFlags);
				if (u == CENTER_U) {
					int post = v == 0 ? 1 : (v == WIDTH - 1 ? 2 : 0);
					io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper.setBlockIfBreakable(
							world, p.above(), ModBlocks.BADMINTON_NET.defaultBlockState()
							.setValue(BadmintonNetBlock.ALONG_X, alongX)
							.setValue(BadmintonNetBlock.POST, post)
							.setValue(BadmintonNetBlock.UPPER, false), setFlags);
					io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper.setBlockIfBreakable(
							world, p.above(2), ModBlocks.BADMINTON_NET.defaultBlockState()
							.setValue(BadmintonNetBlock.ALONG_X, alongX)
							.setValue(BadmintonNetBlock.POST, post)
							.setValue(BadmintonNetBlock.UPPER, true), setFlags);
				}
			}
		}
		BadmintonCourtGeometry.registerCourt(world, createSpec(corePos, alongX));
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Direction facing = ctx.getHorizontalDirection();
		boolean alongX = facing.getAxis() == Direction.Axis.X;
		BlockPos clicked = ctx.getClickedPos();
		BlockPos corePos = clicked.relative(facing, CENTER_U);
		BlockPos origin = originFromCenter(corePos, alongX);
		Level world = ctx.getLevel();

		for (int u = 0; u < LENGTH; u++) {
			for (int v = 0; v < WIDTH; v++) {
				BlockPos p = posFor(origin, alongX, u, v);
				if (!world.hasChunkAt(p)) return null;
				BlockState st = world.getBlockState(p);
				if (!world.isInWorldBounds(p) || !st.canBeReplaced() || !st.getFluidState().isEmpty()) {
					return null;
				}
				if (u == CENTER_U) {
					for (int dy = 1; dy <= 2; dy++) {
						BlockPos np = p.above(dy);
						BlockState nst = world.getBlockState(np);
						if (!world.isInWorldBounds(np) || !nst.canBeReplaced() || !nst.getFluidState().isEmpty()) {
							return null;
						}
					}
				}
			}
		}

		return this.defaultBlockState()
				.setValue(ALONG_X, alongX)
				.setValue(U_BAND, 5)
				.setValue(V_BAND, 2);
	}

	@Override
	public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(world, pos, state, placer, stack);
		if (world.isClientSide()) {
			return;
		}
		boolean alongX = state.getValue(ALONG_X);
		placeWholeCourt(world, pos, alongX, Block.UPDATE_CLIENTS);
		if (placer instanceof ServerPlayer) {
			BallSportsAdvancements.grant((ServerPlayer) placer, "place_table");
		}
	}

	@Override
	public void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean moved) {
		if (!isCourtPart(world.getBlockState(pos))) {
			clearWholeCourtFromAnyPart(world, pos, state);
		}
		super.affectNeighborsAfterRemoval(state, world, pos, moved);
	}

	public static boolean isCourtPart(BlockState state) {
		return state != null && (state.is(ModBlocks.BADMINTON_COURT) || state.is(ModBlocks.BADMINTON_CORE));
	}

	public static void clearWholeCourtFromAnyPart(Level world, BlockPos anyPos, BlockState partState) {
		if (world == null || world.isClientSide() || anyPos == null || CLEARING.get()) {
			return;
		}
		BlockPos floorPos = partState.is(ModBlocks.BADMINTON_NET)
				? (partState.getValue(BadmintonNetBlock.UPPER) ? anyPos.below(2) : anyPos.below())
				: anyPos;
		boolean alongX = partState.getValue(ALONG_X);
		BlockPos corePos = partState.is(ModBlocks.BADMINTON_CORE) ? floorPos
				: findCore(world, floorPos, alongX, partState.is(ModBlocks.BADMINTON_NET));
		if (corePos == null) return;
		BlockPos origin = originFromCenter(corePos, alongX);
		CLEARING.set(Boolean.TRUE);
		try {
			io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.notifyVenueBroken(
					world, Vec3.atCenterOf(corePos), 24.0);
			for (int u = 0; u < LENGTH; u++) {
				for (int v = 0; v < WIDTH; v++) {
					BlockPos p = posFor(origin, alongX, u, v);
					if (!world.hasChunkAt(p)) continue;
					if (!p.equals(anyPos) && isCourtPart(world.getBlockState(p))) {
						world.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
					}
					if (u == CENTER_U) {
						for (int dy = 1; dy <= 2; dy++) {
							BlockPos np = p.above(dy);
							if (!np.equals(anyPos) && world.getBlockState(np).is(ModBlocks.BADMINTON_NET)) {
								world.setBlock(np, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
							}
						}
					}
				}
			}
			BadmintonCourtGeometry.unregisterCourt(world, corePos);
		} finally {
			CLEARING.set(Boolean.FALSE);
		}
	}

	// A neighbouring court can be closer than the centre of the court being dismantled.
	private static BlockPos findCore(Level world, BlockPos floorPos, boolean alongX, boolean net) {
		int radius = net ? 0 : CENTER_U;
		for (int du = -radius; du <= radius; du++) {
			for (int dv = -CENTER_V; dv <= CENTER_V; dv++) {
				BlockPos candidate = posFor(floorPos, alongX, du, dv);
				if (!world.hasChunkAt(candidate)) continue;
				BlockState state = world.getBlockState(candidate);
				if (state.is(ModBlocks.BADMINTON_CORE) && state.getValue(ALONG_X) == alongX) return candidate;
			}
		}
		return null;
	}
}
