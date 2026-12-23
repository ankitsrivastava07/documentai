package com.documentai.exception.exp;

public class EmptySummaryException extends RuntimeException {

    public EmptySummaryException(String message) {
        super(message);
    }

    public EmptySummaryException(String message, Throwable cause) {
        super(message, cause);
    }
}