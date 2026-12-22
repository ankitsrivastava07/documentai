package com.documentai.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
public class S3Config {

    @Bean
    public S3Client localS3(@Value("${aws.region}") String awsRegion,
                            @Value("${aws.s3.access-key}") String keyId,
                            @Value("${aws.s3.secret-key}") String secret) {
        var creds = StaticCredentialsProvider
                .create(AwsBasicCredentials
                        .create(keyId, secret));
        return S3Client
                .builder()
                .region(Region
                        .of(awsRegion))
                .credentialsProvider(creds)
                .build();
    }

}
