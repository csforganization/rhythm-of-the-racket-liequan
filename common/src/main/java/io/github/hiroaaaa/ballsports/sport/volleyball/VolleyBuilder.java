package io.github.hiroaaaa.ballsports.sport.volleyball;

import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.match.*;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;

import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyHall;
import net.minecraft.world.entity.player.Player;

import net.minecraft.network.chat.Component;


import net.minecraft.world.level.Level;
import static io.github.hiroaaaa.ballsports.sport.volleyball.VolleyCourt.RULE;

public final class VolleyBuilder extends Item {
    private final boolean hall;
    private final boolean beach;
    public VolleyBuilder(Properties properties, boolean hall) { this(properties, hall, false); }

    public VolleyBuilder(Properties properties, boolean hall, boolean beach) {
        super(properties.stacksTo(1));
        this.hall = hall;
        this.beach = beach;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip,
                              net.minecraft.world.item.TooltipFlag type) {
        tooltip.accept(Component.translatable(getDescriptionId() + ".tip1").withStyle(ChatFormatting.AQUA));
        tooltip.accept(Component.translatable(getDescriptionId() + ".tip2").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        // Delegate to use() so right-clicking a block or air behaves identically.
        return InteractionResult.PASS;
    }

    private StructureBuilderHelper.Spec spec() {
        int halfDepth = hall ? VolleyHall.DEPTH : beach ? VolleyCourt.BEACH.halfDeckLength() : RULE.halfDeckLength();
        int halfWidth = hall ? VolleyHall.WIDTH : beach ? VolleyCourt.BEACH.halfDeckWidth() : RULE.halfDeckWidth();
        int maxY = hall ? VolleyHall.HEIGHT : 4;
        int minY = beach ? -1 : 0;
        int centerDepth = halfDepth + 1;
        return new StructureBuilderHelper.Spec(
                1, halfDepth * 2 + 1, halfWidth, minY, maxY, centerDepth, 2, 1,
                hall ? 64 : 40, hall ? 8.0 : 5.0, hall ? 2.0 : 1.2, hall ? 8.0 : 5.0,
                hall ? 0.85F : 0.75F, 1.12F, hall ? 0.75F : 0.70F, 1.25F);
    }

    @Override
    public InteractionResult use(Level world, Player player, InteractionHand hand) {
        int halfDepth = hall ? VolleyHall.DEPTH : beach ? VolleyCourt.BEACH.halfDeckLength() : RULE.halfDeckLength();
        return StructureBuilderHelper.handleUse(
                this, world, player, hand, spec(),
                Component.translatable("message.ballsports.hall_out_of_bounds"),
                Component.translatable("message.ballsports.card_parlor_blocked"),
                Component.translatable(hall ? "volley.hall_built" : "volley.placed"),
                false, null,
                StructureBuilderHelper.allowSkipExceptCore(halfDepth + 1, 0),
                (serverWorld, user, base, forward, right) -> {
                    BlockPos center = base.relative(forward, halfDepth + 1);
                    return place(serverWorld, user, center, forward, hall, beach);
                },
                hall ? "build_hall" : null);
    }

    public static boolean place(Level world, Player player, BlockPos center, Direction f, boolean hall) {
        return place(world,player,center,f,hall,false);
    }

    public static boolean place(Level world, Player player, BlockPos center, Direction f, boolean hall, boolean beach) {
        if (hall && beach) return false;
        Direction r = f.getClockWise();
        boolean x = f.getAxis() == Direction.Axis.X;
        int depth = hall ? VolleyHall.DEPTH : beach ? VolleyCourt.BEACH.halfDeckLength() : RULE.halfDeckLength();
        int width = hall ? VolleyHall.WIDTH : beach ? VolleyCourt.BEACH.halfDeckWidth() : RULE.halfDeckWidth();
        int height = hall ? VolleyHall.HEIGHT : 4;
        int minY = beach ? -1 : 0;
        for (int u = -depth; u <= depth; u++) for (int w = -width; w <= width; w++) {
            BlockPos floor = center.relative(f,u).relative(r,w);
            for (int y = minY; y <= height; y++) {
                BlockPos p = floor.above(y);
                if (!world.hasChunkAt(p) || !world.isInWorldBounds(p) || !world.getWorldBorder().isWithinBounds(p)) {
                    if (player != null) player.sendOverlayMessage(Component.translatable("message.ballsports.hall_out_of_bounds"));
                    return false;
                }
                if (player != null && !world.mayInteract(player, p)) {
                    player.sendOverlayMessage(Component.translatable("message.ballsports.builder_no_permission"));
                    return false;
                }
            }
        }
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int u = -depth; u <= depth; u++) for (int w = -width; w <= width; w++) {
            BlockPos floor = center.relative(f, u).relative(r, w);
            for (int y = minY; y <= height; y++) {
                BlockPos p = floor.above(y);
                if (!world.isEmptyBlock(p)) {
                    StructureBuilderHelper.setBlockIfBreakable(world, p, air, Block.UPDATE_CLIENTS);
                }
            }
        }
        VolleyCourt.place(world,center,x,beach ? VolleyCourt.BEACH : RULE);
        if (!hall) {
            if (player != null && player.getBlockY() == center.getY()
                    && LoadedBlocks.stateOrAir(world, player.blockPosition()).is(beach ? ModBlocks.BEACH_BASE : ModBlocks.VOLLEY_FLOOR))
                player.teleportTo(player.getX(),center.getY()+1.02,player.getZ());
            return true;
        }
        for (int i = -depth; i <= depth; i++) for (int j = -width; j <= width; j++) {
            int u = Math.abs(i), w = Math.abs(j);
            BlockPos p = center.relative(f,i).relative(r,j);
            if (u > RULE.halfDeckLength() || w > RULE.halfDeckWidth())
                StructureBuilderHelper.setBlockIfBreakable(world,p,ModBlocks.VOLLEY_WOOD.defaultBlockState(),Block.UPDATE_CLIENTS);
        }
        VolleyHall.build((u,w,y,part) -> {
            Direction outward = w<0 ? r.getOpposite() : r;
            BlockState state = material(part,outward);
            StructureBuilderHelper.setBlockIfBreakable(world,center.relative(f,u).relative(r,w).above(y),state,Block.UPDATE_CLIENTS);
        });
        BlockPos board = center.relative(r,8).above(2);
        StructureBuilderHelper.setBlockIfBreakable(world,board,ModBlocks.SCOREBOARD.defaultBlockState().setValue(ScoreboardBlock.FACING,r.getOpposite()),Block.UPDATE_ALL);
        if (LoadedBlocks.entity(world, board) instanceof ScoreboardBlockEntity)
            ((ScoreboardBlockEntity)LoadedBlocks.entity(world, board)).configureForVolleyball();
        return true;
    }

