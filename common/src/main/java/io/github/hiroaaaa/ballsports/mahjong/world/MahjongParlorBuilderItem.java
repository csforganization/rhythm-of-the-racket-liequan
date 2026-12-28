package io.github.hiroaaaa.ballsports.mahjong.world;

import net.minecraft.world.item.component.TooltipDisplay;
import io.github.hiroaaaa.ballsports.core.util.HallPlacement;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 方庭牌屋建造卷轴（11×11×7）：
 * 右键在玩家前方一键生成中式木构牌屋（石砖地基、云杉木地板、5×5 红绿双色地毯、深色橡木柱梁、
 * 格栅纸窗、双扇木门与吊灯、双坡飞檐屋顶、书架盆栽茶桌软装，以及中央可直接开局的 3×3 自动麻将桌）。
 */
public class MahjongParlorBuilderItem extends Item {

    private static final int HALF_WIDTH = 5;
    private static final int DEPTH = 11;
    private static final int HEIGHT = 7;
    private static final int CENTER_DEPTH = 6;
    private static final StructureBuilderHelper.Spec SPEC = new StructureBuilderHelper.Spec(
            1, DEPTH, HALF_WIDTH, -1, HEIGHT, CENTER_DEPTH, 2, 1,
            40, 4.0, 1.5, 4.0, 0.75F, 1.15F, 0.70F, 1.28F);

    public MahjongParlorBuilderItem(Properties settings) {
        super(settings);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
        String prefix = tooltipKeyPrefix();
        tooltip.accept(Component.translatable(prefix + ".tip1").withStyle(ChatFormatting.AQUA));
        tooltip.accept(Component.translatable(prefix + ".tip2").withStyle(ChatFormatting.GRAY));
    }

    protected String tooltipKeyPrefix() {
        return "item.ballsports.mahjong_parlor_builder";
    }

    protected String messageKeyPrefix() {
        return "message.ballsports.mahjong_parlor";
    }

    @Override
    public InteractionResult use(Level world, Player user, InteractionHand hand) {
        return StructureBuilderHelper.handleUse(
                this, world, user, hand, SPEC,
                Component.translatable(messageKeyPrefix() + "_out_of_bounds"),
                Component.translatable(messageKeyPrefix() + "_blocked"),
                Component.translatable(messageKeyPrefix() + "_built"),
                false, null, StructureBuilderHelper.allowSkipExceptCore(CENTER_DEPTH, 1),
                (serverWorld, player, base, forward, right) -> {
                    buildParlor(serverWorld, base, forward, right);
                    return true;
                },
                null);
    }

