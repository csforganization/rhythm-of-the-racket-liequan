package io.github.hiroaaaa.ballsports.sport.pingpong.item;


import net.minecraft.world.item.component.TooltipDisplay;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.util.HallPlacement;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongTableBlock;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 巨型乒乓球馆建造核心（65 宽 × 87 长 × 28 高）：
 * 内置 19×31 镂空薄台面巨型乒乓球台与 0.90 格球网、发光 PVC 赛事地胶、
 * 左右各 20+ 格、端线后各 25+ 格充裕飞奔缓冲区、28 格挑高广角天窗顶棚、预设「无规则模式」记分牌与补给箱。
 */
public class GiantPingPongHallBuilderItem extends Item {

	public static final int HALF_WIDTH = 32;
	public static final int DEPTH = 87;
	public static final int HEIGHT = 28;
	public static final int CENTER_DEPTH = 44;
	private static final StructureBuilderHelper.Spec SPEC = new StructureBuilderHelper.Spec(
			1, DEPTH, HALF_WIDTH, -1, HEIGHT, CENTER_DEPTH, 3, 1,
			96, 14.0, 3.0, 14.0, 1.0F, 0.90F, 0.90F, 1.15F);

	public GiantPingPongHallBuilderItem(Properties settings) {
		super(settings);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
		tooltip.accept(Component.translatable("item.ballsports.giant_pingpong_hall_builder.tip1").withStyle(ChatFormatting.GOLD));
		tooltip.accept(Component.translatable("item.ballsports.giant_pingpong_hall_builder.tip2").withStyle(ChatFormatting.GRAY));
	}

	@Override
	public InteractionResult use(Level world, Player user, InteractionHand hand) {
		return StructureBuilderHelper.handleUse(
				this, world, user, hand, SPEC,
				Component.translatable("message.ballsports.hall_out_of_bounds"),
				Component.translatable("message.ballsports.card_parlor_blocked"),
				Component.translatable("message.ballsports.giant_hall_built"),
				false, null, StructureBuilderHelper.allowSkipExceptCore(CENTER_DEPTH, 1),
				(serverWorld, player, base, forward, right) -> {
					buildGiantHall(serverWorld, base, forward, right);
					return true;
				},
				"build_hall");
	}

	private static void buildGiantHall(ServerLevel world, BlockPos base, Direction forward, Direction right) {
		HallPlacement placement = new HallPlacement(world, Block.UPDATE_CLIENTS);
		BlockState air = Blocks.AIR.defaultBlockState();
		BlockState baseStone = Blocks.STONE_BRICKS.defaultBlockState();
		BlockState blueFloor = ModBlocks.BLUE_COURT_FLOOR.defaultBlockState();
		BlockState cyanFloor = ModBlocks.CYAN_COURT_FLOOR.defaultBlockState();
		BlockState whiteFloor = ModBlocks.WHITE_COURT_FLOOR.defaultBlockState();
		BlockState orangeFloor = ModBlocks.ORANGE_COURT_FLOOR.defaultBlockState();
		BlockState wallLower = Blocks.SMOOTH_QUARTZ.defaultBlockState();
		BlockState wallUpper = Blocks.STAINED_GLASS.lightBlue().defaultBlockState();
		BlockState pillar = Blocks.CONCRETE.gray().defaultBlockState();
		BlockState barrier = Blocks.WOOL.blue().defaultBlockState();
		BlockState roofGlass = Blocks.GLASS.defaultBlockState();
		BlockState roofBeam = Blocks.QUARTZ_PILLAR.defaultBlockState();
		BlockState roofLight = Blocks.SEA_LANTERN.defaultBlockState();

		// 1. 地基、发光赛事地胶、内部挑空、外墙幕墙与 28 格高全透天窗顶棚（全程使用 NOTIFY_LISTENERS 避免级联卡顿）
		for (int d = 1; d <= DEPTH; d++) {
			boolean isFront = d == 1;
			boolean isBack = d == DEPTH;
			for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
				boolean isSide = Math.abs(w) == HALF_WIDTH;

				placement.set(offset(base, forward, right, d, w, -1), baseStone);

				boolean inArena = d >= 4 && d <= DEPTH - 3 && Math.abs(w) <= 29;
				boolean arenaBorder = inArena && (d == 4 || d == DEPTH - 3 || Math.abs(w) == 29);
				boolean underTable = d >= (CENTER_DEPTH - 15) && d <= (CENTER_DEPTH + 15) && Math.abs(w) <= 9;
				boolean outerTrim = d == 2 || d == DEPTH - 1 || Math.abs(w) == HALF_WIDTH - 1;

				BlockState floorState;
				if (arenaBorder) {
					floorState = whiteFloor;
				} else if (underTable) {
					floorState = cyanFloor;
				} else if (inArena) {
					floorState = blueFloor;
				} else if (outerTrim) {
					floorState = orangeFloor;
				} else {
					floorState = Blocks.DARK_OAK_PLANKS.defaultBlockState();
				}
				placement.set(offset(base, forward, right, d, w, 0), floorState);

				for (int y = 1; y < HEIGHT; y++) {
					placement.set(offset(base, forward, right, d, w, y), air);
				}

				// 吸能低弹围挡（赛场边界外圈，入口通道预留）
				boolean barrierRing = (d == 3 || d == DEPTH - 2) && Math.abs(w) <= 30
						|| Math.abs(w) == 30 && d >= 3 && d <= DEPTH - 2;
				boolean entranceGap = d == 3 && Math.abs(w) <= 4;
				if (barrierRing && !entranceGap) {
					placement.set(offset(base, forward, right, d, w, 1), barrier);
				}

				// 四周幕墙与隔柱
				if (isFront || isBack || isSide) {
					boolean entrance = isFront && Math.abs(w) <= 4;
					boolean cornerOrPost = (isFront || isBack) && (Math.abs(w) == HALF_WIDTH || Math.abs(w) % 16 == 0)
							|| isSide && (d == 1 || d == DEPTH || (d - 1) % 14 == 0);
					for (int y = 1; y < HEIGHT; y++) {
						if (entrance && y <= 6) {
							continue;
						}
						BlockState ws = cornerOrPost ? pillar : (y <= 4 || y >= HEIGHT - 2 ? wallLower : wallUpper);
						placement.set(offset(base, forward, right, d, w, y), ws);
					}
				}

				// 28 格挑高天窗与均布照明条带（高空航拍无遮挡）
				boolean beamLine = isFront || isBack || isSide || d == 15 || d == 29 || d == 44 || d == 59 || d == 73 || Math.abs(w) == 16;
				boolean lightStrip = !isFront && !isBack && !isSide
						&& ((d == 10 || d == 22 || d == 36 || d == 52 || d == 66 || d == 78) && Math.abs(w) <= 27
						|| (Math.abs(w) == 22 && d >= 8 && d <= 80 && d % 6 == 0));
				BlockState roofState = lightStrip ? roofLight : (beamLine ? roofBeam : roofGlass);
				placement.set(offset(base, forward, right, d, w, HEIGHT), roofState);
			}
		}

