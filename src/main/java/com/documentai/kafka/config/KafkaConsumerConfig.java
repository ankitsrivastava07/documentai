package com.documentai.kafka.config;

import com.documentai.dto.DocumentUploadedEvent;
import com.documentai.entity.DocumentStatus;
import com.documentai.exception.exp.EmptyDocumentContentException;
import com.documentai.exception.exp.EmptySummaryException;
import com.documentai.exception.exp.NonRetryableExternalApiException;
import com.documentai.exception.exp.TransientExternalApiException;
import com.documentai.repository.DocumentMetadataRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

import java.time.Instant;
import java.util.NoSuchElementException;

@Configuration
public class KafkaConsumerConfig {
    private static final Logger log = LoggerFactory.getLogger(KafkaConsumerConfig.class);

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(
            KafkaTemplate<Object, Object> kafkaTemplate,
            DocumentMetadataRepository documentMetadataRepository,
            ObjectMapper objectMapper) {

        DeadLetterPublishingRecoverer dlqRecoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, ex) -> new TopicPartition(record.topic() + ".DLQ", record.partition())
        );

        ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(3);
        backOff.setInitialInterval(2_000L);
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(10_000L);

        DefaultErrorHandler errorHandler = new DefaultErrorHandler((record, ex) -> {
            Throwable root = unwrap(ex);
            String docId = extractDocumentId(record.value(), objectMapper);
            String userMessage = mapUserMessage(root);

            if (docId != null) {
                try {
                    documentMetadataRepository.findById(docId).ifPresent(doc -> {
                        doc.setStatus(DocumentStatus.FAILED);
                        doc.setErrorMessage(userMessage);
                        doc.setUpdatedAt(Instant.now());
                        documentMetadataRepository.save(doc);
                    });
                } catch (Exception dbEx) {
                    log.error("Failed to persist FAILED status for docId={}", docId, dbEx);
                }
            }

            if (!isPermanentClientOrContentError(root)) {
                try {
                    dlqRecoverer.accept(record, ex);
                } catch (Exception dlqEx) {
                    log.error("Failed to publish record to DLQ for topic={}, offset={}",
                            record.topic(), record.offset(), dlqEx);
                }
            }

            log.error("Kafka record failed permanently. topic={}, partition={}, offset={}, docId={}, reason={}",
                    record.topic(), record.partition(), record.offset(), docId, root.getMessage(), ex);
        }, backOff);

        errorHandler.addNotRetryableExceptions(
                EmptyDocumentContentException.class,
                EmptySummaryException.class,
                NonRetryableExternalApiException.class,
                JsonProcessingException.class,
                NoSuchElementException.class,
                IllegalArgumentException.class
        );

        errorHandler.setCommitRecovered(true);
        return errorHandler;
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String> kafkaListenerContainerFactory(
            ConsumerFactory<String, String> consumerFactory,
            DefaultErrorHandler kafkaErrorHandler) {

        ConcurrentKafkaListenerContainerFactory<String, String> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        factory.setCommonErrorHandler(kafkaErrorHandler);
        return factory;
    }

    private boolean isPermanentClientOrContentError(Throwable root) {
        return root instanceof EmptyDocumentContentException
                || root instanceof EmptySummaryException
                || root instanceof NonRetryableExternalApiException
                || root instanceof JsonProcessingException
                || root instanceof NoSuchElementException
                || root instanceof IllegalArgumentException;
    }

    private Throwable unwrap(Throwable ex) {
        Throwable current = ex;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    private String mapUserMessage(Throwable root) {
        if (root instanceof EmptyDocumentContentException) {
            return "No readable text was found in this document. Please upload a text-based PDF or clear image.";
        }
        if (root instanceof EmptySummaryException) {
            return "We couldn't generate a summary for this document. Please try uploading a shorter or clearer file.";
        }
        if (root instanceof TransientExternalApiException) {
            return "We're having trouble reaching the AI service right now. Please try again in a moment.";
        }
        if (root instanceof NonRetryableExternalApiException) {
            return "This document couldn't be processed due to an API or content restriction.";
        }
        if (root instanceof JsonProcessingException) {
            return "Invalid document event format. Please re-upload the file.";
        }
        if (root instanceof NoSuchElementException) {
            return "Document record was not found. Please try uploading again.";
        }
        return "Document processing failed due to an unexpected error. Please try again later.";
    }

    private String extractDocumentId(Object value, ObjectMapper objectMapper) {
        if (!(value instanceof String json) || json.isBlank()) {
            return null;
        }
        try {
            DocumentUploadedEvent event = objectMapper.readValue(json, DocumentUploadedEvent.class);
            return event.getId();
        } catch (Exception ignored) {
            return null;
        }
    }
}