package io.github.hiroaaaa.ballsports.xiangqi.ai;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Workers own private board snapshots. Only the server tick may select or move a piece. */
public final class XiangqiSearch {
    private static final ThreadPoolExecutor WORKERS = new ThreadPoolExecutor(
            2, 2, 30L, TimeUnit.SECONDS, new ArrayBlockingQueue<Runnable>(16), task -> {
                Thread thread = new Thread(task, "BallSports xiangqi search");
                thread.setDaemon(true);
                return thread;
            });

    static {
        WORKERS.allowCoreThreadTimeOut(true);
    }

    private final long position;
    private final int ply;
    private final MaidPingPongDifficulty tier;
    private final FutureTask<XiangqiAi.SearchResult> task;

    private XiangqiSearch(XiangqiBoard snapshot, MaidPingPongDifficulty difficulty) {
        position = snapshot.zobristHash();
        ply = snapshot.getPlyCount();
        tier = difficulty;
        task = new FutureTask<XiangqiAi.SearchResult>(
                () -> XiangqiAi.searchSnapshot(snapshot, difficulty, ThreadLocalRandom.current()));
    }

    public static XiangqiSearch submit(XiangqiBoard board, MaidPingPongDifficulty difficulty) {
        if (!board.isOngoing() || WORKERS.getQueue().remainingCapacity() == 0) return null;
        XiangqiSearch search = new XiangqiSearch(board.copy(), difficulty);
        try {
            WORKERS.execute(search.task);
            return search;
        } catch (RejectedExecutionException busy) {
            return null;
        }
    }

    public boolean matches(XiangqiBoard board, MaidPingPongDifficulty difficulty) {
        return board.isOngoing() && tier == difficulty && position == board.zobristHash() && ply == board.getPlyCount();
    }

    public void cancel() {
        if (task.cancel(true)) WORKERS.remove(task);
    }

    public boolean done() {
        return task.isDone();
    }

    public XiangqiAi.SearchResult poll() {
        if (!done() || task.isCancelled()) return null;
        try {
            return task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            BallSportsMod.LOGGER.warn("Xiangqi search failed", e.getCause());
        }
        return null;
    }
}
