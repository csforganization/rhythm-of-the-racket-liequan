package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.BuilderPreviewState;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.AABB;
import net.minecraft.resources.Identifier;

/**
 * Client-side 3D X-ray wireframe preview renderer for one-click builders.
 * Disables depth testing so the full box remains visible through terrain, trees, and walls.
 */
public final class BuilderPreviewClient {
    private static final float EDGE_EXPAND = 0.015F;
    private static final float OUTER_THICKNESS = 0.065F;
    private static final float INNER_THICKNESS = 0.026F;

    private static Identifier activeItemId;
    private static int minX;
    private static int minY;
    private static int minZ;
    private static int maxX;
    private static int maxY;
    private static int maxZ;
    private static long expireTick = -1L;

    private BuilderPreviewClient() {
    }

    public static void register() {
        BallSportsServices.client().registerS2C(BuilderPreviewState.CHANNEL, buf -> {
            final int action = buf.readByte();
            final Minecraft mc = Minecraft.getInstance();
            if (action == BuilderPreviewState.ACTION_SHOW) {
                final Identifier id = buf.readIdentifier();
                final int x0 = buf.readInt();
                final int y0 = buf.readInt();
                final int z0 = buf.readInt();
                final int x1 = buf.readInt();
                final int y1 = buf.readInt();
                final int z1 = buf.readInt();
                final int duration = buf.readInt();
                mc.execute(() -> {
                    activeItemId = id;
                    minX = x0;
                    minY = y0;
                    minZ = z0;
                    maxX = x1;
                    maxY = y1;
                    maxZ = z1;
                    long now = mc.level != null ? mc.level.getGameTime() : 0L;
                    expireTick = now + Math.max(100, duration);
                });
            } else {
                mc.execute(BuilderPreviewClient::reset);
            }
        });
    }

    public static void reset() {
        activeItemId = null;
        expireTick = -1L;
    }

    public static boolean isActive() {
        return activeItemId != null;
    }

    public static void tick(Minecraft mc) {
        if (activeItemId == null) {
            return;
        }
        if (mc == null || mc.level == null || mc.player == null) {
            reset();
            return;
        }
        if (mc.level.getGameTime() >= expireTick) {
            reset();
            return;
        }
        if (!BuilderPreviewState.isHoldingBuilder(mc.player, activeItemId)) {
            reset();
        }
    }

    public static void renderWorld() {
        if (activeItemId == null) return;
        AABB box = new AABB(minX, minY, minZ, maxX + 1.0, maxY + 1.0, maxZ + 1.0).inflate(EDGE_EXPAND);
        Gizmos.cuboid(box, GizmoStyle.fill(0x1624d9fa)).setAlwaysOnTop();
        drawWireframeBars(box, OUTER_THICKNESS, 0xe01fe0ff);
        drawWireframeBars(box, INNER_THICKNESS, 0xfafff073);
    }

    private static void drawWireframeBars(AABB box, double thickness, int color) {
        double h = thickness * 0.5;
        double[] xs = {box.minX, box.maxX}, ys = {box.minY, box.maxY}, zs = {box.minZ, box.maxZ};
        for (double y : ys) for (double z : zs) bar(new AABB(box.minX, y, z, box.maxX, y, z), h, color);
        for (double x : xs) for (double z : zs) bar(new AABB(x, box.minY, z, x, box.maxY, z), h, color);
        for (double x : xs) for (double y : ys) bar(new AABB(x, y, box.minZ, x, y, box.maxZ), h, color);
    }

    private static void bar(AABB edge, double radius, int color) {
        Gizmos.cuboid(edge.inflate(radius), GizmoStyle.fill(color)).setAlwaysOnTop();
    }
}
