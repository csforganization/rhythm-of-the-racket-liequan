package io.github.hiroaaaa.ballsports.core.registry;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.resources.Identifier;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 跨加载器注册适配层：由当前运行平台（Fabric / Forge / NeoForge）决定即时注册或延迟到 RegisterEvent 注册。
 */
public final class Registrar {

	private Registrar() {
	}

	public static Item item(String path, Item value) {
		return BallSportsServices.PLATFORM.registerItem(path, value);
	}

	public static void item(String path, Function<Item.Properties, Item> factory, Consumer<Item> setter) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(path));
		BallSportsServices.PLATFORM.registerItem(path, () -> factory.apply(new Item.Properties().setId(key)), setter);
	}

	public static Block block(String path, Block value) {
		return BallSportsServices.PLATFORM.registerBlock(path, value);
	}

	public static void block(String path, Function<BlockBehaviour.Properties, Block> factory, Consumer<Block> setter) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(path));
		BallSportsServices.PLATFORM.registerBlock(path, () -> factory.apply(BlockBehaviour.Properties.of().setId(key)), setter);
	}

	public static <T extends EntityType<?>> T entityType(String path, T value) {
		return BallSportsServices.PLATFORM.registerEntityType(path, value);
	}

	public static <T extends EntityType<?>> void entityType(String path, Function<String, T> factory, Consumer<T> setter) {
		BallSportsServices.PLATFORM.registerEntityType(path, () -> factory.apply(path), setter);
	}

	public static CreativeModeTab itemGroup(String path, CreativeModeTab value) {
		return BallSportsServices.PLATFORM.registerItemGroup(path, value);
	}

	public static void itemGroup(String path, Supplier<CreativeModeTab> factory, Consumer<CreativeModeTab> setter) {
		BallSportsServices.PLATFORM.registerItemGroup(path, factory, setter);
	}

	public static <T extends AbstractContainerMenu> MenuType<T> screenHandlerType(
			String path, MenuType<T> type) {
		return BallSportsServices.PLATFORM.registerScreenHandlerType(path, type);
	}

	public static <T extends AbstractContainerMenu> void screenHandlerType(
			String path, Supplier<MenuType<T>> factory, Consumer<MenuType<T>> setter) {
		BallSportsServices.PLATFORM.registerScreenHandlerType(path, factory, setter);
	}

	public static <T extends BlockEntity> BlockEntityType<T> blockEntityType(
			String path, BlockEntityType<T> type) {
		return BallSportsServices.PLATFORM.registerBlockEntityType(path, type);
	}

	public static <T extends BlockEntity> void blockEntityType(
			String path, Supplier<BlockEntityType<T>> factory, Consumer<BlockEntityType<T>> setter) {
		BallSportsServices.PLATFORM.registerBlockEntityType(path, factory, setter);
	}

	public static <T> void dataComponentType(
			String path, Supplier<DataComponentType<T>> factory, Consumer<DataComponentType<T>> setter) {
		BallSportsServices.PLATFORM.registerDataComponentType(path, factory, setter);
	}

	public static <T extends Recipe<?>> void recipeSerializer(
			String path, Supplier<RecipeSerializer<T>> factory, Consumer<RecipeSerializer<T>> setter) {
		BallSportsServices.PLATFORM.registerRecipeSerializer(path, factory, setter);
	}

	public static void soundEvent(
			String path, Supplier<SoundEvent> factory, Consumer<SoundEvent> setter) {
		BallSportsServices.PLATFORM.registerSoundEvent(path, factory, setter);
	}

	public static Identifier id(String path) {
		return BallSportsMod.id(path);
	}
}
