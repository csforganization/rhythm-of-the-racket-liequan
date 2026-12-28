package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.core.util.StrokeType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PaddlePoseCacheTest {
    private final UUID player = UUID.randomUUID();

    @AfterEach
    void unload() {
        PaddlePoseCache.forget(player);
    }

    @Test
    void joiningDuringWindupStartsAtCurrentProgress() {
        PaddlePoseTracker.State server = new PaddlePoseTracker.State();
        assertEquals(0, server.chargeAt(300));
        assertTrue(server.setCharge(1, 300));
        assertFalse(server.setCharge(1, 302));
        assertEquals(5, server.chargeAt(304));
        PaddlePoseCache.Pose peer = PaddlePoseCache.get(player);
        peer.setCharge(server.chargeAt(304));
        assertEquals(5.5 / 16, peer.chargeRatio(.5F));
        for (int i = 0; i < 30; i++) PaddlePoseCache.tick();
        assertEquals(1, peer.chargeRatio(0));
        assertEquals(StrokeType.LOOP_FOREHAND, peer.preview());
        assertEquals(16, server.chargeAt(334));
        assertTrue(server.setCharge(0, 334));
        peer.setCharge(server.chargeAt(335));
        assertFalse(peer.charging());
        assertEquals(0, peer.chargeRatio(.5F));
    }

    @Test
    void secondaryHandPreviewAndUnloadAreIsolated() {
        PaddlePoseTracker.State server = new PaddlePoseTracker.State();
        server.setCharge(-1, 80);
        PaddlePoseCache.Pose peer = PaddlePoseCache.get(player);
        peer.hand = PlayerHand.BACKHAND;
        peer.setCharge(server.chargeAt(80));
        assertEquals(StrokeType.PUSH_BACKHAND, peer.preview());
        for (int i = 0; i < 16; i++) PaddlePoseCache.tick();
        assertEquals(StrokeType.CHOP_BACKHAND, peer.preview());
        BallSportsModelPose.stateFor(player);
        PaddlePoseCache.forget(player);
        assertNull(BallSportsModelPose.lookup(player));
        assertFalse(PaddlePoseCache.get(player).charging());
    }
}
