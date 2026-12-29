package io.github.hiroaaaa.ballsports.fabric.client;

import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMotionPayload;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.math.Transformation;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.net.BallSportsRawPayload;
import io.github.hiroaaaa.ballsports.core.platform.ClientPlatformHelper;
import io.github.hiroaaaa.ballsports.fabric.FabricPlatform;
import io.github.hiroaaaa.ballsports.sport.badminton.client.BadmintonRacketBakedModel;
import io.github.hiroaaaa.ballsports.sport.billiards.client.CueModel;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsTableRenderer;
import io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyballItemModel;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

public final class FabricClientPlatform implements ClientPlatformHelper {
    private final Map<Identifier, Consumer<FriendlyByteBuf>> receivers = new HashMap<>();
    private final Map<Identifier, ItemColor> colors = new HashMap<>();
    private final List<Runnable> disconnectHandlers = new ArrayList<>();
    private ClientPacketListener session;
    private int hudIndex;

    void registerPackets() {
        ClientPlayConnectionEvents.JOIN.register((connection, sender, client) -> {
            if (session != connection) endSession(session);
            session = connection;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((connection, client) -> client.execute(() -> endSession(connection)));
        // A local disconnect can drop queued client tasks. Catch that transition before
        // menus tick, without resetting the session on respawn or a dimension change.
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (session != null && client.getConnection() != session) endSession(session);
        });
        FabricPlatform.bindClient(payload -> {
            if (ClientPlayNetworking.canSend(BallSportsRawPayload.ID)) ClientPlayNetworking.send(payload);
        });
        ClientPlayNetworking.registerGlobalReceiver(BilliardsMotionPayload.ID, (sample, context) -> {
            var level = context.client().level;
            if (level != null && level.hasChunkAt(sample.pos) && level.getBlockEntity(sample.pos)
                    instanceof io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity table) {
                BilliardsTableRenderer.captureMotion(table);
                table.applyMotion(sample);
                BilliardsTableRenderer.captureMotion(table);
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(BallSportsRawPayload.ID, (payload, context) -> {
            var handler = receivers.get(payload.channel());
            if (handler != null) payload.consumeClient(handler);
        });
    }

    @Override public void registerS2C(Identifier channel, Consumer<FriendlyByteBuf> handler) {
        if (receivers.putIfAbsent(channel, handler) != null) throw new IllegalStateException("Duplicate receiver " + channel);
    }

    @Override public void registerKeyBinding(KeyMapping key) {
        KeyMappingHelper.registerKeyMapping(key);
    }

    @Override public <T extends Entity> void registerEntityRenderer(EntityType<T> type, EntityRendererProvider<T> factory) {
        EntityRendererRegistry.register(type, factory);
    }

    @Override public <T extends BlockEntity, S extends BlockEntityRenderState> void registerBlockEntityRenderer(
            BlockEntityType<T> type, BlockEntityRendererProvider<T, S> factory) {
        BlockEntityRendererRegistry.register(type, factory);
    }

    @Override public void registerItemColor(ItemColor provider, Item... items) {
        for (Item item : items) colors.put(BuiltInRegistries.ITEM.getKey(item), provider);
    }

    @Override public <M extends AbstractContainerMenu, U extends Screen & MenuAccess<M>> void registerHandledScreen(
            MenuType<M> type, ScreenFactory<M, U> factory) {
        MenuScreens.register(type, factory::create);
    }

    @Override public void registerHudRender(BiConsumer<GuiGraphicsExtractor, Float> handler) {
        HudElementRegistry.addLast(BallSportsMod.id("hud_" + hudIndex++),
                (graphics, tracker) -> handler.accept(graphics, tracker.getGameTimeDeltaPartialTick(false)));
    }

    @Override public void registerEndClientTick(Consumer<Minecraft> handler) {
        ClientTickEvents.END_CLIENT_TICK.register(handler::accept);
    }

    @Override public void registerClientJoin(Runnable handler) {
        ClientPlayConnectionEvents.JOIN.register((connection, sender, client) -> client.execute(handler));
    }

    @Override public void registerClientDisconnect(Runnable handler) {
        disconnectHandlers.add(handler);
    }

    private void endSession(ClientPacketListener connection) {
        if (connection == null || connection != session) return;
        session = null;
        disconnectHandlers.forEach(Runnable::run);
    }

    @Override public void registerLevelExtraction(Runnable handler) {
        LevelExtractionEvents.END_EXTRACTION.register(context -> handler.run());
    }

    @Override public void registerDiagCommand(Function<String, Integer> diag, Function<Float, Integer> bend) {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
                literal("ballsports")
                    .then(literal("diag").executes(ctx -> diag.apply(""))
                        .then(argument("note", StringArgumentType.greedyString())
                            .executes(ctx -> diag.apply(StringArgumentType.getString(ctx, "note")))))
                    .then(literal("bend")
                        .then(argument("degrees", FloatArgumentType.floatArg(-1.0F, 180.0F))
                            .executes(ctx -> bend.apply(FloatArgumentType.getFloat(ctx, "degrees")))))));
    }

    @Override public void registerPaddleModelWrapper() {
        ModelLoadingPlugin.register(plugin -> plugin.modifyItemModelAfterBake().register(this::bakeEquipment));
    }

    private ItemModel bakeEquipment(ItemModel original, ModelModifier.AfterBakeItem.Context context) {
        Identifier id = context.itemId();
        if (!id.getNamespace().equals(BallSportsMod.MOD_ID)
                || !(context.sourceModel() instanceof CuboidItemModelWrapper.Unbaked source)
                || !source.model().equals(BallSportsMod.id("item/" + id.getPath()))) return original;
        var baker = context.bakingContext().blockModelBaker();
        var model = baker.getModel(source.model());
        var props = ModelRenderProperties.fromResolvedModel(baker, model, model.getTopTextureSlots());
        var transform = Transformation.compose(context.transformation(), source.transformation());
        return switch (id.getPath()) {
            case "pingpong_paddle", "custom_pingpong_paddle" ->
                    PaddleBakedModel.bake(props, transform, colors.get(id), id.getPath().startsWith("custom_"));
            case "badminton_racket" -> BadmintonRacketBakedModel.bake(props, transform, colors.get(id));
            case "billiards_cue", "billiards_rest_cue" -> CueModel.bake(props, transform, id.getPath().equals("billiards_rest_cue"));
            case "volleyball" -> VolleyballItemModel.bake(original, props, transform);
            default -> original;
        };
    }

    @Override public void initOptionalMaidClient() {
        io.github.hiroaaaa.ballsports.compat.maid.client.MaidPingPongClientCompat.registerClient();
    }
}
