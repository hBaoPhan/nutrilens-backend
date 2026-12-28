package com.nutrilens.meal.config;

import com.nutrilens.common.event.KafkaTopics;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Configures resilient Kafka consumer error handling for meal-service:
 * 3 delivery attempts (1 initial + 2 retries 1s apart) before routing failed messages to {@code <topic>.dlt}.
 */
@Configuration
@ConditionalOnProperty(name = "nutrilens.kafka.enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class MealKafkaConsumerConfig {

    @Bean
    public CommonErrorHandler mealKafkaErrorHandler(KafkaTemplate<Object, Object> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, ex) -> {
                    String dltTopic = record.topic() + KafkaTopics.DLT_SUFFIX;
                    log.error("[MEAL KAFKA DLT] Routing failed record from topic={} key={} to {}: {}",
                            record.topic(), record.key(), dltTopic, ex.getMessage());
                    return new TopicPartition(dltTopic, record.partition());
                }
        );
        return new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 2L));
    }
}
