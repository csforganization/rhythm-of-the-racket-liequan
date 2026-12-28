package io.github.hiroaaaa.ballsports.core.platform;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 客户端平台服务接口（仅客户端调用，由 Fabric / Forge / NeoForge 各自通过 SPI 实现）。
 */
public interface ClientPlatformHelper {

	@FunctionalInterface
	interface ItemColor {
		int color(net.minecraft.world.item.ItemStack stack, int tintIndex);
	}

	@FunctionalInterface
	interface ScreenFactory<M extends AbstractContainerMenu, U extends Screen & MenuAccess<M>> {
		U create(M handler, Inventory inventory, Component title);
	}

	void registerS2C(Identifier channel, Consumer<FriendlyByteBuf> handler);

	void registerKeyBinding(KeyMapping key);

	<T extends Entity> void registerEntityRenderer(EntityType<T> type, EntityRendererProvider<T> factory);

	default <T extends Entity> void registerEntityRenderer(Supplier<EntityType<T>> type, EntityRendererProvider<T> factory) {
		registerEntityRenderer(type.get(), factory);
	}

	<T extends BlockEntity, S extends net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState> void registerBlockEntityRenderer(BlockEntityType<T> type,
															 BlockEntityRendererProvider<T, S> factory);

	default <T extends BlockEntity, S extends net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState> void registerBlockEntityRenderer(Supplier<BlockEntityType<T>> type,
																	 BlockEntityRendererProvider<T, S> factory) {
		registerBlockEntityRenderer(type.get(), factory);
	}

	void registerItemColor(ItemColor provider, Item... items);

	default void registerItemColor(ItemColor provider, Supplier<Item> item) {
		registerItemColor(provider, item.get());
	}

	<M extends AbstractContainerMenu, U extends Screen & MenuAccess<M>> void registerHandledScreen(
			MenuType<M> type, ScreenFactory<M, U> factory);

	default <M extends AbstractContainerMenu, U extends Screen & MenuAccess<M>> void registerHandledScreen(
			Supplier<MenuType<M>> type, ScreenFactory<M, U> factory) {
		registerHandledScreen(type.get(), factory);
	}

	void registerHudRender(BiConsumer<GuiGraphicsExtractor, Float> handler);

	void registerEndClientTick(Consumer<Minecraft> handler);

	void registerClientJoin(Runnable handler);

	void registerClientDisconnect(Runnable handler);

	void registerLevelExtraction(Runnable handler);

	void registerDiagCommand(Function<String, Integer> diagRunner, Function<Float, Integer> bendRunner);

	void registerPaddleModelWrapper();

	void initOptionalMaidClient();
}
