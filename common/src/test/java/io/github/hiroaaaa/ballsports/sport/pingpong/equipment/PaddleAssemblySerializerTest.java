package io.github.hiroaaaa.ballsports.sport.pingpong.equipment;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import io.github.hiroaaaa.ballsports.core.TestRegistries;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.RecipeSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PaddleAssemblySerializerTest {
    @Test
    void loadedRecipesCanSyncAfterEveryDataReload() {
        TestRegistries.prepare();
        RecipeSerializer<PaddleAssemblyRecipe> server = PingPongEquipmentRegistry.assemblySerializer();
        RecipeSerializer<PaddleAssemblyRecipe> client = PingPongEquipmentRegistry.assemblySerializer();
        RegistryFriendlyByteBuf packet = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            for (int reload = 0; reload < 2; reload++) {
                PaddleAssemblyRecipe recipe = server.codec().codec().parse(JsonOps.INSTANCE, new JsonObject()).getOrThrow();
                server.streamCodec().encode(packet, recipe);
                assertEquals(CraftingBookCategory.EQUIPMENT, client.streamCodec().decode(packet).category());
                assertEquals(0, packet.readableBytes());
            }
        } finally {
            packet.release();
        }
    }
}
