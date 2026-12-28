package io.github.hiroaaaa.ballsports.card;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;

public class CardTablePartBlock extends Block {

    public static final IntegerProperty DX = IntegerProperty.create("dx", 0, 4);
    public static final IntegerProperty DZ = IntegerProperty.create("dz", 0, 4);
    public static final EnumProperty<Direction> FACING = CardTableBlock.FACING;
    public static final EnumProperty<CardLayout> LAYOUT = CardTableBlock.LAYOUT;
    public static final IntegerProperty SEATS = CardTableBlock.SEATS;

    public CardTablePartBlock(Properties settings) {
        super(settings);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(DX, 0).setValue(DZ, 0)
                .setValue(FACING, Direction.NORTH)
                .setValue(LAYOUT, CardLayout.SQUARE)
                .setValue(SEATS, 4));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DX, DZ, FACING, LAYOUT, SEATS);
    }

    private static int offsetX(BlockState state) {
        return state.getValue(DX) == 4 ? -2 : state.getValue(DX) - 1;
    }

    private static int offsetZ(BlockState state) {
        return state.getValue(DZ) == 4 ? -2 : state.getValue(DZ) - 1;
    }

    private static VoxelShape shapeFor(BlockState state) {
        return CardShapes.forState(state, offsetX(state), offsetZ(state));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return shapeFor(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return shapeFor(state);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    public static BlockPos centerPosOf(BlockPos partPos, BlockState state) {
        int offsetX = state.getValue(DX) == 4 ? -2 : state.getValue(DX) - 1;
        int offsetZ = state.getValue(DZ) == 4 ? -2 : state.getValue(DZ) - 1;
        return partPos.offset(-offsetX, 0, -offsetZ);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader world, BlockPos pos, BlockState state, boolean includeData) {
        return io.github.hiroaaaa.ballsports.core.registry.ModBlocks.CARD_TABLE_ITEM != null
            ? new ItemStack(io.github.hiroaaaa.ballsports.core.registry.ModBlocks.CARD_TABLE_ITEM)
            : ItemStack.EMPTY;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        return CardTableBlock.interact(world, centerPosOf(pos, state), player,hit);
    }

    @Override
    public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        if (!world.isClientSide() && !CardTableBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            boolean drop = player != null && !player.isCreative();
            CardTableBlock.clearEntireTableFromPart(world, center, pos, drop);
        }
        return super.playerWillDestroy(world, pos, state, player);
    }

    @Override
    public void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean moved) {
        BlockState newState = world.getBlockState(pos);
        if (!state.is(newState.getBlock()) && !world.isClientSide() && !CardTableBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            CardTableBlock.clearEntireTableFromPart(world, center, pos, true);
        }
        super.affectNeighborsAfterRemoval(state, world, pos, moved);
    }
}
