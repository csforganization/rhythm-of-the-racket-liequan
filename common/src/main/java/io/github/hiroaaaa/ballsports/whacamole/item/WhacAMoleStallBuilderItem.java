package io.github.hiroaaaa.ballsports.whacamole.item;

import net.minecraft.world.item.component.TooltipDisplay;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMole;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * One-click Carnival Whac-A-Mole Stall builder (7x6x6 including the floor).
 * Reuses StructureBuilderHelper two-step anti-misclick:
 * normal right-click previews the 3D X-ray wireframe, Shift+right-click builds
 * (overwriting terrain while skipping unbreakable bedrock).
 */
public class WhacAMoleStallBuilderItem extends Item {
    private static final StructureBuilderHelper.Spec SPEC = new StructureBuilderHelper.Spec(
            1, 6, 3, 0, 5, 3, 2, 1,
            32, 3.0, 1.5, 3.0, 0.72F, 1.15F, 0.65F, 1.30F);

    public WhacAMoleStallBuilderItem(Properties settings) {
        super(settings);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
        tooltip.accept(Component.translatable("item.ballsports.whac_stall_builder.tip1").withStyle(ChatFormatting.GOLD));
        tooltip.accept(Component.translatable("item.ballsports.whac_stall_builder.tip2").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResult use(Level world, Player user, InteractionHand hand) {
        return StructureBuilderHelper.handleUse(
                this, world, user, hand, SPEC,
                Component.translatable("message.ballsports.whac_stall_out_of_bounds"),
                Component.translatable("message.ballsports.whac_stall_blocked"),
                Component.translatable("message.ballsports.whac_stall_built"),
                false, null, (level, pos, state, d, w, y) -> d != 4 || y != 1 || Math.abs(w) != 1,
                (sw, u, base, f, r) -> buildStall(sw, base, f, r),
                null);
    }

    private static boolean buildStall(Level world, BlockPos base, Direction f, Direction r) {
        Direction frontFace = f.getOpposite();
        for (int d = 1; d <= 6; d++) {
            for (int w = -3; w <= 3; w++) {
                // Ground floor (y=0): checkered warm carnival wood & red carpet trim
                BlockPos floorPos = StructureBuilderHelper.offset(base, f, r, d, w, 0);
                BlockState floorState = ((d + w) & 1) == 0
                        ? Blocks.SPRUCE_PLANKS.defaultBlockState()
                        : Blocks.SMOOTH_QUARTZ.defaultBlockState();
                if (w == -3 || w == 3 || d == 1 || d == 6) {
                    floorState = Blocks.DARK_OAK_PLANKS.defaultBlockState();
                }
                StructureBuilderHelper.setBlockIfBreakable(world, floorPos, floorState, Block.UPDATE_ALL);

                // Clear interior volume (y=1..5)
                for (int y = 1; y <= 5; y++) {
                    BlockPos p = StructureBuilderHelper.offset(base, f, r, d, w, y);
                    BlockState placed = null;

                    // Corner & mid dark oak pillars
                    if ((w == -3 || w == 3) && (d == 1 || d == 6) && y <= 4) {
                        placed = Blocks.DARK_OAK_LOG.defaultBlockState();
                    } else if (d == 6 && y <= 4) {
                        // Back wall with festive red & cream vertical carnival stripes
                        placed = (Math.abs(w) % 2 == 0)
                                ? Blocks.DYED_TERRACOTTA.red().defaultBlockState()
                                : Blocks.DYED_TERRACOTTA.white().defaultBlockState();
                        if (y == 3 && (w == -2 || w == 0 || w == 2)) {
                            placed = Blocks.GLOWSTONE.defaultBlockState();
                        }
                    } else if ((w == -3 || w == 3) && d >= 2 && d <= 5 && y == 1) {
                        // Side counter railing
                        placed = Blocks.SPRUCE_FENCE.defaultBlockState();
                    } else if (d == 1 && y == 4) {
                        // Front red-and-white awning overhang lip
                        placed = ((w + 3) % 2 == 0)
                                ? Blocks.WOOL.red().defaultBlockState()
                                : Blocks.WOOL.white().defaultBlockState();
                    } else if (d >= 2 && d <= 6 && y == 5) {
                        // Striped carnival roof canopy
                        placed = ((w + 3) % 2 == 0)
                                ? Blocks.WOOL.red().defaultBlockState()
                                : Blocks.WOOL.white().defaultBlockState();
                    } else if (d == 1 && y == 3 && (w == -2 || w == 2)) {
                        // Hanging string lights
                        placed = Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true);
                    } else if (d == 2 && y == 4 && w == 0) {
                        placed = Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true);
                    } else if (d == 4 && y == 1 && (w == -1 || w == 1)) {
                        // Dual side-by-side PK Whac-A-Mole machines!
                        placed = WhacAMole.MACHINE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, frontFace);
                    } else if (d == 4 && y == 1 && w == 0) {
                        // Center hammer supply barrel
                        placed = Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, frontFace);
                    } else if (d == 5 && y == 1 && (w == -2 || w == 2)) {
                        placed = Blocks.HAY_BLOCK.defaultBlockState();
                    }

                    if (placed != null) {
                        StructureBuilderHelper.setBlockIfBreakable(world, p, placed, Block.UPDATE_ALL);
                    } else if (!world.isEmptyBlock(p)) {
                        StructureBuilderHelper.setBlockIfBreakable(world, p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            }
        }

        // Fill supply barrel with 2 red hammers + 1 gold hammer so players can jump right in!
        BlockPos barrelPos = StructureBuilderHelper.offset(base, f, r, 4, 0, 1);
        if (LoadedBlocks.entity(world, barrelPos) instanceof BarrelBlockEntity) {
            BarrelBlockEntity barrel = (BarrelBlockEntity) LoadedBlocks.entity(world, barrelPos);
            barrel.setItem(0, new ItemStack(WhacAMole.HAMMER_RED));
            barrel.setItem(1, new ItemStack(WhacAMole.HAMMER_RED));
            barrel.setItem(2, new ItemStack(WhacAMole.HAMMER_GOLD));
            barrel.setChanged();
        }

        // Glowing carnival marquee sign at front fascia
        BlockPos signPos = StructureBuilderHelper.offset(base, f, r, 1, 0, 4);
        BlockPos mountBehind = StructureBuilderHelper.offset(base, f, r, 2, 0, 4);
        StructureBuilderHelper.setBlockIfBreakable(world, mountBehind, Blocks.DARK_OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
        StructureBuilderHelper.setBlockIfBreakable(world, signPos,
                Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, frontFace),
                Block.UPDATE_ALL);
        if (LoadedBlocks.entity(world, signPos) instanceof SignBlockEntity) {
            SignText text = new SignText()
                    .setColor(DyeColor.YELLOW)
                    .setHasGlowingText(true)
                    .setMessage(1, Component.literal("★ WHAC-A-MOLE ★"))
                    .setMessage(2, Component.literal("1P · 2P · PK"));
            ((SignBlockEntity) LoadedBlocks.entity(world, signPos)).setText(text, true);
        }
        return true;
    }
}
