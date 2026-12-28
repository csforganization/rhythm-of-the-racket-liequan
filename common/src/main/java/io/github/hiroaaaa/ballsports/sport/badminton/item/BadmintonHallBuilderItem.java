package io.github.hiroaaaa.ballsports.sport.badminton.item;

import net.minecraft.world.item.component.TooltipDisplay;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.util.HallPlacement;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.SportType;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements;
import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonCourtBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
 * 专业级室内羽毛球赛事馆建造核心（35 宽 × 47 长 × 24 高）：
 * - 中央严格铺设 13×25 标准羽毛球场，四面保留 >= 4 格纯平无障碍缓冲跑动区（|u| <= 16.5, |w| <= 10.5 无任何台阶阻挡）；
 * - 室内净高 23 格，防眩光深色端墙 + 木格栅吸音饰面 + 钢结构桁架吊顶 + 双侧悬吊灯箱（绝不在球场正上刺眼）；
 * - 配套裁判高椅、发球裁判席、选手休息长椅、补给箱、3~4 层阶梯观众看台与双开门玻璃门厅。
 */
public class BadmintonHallBuilderItem extends Item {

	public static final int HALF_WIDTH = 17;
	public static final int DEPTH = 47;
	public static final int HEIGHT = 24;
	public static final int CENTER_DEPTH = 24;
	private static final StructureBuilderHelper.Spec SPEC = new StructureBuilderHelper.Spec(
			1, DEPTH, HALF_WIDTH, -1, HEIGHT, CENTER_DEPTH, 2, 1,
			64, 8.0, 2.0, 8.0, 0.9F, 1.05F, 0.85F, 1.25F);

	public BadmintonHallBuilderItem(Properties settings) {
		super(settings);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
		tooltip.accept(Component.translatable("item.ballsports.badminton_hall_builder.tip1").withStyle(ChatFormatting.AQUA));
		tooltip.accept(Component.translatable("item.ballsports.badminton_hall_builder.tip2").withStyle(ChatFormatting.GRAY));
	}

	@Override
	public InteractionResult use(Level world, Player user, InteractionHand hand) {
		return StructureBuilderHelper.handleUse(
				this, world, user, hand, SPEC,
				Component.translatable("message.ballsports.hall_out_of_bounds"),
				Component.translatable("message.ballsports.card_parlor_blocked"),
				Component.translatable("message.ballsports.badminton_hall_built"),
				false, null,
				StructureBuilderHelper.allowSkipExceptCore(CENTER_DEPTH, 0),
				(serverWorld, player, base, forward, right) -> {
					buildBadmintonHall(serverWorld, base, forward, right);
					return true;
				},
				"build_hall");
	}

