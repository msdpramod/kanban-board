package com.pramod.kanban.model;

import com.pramod.kanban.exception.InvalidPositionException;
import com.pramod.kanban.exception.InvalidWipLimitException;

import java.util.ArrayList;
import java.util.List;

/**
 * Owns fractional-rank ordering for its own cards - the real technique
 * behind drag-and-drop reordering in systems like Trello, Jira, and
 * Figma. Moving a card only ever updates THAT card's rank to a value
 * between its new neighbors; no other card's rank changes, which is
 * what makes a reorder O(1) instead of the O(n) shift an integer-index
 * scheme would need.
 *
 * <p>This has a genuine, well-known limitation: repeatedly bisecting the
 * same gap between two neighbors eventually exhausts double-precision
 * floating point - the computed midpoint stops being strictly between
 * its neighbors and collapses onto one of them. {@link #computeRank}
 * detects this directly (checking whether the candidate is still
 * strictly between its neighbors, not guessing at a fixed epsilon) and
 * triggers {@link #rebalance}, which re-spaces every card in the column
 * evenly, before retrying - so the operation always succeeds, just
 * occasionally at the cost of an O(n) rebalance instead of the usual
 * O(1).
 */
public final class Column {

    private static final double INITIAL_SPACING = 1000.0;

    private final String id;
    private volatile String name;
    private final Integer wipLimit;
    private final List<Card> cards = new ArrayList<>();
    private int rebalanceCount = 0;

    public Column(String id, String name, Integer wipLimit) {
        if (wipLimit != null && wipLimit <= 0) {
            throw new InvalidWipLimitException("wipLimit must be positive (or null for unlimited), got " + wipLimit);
        }
        this.id = id;
        this.name = name;
        this.wipLimit = wipLimit;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Integer wipLimit() {
        return wipLimit;
    }

    public int size() {
        return cards.size();
    }

    public boolean isAtCapacity() {
        return wipLimit != null && cards.size() >= wipLimit;
    }

    public List<Card> cardsInOrder() {
        return List.copyOf(cards);
    }

    public int rebalanceCount() {
        return rebalanceCount;
    }

    /** Inserts {@code card} at {@code targetIndex} (0 = first), computing and assigning its rank. */
    public void insertAt(Card card, int targetIndex) {
        if (targetIndex < 0 || targetIndex > cards.size()) {
            throw new InvalidPositionException(
                    "targetIndex " + targetIndex + " is out of bounds for column of size " + cards.size());
        }
        double rank = computeRank(targetIndex);
        card.setRank(rank);
        card.setColumnId(id);
        cards.add(targetIndex, card);
    }

    public void remove(Card card) {
        cards.remove(card);
    }

    private double computeRank(int targetIndex) {
        if (cards.isEmpty()) {
            return INITIAL_SPACING;
        }
        if (targetIndex == cards.size()) {
            double last = cards.get(cards.size() - 1).rank();
            return last + INITIAL_SPACING; // appending never bisects, so it never runs into precision limits
        }
        if (targetIndex == 0) {
            double first = cards.get(0).rank();
            double candidate = first / 2.0;
            if (!(candidate > 0 && candidate < first)) {
                rebalance();
                return computeRank(targetIndex);
            }
            return candidate;
        }

        double before = cards.get(targetIndex - 1).rank();
        double after = cards.get(targetIndex).rank();
        double candidate = before + (after - before) / 2.0;
        if (!(candidate > before && candidate < after)) {
            // Precision between these two neighbors is exhausted - the midpoint collapsed onto a boundary.
            rebalance();
            return computeRank(targetIndex); // indices are unchanged by a rebalance, so retrying is safe
        }
        return candidate;
    }

    private void rebalance() {
        double rank = INITIAL_SPACING;
        for (Card card : cards) {
            card.setRank(rank);
            rank += INITIAL_SPACING;
        }
        rebalanceCount++;
    }
}
