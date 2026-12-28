package io.github.hiroaaaa.ballsports.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.card.CardTableBlock;
import io.github.hiroaaaa.ballsports.card.CardTablePartBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonNetBlock;
import io.github.hiroaaaa.ballsports.sport.baseball.BaseballHomeRunBoardBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.SnookerTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.SnookerTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongNetBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongTableBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.PingPongTableBlock;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlock;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.volleyball.VolleySurface;
import io.github.hiroaaaa.ballsports.core.registry.CourtFinish;
import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonCourtBlock;
import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonCoreBlock;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonHallBuilderItem;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.block.SoundType;
import java.util.Arrays;
import java.util.List;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import org.junit.jupiter.api.Test;

/**
 * Chunk light and mesh workers call the shape/light query entry points while a chunk is still
 * loading. Those entry points must resolve from the block state alone: reading a neighbouring
 * block or a block entity makes the worker wait on the main thread, which is itself waiting for
 * the worker, and the world load freezes at 0%.
 *
 * <p>Every legal state of the multi-block tables is probed against a poisoned view that only
 * answers for the queried position and fails loudly on anything else.
 */
class BlockLightThreadSafetyTest {

    private static final BlockPos ORIGIN = new BlockPos(8, 64, 8);
    private static final CollisionContext CONTEXT;

    static {
        TestRegistries.prepare();
        CONTEXT = CollisionContext.empty();
    }

