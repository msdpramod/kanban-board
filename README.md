# Kanban Board — LLD Implementation

A complete, thread-safe Kanban board using fractional ranking for O(1)
drag-and-drop reordering — the real technique behind Trello, Jira, and
Figma — with WIP limits and a hand-verified, tested recovery from real
floating-point precision exhaustion.

## Problem Statement

Design and implement a **Kanban board**: columns holding cards, cards
freely reorderable within and across columns, with an optional
work-in-progress (WIP) limit per column enforcing how many cards it can
hold at once.

### Functional Requirements

1. **Columns and cards**
   - A board has a fixed set of named columns, each optionally
     capped by a WIP limit.
   - A new card is created into a specific column, appended to the end.

2. **Ordering**
   - Cards within a column have a well-defined order.
   - Moving a card to a specific position — within its current column,
     or into a different one — must only affect *that* card's position
     bookkeeping, not require touching every other card in the column.

3. **WIP limits**
   - Adding a card to a column already at its WIP limit must be
     rejected.
   - Moving a card *into* a column at its WIP limit from a *different*
     column must be rejected.
   - Reordering a card *within* its current column must never be
     blocked by that column's own WIP limit — the count doesn't change,
     so there's nothing to enforce.

4. **Correctness under repeated use**
   - Repeatedly inserting cards into the same narrow gap between two
     neighbors must never corrupt ordering, lose cards, or silently
     fail — even once whatever mechanism computes new positions runs
     into its own numerical limits.

### Non-Functional Requirements

- **Efficient reordering**: a move must not require rewriting every
  other card's position — this is the central algorithmic requirement
  of the whole project.
- **Thread safety**: concurrent adds, moves, and reads must not
  corrupt the board, lose cards, or violate WIP limits.

### Out of Scope (for this implementation)

- Reordering columns themselves — only card ordering *within* a column
  needed the fractional-ranking treatment; a simple fixed list of
  columns was judged sufficient scope.
- Card metadata beyond title/description/assignee (labels, due dates,
  checklists, comments) — real, common Kanban features, but orthogonal
  to this project's core focus on ordering and WIP enforcement.
- A lexicographic string-based ranking scheme (used by some production
  systems to avoid floating-point precision limits entirely) — see
  design notes for why a double-based scheme with explicit rebalancing
  was chosen instead for this implementation.

## Structure

```
src/main/java/com/pramod/kanban/
├── KanbanApplication.java            # runnable demo (has a main method)
│
├── exception/                        # custom runtime exceptions
│   ├── CardNotFoundException.java, ColumnNotFoundException.java
│   ├── WipLimitExceededException.java, InvalidWipLimitException.java
│   └── InvalidPositionException.java
│
├── model/
│   ├── Card.java                      # mutable card entity with a fractional rank
│   └── Column.java                    # owns fractional-rank ordering + WIP limit
│
└── service/
    └── KanbanBoard.java               # the aggregate root

src/test/java/com/pramod/kanban/
├── KanbanBoardTest.java               # JUnit 5 suite
└── ManualVerification.java            # plain-assertion runner (no JUnit needed)
```

## Flow of Implementation

```
├── Card.java                                                     # the entity being ordered
├── Column.java                                                   # fractional-rank ordering lives here
├── CardNotFoundException.java, ColumnNotFoundException.java,
│   WipLimitExceededException.java, InvalidWipLimitException.java,
│   InvalidPositionException.java
├── KanbanBoard.java                                              # the aggregate root
└── KanbanApplication.java                                        # runnable demo (has a main method)
```

`Column` owns its own cards and their ordering entirely - computing a
new rank, detecting precision exhaustion, and rebalancing are all
private concerns of a single column, never leaking into `KanbanBoard`.
`KanbanBoard.moveCard()` is the one place cross-column concerns (the
WIP check) and per-column concerns (removal from one column, insertion
into another) meet.

## Design notes (things an interviewer will probe)

- **Fractional ranking is the real technique, not an invented
  simplification.** Every card holds a floating-point rank; inserting
  between two neighbors just computes their midpoint. This is
  genuinely how Trello, Jira, and Figma implement drag-and-drop
  ordering in production - moving a card is O(1) (one rank update),
  not O(n) (shifting every subsequent card's integer index), which
  matters enormously once a column has thousands of cards and users
  are dragging cards around constantly. This is a different flavor of
  "ordering under concurrency" than anything else in this series: not
  LRU/LFU's recency/frequency ranking, not the Trie's alphabetic-then-
  frequency ranking - a *positional* ranking scheme designed
  specifically for O(1) arbitrary reinsertion.
- **The floating-point precision limit is real, and handled directly,
  not glossed over.** Repeatedly inserting into the same gap between
  two neighbors halves that gap every time; after roughly 50-60
  bisections of a gap on the order of 1000, the midpoint computation
  literally can no longer produce a `double` value strictly between the
  two neighbors - it collapses onto one of them. `Column.computeRank`
  detects this directly, by checking whether the candidate actually
  landed strictly between its neighbors (not by guessing at a fixed
  epsilon threshold, which would be fragile across different rank
  magnitudes), and triggers a full column rebalance - evenly re-spacing
  every card - before retrying. The test that exercises this
  (`repeatedBisectionTowardTheSameNeighborShouldEventuallyRebalanceAndStayCorrect`)
  doesn't just check that the code doesn't crash - it drives 80
  consecutive insertions into the same narrowing gap, confirms a
  rebalance actually happened, and confirms every card is still present
  exactly once with strictly increasing ranks afterward.
- **Reordering within a column deliberately bypasses the WIP check,
  and this is a genuine business-rule subtlety, not an oversight.**
  `KanbanBoard.moveCard` only checks the target column's WIP limit when
  the move is *cross-column* - a same-column reorder can never violate
  a WIP limit, since the column's card count doesn't change. Getting
  this wrong (checking WIP on every move indiscriminately) would make
  a column at capacity permanently un-reorderable, a real and annoying
  bug class in naively-implemented Kanban tools.
- **The board-level lock protects a third distinct kind of atomicity in
  this series.** It's not physical exclusivity, like the Vending
  Machine and ATM projects' locks. It's not just plain multi-field
  consistency, like the Text Editor and Traffic Signal projects'.
  `moveCard` is a genuine multi-step check-then-act sequence with a
  real conditional business rule in the middle (the WIP check) sitting
  between a removal and an insertion - exactly the kind of compound
  operation a bare compare-and-swap has no way to express atomically,
  which is why a full lock, not a lock-free primitive, is the right
  tool here.

## Run the demo (no external dependencies)

```bash
javac -d out $(find src/main/java -name "*.java")
java -cp out com.pramod.kanban.KanbanApplication
```

## Run the tests (requires Maven + internet access to Maven Central)

```bash
mvn test
```

## Run the demo via Maven

```bash
mvn compile exec:java
```
