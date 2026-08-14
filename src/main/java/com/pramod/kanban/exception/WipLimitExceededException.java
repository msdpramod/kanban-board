package com.pramod.kanban.exception;

public class WipLimitExceededException extends RuntimeException {
    public WipLimitExceededException(String message) {
        super(message);
    }
}
