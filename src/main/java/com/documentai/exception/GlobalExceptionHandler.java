package com.documentai.exception;

import com.documentai.dto.ApiResponse;
import com.documentai.exception.exp.DocumentNotFoundException;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @Value("${spring.servlet.multipart.max-file-size}")
    private String maxFileSize;

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> handleIllegalArgumentExp(IllegalArgumentException ex) {
        logger.info("Illegal Argument Exception: " + ex.getMessage());
        ApiResponse apiResponse = new ApiResponse();
        apiResponse.setMessage(ex.getMessage());
        apiResponse.setSuccess(Boolean.FALSE);
        apiResponse.setError(Map.of("error", ex.getMessage()));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(apiResponse);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<?> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        ApiResponse apiResponse = new ApiResponse();
        Map<String, Object> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach(error -> {
            if (error instanceof FieldError fieldError) {
                errors.put(fieldError.getField(), fieldError.getDefaultMessage());
            }
        });
        apiResponse.setError(List.of(errors));
        apiResponse.setMessage("Validation Failed");
        apiResponse.setSuccess(Boolean.FALSE);
        logger.info("Validation Failed {}", errors);
        return new ResponseEntity<>(apiResponse, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<?> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException ex) {
        ApiResponse apiResponse = new ApiResponse();
        Map<String, Object> errors = new HashMap<>();
        apiResponse.setMessage("Upload failed");
        apiResponse.setSuccess(Boolean.FALSE);
        String msg = "Your file is too large. Please upload a document smaller than ${maxFileSize} MB.";
        errors.put("error", msg);
        apiResponse.setError(List.of(errors));

        return new ResponseEntity<>(apiResponse, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(DocumentNotFoundException.class)
    public ResponseEntity<?> handleDocumentNotFound(DocumentNotFoundException ex) {
        ApiResponse apiResponse = new ApiResponse();
        apiResponse.setMessage("Document Not Found");
        apiResponse.setSuccess(Boolean.FALSE);

        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(apiResponse);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<?> handleHttpRequestMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        ApiResponse apiResponse = new ApiResponse();
        apiResponse.setMessage(ex.getMessage());
        apiResponse.setSuccess(Boolean.FALSE);
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(apiResponse);
    }

    @ExceptionHandler(ExpiredJwtException.class)
    public ResponseEntity<ApiResponse> handleExpiredJwt(ExpiredJwtException ex) {
        logger.warn("JWT expired at {}", ex.getClaims() != null ?
                ex.getClaims().getExpiration() : "unknown");
        ApiResponse apiResponse = new ApiResponse();
        apiResponse.setMessage("Session expired. Please sign in again.");
        apiResponse.setSuccess(Boolean.FALSE);
        apiResponse.setError(Map.of("code", "TOKEN_EXPIRED"));
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(apiResponse);
    }

    @ExceptionHandler(JwtException.class)
    public ResponseEntity<ApiResponse> handleJwtException(JwtException ex) {
        logger.warn("Invalid JWT: {}", ex.getMessage());
        ApiResponse apiResponse = new ApiResponse();
        apiResponse.setMessage("Invalid authentication token.");
        apiResponse.setSuccess(Boolean.FALSE);
        apiResponse.setError(Map.of("code", "INVALID_TOKEN"));
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(apiResponse);
    }
}
