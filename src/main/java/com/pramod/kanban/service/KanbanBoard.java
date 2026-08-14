package com.pramod.kanban.service;

import com.pramod.kanban.exception.CardNotFoundException;
import com.pramod.kanban.exception.ColumnNotFoundException;
import com.pramod.kanban.exception.WipLimitExceededException;
import com.pramod.kanban.model.Card;
import com.pramod.kanban.model.Column;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code synchronized} here protects a genuinely multi-step check-then-
 * act sequence (look up the card and both columns, check the target's
 * WIP limit, remove from source, compute a rank and possibly rebalance,
 * insert into target) as one atomic unit - a third distinct reason for
 * a coarse lock in this series, different from both the Vending
 * Machine/ATM projects (physical exclusivity) and the Text Editor/
 * Traffic Signal projects (plain multi-field consistency): this
 * sequence has a real conditional business rule (the WIP check) in the
 * middle of it that a bare CAS operation has no way to express.
 */
public final class KanbanBoard {

    private final Map<String, Column> columnsById = new LinkedHashMap<>();
    private final Map<String, Card> cardsById = new java.util.HashMap<>();

    public synchronized Column addColumn(String id, String name, Integer wipLimit) {
        Column column = new Column(id, name, wipLimit);
        columnsById.put(id, column);
        return column;
    }

    public synchronized Card addCard(String cardId, String columnId, String title, String description, String assignee) {
        Column column = requireColumn(columnId);
        if (column.isAtCapacity()) {
            throw new WipLimitExceededException("Column " + columnId + " is at its WIP limit of " + column.wipLimit());
        }
        Card card = new Card(cardId, title, description, assignee);
        column.insertAt(card, column.size());
        cardsById.put(cardId, card);
        return card;
    }

    /** Moves (or reorders) a card to {@code targetIndex} within {@code targetColumnId}. Reordering within the same column never triggers a WIP check. */
    public synchronized void moveCard(String cardId, String targetColumnId, int targetIndex) {
        Card card = requireCard(cardId);
        Column targetColumn = requireColumn(targetColumnId);
        Column sourceColumn = requireColumn(card.columnId());

        boolean isCrossColumnMove = !sourceColumn.id().equals(targetColumnId);
        if (isCrossColumnMove && targetColumn.isAtCapacity()) {
            throw new WipLimitExceededException("Column " + targetColumnId + " is at its WIP limit of " + targetColumn.wipLimit());
        }

        sourceColumn.remove(card);
        targetColumn.insertAt(card, targetIndex);
    }

    public synchronized void removeCard(String cardId) {
        Card card = requireCard(cardId);
        Column column = requireColumn(card.columnId());
        column.remove(card);
        cardsById.remove(cardId);
    }

    public synchronized List<Card> cardsInColumn(String columnId) {
        return requireColumn(columnId).cardsInOrder();
    }

    public synchronized Card card(String cardId) {
        return requireCard(cardId);
    }

    public synchronized Column column(String columnId) {
        return requireColumn(columnId);
    }

    private Card requireCard(String cardId) {
        Card card = cardsById.get(cardId);
        if (card == null) {
            throw new CardNotFoundException("No card found with id " + cardId);
        }
        return card;
    }

    private Column requireColumn(String columnId) {
        Column column = columnsById.get(columnId);
        if (column == null) {
            throw new ColumnNotFoundException("No column found with id " + columnId);
        }
        return column;
    }
}
