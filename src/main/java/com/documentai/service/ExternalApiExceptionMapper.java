package com.documentai.service;

import com.documentai.exception.exp.NonRetryableExternalApiException;
import com.documentai.exception.exp.TransientExternalApiException;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

public final class ExternalApiExceptionMapper {

    private ExternalApiExceptionMapper() {
    }

    public static <T> T execute(String operation, Supplier<T> call) {
        try {
            return call.get();
        } catch (TransientExternalApiException | NonRetryableExternalApiException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            HttpStatusCode status = ex.getStatusCode();
            if (status.value() == 429 || status.is5xxServerError()) {
                throw new TransientExternalApiException(
                        operation + " failed with transient HTTP " + status.value(), ex);
            }
            throw new NonRetryableExternalApiException(
                    operation + " failed with non-retryable HTTP " + status.value(), ex);
        } catch (ResourceAccessException ex) {
            throw new TransientExternalApiException(operation + " timed out or lost connection", ex);
        } catch (Exception ex) {
            if (hasCause(ex, SocketTimeoutException.class) || hasCause(ex, TimeoutException.class)
                    || hasCause(ex, IOException.class)) {
                throw new TransientExternalApiException(operation + " failed with I/O timeout", ex);
            }
            throw new NonRetryableExternalApiException(operation + " failed unexpectedly", ex);
        }
    }

    private static boolean hasCause(Throwable ex, Class<? extends Throwable> target) {
        Throwable current = ex;
        while (current != null) {
            if (target.isInstance(current)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}