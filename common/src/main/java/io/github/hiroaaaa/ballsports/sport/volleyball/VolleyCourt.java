package io.github.hiroaaaa.ballsports.sport.volleyball;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;

public final class VolleyCourt {
    public static final VolleyballRuleConfig RULE = VolleyballRuleConfig.INDOOR;
    public static final VolleyballRuleConfig BEACH = VolleyballRuleConfig.BEACH;
    public final VolleyballRuleConfig rule;
    public final Vec3 center;
    public final boolean x;

    public VolleyCourt(Vec3 center, boolean x) {
        this(center,x,RULE);
    }

    public VolleyCourt(Vec3 center, boolean x, VolleyballRuleConfig rule) {
        this.rule = rule;
        this.center = center;
        this.x = x;
    }

    public double u(Vec3 p) { return x ? p.x - center.x : p.z - center.z; }
    public double w(Vec3 p) { return x ? p.z - center.z : p.x - center.x; }
    public Vec3 at(double u, double h, double w) { return center.add(x ? u : w, h, x ? w : u); }
    public boolean near(Vec3 p) {
        return Math.abs(u(p)) <= rule.length / 2 + 4 && Math.abs(w(p)) <= rule.width / 2 + 4
                && Math.abs(p.y - center.y) < 6;
    }

    private static final ThreadLocal<Boolean> CLEARING = new ThreadLocal<>();

    public static BlockPos tile(BlockPos origin, boolean x, int u, int w) {
        return x ? origin.offset(-u,0,w) : origin.offset(w,0,u);
    }

    private interface Piece {
        void set(BlockPos pos, BlockState state);
    }

    public enum Layer { SANDSTONE, RIM, SAND, WOOD }

    public interface DeckSink {
        void set(BlockPos pos, Layer layer, int panel);
    }

    public static void deck(BlockPos origin, boolean x, VolleyballRuleConfig rule, DeckSink sink) {
        for (int u=-rule.halfDeckLength(); u<=rule.halfDeckLength(); u++) {
            for (int w=-rule.halfDeckWidth(); w<=rule.halfDeckWidth(); w++) {
                BlockPos pos = tile(origin,x,u,w);
                if (rule == BEACH) {
                    sink.set(pos.below(),Layer.SANDSTONE,0);
                    boolean rim = Math.abs(u) == rule.halfDeckLength() || Math.abs(w) == rule.halfDeckWidth();
                    sink.set(pos,rim ? Layer.RIM : Layer.SAND,rim ? 1 : rule.panel(u,w));
                } else {
                    sink.set(pos,Layer.WOOD,rule.panel(u,w));
                }
            }
        }
    }

