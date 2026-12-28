package io.github.hiroaaaa.ballsports.core.registry;

import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.block.SoundType;

public final class CourtFinish {
    public static final int LIGHT = 15;

    public static BlockBehaviour.Properties volleyWood(BlockBehaviour.Properties props) {
        return floor(props, MapColor.COLOR_ORANGE, SoundType.WOOD).lightLevel(state -> 6);
    }

    private CourtFinish() {}

    public static BlockBehaviour.Properties floor(BlockBehaviour.Properties props, MapColor color, SoundType sound) {
        return props.mapColor(color).strength(1.0F).sound(sound)
                .lightLevel(state -> LIGHT);
    }
}
