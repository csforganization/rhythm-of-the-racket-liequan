package io.github.hiroaaaa.ballsports.core.util;

import com.mojang.serialization.MapCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Keep existing flat field names for disk saves and the smaller public table update tags. */
public final class GameData {
    private static final MapCodec<CompoundTag> FIELDS = MapCodec.assumeMapUnsafe(CompoundTag.CODEC);

    private GameData() {
    }

    public static CompoundTag read(ValueInput input) {
        return input.read(FIELDS).orElseGet(CompoundTag::new);
    }

    public static void write(ValueOutput output, CompoundTag fields) {
        output.store(FIELDS, fields);
    }
}
