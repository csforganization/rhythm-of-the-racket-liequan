package io.github.hiroaaaa.ballsports.core.registry;
import io.github.hiroaaaa.ballsports.sport.volleyball.*;


import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonCoreBlock;
import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonCourtBlock;
import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonNetBlock;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonCourtItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongCoreBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongNetBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongTableBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.PingPongTableBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.RacketWorkbenchBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RacketWorkbenchScreenHandler;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardScreenHandler;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import io.github.hiroaaaa.ballsports.card.CardTableBlock;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.CardTablePartBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongWageringScreenHandler;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlock;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.SnookerTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.SnookerTablePartBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** 方块注册表。 */
public final class ModBlocks {

	/** 乒乓球台：3×5 格多方块整桌结构。 */
	public static Block PINGPONG_TABLE;

	public static Item PINGPONG_TABLE_ITEM;

	/** 巨型乒乓球台：19×31 格多方块结构与中心锚点、0.90 格球网。 */
	public static Block GIANT_PINGPONG_TABLE;
	public static Item GIANT_PINGPONG_TABLE_ITEM;
	public static Block GIANT_PINGPONG_CORE;
	public static Block GIANT_PINGPONG_NET;

	/** 标准羽毛球场：13×25 格多方块地胶、中心锚点与 1.80 格镂空球网。 */
	public static Block BADMINTON_COURT;
	public static Item BADMINTON_COURT_ITEM;
	public static Block BADMINTON_CORE;
	public static Block BADMINTON_NET;

	/** 记分牌：支持双方准备开启 11 分制比赛。 */
	public static Block SCOREBOARD;

	public static Item SCOREBOARD_ITEM;

	/** 球拍制作台：支持双面贴胶、单面补胶与正反手换胶皮。 */
	public static Block RACKET_WORKBENCH;
	public static Item RACKET_WORKBENCH_ITEM;

	/** 自发光赛事级 PVC 运动地胶方块（亮度 15，兼顾原版与光影下赛场地面均光照明）。 */
	public static Block BLUE_COURT_FLOOR;
	public static Block CYAN_COURT_FLOOR;
	public static Block WHITE_COURT_FLOOR;
	public static Block RED_COURT_FLOOR;
	public static Block GREEN_COURT_FLOOR;
	public static Block ORANGE_COURT_FLOOR;

	public static BlockEntityType<ScoreboardBlockEntity> SCOREBOARD_BLOCK_ENTITY;
	public static BlockEntityType<GiantTableBlockEntity> GIANT_TABLE_BLOCK_ENTITY;

	/** 3x3 多方块麻将桌：中心主块、8 占位块与桌体 BlockEntity。 */
	public static Block CARD_TABLE;
	public static Item CARD_TABLE_ITEM;
	public static Block CARD_TABLE_PART;
	public static BlockEntityType<CardTableBlockEntity> CARD_TABLE_BLOCK_ENTITY;
	public static Block MAHJONG_TABLE;
	public static Item MAHJONG_TABLE_ITEM;
	public static Block MAHJONG_TABLE_PART;
	public static BlockEntityType<MahjongTableBlockEntity> MAHJONG_TABLE_BLOCK_ENTITY;
	/** 3x3 多方块中国象棋桌：中心主块、8 占位块与桌体 BlockEntity。 */
	public static Block XIANGQI_TABLE;
	public static Item XIANGQI_TABLE_ITEM;
	public static Block XIANGQI_TABLE_PART;
	public static BlockEntityType<XiangqiTableBlockEntity> XIANGQI_TABLE_BLOCK_ENTITY;

	/** 5x3 中式八球台球桌：中心主块、14 占位块与桌体 BlockEntity。 */
	public static Block BILLIARDS_TABLE;
	public static Item BILLIARDS_TABLE_ITEM;
	public static Block BILLIARDS_TABLE_PART;
	public static Block SNOOKER_TABLE;
	public static Item SNOOKER_TABLE_ITEM;
	public static Block SNOOKER_TABLE_PART;
	public static BlockEntityType<BilliardsTableBlockEntity> BILLIARDS_TABLE_BLOCK_ENTITY;

