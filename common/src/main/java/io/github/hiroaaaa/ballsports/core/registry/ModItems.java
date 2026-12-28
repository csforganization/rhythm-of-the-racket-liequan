package io.github.hiroaaaa.ballsports.core.registry;
import io.github.hiroaaaa.ballsports.sport.volleyball.*;


import io.github.hiroaaaa.ballsports.core.item.BallSportsGuidebookItem;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongParlorBuilderItem;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiParlorBuilderItem;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonHallBuilderItem;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
import io.github.hiroaaaa.ballsports.sport.badminton.item.ShuttlecockItem;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsHallBuilderItem;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsRestCueItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PingPongEquipmentRegistry;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.GiantPingPongHallBuilderItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongBallItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongHallBuilderItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** 物品注册表。 */
public final class ModItems {

	/** 乒乓球拍：主手持有，左键挥拍击球，右键搓/削（玩家与女仆共用）。 */
	public static Item PINGPONG_PADDLE;

	/** 乒乓球（物品形态）：右键按住蓄力上抛，可以被球拍击打；使用消耗物品并在回合结束后飞回。 */
	public static Item PINGPONG_BALL;

	/** 乒乓球馆建造核心：右键一键搭建完整室内乒乓球馆与装备箱。 */
	public static Item PINGPONG_HALL_BUILDER;

	/** 巨型乒乓球馆建造核心：右键一键搭建 45×63×22 巨型赛事球馆与 19×31 巨型球台。 */
	public static Item GIANT_PINGPONG_HALL_BUILDER;

	/** 羽毛球拍（玩家与女仆共用）：支持染色与 1~9 档位 / 混合蓄力击球。 */
	public static Item BADMINTON_RACKET;

	/** 羽毛球（物品形态）：右键蓄力发球上抛，使用不消耗。 */
	public static Item VOLLEYBALL, VOLLEY_COURT, BEACH_COURT, VOLLEY_HALL;
	public static Item SHUTTLECOCK;

	/** 羽毛球馆建造核心：右键一键搭建 29×41×22 室内羽毛球馆与 13×25 标准球场。 */
	public static Item BADMINTON_HALL_BUILDER;

	/** 方庭牌屋建造卷轴：右键一键搭建 11×11×7 中式木构麻将牌屋（内置 3×3 自动麻将桌）。 */
	public static Item CARD_PARLOR;
	public static Item MAHJONG_PARLOR_BUILDER;
	public static Item XIANGQI_PARLOR;

	/** 球类运动图鉴：双页精装教程手册（右键打开查阅乒乓球、羽毛球、体力机制与配方）。 */
	public static Item PINGPONG_GUIDEBOOK;

	/** 台球杆、辅助杆与台球馆建造核心。 */
	public static Item BILLIARDS_CUE;
	public static Item BILLIARDS_REST_CUE;
	public static Item BILLIARDS_HALL_BUILDER;

	private ModItems() {
	}

	public static void register() {
		// 注册走 Registrar（延迟构造，避免 Forge 注册表已冻结报错）
		Registrar.item("pingpong_paddle", props -> new PingPongPaddleItem(props.stacksTo(1)), v -> PINGPONG_PADDLE = v);
		Registrar.item("pingpong_ball", props -> new PingPongBallItem(props.stacksTo(16)), v -> PINGPONG_BALL = v);
		Registrar.item("pingpong_hall_builder", props -> new PingPongHallBuilderItem(props.stacksTo(1)), v -> PINGPONG_HALL_BUILDER = v);
		Registrar.item("giant_pingpong_hall_builder", props -> new GiantPingPongHallBuilderItem(props.stacksTo(1)), v -> GIANT_PINGPONG_HALL_BUILDER = v);
		Registrar.item("badminton_racket", props -> new BadmintonRacketItem(props.stacksTo(1)), v -> BADMINTON_RACKET = v);
		Registrar.item("volleyball", VolleyballItem::new, i -> VOLLEYBALL = i);
		Registrar.item("beach_volleyball_court", props -> new VolleyBuilder(props, false, true), i -> BEACH_COURT = i);
		Registrar.item("volleyball_court", props -> new VolleyBuilder(props, false), i -> VOLLEY_COURT = i);
		Registrar.item("volleyball_hall", props -> new VolleyBuilder(props, true), i -> VOLLEY_HALL = i);
		Registrar.item("shuttlecock", props -> new ShuttlecockItem(props.stacksTo(16)), v -> SHUTTLECOCK = v);
		Registrar.item("badminton_hall_builder", props -> new BadmintonHallBuilderItem(props.stacksTo(1)), v -> BADMINTON_HALL_BUILDER = v);
		Registrar.item("card_parlor", props -> new io.github.hiroaaaa.ballsports.card.CardParlorBuilderItem(props.stacksTo(1)), v -> CARD_PARLOR = v);
		Registrar.item("mahjong_parlor_builder", props -> new MahjongParlorBuilderItem(props.stacksTo(1)), v -> MAHJONG_PARLOR_BUILDER = v);
		Registrar.item("xiangqi_parlor", props -> new XiangqiParlorBuilderItem(props.stacksTo(1)), v -> XIANGQI_PARLOR = v);
		Registrar.item("pingpong_guidebook", props -> new BallSportsGuidebookItem(props.stacksTo(1)), v -> PINGPONG_GUIDEBOOK = v);
		Registrar.item("billiards_cue", props -> new BilliardsCueItem(props.stacksTo(1)), v -> BILLIARDS_CUE = v);
		Registrar.item("billiards_rest_cue", props -> new BilliardsRestCueItem(props.stacksTo(1)), v -> BILLIARDS_REST_CUE = v);
		Registrar.item("billiards_hall_builder", props -> new BilliardsHallBuilderItem(props.stacksTo(1)), v -> BILLIARDS_HALL_BUILDER = v);

		PingPongEquipmentRegistry.register();
	}

	/** 判断物品栈是否属于乒乓球拍体系（含原版球拍与双面定制底板胶皮球拍）。 */
	public static boolean isPingPongPaddle(ItemStack stack) {
		return PingPongPaddleItem.isPingPongPaddle(stack);
	}
}
