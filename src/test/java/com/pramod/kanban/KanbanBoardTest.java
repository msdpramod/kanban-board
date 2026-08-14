package com.pramod.kanban;

import com.pramod.kanban.exception.*;
import com.pramod.kanban.model.Card;
import com.pramod.kanban.model.Column;
import com.pramod.kanban.service.KanbanBoard;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

class KanbanBoardTest {

    private KanbanBoard boardWithThreeCards() {
        KanbanBoard board = new KanbanBoard();
        board.addColumn("todo", "To Do", null);
        board.addColumn("doing", "In Progress", null);
        board.addCard("c1", "todo", "Task 1", "", null);
        board.addCard("c2", "todo", "Task 2", "", null);
        board.addCard("c3", "todo", "Task 3", "", null);
        return board;
    }

    @Test
    void newCardsShouldAppendInOrder() {
        KanbanBoard board = boardWithThreeCards();
        List<Card> cards = board.cardsInColumn("todo");
        assertEquals(List.of("c1", "c2", "c3"), cards.stream().map(Card::id).toList());
    }

    @Test
    void moveWithinColumnShouldReorderWithoutDuplicationOrLoss() {
        KanbanBoard board = boardWithThreeCards();
        board.moveCard("c3", "todo", 0);
        List<Card> cards = board.cardsInColumn("todo");
        assertEquals(List.of("c3", "c1", "c2"), cards.stream().map(Card::id).toList());
    }

    @Test
    void moveBetweenTwoNeighborsShouldOnlyChangeTheMovedCardsRank() {
        KanbanBoard board = boardWithThreeCards();
        double c1RankBefore = board.card("c1").rank();
        double c2RankBefore = board.card("c2").rank();

        board.moveCard("c3", "todo", 1);

        assertEquals(c1RankBefore, board.card("c1").rank());
        assertEquals(c2RankBefore, board.card("c2").rank());
        assertTrue(board.card("c3").rank() > c1RankBefore && board.card("c3").rank() < c2RankBefore);
    }

    @Test
    void moveToAnotherColumnShouldUpdateColumnAssignment() {
        KanbanBoard board = boardWithThreeCards();
        board.moveCard("c1", "doing", 0);
        assertEquals("doing", board.card("c1").columnId());
        assertFalse(board.cardsInColumn("todo").contains(board.card("c1")));
        assertTrue(board.cardsInColumn("doing").contains(board.card("c1")));
    }

    // ---------- WIP limits ----------

    @Test
    void shouldRejectAddingCardWhenColumnAtWipLimit() {
        KanbanBoard board = new KanbanBoard();
        board.addColumn("doing", "In Progress", 2);
        board.addCard("c1", "doing", "T1", "", null);
        board.addCard("c2", "doing", "T2", "", null);
        assertThrows(WipLimitExceededException.class, () -> board.addCard("c3", "doing", "T3", "", null));
    }

    @Test
    void shouldRejectCrossColumnMoveWhenTargetAtWipLimit() {
        KanbanBoard board = new KanbanBoard();
        board.addColumn("todo", "To Do", null);
        board.addColumn("doing", "In Progress", 1);
        board.addCard("c1", "todo", "T1", "", null);
        board.addCard("c2", "doing", "T2", "", null); // fills the WIP limit of 1

        assertThrows(WipLimitExceededException.class, () -> board.moveCard("c1", "doing", 0));
    }

    @Test
    void reorderingWithinAColumnAtCapacityShouldStillWork() {
        KanbanBoard board = new KanbanBoard();
        board.addColumn("doing", "In Progress", 2);
        board.addCard("c1", "doing", "T1", "", null);
        board.addCard("c2", "doing", "T2", "", null);

        assertDoesNotThrow(() -> board.moveCard("c2", "doing", 0));
        assertEquals(List.of("c2", "c1"), board.cardsInColumn("doing").stream().map(Card::id).toList());
    }

    @Test
    void shouldRejectNonPositiveWipLimit() {
        assertThrows(InvalidWipLimitException.class, () -> new Column("x", "X", 0));
        assertThrows(InvalidWipLimitException.class, () -> new Column("x", "X", -1));
    }

    // ---------- Validation ----------

    @Test
    void shouldThrowOnUnknownCard() {
        KanbanBoard board = boardWithThreeCards();
        assertThrows(CardNotFoundException.class, () -> board.card("nope"));
    }

