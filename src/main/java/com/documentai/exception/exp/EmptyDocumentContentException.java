package com.documentai.exception.exp;

public class EmptyDocumentContentException extends RuntimeException {

    public EmptyDocumentContentException(String message) {
        super(message);
    }

    public EmptyDocumentContentException(String message, Throwable cause) {
        super(message, cause);
    }
}