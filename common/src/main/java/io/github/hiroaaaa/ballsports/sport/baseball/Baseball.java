package io.github.hiroaaaa.ballsports.sport.baseball;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import io.github.hiroaaaa.ballsports.sport.baseball.item.BaseballBatItem;
import io.github.hiroaaaa.ballsports.sport.baseball.item.BaseballGloveItem;
import io.github.hiroaaaa.ballsports.sport.baseball.item.BaseballItem;
import io.github.hiroaaaa.ballsports.sport.baseball.item.BaseballCageBuilderItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.sounds.SoundEvent;

public final class Baseball {
	public static Item BALL, BAT, GLOVE, CAGE, MACHINE_ITEM, BOARD_ITEM;
	public static Block MACHINE, BOARD;
	public static BlockEntityType<BaseballPitchingMachineBlockEntity> MACHINE_TYPE;
	public static EntityType<BaseballEntity> ENTITY;
	public static SoundEvent THROW, CATCH, CRACK;

	private Baseball() {}

	public static boolean holdsPitch(LivingEntity actor) {
		return actor.getMainHandItem().is(BALL)
				|| ((actor.getMainHandItem().isEmpty() || actor.getMainHandItem().is(GLOVE)) && actor.getOffhandItem().is(BALL));
	}

	public static boolean throwsLeft(LivingEntity actor) {
		return actor.getMainHandItem().is(BALL) ? actor.getMainArm() == HumanoidArm.LEFT : actor.getMainArm() == HumanoidArm.RIGHT;
	}

	public static void register() {
		BattingServer.register();
		BaseballPitchingMachineBlockEntity.register();
		Registrar.block("pitching_machine", props -> new BaseballPitchingMachineBlock(props
				.strength(3).noOcclusion().lightLevel(s -> s.getValue(BlockStateProperties.LIT) ? 15 : 0)), v -> MACHINE = v);
		Registrar.block("home_run_board", props -> new BaseballHomeRunBoardBlock(props
				.strength(2).lightLevel(s -> s.getValue(BlockStateProperties.LIT) ? 15 : 5)), v -> BOARD = v);
		Registrar.blockEntityType("pitching_machine", () -> BallSportsServices.PLATFORM.createBlockEntityType(
				BaseballPitchingMachineBlockEntity::new, MACHINE), v -> MACHINE_TYPE = v);
		Registrar.item("pitching_machine", props -> new BlockItem(MACHINE, props.useBlockDescriptionPrefix()), v -> MACHINE_ITEM = v);
		Registrar.item("home_run_board", props -> new BlockItem(BOARD, props.useBlockDescriptionPrefix()), v -> BOARD_ITEM = v);
		Registrar.item("baseball_cage", BaseballCageBuilderItem::new, v -> CAGE = v);
		Registrar.item("baseball", BaseballItem::new, v -> BALL = v);
		Registrar.item("baseball_bat", BaseballBatItem::new, v -> BAT = v);
		Registrar.item("baseball_glove", BaseballGloveItem::new, v -> GLOVE = v);
		Registrar.entityType("baseball", path -> BallSportsServices.PLATFORM.createEntityType(path,
				BaseballEntity::new, MobCategory.MISC, 0.18F, 0.18F, 192, 1), v -> ENTITY = v);
		Registrar.soundEvent("baseball.throw", () -> SoundEvent.createVariableRangeEvent(Registrar.id("baseball.throw")), v -> THROW = v);
		Registrar.soundEvent("baseball.catch", () -> SoundEvent.createVariableRangeEvent(Registrar.id("baseball.catch")), v -> CATCH = v);
		Registrar.soundEvent("baseball.crack", () -> SoundEvent.createVariableRangeEvent(Registrar.id("baseball.crack")), v -> CRACK = v);
	}
}
