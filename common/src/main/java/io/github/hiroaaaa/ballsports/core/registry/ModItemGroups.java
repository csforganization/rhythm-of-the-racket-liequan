package io.github.hiroaaaa.ballsports.core.registry;


import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PingPongEquipmentRegistry;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.network.chat.Component;

/**
 * 独立的创造模式物品栏（跨 Fabric / Forge 通用）。
 */
public final class ModItemGroups {

	/** 页签本体。所有物品按「球拍 → 球 → 球台」的顺序摆放。 */
	public static CreativeModeTab PINGPONG;

	private ModItemGroups() {
	}

	private static void accept(CreativeModeTab.Output entries, ItemLike item) {
		if (item != null && BallSportsServerConfig.isItemEnabled(item.asItem())) {
			entries.accept(item);
		}
	}

	private static void accept(CreativeModeTab.Output entries, ItemStack stack) {
		if (BallSportsServerConfig.isItemEnabled(stack)) {
			entries.accept(stack);
		}
	}

	/** 注册创造模式物品栏。必须在物品注册之后调用。 */
	public static void register() {
		Registrar.itemGroup(
				"ballsports",
				() -> BallSportsServices.PLATFORM.createItemGroup(
						() -> new ItemStack(ModItems.PINGPONG_GUIDEBOOK),
						Component.translatable("itemGroup.ballsports.ballsports"),
						entries -> {
							accept(entries, ModItems.PINGPONG_PADDLE);
							accept(entries, PingPongPaddleItem.dyedStack(0x2563EB));
							accept(entries, PingPongPaddleItem.dyedStack(0x16A34A));
							accept(entries, PingPongPaddleItem.dyedStack(0xF59E0B));
							accept(entries, PingPongPaddleItem.dyedStack(0x9333EA));
							accept(entries, PingPongPaddleItem.dyedStack(0xEC4899));
							accept(entries, PingPongPaddleItem.dyedStack(0x06B6D4));
							accept(entries, CustomPingPongPaddleItem.presetViscariaStandard());
							accept(entries, CustomPingPongPaddleItem.presetFanZhendongPower());
							accept(entries, CustomPingPongPaddleItem.presetHurricaneLong5Loop());
							accept(entries, CustomPingPongPaddleItem.presetClipperShortPips());
							accept(entries, CustomPingPongPaddleItem.presetMizutaniMediumPips());
							accept(entries, CustomPingPongPaddleItem.presetSuperZlc());
							accept(entries, CustomPingPongPaddleItem.presetJooSaehyukLongPips());
							accept(entries, CustomPingPongPaddleItem.presetAntiSpinControl());
							accept(entries, ModBlocks.RACKET_WORKBENCH_ITEM);
							accept(entries, PingPongEquipmentRegistry.BLADE_VISCARIA);
							accept(entries, PingPongEquipmentRegistry.BLADE_FAN_ZHENDONG_ALC);
							accept(entries, PingPongEquipmentRegistry.BLADE_HURRICANE_LONG_5);
							accept(entries, PingPongEquipmentRegistry.BLADE_STIGA_CLIPPER);
							accept(entries, PingPongEquipmentRegistry.BLADE_MIZUTANI_JUN_ZLC);
							accept(entries, PingPongEquipmentRegistry.BLADE_SUPER_ZLC);
							accept(entries, PingPongEquipmentRegistry.BLADE_JOO_SAEHYUK);
							accept(entries, PingPongEquipmentRegistry.RUBBER_INVERTED);
							accept(entries, PingPongEquipmentRegistry.RUBBER_SHORT_PIPS);
							accept(entries, PingPongEquipmentRegistry.RUBBER_MEDIUM_PIPS);
							accept(entries, PingPongEquipmentRegistry.RUBBER_LONG_PIPS);
							accept(entries, PingPongEquipmentRegistry.RUBBER_ANTI_SPIN);
							accept(entries, ModItems.PINGPONG_BALL);
							accept(entries, ModBlocks.PINGPONG_TABLE.asItem());
							accept(entries, ModBlocks.GIANT_PINGPONG_TABLE_ITEM);
							accept(entries, ModBlocks.SCOREBOARD_ITEM);
							accept(entries, ModBlocks.BLUE_COURT_FLOOR);
							accept(entries, ModBlocks.CYAN_COURT_FLOOR);
							accept(entries, ModBlocks.WHITE_COURT_FLOOR);
							accept(entries, ModBlocks.RED_COURT_FLOOR);
							accept(entries, ModBlocks.GREEN_COURT_FLOOR);
							accept(entries, ModBlocks.ORANGE_COURT_FLOOR);
							accept(entries, ModItems.PINGPONG_HALL_BUILDER);
							accept(entries, ModItems.GIANT_PINGPONG_HALL_BUILDER);
							accept(entries, ModItems.BADMINTON_RACKET);
							accept(entries, BadmintonRacketItem.dyedStack(0x2563EB));
							accept(entries, BadmintonRacketItem.dyedStack(0x16A34A));
							accept(entries, BadmintonRacketItem.dyedStack(0xF59E0B));
							accept(entries, BadmintonRacketItem.dyedStack(0xEC4899));
							accept(entries, ModItems.SHUTTLECOCK);
							accept(entries, ModItems.VOLLEYBALL);
							accept(entries, ModItems.VOLLEY_COURT);
							accept(entries, ModItems.BEACH_COURT);
							accept(entries, ModItems.VOLLEY_HALL);
							accept(entries, ModBlocks.BADMINTON_COURT_ITEM);
							accept(entries, ModItems.BADMINTON_HALL_BUILDER);
							accept(entries, ModBlocks.CARD_TABLE_ITEM);
							accept(entries, ModItems.CARD_PARLOR);
							accept(entries, ModBlocks.MAHJONG_TABLE_ITEM);
							accept(entries, ModItems.MAHJONG_PARLOR_BUILDER);
							accept(entries, ModBlocks.XIANGQI_TABLE_ITEM);
							accept(entries, ModItems.XIANGQI_PARLOR);
							accept(entries, ModBlocks.BILLIARDS_TABLE_ITEM);
							accept(entries, ModBlocks.SNOOKER_TABLE_ITEM);
							accept(entries, ModItems.BILLIARDS_CUE);
							accept(entries, ModItems.BILLIARDS_REST_CUE);
							accept(entries, ModItems.BILLIARDS_HALL_BUILDER);
							accept(entries, Baseball.BAT);
							accept(entries, Baseball.BALL);
							accept(entries, Baseball.GLOVE);
							accept(entries, Baseball.MACHINE_ITEM);
							accept(entries, Baseball.BOARD_ITEM);
							accept(entries, Baseball.CAGE);
							accept(entries, io.github.hiroaaaa.ballsports.whacamole.WhacAMole.MACHINE_ITEM);
							accept(entries, io.github.hiroaaaa.ballsports.whacamole.WhacAMole.HAMMER_RED);
							accept(entries, io.github.hiroaaaa.ballsports.whacamole.WhacAMole.HAMMER_GOLD);
							accept(entries, io.github.hiroaaaa.ballsports.whacamole.WhacAMole.STALL_BUILDER);
							accept(entries, ModItems.PINGPONG_GUIDEBOOK);
						}
				),
				v -> PINGPONG = v
		);
	}
}
