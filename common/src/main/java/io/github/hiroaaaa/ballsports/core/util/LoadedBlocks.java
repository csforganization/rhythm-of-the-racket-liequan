package io.github.hiroaaaa.ballsports.core.util;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/** For optional probes only. Placement and structural validation must fail closed. */
public final class LoadedBlocks {
    private LoadedBlocks() {}

    public static net.minecraft.world.level.block.entity.BlockEntity entity(net.minecraft.world.level.Level world, BlockPos pos) {
        return world != null && pos != null && world.hasChunkAt(pos) ? world.getBlockEntity(pos) : null;
    }

    public static BlockState stateOrAir(LevelReader world, BlockPos pos) {
        BlockState state = stateIfLoaded(world, pos);
        return state != null ? state : Blocks.AIR.defaultBlockState();
    }

    public static BlockState stateIfLoaded(LevelReader world, BlockPos pos) {
        return world.hasChunkAt(pos) ? world.getBlockState(pos) : null;
    }

    /** ClientLevel.hasChunk always returns true, even outside the current view. */
    public static void pruneClientAnchors(Level world, java.util.Map<BlockPos, ?> anchors,
                                          net.minecraft.world.level.block.Block core) {
        if (anchors == null || anchors.isEmpty() || !world.isClientSide()) return;
        anchors.keySet().removeIf(pos -> {
            LevelChunk chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            return chunk == null || !chunk.getBlockState(pos).is(core);
        });
    }

    /** Inclusive bounds. Skip unloaded chunks and sections whose palette cannot contain a match. */
    public static void visit(Level world, BlockPos center, int radius, int below, int above,
                             Predicate<BlockState> match, BiConsumer<BlockPos, BlockState> visitor) {
        int x0 = center.getX() - radius, x1 = center.getX() + radius;
        int z0 = center.getZ() - radius, z1 = center.getZ() + radius;
        int y0 = Math.max(world.getMinY(), center.getY() - below);
        int y1 = Math.min(world.getMaxY(), center.getY() + above);
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                LevelChunk chunk = world.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (int cy = y0 >> 4; cy <= y1 >> 4; cy++) {
                    LevelChunkSection section = chunk.getSection(world.getSectionIndexFromSectionY(cy));
                    if (section.hasOnlyAir() || !section.maybeHas(match)) continue;
                    for (int x = Math.max(x0, cx << 4); x <= Math.min(x1, (cx << 4) + 15); x++) {
                        for (int z = Math.max(z0, cz << 4); z <= Math.min(z1, (cz << 4) + 15); z++) {
                            for (int y = Math.max(y0, cy << 4); y <= Math.min(y1, (cy << 4) + 15); y++) {
                                BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
                                if (match.test(state)) visitor.accept(new BlockPos(x, y, z), state);
                            }
                        }
                    }
                }
            }
        }
    }
}
