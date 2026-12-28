package io.github.hiroaaaa.ballsports.core.match;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MaidFollowPauseTest {
	@Test
	void firstTickPrecedesSportsAiAndIdleEquipmentExpires() {
		MaidFollowPause pause = new MaidFollowPause();
		assertFalse(pause.pause(0, false));
		for (long t = 1; t <= 20; t++) assertTrue(pause.pause(t, true));
		assertFalse(pause.pause(31, true));
		assertFalse(pause.pause(32, true));
	}

	@Test
	void shortEquipmentGapDoesNotRestartFollowingOrExtendAnIdleGameForever() {
		MaidFollowPause pause = new MaidFollowPause();
		for (long t = 1; t < 5000; t++) {
			assertTrue(pause.pause(t, true));
			pause.play(t);
		}
		assertTrue(pause.pause(5000, false));
		assertTrue(pause.idle());
		assertFalse(pause.idle());
		assertTrue(pause.pause(5010, false));
		assertTrue(pause.pause(5011, true));
		pause.play(5030);
		assertTrue(pause.pause(5031, true));
		assertFalse(pause.pause(5060, true));
	}

	@Test
	void releaseIsImmediateEvenWithTheSameGearAndDoesNotAffectAnotherMaid() {
		MaidFollowPause a = new MaidFollowPause();
		MaidFollowPause b = new MaidFollowPause();
		a.pause(1, true);
		a.play(2);
		b.play(2);
		assertTrue(a.release());
		assertFalse(a.pause(3, true));
		assertTrue(b.pause(3, false));
		assertFalse(b.pause(32, false));
	}
}
