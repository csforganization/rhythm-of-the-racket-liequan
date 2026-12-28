package io.github.hiroaaaa.ballsports.core.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

/** Synchronous probes on the owning world thread. Never request missing chunks. */
public final class LoadedArea {
    private LoadedArea() {}

    public interface Chunks {
        boolean loaded(int x, int z);
    }

    private static int chunk(double coordinate) {
        return (int) Math.floor(coordinate / 16.0);
    }

    private static int last(double min, double max) {
        // Bounding boxes are half-open. Keep point probes in their own chunk.
        return Math.max(chunk(min), (int) Math.ceil(max / 16.0) - 1);
    }

    private static Chunks chunks(Level world) {
        return (x, z) -> world.hasChunkAt(new BlockPos(x << 4, 0, z << 4));
    }

    public static boolean complete(AABB box, Chunks chunks) {
        int endX = last(box.minX, box.maxX);
        int endZ = last(box.minZ, box.maxZ);
        for (int x = chunk(box.minX); x <= endX; x++)
            for (int z = chunk(box.minZ); z <= endZ; z++)
                if (!chunks.loaded(x, z)) return false;
        return true;
    }

    public static boolean loaded(Level world, AABB box) {
        return complete(box, chunks(world));
    }

    public static boolean seat(Level world, Entity rider, Vec3 target) {
        AABB body = rider == null ? new AABB(target, target).inflate(0.5)
                : rider.getBoundingBox().move(target.subtract(rider.position()));
        return world != null && (rider == null || rider.level() == world) && loaded(world, body.inflate(1.0E-6));
    }

    public static boolean space(Level world, Entity rider, AABB box) {
        return loaded(world, box.inflate(1.0)) && world.noCollision(rider, box);
    }

    public static <T extends Entity> List<T> entities(Level world, Class<T> type, AABB box, Predicate<? super T> filter) {
        Chunks chunks = chunks(world);
        return collect(box, chunks, part -> world.getEntitiesOfClass(type, part, e ->
                world.hasChunkAt(e.blockPosition()) && filter.test(e)));
    }

    public static <T> List<T> collect(AABB box, Chunks chunks, Function<AABB, List<T>> query) {
        return complete(box, chunks) ? query.apply(box) : partial(box, chunks, query);
    }

    private static <T> List<T> partial(AABB box, Chunks chunks, Function<AABB, List<T>> query) {
        // A rider straddling a chunk edge can intersect two slices.
        Set<T> seen = Collections.newSetFromMap(new IdentityHashMap<T, Boolean>());
        List<T> result = new ArrayList<>();
        int endX = last(box.minX, box.maxX);
        int endZ = last(box.minZ, box.maxZ);
        for (int x = chunk(box.minX); x <= endX; x++) {
            for (int z = chunk(box.minZ); z <= endZ; z++) {
                if (!chunks.loaded(x, z)) continue;
                AABB part = new AABB(Math.max(box.minX, x * 16.0), box.minY, Math.max(box.minZ, z * 16.0),
                        Math.min(box.maxX, x * 16.0 + 16), box.maxY, Math.min(box.maxZ, z * 16.0 + 16));
                for (T entity : query.apply(part)) if (seen.add(entity)) result.add(entity);
            }
        }
        return result;
    }
}