    private void buildParlor(ServerLevel world, BlockPos base, Direction forward, Direction right) {
        HallPlacement placement = new HallPlacement(world, Block.UPDATE_ALL);
        BlockState darkOakLogV = Blocks.DARK_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
        BlockState darkOakLogF = Blocks.DARK_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, forward.getAxis());
        BlockState darkOakLogR = Blocks.DARK_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, right.getAxis());
        BlockState paperWindow = Blocks.STAINED_GLASS_PANE.white().defaultBlockState();
        BlockState stoneBricks = Blocks.STONE_BRICKS.defaultBlockState();
        BlockState darkPlanks = Blocks.DARK_OAK_PLANKS.defaultBlockState();
        BlockState calcite = Blocks.CALCITE.defaultBlockState();

        // 1. 地基、室内木地板、5x5 双色嵌地毯与清空室内空间
        for (int d = 1; d <= DEPTH; d++) {
            for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
                placement.set(offset(base, forward, right, d, w, -1), stoneBricks);

                BlockState floorState;
                boolean isWallBase = (d == DEPTH || Math.abs(w) == HALF_WIDTH || (d == 2 && w != -1 && w != 0));
                if (d == 1 || isWallBase) {
                    floorState = stoneBricks;
                } else if (d == 2) {
                    floorState = Blocks.POLISHED_ANDESITE.defaultBlockState();
                } else if (d >= 5 && d <= 7 && Math.abs(w) <= 1) {
                    floorState = Blocks.WOOL.green().defaultBlockState();
                } else if (d >= 4 && d <= 8 && Math.abs(w) <= 2) {
                    floorState = Blocks.WOOL.red().defaultBlockState();
                } else {
                    floorState = Blocks.SPRUCE_PLANKS.defaultBlockState();
                }
                placement.set(offset(base, forward, right, d, w, 0), floorState);

                for (int y = 1; y <= HEIGHT; y++) {
                    placement.set(offset(base, forward, right, d, w, y), Blocks.AIR.defaultBlockState());
                }
            }
        }

        // 2. 前廊柱与门廊横梁（d = 1）
        for (int y = 1; y <= 3; y++) {
            placement.set(offset(base, forward, right, 1, -HALF_WIDTH, y), darkOakLogV);
            placement.set(offset(base, forward, right, 1, HALF_WIDTH, y), darkOakLogV);
        }
        for (int w = -4; w <= 4; w++) {
            placement.set(offset(base, forward, right, 1, w, 4), darkOakLogR);
        }
        placement.set(offset(base, forward, right, 1, -2, 3), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        placement.set(offset(base, forward, right, 1, 1, 3), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));

        // 3. 正门墙体（d = 2）：双扇木门 + 格栅纸窗 + 门旁迎客红幡
        for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
            boolean isPillar = Math.abs(w) == HALF_WIDTH || w == -2 || w == 1;
            boolean isDoor = (w == -1 || w == 0);
            if (isDoor) {
                DoorHingeSide hinge = (w == -1) ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT;
                placement.set(offset(base, forward, right, 2, w, 1), Blocks.OAK_DOOR.defaultBlockState()
                        .setValue(DoorBlock.FACING, forward)
                        .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER)
                        .setValue(DoorBlock.HINGE, hinge));
                placement.set(offset(base, forward, right, 2, w, 2), Blocks.OAK_DOOR.defaultBlockState()
                        .setValue(DoorBlock.FACING, forward)
                        .setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER)
                        .setValue(DoorBlock.HINGE, hinge));
                placement.set(offset(base, forward, right, 2, w, 3), darkPlanks);
            } else if (isPillar) {
                for (int y = 1; y <= 3; y++) {
                    placement.set(offset(base, forward, right, 2, w, y), darkOakLogV);
                }
            } else if (w == 4) {
                placement.set(offset(base, forward, right, 2, w, 1), darkPlanks);
                placement.set(offset(base, forward, right, 2, w, 2), calcite);
                placement.set(offset(base, forward, right, 2, w, 3), darkOakLogR);
                placement.set(offset(base, forward, right, 1, w, 2),
                        Blocks.WALL_BANNER.red().defaultBlockState().setValue(WallBannerBlock.FACING, forward.getOpposite()));
            } else {
                placement.set(offset(base, forward, right, 2, w, 1), darkPlanks);
                placement.set(offset(base, forward, right, 2, w, 2), paperWindow);
                placement.set(offset(base, forward, right, 2, w, 3), paperWindow);
            }
        }

        // 4. 左右侧墙（|w| = 5, d = 3..11）：三段对称纸窗 + 深色橡木柱梁
        for (int d = 3; d <= DEPTH; d++) {
            boolean isSidePillar = (d == 5 || d == 8 || d == DEPTH);
            for (int side = -1; side <= 1; side += 2) {
                int w = side * HALF_WIDTH;
                if (isSidePillar) {
                    for (int y = 1; y <= 3; y++) {
                        placement.set(offset(base, forward, right, d, w, y), darkOakLogV);
                    }
                } else {
                    placement.set(offset(base, forward, right, d, w, 1), darkPlanks);
                    placement.set(offset(base, forward, right, d, w, 2), paperWindow);
                    placement.set(offset(base, forward, right, d, w, 3), darkOakLogF);
                }
            }
        }

        // 5. 后墙（d = 11, w = -4..4）：两侧纸窗 + 中央粉白照壁
        for (int w = -4; w <= 4; w++) {
            boolean isBackPillar = (Math.abs(w) == 2);
            if (isBackPillar) {
                for (int y = 1; y <= 3; y++) {
                    placement.set(offset(base, forward, right, DEPTH, w, y), darkOakLogV);
                }
            } else if (Math.abs(w) <= 1) {
                placement.set(offset(base, forward, right, DEPTH, w, 1), darkPlanks);
                placement.set(offset(base, forward, right, DEPTH, w, 2), calcite);
                placement.set(offset(base, forward, right, DEPTH, w, 3), calcite);
            } else {
                placement.set(offset(base, forward, right, DEPTH, w, 1), darkPlanks);
                placement.set(offset(base, forward, right, DEPTH, w, 2), paperWindow);
                placement.set(offset(base, forward, right, DEPTH, w, 3), paperWindow);
            }
        }

        // 6. 双坡飞檐屋顶与山墙封顶（d = 1..11, y = 4..7）
        for (int d = 1; d <= DEPTH; d++) {
            boolean isGableWall = (d == 2 || d == DEPTH);
            for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
                int aw = Math.abs(w);
                if (isGableWall && aw <= 4) {
                    placement.set(offset(base, forward, right, d, w, 4), (aw <= 3) ? calcite : darkOakLogR);
                    if (aw <= 2) {
                        placement.set(offset(base, forward, right, d, w, 5), calcite);
                    }
                }

                if (aw == 5) {
                    Direction stairFacing = (w < 0) ? right : right.getOpposite();
                    placement.set(offset(base, forward, right, d, w, 4),
                            Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, stairFacing));
                } else if (aw == 4) {
                    placement.set(offset(base, forward, right, d, w, 5),
                            Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
                } else if (aw == 3) {
                    Direction stairFacing = (w < 0) ? right : right.getOpposite();
                    placement.set(offset(base, forward, right, d, w, 5),
                            Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, stairFacing));
                } else if (aw == 2) {
                    placement.set(offset(base, forward, right, d, w, 6),
                            Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
                } else if (aw == 1) {
                    Direction stairFacing = (w < 0) ? right : right.getOpposite();
                    placement.set(offset(base, forward, right, d, w, 6),
                            Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, stairFacing));
                } else {
                    placement.set(offset(base, forward, right, d, 0, 6), darkOakLogF);
                    placement.set(offset(base, forward, right, d, 0, 7),
                            Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
                }
            }
        }

        // 7. 室内木构梁架与五盏暖光吊灯（梁架实心托举，吊灯无悬空缝隙）
        BlockState hangingLantern = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
        for (int beamD : new int[]{3, CENTER_DEPTH, 9}) {
            for (int bw = -2; bw <= 2; bw++) {
                placement.set(offset(base, forward, right, beamD, bw, 5), darkOakLogR);
            }
        }
        placement.set(offset(base, forward, right, CENTER_DEPTH, 0, 4), hangingLantern);
        for (int ld = 3; ld <= 9; ld += 6) {
            for (int lw = -2; lw <= 2; lw += 4) {
                placement.set(offset(base, forward, right, ld, lw, 4), hangingLantern);
            }
        }

        // 8. 室内四角茶水与雅集软装（书架、茶桶、竹盆栽、边桌）
        BlockState barrelUp = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP);
        // 左后角：书架与翠竹
        placement.set(offset(base, forward, right, 10, -4, 1), Blocks.BOOKSHELF.defaultBlockState());
        placement.set(offset(base, forward, right, 10, -4, 2), Blocks.BOOKSHELF.defaultBlockState());
        placement.set(offset(base, forward, right, 10, -4, 3), Blocks.POTTED_BAMBOO.defaultBlockState());
        placement.set(offset(base, forward, right, 10, -3, 1), barrelUp);
        placement.set(offset(base, forward, right, 10, -3, 2), Blocks.FLOWER_POT.defaultBlockState());

        // 右后角：书架与茶水矮几
        placement.set(offset(base, forward, right, 10, 4, 1), Blocks.BOOKSHELF.defaultBlockState());
        placement.set(offset(base, forward, right, 10, 4, 2), Blocks.BOOKSHELF.defaultBlockState());
        placement.set(offset(base, forward, right, 10, 4, 3), Blocks.POTTED_RED_TULIP.defaultBlockState());
        placement.set(offset(base, forward, right, 10, 3, 1), Blocks.DARK_OAK_FENCE.defaultBlockState());
        placement.set(offset(base, forward, right, 10, 3, 2), Blocks.OAK_PRESSURE_PLATE.defaultBlockState());

        // 左前与右前角：客座茶桶与盆栽
        placement.set(offset(base, forward, right, 3, -4, 1), barrelUp);
        placement.set(offset(base, forward, right, 3, -4, 2), Blocks.POTTED_BAMBOO.defaultBlockState());
        placement.set(offset(base, forward, right, 3, 4, 1), barrelUp);
        placement.set(offset(base, forward, right, 3, 4, 2), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false));

        // 9. 中央直接开局的 3×3 自动牌桌
        BlockPos tableCenter = offset(base, forward, right, CENTER_DEPTH, 0, 1);
        placeCenterTable(placement, world, tableCenter, forward);
        placement.finish();
    }

    protected void placeCenterTable(HallPlacement placement, ServerLevel world, BlockPos tableCenter, Direction forward) {
        placement.set(tableCenter, ModBlocks.MAHJONG_TABLE.defaultBlockState());
        Block partBlock = ModBlocks.MAHJONG_TABLE_PART;
        if (partBlock != null) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockState partState = partBlock.defaultBlockState()
                            .setValue(MahjongTablePartBlock.DX, dx + 1)
                            .setValue(MahjongTablePartBlock.DZ, dz + 1);
                    placement.set(tableCenter.offset(dx, 0, dz), partState);
                }
            }
        }
    }

    private static BlockPos offset(BlockPos base, Direction forward, Direction right, int forwardSteps, int rightSteps, int upSteps) {
        return base.relative(forward, forwardSteps).relative(right, rightSteps).above(upSteps);
    }
}
