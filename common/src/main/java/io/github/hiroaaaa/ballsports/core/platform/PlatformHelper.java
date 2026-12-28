package io.github.hiroaaaa.ballsports.core.platform;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.nio.file.Path;
import java.util.Collection;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 通用端平台服务接口（由 Fabric / Forge / NeoForge 各自通过 SPI 实现）。
 * 让 common 模块完全不依赖任何单一加载器 API。
 */
public interface PlatformHelper {

	@FunctionalInterface
	interface ExtendedScreenFactory<T extends AbstractContainerMenu> {
		T create(int syncId, Inventory inventory, FriendlyByteBuf buf);
	}

	@FunctionalInterface
	interface C2SHandler {
		/** Read all input now. The returned action runs after the buffer is released, or null rejects the request. */
		Runnable decode(MinecraftServer server, ServerPlayer player, FriendlyByteBuf buf);
	}

	@FunctionalInterface
	interface BlockBreakGuard {
		boolean allowBreak(Level world, Player player, BlockPos pos, BlockState state, BlockEntity blockEntity);
	}

	String loaderName();

	boolean isModLoaded(String modId);

	String modVersion();

	Path configDir();

	Item registerItem(String path, Item value);

	Block registerBlock(String path, Block value);

	<T extends EntityType<?>> T registerEntityType(String path, T value);

	<T extends BlockEntity> BlockEntityType<T> registerBlockEntityType(String path, BlockEntityType<T> value);

	CreativeModeTab registerItemGroup(String path, CreativeModeTab value);

	<T extends AbstractContainerMenu> MenuType<T> registerScreenHandlerType(String path, MenuType<T> value);

	default void registerItem(String path, Supplier<Item> factory, Consumer<Item> setter) {
		setter.accept(registerItem(path, factory.get()));
	}

	default void registerBlock(String path, Supplier<Block> factory, Consumer<Block> setter) {
		setter.accept(registerBlock(path, factory.get()));
	}

	default <T extends EntityType<?>> void registerEntityType(String path, Supplier<T> factory, Consumer<T> setter) {
		setter.accept(registerEntityType(path, factory.get()));
	}

	default <T extends BlockEntity> void registerBlockEntityType(String path, Supplier<BlockEntityType<T>> factory,
																   Consumer<BlockEntityType<T>> setter) {
		setter.accept(registerBlockEntityType(path, factory.get()));
	}

	default void registerItemGroup(String path, Supplier<CreativeModeTab> factory, Consumer<CreativeModeTab> setter) {
		setter.accept(registerItemGroup(path, factory.get()));
	}

	default <T extends AbstractContainerMenu> void registerScreenHandlerType(String path, Supplier<MenuType<T>> factory,
																	 Consumer<MenuType<T>> setter) {
		setter.accept(registerScreenHandlerType(path, factory.get()));
	}

	default <T> DataComponentType<T> registerDataComponentType(String path, DataComponentType<T> value) {
		return value;
	}

	default <T> void registerDataComponentType(String path, Supplier<DataComponentType<T>> factory,
											   Consumer<DataComponentType<T>> setter) {
		setter.accept(registerDataComponentType(path, factory.get()));
	}

	default <T extends Recipe<?>> RecipeSerializer<T> registerRecipeSerializer(String path, RecipeSerializer<T> value) {
		return value;
	}

	default <T extends Recipe<?>> void registerRecipeSerializer(String path, Supplier<RecipeSerializer<T>> factory,
																Consumer<RecipeSerializer<T>> setter) {
		setter.accept(registerRecipeSerializer(path, factory.get()));
	}

	default SoundEvent registerSoundEvent(String path, SoundEvent value) {
		return value;
	}

	default void registerSoundEvent(String path, Supplier<SoundEvent> factory, Consumer<SoundEvent> setter) {
		setter.accept(registerSoundEvent(path, factory.get()));
	}

	<T extends Entity> EntityType<T> createEntityType(String path, EntityType.EntityFactory<T> factory,
													  MobCategory group,
													  float width, float height,
													  int trackRangeBlocks, int trackedUpdateRate);

	<T extends BlockEntity> BlockEntityType<T> createBlockEntityType(BiFunction<BlockPos, BlockState, T> factory,
																	 Block... blocks);

	CreativeModeTab createItemGroup(Supplier<ItemStack> icon, Component displayName, Consumer<CreativeModeTab.Output> entriesFiller);

	<T extends AbstractContainerMenu> MenuType<T> createExtendedScreenHandlerType(ExtendedScreenFactory<T> factory);

	void openExtendedScreen(ServerPlayer player, MenuProvider factory,
							Consumer<FriendlyByteBuf> extraDataWriter);

	void registerC2S(Identifier channel, C2SHandler handler);

	void sendToServer(Identifier channel, Consumer<FriendlyByteBuf> writer);

	boolean canSendToPlayer(ServerPlayer player, Identifier channel);

	void sendToPlayer(ServerPlayer player, Identifier channel, Consumer<FriendlyByteBuf> writer);

	default boolean canSendPayload(ServerPlayer player, net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<?> type) {
		return false;
	}

	/** One synchronous broadcast of identical public data. Never reuse for private or per-seat views. */
	default Consumer<ServerPlayer> publicPacket(Identifier channel, Consumer<FriendlyByteBuf> writer) {
		return player -> sendToPlayer(player, channel, writer);
	}

	/** The actor or ball owner can be outside the tracking set, but must still be in this level. */
	default void sendToTracking(Entity subject, ServerPlayer extra, Identifier channel, Consumer<FriendlyByteBuf> writer) {
		Collection<ServerPlayer> viewers = trackingPlayers(subject);
		if (viewers.isEmpty() && extra == null) return;
		Consumer<ServerPlayer> send = publicPacket(channel, writer);
		for (ServerPlayer player : viewers) {
			if (player != subject && player != extra && player.level() == subject.level()) send.accept(player);
		}
		if (extra != null && extra.level() == subject.level()) send.accept(extra);
	}

	default void sendNearby(ServerLevel world, net.minecraft.world.phys.Vec3 center, double radiusSquared,
							Identifier channel, Consumer<FriendlyByteBuf> writer) {
		Consumer<ServerPlayer> send = publicPacket(channel, writer);
		for (ServerPlayer player : world.players()) {
			if (!player.hasDisconnected() && player.distanceToSqr(center) <= radiusSquared) {
				send.accept(player);
			}
		}
	}

	Collection<ServerPlayer> trackingPlayers(Entity entity);

	void registerCommonSetup(Runnable action);

	void registerServerPlayerJoin(Consumer<ServerPlayer> handler);

	void registerServerPlayerDisconnect(BiConsumer<MinecraftServer, ServerPlayer> handler);

	default void registerServerWorldUnload(Consumer<ServerLevel> handler) {
	}

	default void registerServerStopping(Consumer<MinecraftServer> handler) {
	}

	void registerPlayerBlockBreakBefore(BlockBreakGuard guard);

	void registerEndServerTick(Consumer<MinecraftServer> handler);

	void registerServerCommand(Consumer<com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack>> registrar);

	default void registerMatchBallAntiDupeHooks() {
	}

	void initOptionalMaidCommon();
}
