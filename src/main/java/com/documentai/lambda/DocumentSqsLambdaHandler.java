package com.documentai.lambda;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.SQSEvent;
import com.amazonaws.services.lambda.runtime.events.SQSBatchResponse;
import com.documentai.DocumentaiWorkerApplication;
import com.documentai.service.DocumentProcessingService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.util.ArrayList;
import java.util.List;

public class DocumentSqsLambdaHandler implements RequestHandler<SQSEvent, SQSBatchResponse> {

    private static final Logger log = LoggerFactory.getLogger(DocumentSqsLambdaHandler.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final ConfigurableApplicationContext APPLICATION_CONTEXT =
            new SpringApplicationBuilder(DocumentaiWorkerApplication.class)
                    .web(WebApplicationType.NONE)
                    .logStartupInfo(false)
                    .run();

    private final DocumentProcessingService processingService =
            APPLICATION_CONTEXT.getBean(DocumentProcessingService.class);

    @Override
    public SQSBatchResponse handleRequest(SQSEvent event, Context context) {

        String requestId = context != null
                ? context.getAwsRequestId()
                : "local-test";

        log.info("SQS Lambda handler invoked. Request ID: {}", requestId);

        List<SQSBatchResponse.BatchItemFailure> failures = new ArrayList<>();

        if (event == null || event.getRecords() == null) {
            log.info("SQS event is null or contains no records");
            return new SQSBatchResponse(failures);
        }

        log.info("Received {} SQS messages", event.getRecords().size());

        for (SQSEvent.SQSMessage message : event.getRecords()) {
            try {
                log.info("Processing SQS message ID: {}", message.getMessageId());
                log.info("SQS message body: {}", message.getBody());

                JsonNode payload = OBJECT_MAPPER.readTree(message.getBody());
                String documentId = payload.path("documentId").asText();

                log.info("Extracted document ID: {}", documentId);

                if (documentId == null || documentId.isBlank()) {
                    throw new IllegalArgumentException("SQS message is missing documentId");
                }

                log.info("Starting document processing for ID: {}", documentId);

                processingService.processDocument(documentId);

                log.info("Document processing completed successfully for ID: {}", documentId);

            } catch (Exception exception) {
                log.error("SQS message {} failed; requesting retry",
                        message.getMessageId(), exception);

                failures.add(new SQSBatchResponse.BatchItemFailure(message.getMessageId()));
            }
        }

        log.info("SQS batch processing finished. Failed messages: {}", failures.size());

        return new SQSBatchResponse(failures);
    }
}
