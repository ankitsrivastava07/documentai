/*
package com.documentai.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.time.Duration;

@Service
public class S3PresignerService {

    private final S3Presigner s3Presigner;
    private final String defaultBucket;

    public S3PresignerService(
            S3Presigner s3Presigner,
            @Value("${aws.s3.bucket-name}") String defaultBucket) {
        this.s3Presigner = s3Presigner;
        this.defaultBucket = defaultBucket;
    }

    public String generateGetPresignedUrl(String objectKey, Duration expiration) {
        return generateGetPresignedUrl(defaultBucket, objectKey, expiration);
    }

    public String generateGetPresignedUrl(String bucketName, String objectKey, Duration expiration) {
        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(bucketName)
                .key(objectKey)
                .build();

        GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                .signatureDuration(expiration)
                .getObjectRequest(getObjectRequest)
                .build();

        PresignedGetObjectRequest presignedRequest = s3Presigner.presignGetObject(presignRequest);
        return presignedRequest.url().toString();
    }

    public String generatePutPresignedUrl(String objectKey, String contentType, Duration expiration) {
        return generatePutPresignedUrl(defaultBucket, objectKey, contentType, expiration);
    }

    public String generatePutPresignedUrl(
            String bucketName, String objectKey, String contentType, Duration expiration) {
        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(objectKey)
                .contentType(contentType)
                .build();

        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(expiration)
                .putObjectRequest(putObjectRequest)
                .build();

        PresignedPutObjectRequest presignedRequest = s3Presigner.presignPutObject(presignRequest);
        return presignedRequest.url().toString();
    }
}*/
