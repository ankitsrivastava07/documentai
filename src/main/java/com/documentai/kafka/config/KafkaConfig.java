package com.documentai.kafka.config;

import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.SslConfigs;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.Resource;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.*;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

@EnableKafka
@Configuration
public class KafkaConfig {

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    @Value("${spring.kafka.properties.sasl.mechanism:SCRAM-SHA-256}")
    private String saslMechanism;

    @Value("${spring.kafka.properties.sasl.jaas.config}")
    private String jaasConfig;

    @Value("${spring.kafka.properties.security.protocol:SASL_SSL}")
    private String securityProtocol;

    @Value("${spring.kafka.ssl.trust-store-type:PEM}")
    private String trustStoreType;

    @Value("${KAFKA_CA_PEM:}")
    private String caPemFromEnv;

    @Value("${spring.kafka.ssl.trust-store-location:classpath:kafka-ca.pem}")
    private Resource trustStoreLocation;

    private String resolveCertificateContent() throws IOException {
        String certificate;

        if (caPemFromEnv != null && !caPemFromEnv.isBlank()) {
            certificate = caPemFromEnv.replace("\\n", "\n");
        } else {
            try (InputStream inputStream = trustStoreLocation.getInputStream()) {
                certificate = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            }
        }

        certificate = certificate.trim();
        if (!certificate.contains("-----BEGIN CERTIFICATE-----")) {
            throw new IllegalStateException("Invalid Kafka CA certificate. PEM certificate is missing.");
        }
        return certificate;
    }

    private void applyCommonSecurityAndNetworkConfig(Map<String, Object> config, String caCert) {
        config.put(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, securityProtocol);
        config.put(SaslConfigs.SASL_MECHANISM, saslMechanism);
        config.put(SaslConfigs.SASL_JAAS_CONFIG, jaasConfig);
        config.put(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, trustStoreType);
        config.put(SslConfigs.SSL_TRUSTSTORE_CERTIFICATES_CONFIG, caCert);
        config.put(SslConfigs.SSL_ENDPOINT_IDENTIFICATION_ALGORITHM_CONFIG, "https");
        config.put("enable.metrics.push", false);
        config.put("connections.max.idle.ms", 180000);
        config.put("socket.connection.setup.timeout.ms", 15000);
        config.put("socket.connection.setup.timeout.max.ms", 30000);
        config.put("metadata.max.age.ms", 120000);
    }

    @Bean
    @Primary
    public ProducerFactory<String, String> producerFactory() throws IOException {
        String caCert = resolveCertificateContent();
        Map<String, Object> config = new HashMap<>();

        config.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        config.put(ProducerConfig.ACKS_CONFIG, "all");
        config.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        config.put("max.block.ms", 20000);
        config.put("request.timeout.ms", 15000);
        config.put("delivery.timeout.ms", 120000);

        applyCommonSecurityAndNetworkConfig(config, caCert);
        return new DefaultKafkaProducerFactory<>(config);
    }

    @Bean
    public ConsumerFactory<String, String> consumerFactory() throws IOException {
        String caCert = resolveCertificateContent();
        Map<String, Object> config = new HashMap<>();

        config.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        config.put(ConsumerConfig.GROUP_ID_CONFIG, "note-collaboration-group");
        config.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        config.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        config.put(ConsumerConfig.SESSION_TIMEOUT_MS_CONFIG, 45000);
        config.put(ConsumerConfig.HEARTBEAT_INTERVAL_MS_CONFIG, 15000);
        config.put(ConsumerConfig.REQUEST_TIMEOUT_MS_CONFIG, 20000);

        applyCommonSecurityAndNetworkConfig(config, caCert);
        return new DefaultKafkaConsumerFactory<>(config);
    }

    @Bean
    @Primary
    public KafkaTemplate<String, String> kafkaTemplate(
            ProducerFactory<String, String> producerFactory) {
        return new KafkaTemplate<>(producerFactory);
    }

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, ex) -> new
                        TopicPartition(record.topic() + ".DLT", record.partition())
        );

        // 3 attempts total (initial + 2 retries) with 2s backoff, then publish to DLT
        FixedBackOff backOff = new FixedBackOff(2000L, 2L);
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);

        // Do not retry non-retryable deserialization/validation errors
        handler.addNotRetryableExceptions(
                IllegalArgumentException.class,
                com.fasterxml.jackson.core.JsonProcessingException.class
        );
        return handler;
    }

    @Bean(name = "kafkaListenerContainerFactory")
    public ConcurrentKafkaListenerContainerFactory<String, String> kafkaListenerContainerFactory(
            ConsumerFactory<String, String> consumerFactory,
            DefaultErrorHandler kafkaErrorHandler) {
        ConcurrentKafkaListenerContainerFactory<String, String> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        factory.setCommonErrorHandler(kafkaErrorHandler);
        return factory;
    }
}