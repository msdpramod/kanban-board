package com.pramod.kanban;

import com.pramod.kanban.exception.WipLimitExceededException;
import com.pramod.kanban.model.Card;
import com.pramod.kanban.service.KanbanBoard;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Run with: java -cp out com.pramod.kanban.KanbanApplication
 */
public final class KanbanApplication {

    public static void main(String[] args) {
        KanbanBoard board = new KanbanBoard();
        board.addColumn("todo", "To Do", null);
        board.addColumn("doing", "In Progress", 2);
        board.addColumn("done", "Done", null);

        board.addCard("c1", "todo", "Design API", "", "alice");
        board.addCard("c2", "todo", "Write tests", "", "bob");
        board.addCard("c3", "todo", "Build UI", "", "carol");

        System.out.println("--- Fractional ranking: move c3 between c1 and c2 ---");
        printColumn(board, "todo");
        board.moveCard("c3", "todo", 1);
        printColumn(board, "todo");

        System.out.println("\n--- WIP limit ---");
        board.moveCard("c1", "doing", 0);
        board.moveCard("c3", "doing", 1);
        System.out.println("'doing' column now at capacity (2/2)");
        try {
            board.moveCard("c2", "doing", 0);
        } catch (WipLimitExceededException e) {
            System.out.println("Expected: " + e.getMessage());
        }
        System.out.println("Reordering WITHIN 'doing' still works even at capacity (doesn't change the count):");
        board.moveCard("c3", "doing", 0);
        printColumn(board, "doing");

        System.out.println("\n--- Repeated bisection between the same two neighbors eventually triggers a rebalance ---");
        KanbanBoard stressBoard = new KanbanBoard();
        stressBoard.addColumn("col", "Stress", null);
        stressBoard.addCard("base0", "col", "base0", "", null);
        stressBoard.addCard("base1", "col", "base1", "", null);
        for (int i = 0; i < 80; i++) {
            String id = "insert" + i;
            stressBoard.addCard(id, "col", "t", "", null);
            stressBoard.moveCard(id, "col", 1); // always insert right after the first card
        }
        System.out.println("After 80 repeated bisections toward the same boundary, rebalances triggered: "
                + stressBoard.column("col").rebalanceCount());
        System.out.println("Column size: " + stressBoard.column("col").size() + " (all cards preserved)");
    }

    private static void printColumn(KanbanBoard board, String columnId) {
        List<Card> cards = board.cardsInColumn(columnId);
        String order = cards.stream()
                .map(c -> c.title() + "(rank=" + c.rank() + ")")
                .collect(Collectors.joining(", "));
        System.out.println(columnId + ": " + order);
    }
}
