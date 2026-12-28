package io.github.hiroaaaa.ballsports.fabric;

import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMotionPayload;
import com.mojang.brigadier.CommandDispatcher;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.match.MatchBallHelper;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.net.BallSportsRawPayload;
import io.github.hiroaaaa.ballsports.core.platform.PlatformHelper;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class FabricPlatform implements PlatformHelper {
    private static final Map<Identifier, C2SHandler> RECEIVERS = new HashMap<>();
    private static Consumer<BallSportsRawPayload> clientSender;

    static void registerPackets() {
        PayloadTypeRegistry.serverboundPlay().register(BallSportsRawPayload.ID, BallSportsRawPayload.SERVERBOUND_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BilliardsMotionPayload.ID, BilliardsMotionPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BallSportsRawPayload.ID, BallSportsRawPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(BallSportsRawPayload.ID, (payload, context) -> {
            C2SHandler handler = RECEIVERS.get(payload.channel());
            if (handler == null) return;
            MinecraftServer server = context.server();
            ServerPlayer player = context.player();
            Runnable action = payload.decodeServerAction(buf -> handler.decode(server, player, buf));
            if (action != null) server.execute(action);
        });
    }

    public static void bindClient(Consumer<BallSportsRawPayload> sender) {
        clientSender = sender;
    }

    private static byte[] encode(Consumer<FriendlyByteBuf> writer) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            writer.accept(buf);
            byte[] data = new byte[buf.readableBytes()];
            buf.readBytes(data);
            return data;
        } finally {
            buf.release();
        }
    }

    @Override public String loaderName() { return "Fabric"; }
    @Override public boolean isModLoaded(String id) { return FabricLoader.getInstance().isModLoaded(id); }
    @Override public Path configDir() { return FabricLoader.getInstance().getConfigDir(); }

    @Override
    public String modVersion() {
        return FabricLoader.getInstance().getModContainer(BallSportsFabric.FABRIC_MOD_ID).orElseThrow()
                .getMetadata().getVersion().getFriendlyString();
    }

    @Override public Item registerItem(String path, Item item) {
        return Registry.register(BuiltInRegistries.ITEM, BallSportsMod.id(path), item);
    }

    @Override public Block registerBlock(String path, Block block) {
        return Registry.register(BuiltInRegistries.BLOCK, BallSportsMod.id(path), block);
    }

    @Override public <T extends EntityType<?>> T registerEntityType(String path, T type) {
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, BallSportsMod.id(path), type);
    }

    @Override public <T extends BlockEntity> BlockEntityType<T> registerBlockEntityType(String path, BlockEntityType<T> type) {
        return Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, BallSportsMod.id(path), type);
    }

    @Override public CreativeModeTab registerItemGroup(String path, CreativeModeTab group) {
        return Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, BallSportsMod.id(path), group);
    }

    @Override public <T extends AbstractContainerMenu> MenuType<T> registerScreenHandlerType(String path, MenuType<T> type) {
        return Registry.register(BuiltInRegistries.MENU, BallSportsMod.id(path), type);
    }

    @Override public <T> DataComponentType<T> registerDataComponentType(String path, DataComponentType<T> type) {
        return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, BallSportsMod.id(path), type);
    }

    @Override public <T extends Recipe<?>> RecipeSerializer<T> registerRecipeSerializer(String path, RecipeSerializer<T> type) {
        return Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, BallSportsMod.id(path), type);
    }

    @Override public SoundEvent registerSoundEvent(String path, SoundEvent sound) {
        return Registry.register(BuiltInRegistries.SOUND_EVENT, BallSportsMod.id(path), sound);
    }

    @Override
    public <T extends Entity> EntityType<T> createEntityType(String path, EntityType.EntityFactory<T> factory,
            MobCategory category, float width, float height, int range, int rate) {
        EntityType.Builder<T> builder = EntityType.Builder.of(factory, category)
                .sized(width, height).clientTrackingRange(Math.max(1, (range + 15) / 16)).updateInterval(rate);
        // 26.2 refuses passengers on noSave types. Seat entities decide which rider to save.
        return builder.build(ResourceKey.create(Registries.ENTITY_TYPE, BallSportsMod.id(path)));
    }

    @Override
    public <T extends BlockEntity> BlockEntityType<T> createBlockEntityType(
            BiFunction<BlockPos, BlockState, T> factory, Block... blocks) {
        // Creative pick-block must not allow copying escrow, bound seats or an active match.
        return FabricBlockEntityTypeBuilder.<T>create(factory::apply, blocks)
                .canPotentiallyExecuteCommands(true).build();
    }

    @Override
    public CreativeModeTab createItemGroup(Supplier<ItemStack> icon, Component title, Consumer<CreativeModeTab.Output> items) {
        return FabricCreativeModeTab.builder().icon(icon).title(title)
                .displayItems((params, output) -> items.accept(output)).build();
    }

    @Override
    public <T extends AbstractContainerMenu> MenuType<T> createExtendedScreenHandlerType(ExtendedScreenFactory<T> factory) {
        return new ExtendedMenuType<T, byte[]>((id, inventory, bytes) -> {
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
            try {
                return factory.create(id, inventory, buffer);
            } finally {
                buffer.release();
            }
        }, ByteBufCodecs.byteArray(32767));
    }

    @Override
    public void openExtendedScreen(ServerPlayer player, MenuProvider factory, Consumer<FriendlyByteBuf> data) {
        player.openMenu(new ExtendedMenuProvider<byte[]>() {
            @Override public byte[] getScreenOpeningData(ServerPlayer viewer) { return encode(data); }
            @Override public Component getDisplayName() { return factory.getDisplayName(); }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player viewer) {
                return factory.createMenu(id, inventory, viewer);
            }
        });
    }

    @Override public void registerC2S(Identifier channel, C2SHandler handler) {
        if (RECEIVERS.putIfAbsent(channel, handler) != null) throw new IllegalStateException("Duplicate packet " + channel);
    }

    @Override public void sendToServer(Identifier channel, Consumer<FriendlyByteBuf> writer) {
        if (clientSender != null) clientSender.accept(new BallSportsRawPayload(channel, encode(writer)));
    }

    @Override public boolean canSendToPlayer(ServerPlayer player, Identifier channel) {
        return player != null && player.connection != null && ServerPlayNetworking.canSend(player, BallSportsRawPayload.ID);
    }

    @Override public boolean canSendPayload(ServerPlayer player, net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<?> type) {
        return player != null && player.connection != null && ServerPlayNetworking.canSend(player, type);
    }

    @Override public Consumer<ServerPlayer> publicPacket(Identifier channel, Consumer<FriendlyByteBuf> writer) {
        return new Consumer<>() {
            private BallSportsRawPayload payload;

            @Override public void accept(ServerPlayer player) {
                if (player.hasDisconnected() || !canSendToPlayer(player, channel)) return;
                if (payload == null) payload = new BallSportsRawPayload(channel, encode(writer));
                ServerPlayNetworking.send(player, payload);
            }
        };
    }

    @Override public void sendToPlayer(ServerPlayer player, Identifier channel, Consumer<FriendlyByteBuf> writer) {
        if (canSendToPlayer(player, channel)) {
            ServerPlayNetworking.send(player, new BallSportsRawPayload(channel, encode(writer)));
        }
    }

    @Override public Collection<ServerPlayer> trackingPlayers(Entity entity) {
        return PlayerLookup.tracking(entity);
    }

    @Override public void registerCommonSetup(Runnable action) { action.run(); }

    @Override public void registerServerPlayerJoin(Consumer<ServerPlayer> handler) {
        ServerPlayerEvents.JOIN.register(handler::accept);
    }

    @Override public void registerServerPlayerDisconnect(BiConsumer<MinecraftServer, ServerPlayer> handler) {
        // The network disconnect may run on Netty. LEAVE runs before PlayerList saves the player.
        ServerPlayerEvents.LEAVE.register(player -> handler.accept(player.level().getServer(), player));
    }

    @Override public void registerServerWorldUnload(Consumer<ServerLevel> handler) {
        ServerLevelEvents.UNLOAD.register((server, world) -> handler.accept(world));
    }

    @Override public void registerServerStopping(Consumer<MinecraftServer> handler) {
        ServerLifecycleEvents.SERVER_STOPPING.register(handler::accept);
    }

    @Override public void registerPlayerBlockBreakBefore(BlockBreakGuard guard) {
        PlayerBlockBreakEvents.BEFORE.register(guard::allowBreak);
    }

    @Override public void registerEndServerTick(Consumer<MinecraftServer> handler) {
        ServerTickEvents.END_SERVER_TICK.register(handler::accept);
    }

    @Override public void registerServerCommand(Consumer<CommandDispatcher<CommandSourceStack>> registrar) {
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> registrar.accept(dispatcher));
    }

    @Override public void registerMatchBallAntiDupeHooks() {
        ServerEntityEvents.ALLOW_LOAD.register((entity, world, reason, loaded) ->
                !(entity instanceof ItemEntity drop && MatchBallHelper.discardIfMatchBallItemEntity(drop)));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damage) -> {
            if (entity instanceof ServerPlayer player) ScoreboardMatchRegistry.reclaimAllPlayerMatchBallsUnconditionally(player);
            else ScoreboardMatchRegistry.reclaimEntityMatchBalls(entity, null, null, false, 0);
        });
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) ->
                ScoreboardMatchRegistry.reclaimAllPlayerMatchBallsUnconditionally(player));
        ServerPlayerEvents.AFTER_RESPAWN.register((previous, player, alive) ->
                ScoreboardMatchRegistry.reclaimAllInvalidPlayerMatchBalls(player));
    }

    @Override public void initOptionalMaidCommon() {
        io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongExtension.initialize();
    }
}