    private static BlockState material(VolleyHall.Part part, Direction outward) {
        Block block;
        switch (part) {
            case PAD: block = Blocks.CONCRETE.blue(); break;
            case PANEL: block = Blocks.OAK_PLANKS; break;
            case FRAME: block = Blocks.STRIPPED_SPRUCE_LOG; break;
            case WINDOW: block = Blocks.GLASS; break;
            case WALL: block = Blocks.SMOOTH_QUARTZ; break;
            case ROOF: block = Blocks.DEEPSLATE_TILES; break;
            case BEAM: block = Blocks.DARK_OAK_PLANKS; break;
            case STEEL: block = Blocks.CONCRETE.lightGray(); break;
            case CHAIN: block = Blocks.IRON_CHAIN; break;
            case LAMP: return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING,true);
            case SEAT: block = Blocks.BIRCH_STAIRS; break;
            case STEP: block = Blocks.STONE_BRICK_STAIRS; break;
            case RAIL: block = Blocks.IRON_BARS; break;
            case PLATFORM: block = Blocks.SMOOTH_QUARTZ; break;
            case CHAIR: block = Blocks.CRIMSON_STAIRS; break;
            case BENCH: block = Blocks.SPRUCE_STAIRS; break;
            case MARK: block = outward == Direction.NORTH || outward == Direction.EAST
                    ? Blocks.CARPET.lightBlue() : Blocks.CARPET.orange(); break;
            case TACTICS: block = Blocks.TARGET; break;
            case CART: block = Blocks.CAULDRON; break;
            case BALL: block = Blocks.STAINED_GLASS.yellow(); break;
            case BACKING: block = Blocks.CONCRETE.black(); break;
            default: throw new AssertionError(part);
        }
        if (block instanceof StairBlock) return block.defaultBlockState().setValue(StairBlock.FACING,outward);
        return block.defaultBlockState();
    }
}
