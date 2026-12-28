package io.github.hiroaaaa.ballsports.sport.pingpong.physics;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TableReachTest {
    @Test
    void tableReachIsRelativeToTheRimAtAnyWorldHeight() {
        for (int y : new int[] {-60, 0, 90, 270}) {
            Vec3 center = new Vec3(8.5, y, 8.5);
            TableGeometry.TableSpec spec = new TableGeometry.TableSpec(false, BlockPos.containing(center),
                    center, false, 2.5, 1.5, y + 1, .15);
            assertTrue(spec.withinReach(center.add(0, 0, 3.8)));
            assertFalse(spec.withinReach(center.add(0, 0, 3.9)));
            assertFalse(spec.withinReach(center.add(2.5, 0, 3.5)));
        }
    }

    @Test
    void rotatedGiantUsesItsOwnReach() {
        Vec3 center = new Vec3(.5, 64, .5);
        TableGeometry.TableSpec spec = new TableGeometry.TableSpec(true, BlockPos.containing(center),
                center, true, 15.5, 9.5, 65, .5);
        assertTrue(spec.withinReach(center.add(-17.8, 0, 0)));
        assertFalse(spec.withinReach(center.add(-18, 0, 0)));
        assertTrue(spec.withinReach(center.add(0, 0, -11.8)));
        assertFalse(spec.withinReach(center.add(0, 0, -12)));
        assertFalse(spec.withinReach(null));
    }
}