    private static void each(BlockPos origin, boolean x, VolleyballRuleConfig rule, Piece piece) {
        deck(origin,x,rule,(pos,layer,panel) -> {
            Block block = layer == Layer.WOOD ? ModBlocks.VOLLEY_FLOOR :
                    layer == Layer.SAND ? ModBlocks.BEACH_SAND : ModBlocks.BEACH_BASE;
            piece.set(pos,part(block,x,panel));
        });
        if (rule == BEACH) {
            for (int u : new int[]{-6,-5,-4,4,5,6}) {
                piece.set(tile(origin,x,u,-rule.halfDeckWidth()).above(), Blocks.OAK_STAIRS.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.StairBlock.FACING,x ? Direction.NORTH : Direction.WEST));
            }
        }
        int side = rule.width/2;
        for (int w=-side-1; w<=side+1; w++) {
            BlockPos pos = tile(origin,x,0,w);
            if (Math.abs(w) <= side) {
                int edge = w == -side ? 3 : w == side ? 5 : 0;
                piece.set(pos.above(2),part(ModBlocks.VOLLEY_NET,x,w == 0 ? 2 : edge));
                piece.set(pos.above(3),part(ModBlocks.VOLLEY_NET,x,edge+1));
            } else if (Math.abs(w) == side+1) {
                for (int layer=0;layer<3;layer++)
                    piece.set(pos.above(layer+1),part(ModBlocks.VOLLEY_POST,x,layer+(w>0 ? 3 : 0)));
            }
        }
    }

    private static BlockState part(Block block, boolean x, int part) {
        return block.defaultBlockState().setValue(VolleySurface.X,x).setValue(VolleySurface.PART,part);
    }

    private static BlockPos board(BlockPos origin, boolean x) {
        return tile(origin,x,0,BEACH.halfDeckWidth()).above();
    }

    public static void place(Level world, BlockPos origin, boolean x, VolleyballRuleConfig rule) {
        each(origin,x,rule,(p,s) -> io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper
                .setBlockIfBreakable(world,p,s,Block.UPDATE_CLIENTS));
        if (rule == BEACH) {
            BlockPos p = board(origin,x);
            io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper.setBlockIfBreakable(
                    world,p,ModBlocks.SCOREBOARD.defaultBlockState().setValue(
                            io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock.FACING,x ? Direction.NORTH : Direction.WEST),
                    Block.UPDATE_ALL);
            if (LoadedBlocks.entity(world, p) instanceof io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity) {
                ((io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity)LoadedBlocks.entity(world, p)).configureForVolleyball();
            }
        }
    }

    static VolleyballRuleConfig remove(Level world, BlockPos pos, BlockState state) {
        if (Boolean.TRUE.equals(CLEARING.get())) return null;
        boolean x = state.getValue(VolleySurface.X);
        int index = state.getValue(VolleySurface.PART);
        BlockPos floor = state.is(ModBlocks.VOLLEY_NET) ? pos.below(VolleySurface.Net.upper(index) ? 3 : 2)
                : state.is(ModBlocks.VOLLEY_POST) ? pos.below(index%3+1)
                : state.is(ModBlocks.BEACH_BASE) && index == 0 ? pos.above() : pos;
        if (!world.hasChunkAt(floor)) return null;
        BlockState surface = floor.equals(pos) ? state : world.getBlockState(floor);
        VolleyballRuleConfig rule = surface.is(ModBlocks.BEACH_SAND) || surface.is(ModBlocks.BEACH_BASE) ? BEACH : RULE;
        BlockState anchor = part(rule == BEACH ? ModBlocks.BEACH_SAND : ModBlocks.VOLLEY_FLOOR,x,6);
        BlockPos core = state == anchor ? pos : null;
        for (int u=-rule.halfDeckLength();core == null && u<=rule.halfDeckLength();u++) {
            for (int w=-rule.halfDeckWidth();w<=rule.halfDeckWidth();w++) {
                BlockPos p = tile(floor,x,-u,-w);
                if (world.hasChunkAt(p) && world.getBlockState(p) == anchor) {
                    core = p;
                    break;
                }
            }
        }
        if (core == null) return null;
        CLEARING.set(true);
        try {
            VolleyCourt court = new VolleyCourt(Vec3.atBottomCenterOf(core.above()),x,rule);
            ScoreboardMatchRegistry.closeVolleyCourt(world,court.center);
            if (world instanceof net.minecraft.server.level.ServerLevel)
                VolleyPractice.stop((net.minecraft.server.level.ServerLevel)world,court);
            if (rule == BEACH && world.hasChunkAt(board(core,x)) && world.getBlockState(board(core,x)).is(ModBlocks.SCOREBOARD))
                world.removeBlock(board(core,x),false);
            each(core,x,rule,(p,s) -> {
                if (!p.equals(pos) && world.hasChunkAt(p) && world.getBlockState(p) == s)
                    world.setBlock(p,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
            });
        } finally {
            CLEARING.remove();
        }
        return rule;
    }

    public boolean isLoaded(Level world) {
        int half = rule.width / 2 + 1;
        for (int i = -half; i <= half; i++) {
            BlockPos p = BlockPos.containing(at(0, 1, i));
            if (!world.hasChunkAt(p)) return false;
        }
        return true;
    }

    public boolean intact(Level world) {
        if (!isLoaded(world)) return false;
        for (int i = -rule.width / 2; i <= rule.width / 2; i++) {
            BlockPos p = BlockPos.containing(at(0, 1, i));
            if (!world.getBlockState(p).is(ModBlocks.VOLLEY_NET)
                    || !world.getBlockState(p.above()).is(ModBlocks.VOLLEY_NET)
                    || !world.getBlockState(p.below(2)).is(rule == BEACH ? ModBlocks.BEACH_SAND : ModBlocks.VOLLEY_FLOOR)) return false;
        }
        int post = rule.width / 2 + 1;
        return world.getBlockState(BlockPos.containing(at(0,1,post))).is(ModBlocks.VOLLEY_POST)
                && world.getBlockState(BlockPos.containing(at(0,1,-post))).is(ModBlocks.VOLLEY_POST);
    }

    public static VolleyCourt find(Level world, Vec3 pos) {
        BlockPos p = BlockPos.containing(pos);
        VolleyCourt best = null;
        double distance = Double.MAX_VALUE;
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-14,-3,-14), p.offset(14,2,14))) {
            if (!world.hasChunkAt(q)) continue;
            net.minecraft.world.level.block.state.BlockState state = world.getBlockState(q);
            if (!state.is(ModBlocks.VOLLEY_NET) || state.getValue(VolleySurface.PART) != 2) continue;
            VolleyCourt c = new VolleyCourt(Vec3.atBottomCenterOf(q.below()), state.getValue(VolleySurface.X),
                    world.getBlockState(q.below(2)).is(ModBlocks.BEACH_SAND) ? BEACH : RULE);
            double d = c.center.distanceToSqr(pos);
            if (d < distance && c.intact(world)) {
                best = c;
                distance = d;
            }
        }
        return best;
    }
}
