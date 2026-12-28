package io.github.hiroaaaa.ballsports.whacamole;

import io.github.hiroaaaa.ballsports.core.TestRegistries;
import io.github.hiroaaaa.ballsports.whacamole.core.MoleType;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleGeometry;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacHoleState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WhacAMolePickingTest {
    static {
        TestRegistries.prepare();
    }

    private final VoxelShape deck = Shapes.box(0, 0, 0, 1, 0.63125, 1);

    @Test
    void resultKeepsFinalClicksOutOfTheNextRoundUntilUseIsReleased() {
        int last = WhacAMoleMachineBlockEntity.RESULT_DISPLAY_TICKS;
        assertFalse(WhacAMoleMachineBlockEntity.isTrailingSwing(0, last));
        for (int remaining = last; remaining > 0; remaining -= 4) {
            assertTrue(WhacAMoleMachineBlockEntity.isTrailingSwing(remaining, last));
            last = remaining;
        }
        assertFalse(WhacAMoleMachineBlockEntity.isTrailingSwing(0, last));
        assertTrue(WhacAMoleMachineBlockEntity.isTrailingSwing(122, 129));
        assertFalse(WhacAMoleMachineBlockEntity.isTrailingSwing(121, 129));
    }

    private static WhacHoleState[] board() {
        WhacHoleState[] holes = new WhacHoleState[9];
        for (int i = 0; i < holes.length; i++) holes[i] = new WhacHoleState();
        return holes;
    }

    private static int aim(VoxelShape shape, int yaw, int hole, double height) {
        double[] eye = WhacAMoleGeometry.localToWorldOffset(0.5, -1.46, yaw);
        double[] center = WhacAMoleGeometry.localToWorldOffset(
                WhacAMoleGeometry.holeLocalX(hole), WhacAMoleGeometry.holeLocalZ(hole), yaw);
        Vec3 from = new Vec3(eye[0], 1.62, eye[1]);
        Vec3 target = new Vec3(center[0], height, center[1]);
        BlockHitResult hit = shape.clip(from, from.add(target.subtract(from).scale(2)), BlockPos.ZERO);
        if (hit == null) return -1;
        double[] local = WhacAMoleGeometry.worldOffsetToLocal(hit.getLocation().x, hit.getLocation().z, yaw);
        return WhacAMoleGeometry.pickHoleFromLocal(local[0], local[1]);
    }

    @Test
    void pickingTheVisibleFaceStopsBeforeTheNextRow() {
        for (int yaw = 0; yaw < 360; yaw += 90) {
            for (int i = 0; i < 9; i++) {
                WhacHoleState[] holes = board();
                if (i < 6) assertEquals(i + 3, aim(deck, yaw, i, 0.746));
                holes[i].stage = WhacHoleState.Stage.UP;
                assertEquals(i, aim(WhacAMoleMachineBlock.withTargets(deck, yaw, holes), yaw, i, 0.746));
                holes[i].clear();
                assertSame(deck, WhacAMoleMachineBlock.withTargets(deck, yaw, holes));
            }
        }
    }

    @Test
    void firstVisibleTargetWinsEvenWhenItIsABombOrHelmet() {
        WhacHoleState[] holes = board();
        for (WhacHoleState hole : holes) hole.stage = WhacHoleState.Stage.UP;
        holes[1].type = MoleType.BOMB;
        holes[2].type = MoleType.HELMET;
        holes[2].helmetOn = true;
        VoxelShape shape = WhacAMoleMachineBlock.withTargets(deck, 0, holes);
        assertEquals(1, aim(shape, 0, 1, 0.74));
        assertEquals(1, aim(shape, 0, 1, 0.92));
        assertEquals(2, aim(shape, 0, 2, 0.89));
        // The front bomb’s fuse covers the middle target until the fuse is gone.
        assertEquals(1, aim(shape, 0, 4, 0.81));
        holes[1].type = MoleType.NORMAL;
        shape = WhacAMoleMachineBlock.withTargets(deck, 0, holes);
        assertEquals(4, aim(shape, 0, 4, 0.81));
        assertEquals(7, aim(shape, 0, 7, 0.828));
    }
}