		// 2. 入口迎宾踏板
		for (int w = -4; w <= 4; w++) {
			placement.set(offset(base, forward, right, 0, w, 0), Blocks.SMOOTH_QUARTZ.defaultBlockState());
		}

		// 3. 中央 19×31 巨型乒乓球台 + 0.90 格球网（d=29..59, w=-9..9）
		boolean alongX = forward.getAxis() == Direction.Axis.X;
		BlockPos tableCorePos = offset(base, forward, right, CENTER_DEPTH, 0, 1);
		GiantPingPongTableBlock.placeWholeTable(world, tableCorePos, alongX, Block.UPDATE_CLIENTS);

		// 4. 场边预设「无规则大乱斗」记分牌（置于中线旁 w=16，远离跑动区且高空可见）
		BlockPos boardStand = offset(base, forward, right, CENTER_DEPTH, 16, 1);
		placement.set(boardStand, Blocks.SMOOTH_QUARTZ.defaultBlockState());
		BlockPos boardPos = boardStand.above();
		StructureBuilderHelper.setBlockIfBreakable(world, boardPos, ModBlocks.SCOREBOARD.defaultBlockState()
				.setValue(ScoreboardBlock.FACING, right.getOpposite()), Block.UPDATE_ALL);
		BlockEntity boardBe = LoadedBlocks.entity(world, boardPos);
		if (boardBe instanceof ScoreboardBlockEntity) {
			((ScoreboardBlockEntity) boardBe).switchToNoRulesMode(11);
		}

		// 5. 入口两侧大型球拍/球补给箱
		for (int wChest : new int[]{-8, -5, 5, 8}) {
			BlockPos cp = offset(base, forward, right, 2, wChest, 1);
			StructureBuilderHelper.setBlockIfBreakable(world, cp,
					Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, forward), Block.UPDATE_ALL);
			BlockEntity be = LoadedBlocks.entity(world, cp);
			if (be instanceof ChestBlockEntity) {
				ChestBlockEntity chest = (ChestBlockEntity) be;
				chest.setItem(0, io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem.presetViscariaStandard());
				chest.setItem(1, io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem.presetFanZhendongPower());
				chest.setItem(2, PingPongPaddleItem.dyedStack(0xB22222));
				chest.setItem(3, PingPongPaddleItem.dyedStack(0x2563EB));
				chest.setItem(4, new ItemStack(ModItems.PINGPONG_BALL, 16));
				chest.setItem(5, new ItemStack(ModItems.PINGPONG_GUIDEBOOK));
			}
		}
		placement.finish();
	}

	private static BlockPos offset(BlockPos base, Direction forward, Direction right, int d, int w, int y) {
		return base.relative(forward, d).relative(right, w).above(y);
	}
}
