package io.github.hiroaaaa.ballsports.sport.pingpong.equipment;

import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongBladeItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongRubberItem;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.codec.StreamCodec;

/**
 * Registers the paddle component, assembly recipe serializer, 5 rubbers,
 * 7 competitive blades, and the modular dual-sided custom ping-pong paddle.
 */
public final class PingPongEquipmentRegistry {

	public static DataComponentType<PaddleConfig> CUSTOM_PADDLE_COMPONENT;
	public static RecipeSerializer<PaddleAssemblyRecipe> PADDLE_ASSEMBLY_SERIALIZER;

	public static Item RUBBER_INVERTED;
	public static Item RUBBER_SHORT_PIPS;
	public static Item RUBBER_MEDIUM_PIPS;
	public static Item RUBBER_LONG_PIPS;
	public static Item RUBBER_ANTI_SPIN;

	public static Item BLADE_VISCARIA;
	public static Item BLADE_FAN_ZHENDONG_ALC;
	public static Item BLADE_HURRICANE_LONG_5;
	public static Item BLADE_STIGA_CLIPPER;
	public static Item BLADE_MIZUTANI_JUN_ZLC;
	public static Item BLADE_SUPER_ZLC;
	public static Item BLADE_JOO_SAEHYUK;

	public static Item CUSTOM_PINGPONG_PADDLE;

	private static boolean registered;

	private PingPongEquipmentRegistry() {
	}

	static RecipeSerializer<PaddleAssemblyRecipe> assemblySerializer() {
		// StreamCodec.unit checks equality when a server syncs a data-loaded recipe.
		PaddleAssemblyRecipe recipe = new PaddleAssemblyRecipe();
		return new RecipeSerializer<PaddleAssemblyRecipe>(MapCodec.unit(recipe), StreamCodec.unit(recipe));
	}

	public static void register() {
		if (registered) {
			return;
		}
		registered = true;

		Registrar.dataComponentType("custom_pingpong_paddle",
				() -> DataComponentType.<PaddleConfig>builder()
						.persistent(PaddleConfig.CODEC)
						.networkSynchronized(PaddleConfig.PACKET_CODEC)
						.build(),
				v -> CUSTOM_PADDLE_COMPONENT = v);

		Registrar.recipeSerializer("paddle_assembly", PingPongEquipmentRegistry::assemblySerializer,
				v -> PADDLE_ASSEMBLY_SERIALIZER = v);

		Registrar.item("rubber_inverted",
				props -> new PingPongRubberItem(RubberType.INVERTED, props),
				v -> RUBBER_INVERTED = v);
		Registrar.item("rubber_short_pips",
				props -> new PingPongRubberItem(RubberType.SHORT_PIPS, props),
				v -> RUBBER_SHORT_PIPS = v);
		Registrar.item("rubber_medium_pips",
				props -> new PingPongRubberItem(RubberType.MEDIUM_PIPS, props),
				v -> RUBBER_MEDIUM_PIPS = v);
		Registrar.item("rubber_long_pips",
				props -> new PingPongRubberItem(RubberType.LONG_PIPS, props),
				v -> RUBBER_LONG_PIPS = v);
		Registrar.item("rubber_anti_spin",
				props -> new PingPongRubberItem(RubberType.ANTI_SPIN, props),
				v -> RUBBER_ANTI_SPIN = v);

		Registrar.item("blade_viscaria",
				props -> new PingPongBladeItem(BladeType.VISCARIA, props.stacksTo(1)),
				v -> BLADE_VISCARIA = v);
		Registrar.item("blade_fan_zhendong_alc",
				props -> new PingPongBladeItem(BladeType.FAN_ZHENDONG_ALC, props.stacksTo(1)),
				v -> BLADE_FAN_ZHENDONG_ALC = v);
		Registrar.item("blade_hurricane_long_5",
				props -> new PingPongBladeItem(BladeType.HURRICANE_LONG_5, props.stacksTo(1)),
				v -> BLADE_HURRICANE_LONG_5 = v);
		Registrar.item("blade_stiga_clipper",
				props -> new PingPongBladeItem(BladeType.STIGA_CLIPPER, props.stacksTo(1)),
				v -> BLADE_STIGA_CLIPPER = v);
		Registrar.item("blade_mizutani_jun_zlc",
				props -> new PingPongBladeItem(BladeType.MIZUTANI_JUN_ZLC, props.stacksTo(1)),
				v -> BLADE_MIZUTANI_JUN_ZLC = v);
		Registrar.item("blade_super_zlc",
				props -> new PingPongBladeItem(BladeType.SUPER_ZLC, props.stacksTo(1)),
				v -> BLADE_SUPER_ZLC = v);
		Registrar.item("blade_joo_saehyuk",
				props -> new PingPongBladeItem(BladeType.JOO_SAEHYUK, props.stacksTo(1)),
				v -> BLADE_JOO_SAEHYUK = v);

		Registrar.item("custom_pingpong_paddle",
				props -> new CustomPingPongPaddleItem(props.stacksTo(1)),
				v -> CUSTOM_PINGPONG_PADDLE = v);
	}
}
