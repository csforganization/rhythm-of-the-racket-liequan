package io.github.hiroaaaa.ballsports.card.client;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CardArmRendererTest {
    @Test
    void emptyCollapsedAndInvalidMeshesCannotReplaceTheSkin() {
        CardArmRenderer.ArmBounds arm = new CardArmRenderer.ArmBounds(null);
        assertFalse(arm.usable());
        arm.addVertex(0, 0, 0).addVertex(0, 1, 0);
        assertFalse(arm.usable());
        arm.addVertex(0.2F, 0, 0);
        assertTrue(arm.usable());
        arm.addVertex(Float.NaN, 0, 0);
        assertFalse(arm.usable());
    }

    @Test
    void longSleevesKeepTheirGripAndDisplacedMeshesFitTheSameWrist() {
        for (int sign : new int[]{-1, 1}) {
            float x = sign * 0.375F;
            PoseStack camera = new PoseStack();
            CardArmRenderer.ArmBounds sleeve = new CardArmRenderer.ArmBounds(null);
            sleeve.addVertex(x - 0.1F, -1.3F, -0.1F).addVertex(x + 0.1F, 0.75F, 0.1F);
            sleeve.align(camera, x, 0.75F);
            assertEquals(1, camera.last().pose().m00(), 1e-6);
            assertTrue(camera.last().pose().transformPosition(x, 0.75F, 0, new Vector3f()).length() < 1e-5);

            camera.setIdentity();
            CardArmRenderer.ArmBounds displaced = new CardArmRenderer.ArmBounds(null);
            displaced.addVertex(sign, -2, 0.5F).addVertex(sign * 3, 1, 2.5F);
            displaced.align(camera, x, 0.75F);
            Vector3f tip = camera.last().pose().transformPosition(sign * 3, 1, 2.5F, new Vector3f());
            assertTrue(tip.equals(new Vector3f(0, 0.05F, 0), 1e-5F));
            float scale = camera.last().pose().m00();
            assertTrue(scale > 0 && scale * 3 <= 0.9F);
        }
    }

    @Test
    void nearPlaneClipsBehindCameraGeometryAtEveryGuiScale() {
        for (int scale = 1; scale <= 5; scale++) {
            PoseStack gui = new PoseStack();
            gui.scale(scale, scale, -scale);
            CardArmRenderer.ArmBounds projected = new CardArmRenderer.ArmBounds(null);
            CardArmRenderer.ProjectedArm arm = new CardArmRenderer.ProjectedArm(gui.last(), projected, 180, 84);
            arm.addVertex(0.25F, -0.5F, -1);
            assertEquals(45 * scale, projected.min.x, 1e-4);
            assertEquals(48 * scale, projected.min.y, 1e-4);
            assertTrue(Math.abs(projected.min.z) < 1000);
            arm.addVertex(0, 0, -0.05F);
            assertEquals(1000, projected.max.z, 1e-3);
            arm.addVertex(0, 0, 0.2F);
            assertTrue(projected.max.isFinite() && projected.max.z > 1000);
        }
    }
}
