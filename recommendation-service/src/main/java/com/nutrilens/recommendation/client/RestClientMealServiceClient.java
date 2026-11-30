package com.nutrilens.recommendation.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;

@Component
@Slf4j
public class RestClientMealServiceClient implements MealServiceClient {

    private final RestClient restClient;
    private final CircuitBreakerFactory<?, ?> circuitBreakerFactory;

    public RestClientMealServiceClient(
            @LoadBalanced RestClient.Builder restClientBuilder,
            CircuitBreakerFactory<?, ?> circuitBreakerFactory) {
        this.restClient = restClientBuilder.baseUrl("http://meal-service").build();
        this.circuitBreakerFactory = circuitBreakerFactory;
    }

    @Override
    public BigDecimal getTodayCalories(String username) {
        return circuitBreakerFactory.create("meal-service").run(
                () -> {
                    BigDecimal kcal = restClient.get()
                            .uri(uriBuilder -> uriBuilder
                                    .path("/api/v1/meal-logs/internal/today-calories")
                                    .queryParam("username", username)
                                    .build())
                            .retrieve()
                            .body(BigDecimal.class);
                    return kcal != null ? kcal : BigDecimal.ZERO;
                },
                ex -> {
                    log.warn("[REC RESTCLIENT] Fallback getTodayCalories('{}'): {}", username, ex.getMessage());
                    return BigDecimal.ZERO;
                }
        );
    }
}