    @Test
    void shouldThrowOnUnknownColumn() {
        KanbanBoard board = boardWithThreeCards();
        assertThrows(ColumnNotFoundException.class, () -> board.cardsInColumn("nope"));
    }

    @Test
    void shouldThrowOnOutOfBoundsTargetIndex() {
        KanbanBoard board = boardWithThreeCards();
        assertThrows(InvalidPositionException.class, () -> board.moveCard("c1", "todo", 99));
    }

    @Test
    void removeCardShouldDeleteItEntirely() {
        KanbanBoard board = boardWithThreeCards();
        board.removeCard("c2");
        assertThrows(CardNotFoundException.class, () -> board.card("c2"));
        assertEquals(List.of("c1", "c3"), board.cardsInColumn("todo").stream().map(Card::id).toList());
    }

    // ---------- The flagship rebalancing test ----------

    @Test
    void repeatedBisectionTowardTheSameNeighborShouldEventuallyRebalanceAndStayCorrect() {
        KanbanBoard board = new KanbanBoard();
        board.addColumn("col", "Stress", null);
        board.addCard("base0", "col", "base0", "", null);
        board.addCard("base1", "col", "base1", "", null);

        for (int i = 0; i < 80; i++) {
            String id = "insert" + i;
            board.addCard(id, "col", "t", "", null);
            board.moveCard(id, "col", 1);
        }

        Column column = board.column("col");
        assertTrue(column.rebalanceCount() >= 1, "expected at least one rebalance within 80 repeated bisections");
        assertEquals(82, column.size());

        // Ranks must still be strictly increasing after rebalancing - no corruption, no duplicates, no lost ordering.
        List<Card> cards = column.cardsInOrder();
        for (int i = 1; i < cards.size(); i++) {
            assertTrue(cards.get(i).rank() > cards.get(i - 1).rank(),
                    "ranks not strictly increasing at index " + i);
        }
        // base0 must still be first and base1 must still be last - the repeated inserts only ever targeted "just after base0."
        assertEquals("base0", cards.get(0).id());
        assertEquals("base1", cards.get(cards.size() - 1).id());
    }

    // ---------- Concurrency ----------

    @Test
    void shouldAllowExactlyWipLimitCardsUnderConcurrentAdds() throws Exception {
        KanbanBoard board = new KanbanBoard();
        board.addColumn("doing", "In Progress", 5);

        int attemptCount = 20;
        ExecutorService executor = Executors.newFixedThreadPool(attemptCount);
        CountDownLatch startSignal = new CountDownLatch(1);

        try {
            List<Future<Boolean>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < attemptCount; i++) {
                String id = "c" + i;
                futures.add(executor.submit(() -> {
                    startSignal.await();
                    try {
                        board.addCard(id, "doing", "t", "", null);
                        return true;
                    } catch (WipLimitExceededException e) {
                        return false;
                    }
                }));
            }
            startSignal.countDown();

            long successCount = 0;
            for (Future<Boolean> f : futures) {
                if (f.get()) successCount++;
            }
            assertEquals(5, successCount);
            assertEquals(5, board.cardsInColumn("doing").size());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void shouldNotCorruptOrderUnderConcurrentReordering() throws Exception {
        KanbanBoard board = new KanbanBoard();
        board.addColumn("col", "Stress", null);
        int cardCount = 20;
        for (int i = 0; i < cardCount; i++) {
            board.addCard("c" + i, "col", "t", "", null);
        }

        ExecutorService executor = Executors.newFixedThreadPool(10);
        CountDownLatch startSignal = new CountDownLatch(1);

        try {
            List<Future<?>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < cardCount; i++) {
                String id = "c" + i;
                int target = i % cardCount;
                futures.add(executor.submit(() -> {
                    startSignal.await();
                    board.moveCard(id, "col", target);
                    return null;
                }));
            }
            startSignal.countDown();
            for (Future<?> f : futures) {
                f.get();
            }

            List<Card> finalOrder = board.cardsInColumn("col");
            assertEquals(cardCount, finalOrder.size());
            Set<String> ids = finalOrder.stream().map(Card::id).collect(java.util.stream.Collectors.toSet());
            assertEquals(cardCount, ids.size(), "no card should be lost or duplicated");
            for (int i = 1; i < finalOrder.size(); i++) {
                assertTrue(finalOrder.get(i).rank() > finalOrder.get(i - 1).rank());
            }
        } finally {
            executor.shutdownNow();
        }
    }
}