	public static void buildBadmintonHall(ServerLevel world, BlockPos base, Direction forward, Direction right) {
		HallPlacement placement = new HallPlacement(world, Block.UPDATE_CLIENTS);
		BlockState air = Blocks.AIR.defaultBlockState();
		BlockState foundation = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
		BlockState greenMat = ModBlocks.GREEN_COURT_FLOOR.defaultBlockState();
		BlockState blueMat = ModBlocks.BLUE_COURT_FLOOR.defaultBlockState();
		BlockState whiteMat = ModBlocks.WHITE_COURT_FLOOR.defaultBlockState();
		BlockState woodFloor = ModBlocks.HALL_WOOD.defaultBlockState();
		BlockState darkWoodFloor = ModBlocks.CYAN_COURT_FLOOR.defaultBlockState();
		BlockState darkWall = Blocks.DEEPSLATE_TILES.defaultBlockState();
		BlockState grayWall = Blocks.CONCRETE.gray().defaultBlockState();
		BlockState woodAcoustic = Blocks.STRIPPED_OAK_WOOD.defaultBlockState();
		BlockState steelColumn = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
		BlockState trussBeam = Blocks.SMOOTH_STONE.defaultBlockState();
		BlockState trussWeb = Blocks.IRON_BARS.defaultBlockState();
		BlockState roofPanel = Blocks.CONCRETE.gray().defaultBlockState();
		BlockState clerestoryGlass = Blocks.STAINED_GLASS.lightBlue().defaultBlockState();
		BlockState roofSkylight = Blocks.GLASS.defaultBlockState();
		BlockState lightBlock = Blocks.SEA_LANTERN.defaultBlockState();
		BlockState lobbyGlass = Blocks.STAINED_GLASS.lightBlue().defaultBlockState();

		// 1. 地基、分层专业地胶+实木地板、空间清空、防眩光墙体与钢结构桁架屋顶
		for (int d = 1; d <= DEPTH; d++) {
			boolean isFront = d == 1;
			boolean isBack = d == DEPTH;
			for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
				boolean isSide = Math.abs(w) == HALF_WIDTH;

				placement.set(offset(base, forward, right, d, w, -1), foundation);

				// |u| <= 16 (d in [8..40]) 且 |w| <= 10 区域保持纯平无障碍缓冲跑动区
				boolean inApron = d >= 8 && d <= 40 && Math.abs(w) <= 10;
				boolean apronBorder = inApron && (d == 8 || d == 40 || Math.abs(w) == 10);
				boolean apronCorner = inApron && ((d == 8 || d == 40) && Math.abs(w) == 10);
				boolean inLobbyTrack = d >= 2 && d <= 6 && Math.abs(w) <= 3;
				BlockState floorState;
				if (apronCorner) {
					floorState = whiteMat;
				} else if (apronBorder) {
					floorState = blueMat;
				} else if (inApron) {
					floorState = greenMat;
				} else if (inLobbyTrack) {
					floorState = (d == 2 || Math.abs(w) == 3) ? darkWoodFloor : woodFloor;
				} else if (((d + w) & 1) == 0 && Math.abs(w) >= 11 && Math.abs(w) <= 12) {
					floorState = darkWoodFloor;
				} else {
					floorState = woodFloor;
				}
				placement.set(offset(base, forward, right, d, w, 0), floorState);

				for (int y = 1; y < HEIGHT; y++) {
					placement.set(offset(base, forward, right, d, w, y), air);
				}

				if (isFront || isBack || isSide) {
					boolean frontDoorOpening = (isFront || isBack) && Math.abs(w) <= 2;
					boolean frontLobbyGlass = isFront && Math.abs(w) >= 3 && Math.abs(w) <= 8;
					boolean cornerOrSteelPost = (isFront || isBack) && (Math.abs(w) == HALF_WIDTH || Math.abs(w) % 6 == 0)
							|| isSide && (d == 1 || d == DEPTH || (d - 8) % 8 == 0);
					boolean verticalWoodRib = (isBack || isSide) && !cornerOrSteelPost && ((isBack ? Math.abs(w) : d) % 2 == 0);

					for (int y = 1; y < HEIGHT; y++) {
						if (frontDoorOpening && y <= 4) {
							continue;
						}
						BlockState ws;
						if (cornerOrSteelPost) {
							ws = steelColumn;
						} else if (frontLobbyGlass && y >= 1 && y <= 5) {
							ws = lobbyGlass;
						} else if (y >= 14 && y <= 19 && (isSide || Math.abs(w) > 6)) {
							ws = clerestoryGlass;
						} else if (y <= 3) {
							ws = y == 3 ? Blocks.STRIPPED_SPRUCE_WOOD.defaultBlockState()
									: (Math.abs(w) <= 9 && !isSide ? Blocks.WOOL.blue() : Blocks.DYED_TERRACOTTA.cyan()).defaultBlockState();
						} else if (verticalWoodRib && y <= 14) {
							ws = woodAcoustic;
						} else {
							ws = (y >= 19) ? darkWall : grayWall;
						}
						placement.set(offset(base, forward, right, d, w, y), ws);
					}
				}

				boolean mainTruss = (d == 1 || d == DEPTH || d == 8 || d == 16 || d == 24 || d == 32 || d == 40);
				boolean centerSkylightStrip = !isFront && !isBack && !isSide && (Math.abs(w) <= 2 || Math.abs(w) >= 12 && Math.abs(w) <= 14) && d >= 3 && d <= 45;
				BlockState roofState;
				if (mainTruss || isSide || Math.abs(w) == 11) {
					roofState = steelColumn;
				} else if (centerSkylightStrip) {
					roofState = roofSkylight;
				} else {
					roofState = roofPanel;
				}
				placement.set(offset(base, forward, right, d, w, HEIGHT), roofState);
			}
		}

