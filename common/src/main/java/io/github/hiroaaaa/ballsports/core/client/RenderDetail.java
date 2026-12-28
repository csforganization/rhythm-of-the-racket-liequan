package io.github.hiroaaaa.ballsports.core.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

public final class RenderDetail {
    private RenderDetail() {}

    /** Approximate the largest ball on the table, including the far end tray and zoomed-in views. */
    public static int billiardsSphereStep(double tableDistance, float radius, int height, float fovDegrees) {
        double nearest = tableDistance - 4.0;
        if (!(nearest > 0 && radius > 0 && height > 0 && fovDegrees > 0 && fovDegrees < 180)) return 1;
        double diameter = height * radius / (nearest * Math.tan(Math.toRadians(fovDegrees * 0.5)));
        // Both sphere axes must be divisible by the step. Keep the silhouette error below a pixel.
        return diameter < 4.0 ? 4 : diameter < 14.0 ? 2 : 1;
    }

    public static boolean distant(BlockPos pos) {
        return Minecraft.getInstance().gameRenderer.mainCamera().position().distanceToSqr(
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 28 * 28;
    }
}
