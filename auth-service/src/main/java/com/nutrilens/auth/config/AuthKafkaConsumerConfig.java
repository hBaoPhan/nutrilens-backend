package com.nutrilens.auth.config;

import com.nutrilens.common.event.KafkaTopics;
import com.nutrilens.common.exception.BadRequestException;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * Configures resilient Kafka consumer error handling for auth-service:
 * retries transient failures (1 initial + 2 retries with exponential backoff 1s -> 3s)
 * before routing poison/permanent failures to {@code <topic>.dlt}.
 */
@Configuration
@ConditionalOnProperty(name = "nutrilens.kafka.enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class AuthKafkaConsumerConfig {

    @Bean
    public CommonErrorHandler authKafkaErrorHandler(KafkaTemplate<Object, Object> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, ex) -> {
                    String dltTopic = record.topic() + KafkaTopics.DLT_SUFFIX;
                    log.error("[AUTH KAFKA DLT] Routing failed record from topic={} key={} to {}: {}",
                            record.topic(), record.key(), dltTopic, ex.getMessage());
                    return new TopicPartition(dltTopic, record.partition());
                }
        );

        ExponentialBackOff backOff = new ExponentialBackOff(1000L, 3.0);
        backOff.setMaxAttempts(2);

        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, backOff);
        errorHandler.addNotRetryableExceptions(IllegalArgumentException.class, BadRequestException.class);
        return errorHandler;
    }
}