		// 2. 钢结构屋架横梁与双侧无眩光悬吊灯带（灯具设在场边 |w|=10/11 两侧，正上方不刺眼）
		for (int d : new int[]{8, 16, 24, 32, 40}) {
			for (int w = -HALF_WIDTH + 1; w <= HALF_WIDTH - 1; w++) {
				placement.set(offset(base, forward, right, d, w, HEIGHT - 1), trussBeam);
				if (Math.abs(w) % 2 == 0) {
					placement.set(offset(base, forward, right, d, w, HEIGHT - 2), trussWeb);
				}
			}
		}
		BlockState darkLouvre = Blocks.DARK_OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.OPEN, true);
		for (int d = 10; d <= 38; d += 2) {
			for (int sideSign : new int[]{-1, 1}) {
				int wLamp = sideSign * 10;
				BlockPos rodTop = offset(base, forward, right, d, wLamp, HEIGHT - 2);
				BlockPos lampPos = offset(base, forward, right, d, wLamp, HEIGHT - 3);
				placement.set(rodTop, trussWeb);
				placement.set(lampPos, lightBlock);
				placement.set(offset(base, forward, right, d, wLamp - sideSign, HEIGHT - 3),
						darkLouvre.setValue(TrapDoorBlock.FACING, sideSign > 0 ? right.getOpposite() : right));
			}
		}

		// 3. 前门玻璃双开入口雨棚与大厅踏步
		// Recess the portals inside the protected footprint. Keep the full approach clear.
		for (int d : new int[]{1, DEPTH}) {
			for (int w = -4; w <= 4; w++) {
				placement.set(offset(base,forward,right,d,w,5), woodAcoustic);
				placement.set(offset(base,forward,right,d,w,6), Math.abs(w)==4 ? lightBlock : steelColumn);
				if (Math.abs(w)==3) for (int y=1;y<=4;y++)
					placement.set(offset(base,forward,right,d,w,y),woodAcoustic);
			}
		}
		for (int d : new int[]{8,16,24,32,40}) {
			for (int sign : new int[]{-1,1}) {
				for (int w=11;w<=16;w++) {
					int y=HEIGHT-3-(w-11)/2;
					placement.set(offset(base,forward,right,d,sign*w,y),woodAcoustic);
					for (int k=y+1;k<HEIGHT-1;k++)
						placement.set(offset(base,forward,right,d,sign*w,k),trussWeb);
				}
			}
		}
		for (int d=2;d<DEPTH;d++) {
			for (int sign : new int[]{-1,1}) {
				placement.set(offset(base,forward,right,d,sign*14,HEIGHT-2),Blocks.STRIPPED_SPRUCE_WOOD.defaultBlockState());
				if ((d%4)==2) placement.set(offset(base,forward,right,d,sign*14,HEIGHT-3),lightBlock);
			}
		}
		// Equipment bays at the far end leave a central exit and clear run-off behind both baselines.
		for (int sign : new int[]{-1,1}) {
			for (int w=5;w<=10;w++) {
				BlockPos rack=offset(base,forward,right,45,sign*w,1);
				placement.set(rack,Blocks.SPRUCE_PLANKS.defaultBlockState());
				placement.set(rack.above(3),Blocks.DARK_OAK_SLAB.defaultBlockState());
				if (w==5 || w==10) {
					placement.set(rack.above(),woodAcoustic);
					placement.set(rack.above(2),woodAcoustic);
				} else {
					placement.set(rack.above(),(w==6 ? Blocks.CAULDRON : Blocks.BARREL).defaultBlockState());
					placement.set(rack.above(2),(w==6 ? Blocks.STAINED_GLASS.lightBlue() : Blocks.CARPET.white()).defaultBlockState());
				}
				placement.set(offset(base,forward,right,43,sign*w,1),
						Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING,forward));
			}
		}
		boolean alongX = forward.getAxis() == Direction.Axis.X;
		BlockPos courtCorePos = offset(base, forward, right, CENTER_DEPTH, 0, 0);
		BadmintonCourtBlock.placeWholeCourt(world, courtCorePos, alongX, Block.UPDATE_CLIENTS);

		// 5. 四周低矮赛事围挡/广告挡板（严格退在 |w|=11、d=7、d=41 外圈，绝不侵入缓冲跑动区）
		BlockState barrierSlab = Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
		for (int w = -10; w <= 10; w++) {
			if (Math.abs(w) > 2) {
				placement.set(offset(base, forward, right, 7, w, 1), barrierSlab);
			}
			placement.set(offset(base, forward, right, 41, w, 1), barrierSlab);
		}
		for (int d = 8; d <= 40; d++) {
			for (int sideSign : new int[]{-1, 1}) {
				// 留出网柱通道、裁判椅与休息区开口
				if (Math.abs(d - CENTER_DEPTH) <= 1 || (d >= 14 && d <= 17) || (d >= 31 && d <= 34)) {
					continue;
				}
				placement.set(offset(base, forward, right, d, sideSign * 11, 1), barrierSlab);
			}
		}

		// 6. 3~4 层阶梯观众看台（左右两侧 w = -16..-13 与 +13..+16，带中部/两侧过道阶梯）
		BlockState redSeat = Blocks.CONCRETE.red().defaultBlockState();
		BlockState blueSeat = Blocks.CONCRETE.blue().defaultBlockState();
		BlockState stairSeatBase = Blocks.POLISHED_ANDESITE_STAIRS.defaultBlockState();
		BlockState aisleStep = Blocks.SMOOTH_QUARTZ_STAIRS.defaultBlockState();
		for (int d = 10; d <= 38; d++) {
			boolean isAisle = (d == 17 || d == 24 || d == 31);
			for (int sideSign : new int[]{-1, 1}) {
				Direction faceCourt = sideSign < 0 ? right : right.getOpposite();
				for (int tier = 0; tier < 4; tier++) {
					int wStand = sideSign * (13 + tier);
					int topY = 1 + tier;
					for (int fy = 1; fy < topY; fy++) {
						placement.set(offset(base, forward, right, d, wStand, fy), foundation);
					}
					if (isAisle) {
						placement.set(offset(base, forward, right, d, wStand, topY),
								aisleStep.setValue(StairBlock.FACING, faceCourt.getOpposite()));
					} else {
						BlockState seatMat = (d % 4 < 2) ? stairSeatBase.setValue(StairBlock.FACING, faceCourt)
								: ((sideSign < 0 ? redSeat : blueSeat));
						placement.set(offset(base, forward, right, d, wStand, topY), seatMat);
					}
				}
				// 看台护栏（第 4 层后沿与前后两端的台阶端墙）
				if (d == 10 || d == 38) {
					placement.set(offset(base, forward, right, d, sideSign * 13, 2), Blocks.IRON_BARS.defaultBlockState());
					placement.set(offset(base, forward, right, d, sideSign * 14, 3), Blocks.IRON_BARS.defaultBlockState());
					placement.set(offset(base, forward, right, d, sideSign * 15, 4), Blocks.IRON_BARS.defaultBlockState());
					placement.set(offset(base, forward, right, d, sideSign * 16, 5), Blocks.IRON_BARS.defaultBlockState());
				}
			}
		}

		// 7. 裁判高椅（左侧中线 w=-11, d=24）、发球裁判席（右侧中线 w=+11, d=24）及 21 分制记分牌（w=+11, d=21）
		placement.set(offset(base, forward, right, CENTER_DEPTH, -11, 1), Blocks.DARK_OAK_FENCE.defaultBlockState());
		placement.set(offset(base, forward, right, CENTER_DEPTH, -11, 2), Blocks.SMOOTH_QUARTZ.defaultBlockState());
		placement.set(offset(base, forward, right, CENTER_DEPTH, -11, 3),
				Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, right));
		placement.set(offset(base, forward, right, CENTER_DEPTH, -12, 1),
				Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, right.getOpposite()));
		placement.set(offset(base, forward, right, CENTER_DEPTH, -12, 2),
				Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, right.getOpposite()));

		placement.set(offset(base, forward, right, CENTER_DEPTH, 11, 1),
				Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, right.getOpposite()));

		BlockPos boardStand = offset(base, forward, right, CENTER_DEPTH - 3, 11, 1);
		placement.set(boardStand, Blocks.SMOOTH_QUARTZ.defaultBlockState());
		BlockPos boardPos = boardStand.above();
		StructureBuilderHelper.setBlockIfBreakable(world, boardPos, ModBlocks.SCOREBOARD.defaultBlockState()
				.setValue(ScoreboardBlock.FACING, right.getOpposite()), Block.UPDATE_ALL);
		BlockEntity boardBe = LoadedBlocks.entity(world, boardPos);
		if (boardBe instanceof ScoreboardBlockEntity) {
			((ScoreboardBlockEntity) boardBe).configureForBadminton();
		}

		// 8. 球员休息席、教练席与球场绿化盆栽（全置于 |w|=11..12 边侧与入口大厅）
		for (int benchStart : new int[]{14, 31}) {
			for (int sideSign : new int[]{-1, 1}) {
				Direction faceCourt = sideSign < 0 ? right : right.getOpposite();
				for (int bd = 0; bd <= 2; bd++) {
					placement.set(offset(base, forward, right, benchStart + bd, sideSign * 12, 1),
							Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, faceCourt));
				}
				// 教练席
				placement.set(offset(base, forward, right, benchStart + 3, sideSign * 12, 1),
						Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, faceCourt));
			}
		}
		// 绿化盆栽（门厅内角与后场外角）
		for (int dPlant : new int[]{3, 44}) {
			for (int wPlant : new int[]{-11, 11}) {
				placement.set(offset(base, forward, right, dPlant, wPlant, 1), Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
				placement.set(offset(base, forward, right, dPlant, wPlant, 2), Blocks.AZALEA_LEAVES.defaultBlockState());
				placement.set(offset(base, forward, right, dPlant, wPlant, 3), Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState());
			}
		}

		// 9. 入口双侧补给箱 & 场边选手装备箱（水瓶/白色毛巾羊毛/球拍/羽毛球/图鉴）
		for (int wChest : new int[]{-5, 5}) {
			BlockPos cp = offset(base, forward, right, 3, wChest, 1);
			if (!io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper.setBlockIfBreakable(
					world, cp, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, forward), Block.UPDATE_ALL)) {
				continue;
			}
			BlockEntity be = LoadedBlocks.entity(world, cp);
			if (be instanceof ChestBlockEntity) {
				ChestBlockEntity chest = (ChestBlockEntity) be;
				chest.setItem(0, new ItemStack(ModItems.BADMINTON_RACKET, 2));
				chest.setItem(1, BadmintonRacketItem.dyedStack(0x10B981));
				chest.setItem(2, BadmintonRacketItem.dyedStack(0xF59E0B));
				chest.setItem(3, BadmintonRacketItem.dyedStack(0xEC4899));
				chest.setItem(4, new ItemStack(ModItems.SHUTTLECOCK, 16));
				chest.setItem(5, new ItemStack(ModItems.PINGPONG_GUIDEBOOK));
			}
		}
		for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
			int wSide = sideIdx == 0 ? -12 : 12;
			int dSide = sideIdx == 0 ? 13 : 35;
			BlockPos benchChest = offset(base, forward, right, dSide, wSide, 1);
			if (!io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper.setBlockIfBreakable(
					world, benchChest, Blocks.CHEST.defaultBlockState()
							.setValue(ChestBlock.FACING, wSide < 0 ? right : right.getOpposite()), Block.UPDATE_ALL)) {
				continue;
			}
			BlockEntity be = LoadedBlocks.entity(world, benchChest);
			if (be instanceof ChestBlockEntity) {
				ChestBlockEntity chest = (ChestBlockEntity) be;
				chest.setItem(0, new ItemStack(Items.WOOL.white(), 4));
				chest.setItem(1, new ItemStack(Items.GLASS_BOTTLE, 4));
				chest.setItem(2, new ItemStack(ModItems.SHUTTLECOCK, 12));
				chest.setItem(3, new ItemStack(ModItems.BADMINTON_RACKET, 2));
			}
		}
		placement.finish();
	}

	public static boolean inside(int depth, int width, int height) {
		return depth >= 1 && depth <= DEPTH && Math.abs(width) <= HALF_WIDTH && height >= -1 && height <= HEIGHT;
	}

	private static BlockPos offset(BlockPos base, Direction forward, Direction right, int d, int w, int y) {
		if (!inside(d,w,y)) throw new IllegalArgumentException("Hall placement outside checked volume");
		return base.relative(forward, d).relative(right, w).above(y);
	}
}
