package com.documentai.lambda;

import com.amazonaws.services.lambda.runtime.events.SQSEvent;

import java.util.Collections;

public class LocalSqsHandlerTest {

    public static void main(String[] args) {

        SQSEvent event = new SQSEvent();

        SQSEvent.SQSMessage message = new SQSEvent.SQSMessage();
        message.setMessageId("local-test-001");
        message.setBody("{\"documentId\":\"ea5127c9-b167-4c47-b6ef-1bce15fe1601\"}");

        event.setRecords(Collections.singletonList(message));

        DocumentSqsLambdaHandler handler = new DocumentSqsLambdaHandler();

        handler.handleRequest(event, null);

        System.out.println("Local SQS handler execution finished");
    }
}