    @Test
    void tableShapesNeverQueryNeighbouringBlocksOrBlockEntities() {
        List<Block> blocks = Arrays.asList(
                new BilliardsTableBlock(settings()),
                new BilliardsTablePartBlock(settings()),
                new SnookerTableBlock(settings()),
                new SnookerTablePartBlock(settings()),
                new XiangqiTableBlock(settings()),
                new XiangqiTablePartBlock(settings()),
                new CardTableBlock(settings()),
                new CardTablePartBlock(settings()),
                new PingPongTableBlock(settings()),
                new GiantPingPongTableBlock(settings()),
                new GiantPingPongNetBlock(settings()),
                new BadmintonNetBlock(settings()),
                new MahjongTableBlock(settings()),
                new MahjongTablePartBlock(settings()),
                new ScoreboardBlock(settings()),
                new io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongCoreBlock(settings()),
                new io.github.hiroaaaa.ballsports.sport.pingpong.block.RacketWorkbenchBlock(settings()),
                new io.github.hiroaaaa.ballsports.sport.baseball.BaseballPitchingMachineBlock(settings()),
                new io.github.hiroaaaa.ballsports.whacamole.WhacAMoleMachineBlock(settings()),
                new BaseballHomeRunBoardBlock(settings()));

        int probed = 0;
        for (Block block : blocks) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                probe(state);
                probed++;
            }
        }
        assertTrue(probed > 500, "expected a broad sweep of legal table states, probed " + probed);
    }

    @Test
    void tabletopNeverReadsEvenItsOwnPosition() {
        int count=0;
        BlockGetter poison=poisonedWorld(null);
        for (Block block:Arrays.asList(new CardTableBlock(settings()),new CardTablePartBlock(settings()))) {
            for (BlockState state:block.getStateDefinition().getPossibleStates()) {
                probe(state,poison);
                VoxelShape fixed=state.getCollisionShape(poison,ORIGIN,CONTEXT);
                org.junit.jupiter.api.Assertions.assertSame(fixed,state.getCollisionShape(poison,ORIGIN.above(),CONTEXT));
                count++;
            }
        }
        assertEquals(4*4*7*(1+25),count);
    }

    @Test
    void volleyballFloorNetAndPostNeverReadEvenTheirOwnPosition() {
        Block floor = new VolleySurface(VolleySurface.floorSettings(settings()).dynamicShape());
        Block net = new VolleySurface.Net(settings());
        Block post = new VolleySurface.Post(settings());
        int probed = 0;
        for (Block block : Arrays.asList(floor, net, post, new VolleySurface.Sand(VolleySurface.Sand.sandSettings(settings()).dynamicShape()),
                new VolleySurface(VolleySurface.baseSettings(settings()).dynamicShape()))) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                probe(state, poisonedWorld(null));
                probed++;
            }
        }
        assertEquals(180, probed);
        for (BlockState state : floor.getStateDefinition().getPossibleStates()) {
            int part = state.getValue(VolleySurface.PART);
            assertEquals(part == 7 || part >= 12 && part <= 15 ? 6 : 8, state.getLightEmission());
        }
        BlockState wood = new Block(CourtFinish.volleyWood(settings()).dynamicShape()).defaultBlockState();
        probe(wood, poisonedWorld(null));
        assertEquals(6,wood.getLightEmission());
        for (BlockState state : net.getStateDefinition().getPossibleStates()) {
            VoxelShape shape = state.getCollisionShape(poisonedWorld(null), ORIGIN);
            boolean upper = VolleySurface.Net.upper(state.getValue(VolleySurface.PART));
            assertEquals(upper ? 0 : .4, shape.min(Direction.Axis.Y), 1e-8);
            assertEquals(upper ? .4 : 1, shape.max(Direction.Axis.Y), 1e-8);
        }
    }

    @Test
    void litFloorStatesAreIndependentOfWorld() {
        int count = 0;
        for (Block block : Arrays.asList(
                new BadmintonCourtBlock(CourtFinish.floor(settings(), MapColor.COLOR_GREEN, SoundType.WOOL).dynamicShape()),
                new BadmintonCoreBlock(CourtFinish.floor(settings(), MapColor.COLOR_GREEN, SoundType.WOOL).dynamicShape()),
                new Block(CourtFinish.floor(settings(), MapColor.COLOR_ORANGE, SoundType.WOOD).dynamicShape()),
                new Block(CourtFinish.floor(settings(), MapColor.COLOR_CYAN, SoundType.WOOL).dynamicShape()),
                new Block(CourtFinish.floor(settings(), MapColor.COLOR_BLUE, SoundType.WOOL).dynamicShape()),
                new Block(CourtFinish.floor(settings(), MapColor.SNOW, SoundType.WOOL).dynamicShape()),
                new Block(CourtFinish.floor(settings(), MapColor.COLOR_GREEN, SoundType.WOOL).dynamicShape()),
                new Block(CourtFinish.floor(settings(), MapColor.COLOR_ORANGE, SoundType.WOOL).dynamicShape()),
                new Block(CourtFinish.floor(settings(), MapColor.COLOR_RED, SoundType.WOOL).dynamicShape()))) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                probe(state, poisonedWorld(null));
                assertEquals(15,state.getLightEmission());
                count++;
            }
        }
        assertEquals(247,count);
    }

    @Test
    void badmintonHallIncludesFoundationButNeverTouchesApproach() {
        for (int d=1;d<=47;d++) for (int w=-17;w<=17;w++) for (int y=-1;y<=24;y++)
            assertTrue(BadmintonHallBuilderItem.inside(d,w,y));
        assertTrue(!BadmintonHallBuilderItem.inside(0,0,0));
        assertTrue(!BadmintonHallBuilderItem.inside(48,0,0));
        assertTrue(!BadmintonHallBuilderItem.inside(24,-18,0));
        assertTrue(!BadmintonHallBuilderItem.inside(24,0,25));
    }

    /** A part's own state must resolve the same slice the anchor block reports for that facing. */
    @Test
    void partSlicesMatchTheAnchorBlockSlice() {
        BilliardsTableBlock pool = new BilliardsTableBlock(settings());
        BilliardsTablePartBlock poolPart = new BilliardsTablePartBlock(settings());
        SnookerTableBlock snooker = new SnookerTableBlock(settings());
        SnookerTablePartBlock snookerPart = new SnookerTablePartBlock(settings());
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            BlockState poolCenter = pool.defaultBlockState().setValue(BilliardsTableBlock.FACING, facing);
            BlockState poolSlot = poolPart.defaultBlockState().setValue(BilliardsTablePartBlock.FACING, facing);
            assertEquals(shapeOf(poolCenter).isEmpty(), shapeOf(poolSlot).isEmpty());
            assertEquals(shapeOf(poolCenter).bounds(), shapeOf(poolSlot).bounds());

            BlockState snookerCenter = snooker.defaultBlockState().setValue(BilliardsTableBlock.FACING, facing);
            BlockState snookerSlot = snookerPart.defaultBlockState().setValue(SnookerTablePartBlock.FACING, facing);
            assertEquals(shapeOf(snookerCenter).isEmpty(), shapeOf(snookerSlot).isEmpty());
            assertEquals(shapeOf(snookerCenter).bounds(), shapeOf(snookerSlot).bounds());
        }
    }

    @Test
    void unloadedBoundaryNeverFetchesState() {
        BlockPos edge = new BlockPos(15, 64, 15);
        BlockState own = new BilliardsTablePartBlock(settings()).defaultBlockState();
        net.minecraft.world.level.LevelReader world = (net.minecraft.world.level.LevelReader) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{net.minecraft.world.level.LevelReader.class},
                (proxy, method, args) -> {
                    if ("hasChunkAt".equals(method.getName())) return edge.equals(args[0]);
                    if ("getBlockState".equals(method.getName()) && edge.equals(args[0])) return own;
                    throw new AssertionError(method.getName());
                });
        assertEquals(own, LoadedBlocks.stateIfLoaded(world, edge));
        org.junit.jupiter.api.Assertions.assertNull(LoadedBlocks.stateIfLoaded(world, edge.east()));
        org.junit.jupiter.api.Assertions.assertNull(LoadedBlocks.stateIfLoaded(world, edge.south()));
    }

    private static VoxelShape shapeOf(BlockState state) {
        return state.getShape(poisonedWorld(state), ORIGIN, CONTEXT);
    }

    private static BlockBehaviour.Properties settings() {
        return BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.BLOCK, net.minecraft.resources.Identifier.parse("ballsports:probe")))
                .dynamicShape().noOcclusion();
    }

    private static void probe(BlockState state) {
        probe(state, poisonedWorld(null));
    }

    private static void probe(BlockState state, BlockGetter view) {
        try {
            state.initCache();
            state.getShape(view, ORIGIN, CONTEXT);
            state.getCollisionShape(view, ORIGIN, CONTEXT);
            state.getCollisionShape(view, ORIGIN);
            state.getVisualShape(view, ORIGIN, CONTEXT);
            state.getInteractionShape(view, ORIGIN);
            state.isSignalSource();
            state.getOcclusionShape();
            for (Direction side : Direction.values()) {
                state.getFaceOcclusionShape(side);
                state.skipRendering(state, side);
            }
            state.getLightDampening();
            state.isSolidRender();
            state.propagatesSkylightDown();
            state.getShadeBrightness(view, ORIGIN);
            state.getLightEmission();
            state.useShapeForLightOcclusion();
            state.canOcclude();
        } catch (AssertionError failure) {
            throw new AssertionError("shape/light query read the world for " + state, failure);
        }
    }

    /**
     * Answers only the queried position; every other block or block-entity request is a
     * main-thread dependency and fails immediately.
     */
    private static BlockGetter poisonedWorld(final BlockState originState) {
        return new BlockGetter() {
            @Override
            public BlockEntity getBlockEntity(BlockPos pos) {
                return fail("getBlockEntity", pos);
            }

            @Override
            public BlockState getBlockState(BlockPos pos) {
                if (originState != null && ORIGIN.equals(pos)) {
                    return originState;
                }
                return fail("getBlockState", pos);
            }

            @Override
            public FluidState getFluidState(BlockPos pos) {
                return fail("getFluidState", pos);
            }

            @Override
            public int getLightEmission(BlockPos pos) {
                return fail("getLuminance", pos);
            }

            @Override
            public int getHeight() {
                return 384;
            }

            @Override
            public int getMinY() {
                return -64;
            }

            private <T> T fail(String method, BlockPos pos) {
                AssertionError failure = new AssertionError(
                        "shape/light query called " + method + "(" + pos + "); only the queried position may be read");
                failure.printStackTrace();
                throw failure;
            }
        };
    }
}
