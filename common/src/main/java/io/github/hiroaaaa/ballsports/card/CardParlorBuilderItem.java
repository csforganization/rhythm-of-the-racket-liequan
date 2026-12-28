package io.github.hiroaaaa.ballsports.card;

import net.minecraft.world.item.component.TooltipDisplay;
import io.github.hiroaaaa.ballsports.core.util.HallPlacement;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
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

public class CardParlorBuilderItem extends Item {

    private static final int HALF_WIDTH = 7;
    private static final int DEPTH = 15;
    private static final int HEIGHT = 7;
    private static final int CENTER_DEPTH = 8;
    private static final StructureBuilderHelper.Spec SPEC = new StructureBuilderHelper.Spec(
            1, DEPTH, HALF_WIDTH, -1, HEIGHT, CENTER_DEPTH, 2, 1,
            40, 4.0, 1.5, 4.0, 0.75F, 1.15F, 0.70F, 1.28F);

    public CardParlorBuilderItem(Properties settings) {
        super(settings);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
        tooltip.accept(Component.translatable("item.ballsports.card_parlor.tip1").withStyle(ChatFormatting.AQUA));
        tooltip.accept(Component.translatable("item.ballsports.card_parlor.tip2").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResult use(Level world, Player user, InteractionHand hand) {
        return StructureBuilderHelper.handleUse(
                this, world, user, hand, SPEC,
                Component.translatable("message.ballsports.card_parlor_out_of_bounds"),
                Component.translatable("message.ballsports.card_parlor_blocked"),
                Component.translatable("message.ballsports.card_parlor_built"),
                false, null, StructureBuilderHelper.allowSkipExceptCore(CENTER_DEPTH, 1),
                (serverWorld, player, base, forward, right) -> {
                    buildParlor(serverWorld, base, forward, right);
                    return true;
                },
                null);
    }

    private static void buildParlor(ServerLevel world, BlockPos base, Direction forward, Direction right) {

        HallPlacement hall = new HallPlacement(world, Block.UPDATE_ALL);
        for (int d = 1; d <= DEPTH; d++) {
            for (int w = -7; w <= 7; w++) {
                BlockPos p = offset(base, forward, right, d, w, 0);
                int x = Math.abs(w), z = Math.abs(d - 8), ring = Math.max(x, z);
                hall.set(p.below(), Blocks.STONE_BRICKS.defaultBlockState());
                Block floor = ring == 7 ? Blocks.POLISHED_ANDESITE : ring == 4 ? Blocks.WOOL.red()
                        : ring == 3 && (x+z)%2 == 0 ? Blocks.WOOL.yellow() : ring <= 3 ? Blocks.WOOL.cyan() : Blocks.SPRUCE_PLANKS;
                hall.set(p, floor.defaultBlockState());
                boolean post = ring == 7 && (x == 7 ? z % 4 == 3 : x % 4 == 3);
                for (int h = 1; h <= 5; h++) {
                    Block wall = Blocks.AIR;
                    if (ring == 7) {
                        if (post || h == 5) wall = Blocks.DARK_OAK_LOG;
                        else if (d == 1 && x <= 1 && h <= 3) wall = Blocks.AIR;
                        else if (h == 1 || h == 4) wall = Blocks.DARK_OAK_PLANKS;
                        else wall = Blocks.STAINED_GLASS_PANE.orange();
                    } else if (h == 5 && (x == 3 || z == 3)) wall = Blocks.DARK_OAK_PLANKS;
                    hall.set(p.above(h), wall.defaultBlockState());
                }
                hall.set(p.above(6), (ring == 7 ? Blocks.DEEPSLATE_TILES : Blocks.SPRUCE_PLANKS).defaultBlockState());
                hall.set(p.above(7), ring == 6 || ring == 2 ? Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState()
                        : ring < 6 ? Blocks.DEEPSLATE_TILES.defaultBlockState() : Blocks.AIR.defaultBlockState());
                if (x == 3 && z == 3 || x == 6 && z == 3) {
                    hall.set(p.above(4), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
                }
                if (d == 14 && x <= 4 || x == 6 && z == 5) {
                    hall.set(p.above(), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, forward.getOpposite()));
                    hall.set(p.above(2), (x % 2 == 0 ? Blocks.POTTED_FERN : Blocks.LANTERN).defaultBlockState());
                }
                if (x == 6 && z <= 2) {
                    hall.set(p.above(), Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(
                            net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, w>0?right:right.getOpposite()));
                }
                if (x == 5 && z <= 1) hall.set(p.above(), Blocks.SPRUCE_SLAB.defaultBlockState());
                if (d == 14 && x >= 2 && x <= 4) {
                    hall.set(p.above(), Blocks.BOOKSHELF.defaultBlockState());
                    hall.set(p.above(2), Blocks.BOOKSHELF.defaultBlockState());
                    hall.set(p.above(3), Blocks.CHISELED_BOOKSHELF.defaultBlockState());
                }
            }
        }
        BlockPos center = offset(base, forward, right, CENTER_DEPTH, 0, 1);
        hall.set(center, ModBlocks.CARD_TABLE.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, forward));
        CardTableBlock.placeParts(world, center);
        hall.finish();
    }

    private static void preview(ServerLevel world, BlockPos p) {
        world.sendParticles(ParticleTypes.END_ROD, p.getX()+.5, p.getY()+.15, p.getZ()+.5, 1, 0, 0, 0, 0);
    }

    private static BlockPos offset(BlockPos base, Direction forward, Direction right, int d, int w, int h) {
        return base.relative(forward, d).relative(right, w).above(h);
    }
}
