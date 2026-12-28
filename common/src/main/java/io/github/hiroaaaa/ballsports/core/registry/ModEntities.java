package io.github.hiroaaaa.ballsports.core.registry;
import io.github.hiroaaaa.ballsports.sport.volleyball.*;


import io.github.hiroaaaa.ballsports.sport.badminton.entity.ShuttlecockEntity;
import io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

/** 实体类型注册（跨 Fabric / Forge 通用）。 */
public final class ModEntities {

	/**
	 * 乒乓球实体。
	 * - trackRangeBlocks = 128：128 格内可见
	 * - trackedUpdateRate = 1：每 tick 同步一次位置（球很快，慢了会瞬移）
	 */
	public static EntityType<PingPongBallEntity> PINGPONG_BALL;

	/** 羽毛球实体：气动阻力 + 高远/扣杀空气切变，trackRange = 128，每 tick 同步。 */
	public static EntityType<ShuttlecockEntity> SHUTTLECOCK;

	/** 麻将桌通用座位实体（隐形，兼容玩家与女仆入座）。 */
	public static EntityType<MahjongSeatEntity> MAHJONG_SEAT;

	public static EntityType<CardSeatEntity> CARD_SEAT;

	/** 象棋桌双人座位实体（隐形，兼容玩家与女仆入座）。 */
	public static EntityType<XiangqiSeatEntity> XIANGQI_SEAT;

	private ModEntities() {
	}

	/** 触发实体类型注册。 */
	public static EntityType<VolleyballEntity> VOLLEYBALL;

	public static void register() {
		Registrar.entityType("volleyball", path -> BallSportsServices.PLATFORM.createEntityType(path,
				VolleyballEntity::new, MobCategory.MISC, .26F, .26F, 128, 1), e -> VOLLEYBALL = e);
		Registrar.entityType(
				"pingpong_ball",
				path -> BallSportsServices.PLATFORM.createEntityType(path,
						PingPongBallEntity::new, MobCategory.MISC, 0.20F, 0.20F, 192, 1),
				v -> PINGPONG_BALL = v
		);
		Registrar.entityType(
				"shuttlecock",
				path -> BallSportsServices.PLATFORM.createEntityType(path,
						ShuttlecockEntity::new, MobCategory.MISC, 0.24F, 0.24F, 192, 1),
				v -> SHUTTLECOCK = v
		);
		Registrar.entityType(
				"card_seat",
				path -> BallSportsServices.PLATFORM.createEntityType(path,
						CardSeatEntity::new, MobCategory.MISC, .15F, .04F, 64, 1),
				v -> CARD_SEAT = v
		);
		Registrar.entityType(
				"mahjong_seat",
				path -> BallSportsServices.PLATFORM.createEntityType(path,
						MahjongSeatEntity::new, MobCategory.MISC, 0.20F, 0.05F, 64, 10),
				v -> MAHJONG_SEAT = v
		);
		Registrar.entityType(
				"xiangqi_seat",
				path -> BallSportsServices.PLATFORM.createEntityType(path,
						XiangqiSeatEntity::new, MobCategory.MISC, 0.20F, 0.05F, 64, 10),
				v -> XIANGQI_SEAT = v
		);
	}
}
