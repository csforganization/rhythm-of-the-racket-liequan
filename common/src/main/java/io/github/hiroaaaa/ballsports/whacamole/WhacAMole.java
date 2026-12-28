package io.github.hiroaaaa.ballsports.whacamole;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem;
import io.github.hiroaaaa.ballsports.whacamole.item.WhacAMoleStallBuilderItem;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;

/**
 * Self-contained registration bootstrap for the Whac-A-Mole arcade subsystem.
 */
public final class WhacAMole {
    public static Block MACHINE;
    public static Item MACHINE_ITEM;
    public static BlockEntityType<WhacAMoleMachineBlockEntity> MACHINE_TYPE;
    public static Item HAMMER_RED;
    public static Item HAMMER_GOLD;
    public static Item STALL_BUILDER;

    private WhacAMole() {
    }

    public static void register() {
        Registrar.block("whac_a_mole_machine", props -> new WhacAMoleMachineBlock(
                props
                        .mapColor(MapColor.WOOD)
                        .strength(2.0F)
                        .sound(SoundType.WOOD)
                        .noOcclusion()
                        .lightLevel(s -> 4)), v -> MACHINE = v);
        Registrar.item("whac_a_mole_machine", props -> new BlockItem(MACHINE, props.useBlockDescriptionPrefix()), v -> MACHINE_ITEM = v);
        Registrar.blockEntityType("whac_a_mole_machine", () -> BallSportsServices.PLATFORM.createBlockEntityType(
                WhacAMoleMachineBlockEntity::new, MACHINE), v -> MACHINE_TYPE = v);
        Registrar.item("toy_hammer_red", props -> new ToyHammerItem(false, props.stacksTo(1)), v -> HAMMER_RED = v);
        Registrar.item("toy_hammer_gold", props -> new ToyHammerItem(true, props.stacksTo(1)), v -> HAMMER_GOLD = v);
        Registrar.item("whac_stall_builder", props -> new WhacAMoleStallBuilderItem(props.stacksTo(1)), v -> STALL_BUILDER = v);

        WhacAMoleServer.register();
    }
}
