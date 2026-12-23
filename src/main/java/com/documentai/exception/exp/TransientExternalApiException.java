package com.documentai.exception.exp;

public class TransientExternalApiException extends RuntimeException {
    public TransientExternalApiException(String message, Throwable cause) {
        super(message, cause);
    }
}