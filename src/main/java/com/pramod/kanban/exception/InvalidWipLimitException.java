package com.pramod.kanban.exception;

public class InvalidWipLimitException extends RuntimeException {
    public InvalidWipLimitException(String message) {
        super(message);
    }
}
