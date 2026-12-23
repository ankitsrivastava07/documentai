package com.documentai.exception.exp;

public class NonRetryableExternalApiException extends RuntimeException {
    public NonRetryableExternalApiException(String message, Throwable cause) {
        super(message, cause);
    }
}