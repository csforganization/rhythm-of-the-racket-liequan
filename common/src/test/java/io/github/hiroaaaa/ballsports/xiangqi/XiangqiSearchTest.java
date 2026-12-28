package io.github.hiroaaaa.ballsports.xiangqi;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.xiangqi.ai.XiangqiAi;
import io.github.hiroaaaa.ballsports.xiangqi.ai.XiangqiSearch;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class XiangqiSearchTest {
    private static final MaidPingPongDifficulty TIER = MaidPingPongDifficulty.GODLIKE;

    private static XiangqiAi.SearchResult result(XiangqiSearch search) throws InterruptedException {
        long end = System.nanoTime() + 5_000_000_000L;
        while (!search.done() && System.nanoTime() < end) Thread.sleep(1L);
        XiangqiAi.SearchResult result = search.poll();
        assertNotNull(result);
        return result;
    }

    @Test void resultBelongsToSnapshotAndDifficulty() throws InterruptedException {
        XiangqiBoard board = new XiangqiBoard();
        XiangqiBoard original = board.copy();
        XiangqiSearch search = XiangqiSearch.submit(board, TIER);
        assertNotNull(search);
        assertTrue(search.matches(board, TIER));
        assertFalse(search.matches(board, MaidPingPongDifficulty.EASY));
        assertNotNull(board.applyMove(0, 3, 0, 4, false, new XiangqiRules()));
        long hash = board.zobristHash();
        assertFalse(search.matches(board, TIER));
        XiangqiAi.SearchResult move = result(search);
        assertTrue(original.isLegalMove(move.fromCol, move.fromRow, move.toCol, move.toRow));
        assertEquals(hash, board.zobristHash());
        assertEquals(1, board.getPlyCount());
        assertTrue(search.matches(original, TIER));
        original.resign(original.turn());
        assertFalse(search.matches(original, TIER));
        assertNull(XiangqiSearch.submit(original, TIER));
    }

    @Test void cancelledAndConcurrentTablesLeaveLiveBoardsUnchanged() throws InterruptedException {
        XiangqiBoard board = new XiangqiBoard();
        long original = board.zobristHash();
        for (int i = 0; i < 64; i++) {
            XiangqiSearch search = XiangqiSearch.submit(board, TIER);
            if (search != null) search.cancel();
        }
        XiangqiSearch[] games = new XiangqiSearch[8];
        for (int i = 0; i < games.length; i++) {
            games[i] = XiangqiSearch.submit(board, TIER);
            assertNotNull(games[i]);
        }
        for (XiangqiSearch game : games) {
            XiangqiAi.SearchResult move = result(game);
            assertTrue(board.isLegalMove(move.fromCol, move.fromRow, move.toCol, move.toRow));
        }
        assertEquals(original, board.zobristHash());
        assertEquals(0, board.getPlyCount());
    }
}
