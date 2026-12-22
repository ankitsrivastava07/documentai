package com.documentai.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.io.InputStream;

@Service
public class S3Service {
    private static final Logger log = LoggerFactory.getLogger(S3Service.class);
    private final S3Client s3Client;
    @Value("${aws.s3.bucket}")
    private String defaultBucketName;

    public S3Service(S3Client s3Client) {
        this.s3Client = s3Client;
    }

    public InputStream fetchFileAsStream(String bucketName, String key) {
        String resolvedBucket = (bucketName != null && !bucketName.isBlank()) ? bucketName : defaultBucketName;
        GetObjectRequest getObjectRequest = GetObjectRequest.builder().bucket(resolvedBucket).key(key).build();
        try {
            log.info("Fetching file from S3 bucket: {}, key: {}", resolvedBucket, key);
            return s3Client.getObject(getObjectRequest);
        } catch (S3Exception e) {
            log.error("AWS S3 error while fetching file", e);
            throw new RuntimeException("Failed to fetch file from S3: " + e.awsErrorDetails().errorMessage(), e);
        }
    }

    public byte[] fetchFileAsBytes(String bucketName, String key) {
        try (InputStream inputStream = fetchFileAsStream(bucketName, key)) {
            return inputStream.readAllBytes();
        } catch (IOException e) {
            throw new RuntimeException("Failed to read file bytes from S3 stream", e);
        }
    }
}