	private ModBlocks() {
	}

	private static Block createCourtFloor(BlockBehaviour.Properties props, MapColor mapColor) {
		return new Block(CourtFinish.floor(props, mapColor, SoundType.WOOL));
	}

	private static void registerBlockAndItem(String name, java.util.function.Function<BlockBehaviour.Properties, Block> blockFactory,
											 Consumer<Block> setter, Supplier<Block> blockGetter) {
		Registrar.block(name, blockFactory, setter);
		Registrar.item(name, props -> new BlockItem(blockGetter.get(), props.useBlockDescriptionPrefix()), item -> { });
	}

	public static Block HALL_WOOD, VOLLEY_WOOD, VOLLEY_NET, VOLLEY_FLOOR, BEACH_SAND, BEACH_BASE, VOLLEY_POST;

	public static void register() {
		Registrar.block("hall_wood", props -> new Block(CourtFinish.floor(props, MapColor.COLOR_ORANGE, SoundType.WOOD)), b -> HALL_WOOD = b);
		Registrar.block("volleyball_wood", props -> new Block(CourtFinish.volleyWood(props)), b -> VOLLEY_WOOD = b);
		Registrar.block("volleyball_post", props -> new VolleySurface.Post(props.strength(2).noOcclusion()), b -> VOLLEY_POST = b);
		Registrar.block("volleyball_net", props -> new VolleySurface.Net(props.strength(1).noOcclusion()), b -> VOLLEY_NET = b);
		Registrar.block("beach_sand", props -> new VolleySurface.Sand(VolleySurface.Sand.sandSettings(props)), b -> BEACH_SAND = b);
		Registrar.block("beach_base", props -> new VolleySurface(VolleySurface.baseSettings(props)), b -> BEACH_BASE = b);
		Registrar.block("volleyball_floor", props -> new VolleySurface(VolleySurface.floorSettings(props)), b -> VOLLEY_FLOOR = b);
		Registrar.block("pingpong_table", props -> new PingPongTableBlock(
				props
						.strength(1.0F)
						.sound(SoundType.WOOD)
						.noOcclusion()), v -> PINGPONG_TABLE = v);
		Registrar.item("pingpong_table", props -> new BlockItem(PINGPONG_TABLE, props.useBlockDescriptionPrefix()),
				v -> PINGPONG_TABLE_ITEM = v);
		Registrar.block("giant_pingpong_table", props -> new GiantPingPongTableBlock(
				props
						.strength(1.5F)
						.sound(SoundType.WOOD)
						.noOcclusion()), v -> GIANT_PINGPONG_TABLE = v);
		Registrar.item("giant_pingpong_table", props -> new BlockItem(GIANT_PINGPONG_TABLE, props.useBlockDescriptionPrefix()),
				v -> GIANT_PINGPONG_TABLE_ITEM = v);
		Registrar.block("giant_pingpong_core", props -> new GiantPingPongCoreBlock(
				props.overrideLootTable(GIANT_PINGPONG_TABLE.getLootTable())
						.strength(1.5F)
						.sound(SoundType.WOOD)
						.noOcclusion()), v -> GIANT_PINGPONG_CORE = v);
		Registrar.block("giant_pingpong_net", props -> new GiantPingPongNetBlock(
				props.overrideLootTable(GIANT_PINGPONG_TABLE.getLootTable())
						.strength(0.5F)
						.sound(SoundType.WOOL)
						.noOcclusion()), v -> GIANT_PINGPONG_NET = v);
		Registrar.block("badminton_court", props -> new BadmintonCourtBlock(
				CourtFinish.floor(props, MapColor.COLOR_GREEN, SoundType.WOOL)), v -> BADMINTON_COURT = v);
		Registrar.item("badminton_court", props -> new BadmintonCourtItem(BADMINTON_COURT, props.useBlockDescriptionPrefix()),
				v -> BADMINTON_COURT_ITEM = v);
		Registrar.block("badminton_core", props -> new BadmintonCoreBlock(
				CourtFinish.floor(props.overrideLootTable(BADMINTON_COURT.getLootTable()), MapColor.COLOR_GREEN, SoundType.WOOL)), v -> BADMINTON_CORE = v);
		Registrar.block("badminton_net", props -> new BadmintonNetBlock(
				props.overrideLootTable(BADMINTON_COURT.getLootTable())
						.strength(0.5F)
						.sound(SoundType.WOOL)
						.noOcclusion()), v -> BADMINTON_NET = v);
		Registrar.block("scoreboard", props -> new ScoreboardBlock(
				props
						.strength(1.0F)
						.sound(SoundType.WOOD)
						.noOcclusion()), v -> SCOREBOARD = v);
		Registrar.item("scoreboard", props -> new BlockItem(SCOREBOARD, props.useBlockDescriptionPrefix()),
				v -> SCOREBOARD_ITEM = v);
		Registrar.block("racket_workbench", props -> new RacketWorkbenchBlock(
				props
						.mapColor(MapColor.WOOD)
						.strength(2.5F)
						.sound(SoundType.WOOD)), v -> RACKET_WORKBENCH = v);
		Registrar.item("racket_workbench", props -> new BlockItem(RACKET_WORKBENCH, props.useBlockDescriptionPrefix()),
				v -> RACKET_WORKBENCH_ITEM = v);
		registerBlockAndItem("blue_court_floor", props -> createCourtFloor(props, MapColor.COLOR_BLUE),
				v -> BLUE_COURT_FLOOR = v, () -> BLUE_COURT_FLOOR);
		registerBlockAndItem("cyan_court_floor", props -> createCourtFloor(props, MapColor.COLOR_CYAN),
				v -> CYAN_COURT_FLOOR = v, () -> CYAN_COURT_FLOOR);
		registerBlockAndItem("white_court_floor", props -> createCourtFloor(props, MapColor.SNOW),
				v -> WHITE_COURT_FLOOR = v, () -> WHITE_COURT_FLOOR);
		registerBlockAndItem("red_court_floor", props -> createCourtFloor(props, MapColor.COLOR_RED),
				v -> RED_COURT_FLOOR = v, () -> RED_COURT_FLOOR);
		registerBlockAndItem("green_court_floor", props -> createCourtFloor(props, MapColor.COLOR_GREEN),
				v -> GREEN_COURT_FLOOR = v, () -> GREEN_COURT_FLOOR);
		registerBlockAndItem("orange_court_floor", props -> createCourtFloor(props, MapColor.COLOR_ORANGE),
				v -> ORANGE_COURT_FLOOR = v, () -> ORANGE_COURT_FLOOR);
		Registrar.blockEntityType("scoreboard",
				() -> BallSportsServices.PLATFORM.createBlockEntityType(ScoreboardBlockEntity::new, SCOREBOARD),
				v -> SCOREBOARD_BLOCK_ENTITY = v);
		Registrar.blockEntityType("giant_pingpong_table",
				() -> BallSportsServices.PLATFORM.createBlockEntityType(GiantTableBlockEntity::new, GIANT_PINGPONG_CORE),
				v -> GIANT_TABLE_BLOCK_ENTITY = v);
		Registrar.block("card_table", props -> new CardTableBlock(
				props
						.mapColor(MapColor.PLANT)
						.strength(1.5F)
						.sound(SoundType.WOOD)
						.dynamicShape().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).noOcclusion()), v -> CARD_TABLE = v);
		Registrar.item("card_table", props -> new BlockItem(CARD_TABLE, props.useBlockDescriptionPrefix()),
				v -> CARD_TABLE_ITEM = v);
		Registrar.block("card_table_part", props -> new CardTablePartBlock(
				props
						.mapColor(MapColor.PLANT)
						.strength(1.5F)
						.sound(SoundType.WOOD)
						.dynamicShape().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).noOcclusion()), v -> CARD_TABLE_PART = v);
		Registrar.blockEntityType("card_table",
				() -> BallSportsServices.PLATFORM.createBlockEntityType(CardTableBlockEntity::new, CARD_TABLE),
				v -> CARD_TABLE_BLOCK_ENTITY = v);
		Registrar.block("mahjong_table", props -> new MahjongTableBlock(
				props
						.mapColor(MapColor.PLANT)
						.strength(1.5F)
						.sound(SoundType.WOOD)
						.noOcclusion()), v -> MAHJONG_TABLE = v);
		Registrar.item("mahjong_table", props -> new BlockItem(MAHJONG_TABLE, props.useBlockDescriptionPrefix()),
				v -> MAHJONG_TABLE_ITEM = v);
		Registrar.block("mahjong_table_part", props -> new MahjongTablePartBlock(
				props
						.mapColor(MapColor.PLANT)
						.strength(1.5F)
						.sound(SoundType.WOOD)
						.noOcclusion()), v -> MAHJONG_TABLE_PART = v);
		Registrar.blockEntityType("mahjong_table",
				() -> BallSportsServices.PLATFORM.createBlockEntityType(MahjongTableBlockEntity::new, MAHJONG_TABLE),
				v -> MAHJONG_TABLE_BLOCK_ENTITY = v);
		Registrar.block("xiangqi_table", props -> new XiangqiTableBlock(
				props
						.mapColor(MapColor.WOOD)
						.strength(1.5F)
						.sound(SoundType.WOOD)
						.noOcclusion()), v -> XIANGQI_TABLE = v);
		Registrar.item("xiangqi_table", props -> new BlockItem(XIANGQI_TABLE, props.useBlockDescriptionPrefix()),
				v -> XIANGQI_TABLE_ITEM = v);
		Registrar.block("xiangqi_table_part", props -> new XiangqiTablePartBlock(
				props
						.mapColor(MapColor.WOOD)
						.strength(1.5F)
						.sound(SoundType.WOOD)
						.noOcclusion()), v -> XIANGQI_TABLE_PART = v);
		Registrar.blockEntityType("xiangqi_table",
				() -> BallSportsServices.PLATFORM.createBlockEntityType(XiangqiTableBlockEntity::new, XIANGQI_TABLE),
				v -> XIANGQI_TABLE_BLOCK_ENTITY = v);
		Registrar.block("billiards_table", props -> new BilliardsTableBlock(
				props
						.mapColor(MapColor.EMERALD)
						.strength(1.5F)
						.sound(SoundType.WOOD)
						.noOcclusion()), v -> BILLIARDS_TABLE = v);
		Registrar.item("billiards_table", props -> new BlockItem(BILLIARDS_TABLE, props.useBlockDescriptionPrefix()),
				v -> BILLIARDS_TABLE_ITEM = v);
		Registrar.block("billiards_table_part", props -> new BilliardsTablePartBlock(
				props
						.mapColor(MapColor.EMERALD)
						.strength(1.5F)
						.sound(SoundType.WOOD)
						.noOcclusion()), v -> BILLIARDS_TABLE_PART = v);
		Registrar.block("snooker_table", props -> new SnookerTableBlock(
				props
						.mapColor(MapColor.EMERALD)
						.strength(1.8F)
						.sound(SoundType.WOOD)
						.noOcclusion()), v -> SNOOKER_TABLE = v);
		Registrar.item("snooker_table", props -> new BlockItem(SNOOKER_TABLE, props.useBlockDescriptionPrefix()),
				v -> SNOOKER_TABLE_ITEM = v);
		Registrar.block("snooker_table_part", props -> new SnookerTablePartBlock(
				props
						.mapColor(MapColor.EMERALD)
						.strength(1.8F)
						.sound(SoundType.WOOD)
						.noOcclusion()), v -> SNOOKER_TABLE_PART = v);
		Registrar.blockEntityType("billiards_table",
				() -> BallSportsServices.PLATFORM.createBlockEntityType(
						BilliardsTableBlockEntity::new, BILLIARDS_TABLE, SNOOKER_TABLE),
				v -> BILLIARDS_TABLE_BLOCK_ENTITY = v);
		ScoreboardScreenHandler.register();
		RacketWorkbenchScreenHandler.register();
		MahjongWageringScreenHandler.register();
	}
}
