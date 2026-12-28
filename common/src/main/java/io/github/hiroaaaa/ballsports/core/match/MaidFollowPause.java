package io.github.hiroaaaa.ballsports.core.match;

/** Bridges the gap between equipping, the first sports tick and quick changes of equipment. */
public final class MaidFollowPause {
	private static final int GRACE_TICKS = 30;
	private long until = Long.MIN_VALUE;
	private boolean equipped;
	private boolean playing;

	public void play(long tick) {
		playing = true;
		until = tick + GRACE_TICKS;
	}

	public boolean pause(long tick, boolean ready) {
		// Follow runs before the sports AI. Holding idle gear must not renew this window.
		if (ready && !equipped) until = tick + GRACE_TICKS;
		equipped = ready;
		if (tick < until) return true;
		playing = false;
		return false;
	}

	public boolean idle() {
		boolean wasPlaying = playing;
		playing = false;
		return wasPlaying;
	}

	public boolean release() {
		until = Long.MIN_VALUE;
		return idle();
	}
}
