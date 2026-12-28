package io.github.hiroaaaa.ballsports.core.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RenderDetailTest {
    private static final float RADIUS = 0.028575F * 1.6F;

    @Test
    void closeViewsKeepFullGeometryAndMissingProjectionIsSafe() {
        assertEquals(1, RenderDetail.billiardsSphereStep(1, RADIUS, 800, 70));
        assertEquals(1, RenderDetail.billiardsSphereStep(5, RADIUS, 800, 70));
        assertEquals(1, RenderDetail.billiardsSphereStep(25, RADIUS, 0, 70));
        assertEquals(1, RenderDetail.billiardsSphereStep(25, RADIUS, 800, Float.NaN));
    }

    @Test
    void projectedSizeAccountsForWindowHeightAndCameraZoom() {
        assertEquals(2, RenderDetail.billiardsSphereStep(12, RADIUS, 800, 70));
        assertEquals(4, RenderDetail.billiardsSphereStep(22, RADIUS, 800, 70));
        assertEquals(2, RenderDetail.billiardsSphereStep(22, RADIUS, 2160, 70));
        assertEquals(1, RenderDetail.billiardsSphereStep(22, RADIUS, 800, 10));
    }
}
