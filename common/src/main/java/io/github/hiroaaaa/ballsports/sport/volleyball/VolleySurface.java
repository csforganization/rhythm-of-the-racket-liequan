package io.github.hiroaaaa.ballsports.sport.volleyball;


import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ColoredFallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

public class VolleySurface extends Block {
    public static final BooleanProperty X = BooleanProperty.create("along_x");
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 17);

    public static Properties floorSettings(Properties props) {
        return io.github.hiroaaaa.ballsports.core.registry.CourtFinish.floor(props, MapColor.COLOR_ORANGE,
                net.minecraft.world.level.block.SoundType.WOOL).lightLevel(state -> {
            int part = state.getValue(PART);
            return part == 7 || part >= 12 && part <= 15 ? 6 : 8;
        });
    }

    public VolleySurface(Properties settings) { super(settings); }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(X, PART);
    }

    public static Properties baseSettings(Properties props) {
        return props.mapColor(MapColor.SAND).strength(.8F);
    }

    public static final class Sand extends ColoredFallingBlock {
        public Sand(Properties settings) {
            super(new net.minecraft.util.ColorRGBA(0xDBD3A0), settings);
        }

        public static Properties sandSettings(Properties props) {
            return props.mapColor(MapColor.SAND).strength(.5F)
                    .sound(net.minecraft.world.level.block.SoundType.SAND);
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(X, PART);
        }

        @Override
        public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
            recover(world,pos,state,player);
            return super.playerWillDestroy(world,pos,state,player);
        }

        @Override
        public void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean moved) {
            BlockState next = world.getBlockState(pos);
            if (!world.isClientSide() && !next.is(this)) VolleyCourt.remove(world,pos,state);
            super.affectNeighborsAfterRemoval(state, world, pos, moved);
        }
    }

    private static void recover(Level world, BlockPos pos, BlockState state, Player player) {
        if (world.isClientSide()) return;
        io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig rule = VolleyCourt.remove(world,pos,state);
        if (rule != null && !player.isCreative())
            popResource(world,pos,new ItemStack(rule == VolleyCourt.BEACH ? ModItems.BEACH_COURT : ModItems.VOLLEY_COURT));
    }

    @Override
    public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        recover(world,pos,state,player);
        return super.playerWillDestroy(world,pos,state,player);
    }

    @Override
    public void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean moved) {
        BlockState next = world.getBlockState(pos);
        if (!world.isClientSide() && !next.is(this)) VolleyCourt.remove(world,pos,state);
        super.affectNeighborsAfterRemoval(state, world, pos, moved);
    }

    public static final class Post extends VolleySurface {
        private static final VoxelShape[] SHAPES = {
                box(2,0,2,14,16,14),
                box(4,0,4,12,16,12),
                box(6,0,6,10,8,10)
        };

        public Post(Properties settings) { super(settings); }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
            return SHAPES[state.getValue(PART) % 3];
        }
    }

    public static final class Net extends VolleySurface {
        private static final double LOW = (VolleyCourt.RULE.bottom - 1) * 16;
        private static final double HIGH = (VolleyCourt.RULE.top - 2) * 16;
        private static final VoxelShape[] SHAPES = {
                box(0, LOW, 7, 16, 16, 9),
                box(0, 0, 7, 16, HIGH, 9),
                box(7, LOW, 0, 9, 16, 16),
                box(7, 0, 0, 9, HIGH, 16)
        };

        public static boolean upper(int part) { return part == 1 || part == 4 || part == 6; }

        public Net(Properties settings) { super(settings); }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
            return SHAPES[(state.getValue(X) ? 2 : 0) + (upper(state.getValue(PART)) ? 1 : 0)];
        }
    }
}
