package com.pramod.kanban.model;

public final class Card {

    private final String id;
    private volatile String title;
    private volatile String description;
    private volatile String assignee;
    private volatile String columnId;
    private volatile double rank;

    public Card(String id, String title, String description, String assignee) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.assignee = assignee;
    }

    public String id() {
        return id;
    }

    public String title() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String description() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String assignee() {
        return assignee;
    }

    public void setAssignee(String assignee) {
        this.assignee = assignee;
    }

    public String columnId() {
        return columnId;
    }

    /** Package-visible: only Column manages a card's placement. */
    void setColumnId(String columnId) {
        this.columnId = columnId;
    }

    public double rank() {
        return rank;
    }

    /** Package-visible: only Column manages a card's rank. */
    void setRank(double rank) {
        this.rank = rank;
    }
}
