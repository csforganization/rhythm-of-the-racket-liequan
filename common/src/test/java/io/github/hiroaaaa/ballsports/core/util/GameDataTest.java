package io.github.hiroaaaa.ballsports.core.util;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class GameDataTest {
    @Test
    void mergesExistingFieldsWithoutWrappingOrChangingNestedTypes() {
        ProblemReporter.Collector problems = new ProblemReporter.Collector();
        TagValueOutput out = TagValueOutput.createWithContext(problems, RegistryAccess.EMPTY);
        out.putString("id", "ballsports:mahjong_table");
        CompoundTag fields = new CompoundTag();
        fields.putString("SeatName0", "小雪");
        UUID uuid = new UUID(123, 456);
        fields.store("HostUuid", UUIDUtil.CODEC, uuid);
        CompoundTag item = new CompoundTag();
        item.putString("id", "minecraft:emerald");
        item.putInt("count", 5);
        ListTag escrow = new ListTag();
        escrow.add(item);
        CompoundTag wager = new CompoundTag();
        wager.put("Escrow0", escrow);
        fields.put("WageringState", wager);

        GameData.write(out, fields);
        CompoundTag data = out.buildResult();
        CompoundTag expected = fields.copy();
        expected.putString("id", "ballsports:mahjong_table");
        assertEquals(expected, data);
        CompoundTag restored = GameData.read(TagValueInput.create(problems, RegistryAccess.EMPTY, data));
        assertEquals(expected, restored);
        assertEquals(uuid, restored.read("HostUuid", UUIDUtil.CODEC).orElse(null));
        assertTrue(problems.isEmpty(), problems::getTreeReport);
    }

    @Test
    void acceptsAnEmptyUpdate() {
        ProblemReporter.Collector problems = new ProblemReporter.Collector();
        assertTrue(GameData.read(TagValueInput.create(problems, RegistryAccess.EMPTY, new CompoundTag())).isEmpty());
        assertTrue(problems.isEmpty(), problems::getTreeReport);
    }
}
