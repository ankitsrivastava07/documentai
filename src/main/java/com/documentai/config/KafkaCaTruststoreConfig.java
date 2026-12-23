package com.documentai.config;

import org.apache.kafka.common.config.SslConfigs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.kafka.DefaultKafkaConsumerFactoryCustomizer;
import org.springframework.boot.autoconfigure.kafka.DefaultKafkaProducerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.ByteArrayInputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Base64;
import java.util.Collection;
import java.util.Map;

@Configuration
public class KafkaCaTruststoreConfig {

    private static final Logger log =
            LoggerFactory.getLogger(KafkaCaTruststoreConfig.class);

    private final Path truststorePath;
    private final String truststorePassword;

    public KafkaCaTruststoreConfig(
            @Value("${app.kafka.ca-cert-base64:}") String caCertBase64,
            @Value("${app.kafka.truststore-password:changeit}") String truststorePassword) {

        if (truststorePassword == null || truststorePassword.isBlank()) {
            throw new IllegalArgumentException(
                    "Kafka truststore password must not be blank");
        }

        this.truststorePassword = truststorePassword;

        long startNanos = System.nanoTime();
        this.truststorePath = materializeTruststore(
                caCertBase64,
                truststorePassword
        );
        long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000;
        log.info("Kafka truststore initialization completed in {} ms",
                elapsedMillis);
    }

    @Bean(name = "kafkaTruststorePath")
    public Path kafkaTruststorePath() {
        return truststorePath;
    }

    @Bean
    public DefaultKafkaProducerFactoryCustomizer kafkaProducerTruststoreCustomizer() {
        return producerFactory -> {
            if (truststorePath != null) {
                producerFactory.updateConfigs(truststoreConfigs());
            }
        };
    }

    @Bean
    public DefaultKafkaConsumerFactoryCustomizer kafkaConsumerTruststoreCustomizer() {
        return consumerFactory -> {
            if (truststorePath != null) {
                consumerFactory.updateConfigs(truststoreConfigs());
            }
        };
    }

    private Map<String, Object> truststoreConfigs() {
        return Map.of(
                SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, "JKS",
                SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG,
                truststorePath.toAbsolutePath().toString(),
                SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG,
                truststorePassword
        );
    }

    private Path materializeTruststore(
            String caCertBase64,
            String password) {

        if (caCertBase64 == null || caCertBase64.isBlank()) {
            log.info("Kafka CA certificate is not configured. Using JVM default truststore.");
            return null;
        }

        try {
            String trimmed = caCertBase64.trim();
            String pem;

            if (trimmed.contains("-----BEGIN CERTIFICATE-----")) {
                pem = trimmed;
            } else {
                String normalized = trimmed.replaceAll("\\s+", "");
                byte[] decoded = Base64.getDecoder().decode(normalized);
                pem = new String(decoded, StandardCharsets.UTF_8);
            }

            if (!pem.contains("-----BEGIN CERTIFICATE-----")) {
                throw new IllegalArgumentException(
                        "Decoded Kafka CA value is not a PEM certificate");
            }

            CertificateFactory certificateFactory =
                    CertificateFactory.getInstance("X.509");

            Collection<? extends Certificate> certificates =
                    certificateFactory.generateCertificates(
                            new ByteArrayInputStream(
                                    pem.getBytes(StandardCharsets.UTF_8)
                            )
                    );

            if (certificates.isEmpty()) {
                throw new IllegalArgumentException(
                        "No X.509 certificates found in Kafka CA PEM");
            }

            KeyStore trustStore = KeyStore.getInstance("JKS");
            trustStore.load(null, null);

            int index = 0;

            for (Certificate certificate : certificates) {
                trustStore.setCertificateEntry(
                        "aiven-ca-" + index++,
                        certificate
                );
            }

            Path tempStore = Files.createTempFile(
                    "documentai-kafka-truststore-",
                    ".jks"
            );

            tempStore.toFile().deleteOnExit();

            try (OutputStream outputStream =
                         Files.newOutputStream(tempStore)) {
                trustStore.store(
                        outputStream,
                        password.toCharArray()
                );
            }

            log.info(
                    "Kafka JKS truststore created with {} certificate(s)",
                    certificates.size()
            );

            return tempStore;

        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Failed to create Kafka truststore from KAFKA_CA_CERT_B64",
                    exception
            );
        }
    }
}
