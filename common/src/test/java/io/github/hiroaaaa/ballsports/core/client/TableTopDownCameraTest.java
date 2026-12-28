package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.aeroplane.AirBoard;
import io.github.hiroaaaa.ballsports.core.util.TableTopDownMath;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TableTopDownCameraTest {
    private static Field cameraField(String name) throws ReflectiveOperationException {
        Field field = TableTopDownCamera.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @AfterEach
    void resetCamera() {
        TableTopDownCamera.reset();
    }

    @Test
    void partyViewsAndAutomaticMinigameCameraAreIndependentOfTheNormalToggle() throws Exception {
        cameraField("zoomTablePos").set(null, BlockPos.ZERO);
        AirBoard.View view = (AirBoard.View) cameraField("AIR").get(null);
        assertFalse(TableTopDownCamera.isTableCameraActive());
        view.cycle();
        assertTrue(TableTopDownCamera.isTableCameraActive());
        view.cycle();
        view.step(0.05);
        assertFalse(TableTopDownCamera.isTopDownEnabled());
        assertTrue(TableTopDownCamera.isTableCameraActive());
        view.cycle();
        assertTrue(TableTopDownCamera.isTableCameraActive());
        for (int frame = 0; frame < 20; frame++) view.step(0.05);
        assertFalse(TableTopDownCamera.isTableCameraActive());
        cameraField("partyBlend").setFloat(null, 0.01F);
        assertTrue(TableTopDownCamera.isTableCameraActive());
        TableTopDownCamera.reset();
        assertFalse(TableTopDownCamera.isTableCameraActive());
    }

    @Test
    void onlyTheLocalTableSessionCanSuppressBubbles() throws Exception {
        cameraField("perspective").set(null, CameraType.THIRD_PERSON_BACK);
        assertFalse(TableTopDownCamera.isTableCameraActive());
        cameraField("zoomTablePos").set(null, BlockPos.ZERO);
        assertFalse(TableTopDownCamera.isTableCameraActive());
        TableTopDownMath.State state = (TableTopDownMath.State) cameraField("STATE").get(null);
        state.updateSession(true, TableTopDownCamera.KIND_XIANGQI, 0, 0, 0, 1);
        assertTrue(TableTopDownCamera.isTableCameraActive());
        cameraField("perspective").set(null, CameraType.FIRST_PERSON);
        assertFalse(TableTopDownCamera.isTableCameraActive());
        state.toggle();
        state.stepBlend(0.05);
        assertTrue(TableTopDownCamera.isTableCameraActive());
        state.updateSession(false, TableTopDownCamera.KIND_NONE, 0, 0, 0, -1);
        TableTopDownCamera.resetZoom();
        assertFalse(TableTopDownCamera.isTableCameraActive());
    }
}
