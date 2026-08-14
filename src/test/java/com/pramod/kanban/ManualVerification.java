package com.pramod.kanban;

import com.pramod.kanban.exception.*;
import com.pramod.kanban.model.Card;
import com.pramod.kanban.model.Column;
import com.pramod.kanban.service.KanbanBoard;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

public class ManualVerification {

    static int passed = 0;
    static int failed = 0;

    public static void main(String[] args) throws Exception {
        newCardsShouldAppendInOrder();
        moveWithinColumnShouldReorderWithoutDuplicationOrLoss();
        moveBetweenTwoNeighborsShouldOnlyChangeTheMovedCardsRank();
        moveToAnotherColumnShouldUpdateColumnAssignment();
        shouldRejectAddingCardWhenColumnAtWipLimit();
        shouldRejectCrossColumnMoveWhenTargetAtWipLimit();
        reorderingWithinAColumnAtCapacityShouldStillWork();
        shouldRejectNonPositiveWipLimit();
        shouldThrowOnUnknownCard();
        shouldThrowOnUnknownColumn();
        shouldThrowOnOutOfBoundsTargetIndex();
        removeCardShouldDeleteItEntirely();
        repeatedBisectionTowardTheSameNeighborShouldEventuallyRebalanceAndStayCorrect();
        shouldAllowExactlyWipLimitCardsUnderConcurrentAdds();
        shouldNotCorruptOrderUnderConcurrentReordering();

        System.out.println("\n" + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void check(String name, boolean condition) {
        if (condition) { passed++; System.out.println("PASS  " + name); }
        else { failed++; System.out.println("FAIL  " + name); }
    }

    static KanbanBoard boardWithThreeCards() {
        KanbanBoard board = new KanbanBoard();
        board.addColumn("todo", "To Do", null);
        board.addColumn("doing", "In Progress", null);
        board.addCard("c1", "todo", "Task 1", "", null);
        board.addCard("c2", "todo", "Task 2", "", null);
        board.addCard("c3", "todo", "Task 3", "", null);
        return board;
    }

    static void newCardsShouldAppendInOrder() {
        KanbanBoard board = boardWithThreeCards();
        List<String> ids = board.cardsInColumn("todo").stream().map(Card::id).toList();
        check("newCardsShouldAppendInOrder", ids.equals(List.of("c1", "c2", "c3")));
    }

    static void moveWithinColumnShouldReorderWithoutDuplicationOrLoss() {
        KanbanBoard board = boardWithThreeCards();
        board.moveCard("c3", "todo", 0);
        List<String> ids = board.cardsInColumn("todo").stream().map(Card::id).toList();
        check("moveWithinColumnShouldReorderWithoutDuplicationOrLoss", ids.equals(List.of("c3", "c1", "c2")));
    }

    static void moveBetweenTwoNeighborsShouldOnlyChangeTheMovedCardsRank() {
        KanbanBoard board = boardWithThreeCards();
        double c1Before = board.card("c1").rank();
        double c2Before = board.card("c2").rank();
        board.moveCard("c3", "todo", 1);
        check("moveBetweenTwoNeighborsShouldOnlyChangeTheMovedCardsRank",
                c1Before == board.card("c1").rank() && c2Before == board.card("c2").rank()
                        && board.card("c3").rank() > c1Before && board.card("c3").rank() < c2Before);
    }

    static void moveToAnotherColumnShouldUpdateColumnAssignment() {
        KanbanBoard board = boardWithThreeCards();
        board.moveCard("c1", "doing", 0);
        check("moveToAnotherColumnShouldUpdateColumnAssignment",
                "doing".equals(board.card("c1").columnId())
                        && !board.cardsInColumn("todo").contains(board.card("c1"))
                        && board.cardsInColumn("doing").contains(board.card("c1")));
    }

    static void shouldRejectAddingCardWhenColumnAtWipLimit() {
        KanbanBoard board = new KanbanBoard();
        board.addColumn("doing", "In Progress", 2);
        board.addCard("c1", "doing", "T1", "", null);
        board.addCard("c2", "doing", "T2", "", null);
        boolean threw = false;
        try { board.addCard("c3", "doing", "T3", "", null); } catch (WipLimitExceededException e) { threw = true; }
        check("shouldRejectAddingCardWhenColumnAtWipLimit", threw);
    }

    static void shouldRejectCrossColumnMoveWhenTargetAtWipLimit() {
        KanbanBoard board = new KanbanBoard();
        board.addColumn("todo", "To Do", null);
        board.addColumn("doing", "In Progress", 1);
        board.addCard("c1", "todo", "T1", "", null);
        board.addCard("c2", "doing", "T2", "", null);
        boolean threw = false;
        try { board.moveCard("c1", "doing", 0); } catch (WipLimitExceededException e) { threw = true; }
        check("shouldRejectCrossColumnMoveWhenTargetAtWipLimit", threw);
    }

    static void reorderingWithinAColumnAtCapacityShouldStillWork() {
        KanbanBoard board = new KanbanBoard();
        board.addColumn("doing", "In Progress", 2);
        board.addCard("c1", "doing", "T1", "", null);
        board.addCard("c2", "doing", "T2", "", null);
        boolean threw = false;
        try { board.moveCard("c2", "doing", 0); } catch (RuntimeException e) { threw = true; }
        List<String> ids = board.cardsInColumn("doing").stream().map(Card::id).toList();
        check("reorderingWithinAColumnAtCapacityShouldStillWork", !threw && ids.equals(List.of("c2", "c1")));
    }

    static void shouldRejectNonPositiveWipLimit() {
        boolean t1 = false, t2 = false;
        try { new Column("x", "X", 0); } catch (InvalidWipLimitException e) { t1 = true; }
        try { new Column("x", "X", -1); } catch (InvalidWipLimitException e) { t2 = true; }
        check("shouldRejectNonPositiveWipLimit", t1 && t2);
    }

    static void shouldThrowOnUnknownCard() {
        KanbanBoard board = boardWithThreeCards();
        boolean threw = false;
        try { board.card("nope"); } catch (CardNotFoundException e) { threw = true; }
        check("shouldThrowOnUnknownCard", threw);
    }

    static void shouldThrowOnUnknownColumn() {
        KanbanBoard board = boardWithThreeCards();
        boolean threw = false;
        try { board.cardsInColumn("nope"); } catch (ColumnNotFoundException e) { threw = true; }
        check("shouldThrowOnUnknownColumn", threw);
    }

    static void shouldThrowOnOutOfBoundsTargetIndex() {
        KanbanBoard board = boardWithThreeCards();
        boolean threw = false;
        try { board.moveCard("c1", "todo", 99); } catch (InvalidPositionException e) { threw = true; }
        check("shouldThrowOnOutOfBoundsTargetIndex", threw);
    }

    static void removeCardShouldDeleteItEntirely() {
        KanbanBoard board = boardWithThreeCards();
        board.removeCard("c2");
        boolean threw = false;
        try { board.card("c2"); } catch (CardNotFoundException e) { threw = true; }
        List<String> ids = board.cardsInColumn("todo").stream().map(Card::id).toList();
        check("removeCardShouldDeleteItEntirely", threw && ids.equals(List.of("c1", "c3")));
    }

    static void repeatedBisectionTowardTheSameNeighborShouldEventuallyRebalanceAndStayCorrect() {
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
        boolean rebalanced = column.rebalanceCount() >= 1;
        boolean sizeOk = column.size() == 82;

        List<Card> cards = column.cardsInOrder();
        boolean strictlyIncreasing = true;
        for (int i = 1; i < cards.size(); i++) {
            if (!(cards.get(i).rank() > cards.get(i - 1).rank())) strictlyIncreasing = false;
        }
        boolean endpointsOk = cards.get(0).id().equals("base0") && cards.get(cards.size() - 1).id().equals("base1");

        check("repeatedBisectionTowardTheSameNeighborShouldEventuallyRebalanceAndStayCorrect",
                rebalanced && sizeOk && strictlyIncreasing && endpointsOk);
    }

    static void shouldAllowExactlyWipLimitCardsUnderConcurrentAdds() throws Exception {
        KanbanBoard board = new KanbanBoard();
        board.addColumn("doing", "In Progress", 5);

        int attemptCount = 20;
        ExecutorService executor = Executors.newFixedThreadPool(attemptCount);
        CountDownLatch startSignal = new CountDownLatch(1);

        try {
            List<Future<Boolean>> futures = new ArrayList<>();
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
            check("shouldAllowExactlyWipLimitCardsUnderConcurrentAdds",
                    successCount == 5 && board.cardsInColumn("doing").size() == 5);
        } finally {
            executor.shutdownNow();
        }
    }

    static void shouldNotCorruptOrderUnderConcurrentReordering() throws Exception {
        KanbanBoard board = new KanbanBoard();
        board.addColumn("col", "Stress", null);
        int cardCount = 20;
        for (int i = 0; i < cardCount; i++) {
            board.addCard("c" + i, "col", "t", "", null);
        }

        ExecutorService executor = Executors.newFixedThreadPool(10);
        CountDownLatch startSignal = new CountDownLatch(1);

        try {
            List<Future<?>> futures = new ArrayList<>();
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
            Set<String> ids = finalOrder.stream().map(Card::id).collect(Collectors.toSet());
            boolean noLossOrDuplication = finalOrder.size() == cardCount && ids.size() == cardCount;
            boolean strictlyIncreasing = true;
            for (int i = 1; i < finalOrder.size(); i++) {
                if (!(finalOrder.get(i).rank() > finalOrder.get(i - 1).rank())) strictlyIncreasing = false;
            }
            check("shouldNotCorruptOrderUnderConcurrentReordering", noLossOrDuplication && strictlyIncreasing);
        } finally {
            executor.shutdownNow();
        }
    }
}
