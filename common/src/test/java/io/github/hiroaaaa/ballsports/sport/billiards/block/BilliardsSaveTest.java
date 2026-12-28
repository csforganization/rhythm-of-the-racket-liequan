package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.core.TestRegistries;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BilliardsSaveTest {
    @BeforeAll static void prepare() { TestRegistries.prepare(); }

    private static ListTag rack(int size) {
        ListTag result = new ListTag();
        for (int i = size - 1; i >= 0; i--) {
            CompoundTag ball = new CompoundTag();
            ball.putInt("id", i);
            ball.putDouble("x", 0.1 * i);
            result.add(ball);
        }
        return result;
    }

    @Test void oldRacksWithoutRotationKeepTheirLayoutAndIdentity() {
        for (BilliardsGameMode mode : BilliardsGameMode.values()) {
            int size = new BilliardsMatchEngine(mode, BilliardsMatchFormat.SINGLES, null).balls().size();
            List<BallState> balls = BilliardsTableBlockEntity.readBalls(rack(size), mode);
            assertNotNull(balls);
            assertEquals(size, balls.size());
            assertEquals(BallId.CUE_BALL, balls.get(size - 1).id());
            assertEquals(1.0, balls.get(0).rotationW());
            assertEquals((size - 1) * 0.1, balls.get(0).x());
            assertNull(BilliardsTableBlockEntity.readBalls(rack(size - 1), mode));
            assertNull(BilliardsTableBlockEntity.readBalls(rack(size + 1), mode));
        }
    }

    @Test void incompleteTrayPreservesPotOrderAndSkipsRespotCueAndOffTableBalls() {
        List<BallState> balls = BilliardsTableBlockEntity.readBalls(rack(22), BilliardsGameMode.SNOOKER);
        assertNotNull(balls);
        for (BallState ball : balls) {
            if (ball.id().number <= 3 || ball.id() == BallId.SNOOKER_BLACK) ball.markPocketed(0);
            if (ball.id() == BallId.BALL_4) ball.markPocketed(BallState.OFF_TABLE);
        }
        List<BallId> tray = new ArrayList<>(Arrays.asList(BallId.BALL_1, BallId.BALL_4, BallId.CUE_BALL,
                BallId.BALL_3, BallId.BALL_1, BallId.SNOOKER_PINK));
        BilliardsTableBlockEntity.reconcileTray(balls, tray);
        assertEquals(Arrays.asList(BallId.BALL_1, BallId.BALL_3, BallId.SNOOKER_BLACK, BallId.BALL_2), tray);
        balls.get(0).placeOnTable(0, 0);
        BilliardsTableBlockEntity.reconcileTray(balls, tray);
        assertEquals(Arrays.asList(BallId.BALL_1, BallId.BALL_3, BallId.BALL_2), tray);
        tray.clear();
        BilliardsTableBlockEntity.reconcileTray(balls, tray);
        assertEquals(Arrays.asList(BallId.BALL_3, BallId.BALL_2, BallId.BALL_1), tray);
    }

    @Test void invalidNumbersAndDuplicateBallsNeverEnterTheSimulation() {
        ListTag balls = rack(16);
        CompoundTag first = balls.getCompoundOrEmpty(0);
        for (int id : new int[]{-1, 0, 16, Integer.MAX_VALUE}) {
            first.putInt("id", id);
            assertNull(BilliardsTableBlockEntity.readBalls(balls, BilliardsGameMode.EIGHT_BALL));
        }
        first.putInt("id", 15);
        for (String key : new String[]{"x", "z", "vx", "vy", "vz", "st", "ss"}) {
            first.putDouble(key, Double.NaN);
            assertNull(BilliardsTableBlockEntity.readBalls(balls, BilliardsGameMode.EIGHT_BALL));
            first.remove(key);
        }
        first.putBoolean("p", true);
        first.putInt("pid", 7);
        assertNull(BilliardsTableBlockEntity.readBalls(balls, BilliardsGameMode.EIGHT_BALL));
        first.putInt("pid", BallState.OFF_TABLE);
        assertEquals(BallState.OFF_TABLE, BilliardsTableBlockEntity.readBalls(balls, BilliardsGameMode.EIGHT_BALL).get(0).pocketId());
    }
}
