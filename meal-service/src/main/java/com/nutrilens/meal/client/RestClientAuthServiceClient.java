package com.nutrilens.meal.client;

import com.nutrilens.common.dto.response.UserAnalyticsSummaryDTO;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@Slf4j
public class RestClientAuthServiceClient implements AuthServiceClient {

    private final RestClient restClient;
    private final CircuitBreakerFactory<?, ?> circuitBreakerFactory;

    public RestClientAuthServiceClient(
            @LoadBalanced RestClient.Builder restClientBuilder,
            CircuitBreakerFactory<?, ?> circuitBreakerFactory) {
        this.restClient = restClientBuilder.baseUrl("http://auth-service").build();
        this.circuitBreakerFactory = circuitBreakerFactory;
    }

    @Override
    public UserSummaryDTO getUserSummary(String username) {
        return circuitBreakerFactory.create("auth-service").run(
                () -> restClient.get()
                        .uri("/api/v1/auth/internal/users/{username}", username)
                        .retrieve()
                        .body(UserSummaryDTO.class),
                ex -> {
                    log.warn("[MEAL RESTCLIENT] Fallback getUserSummary('{}'): {}", username, ex.getMessage());
                    return null;
                }
        );
    }

    @Override
    public UserSummaryDTO getUserSummaryById(Long id) {
        return circuitBreakerFactory.create("auth-service").run(
                () -> restClient.get()
                        .uri("/api/v1/auth/internal/users/id/{id}", id)
                        .retrieve()
                        .body(UserSummaryDTO.class),
                ex -> {
                    log.warn("[MEAL RESTCLIENT] Fallback getUserSummaryById({}): {}", id, ex.getMessage());
                    return null;
                }
        );
    }

    @Override
    public Long countActiveUsers() {
        return circuitBreakerFactory.create("auth-service").run(
                () -> restClient.get()
                        .uri("/api/v1/auth/internal/users/count")
                        .retrieve()
                        .body(Long.class),
                ex -> {
                    log.warn("[MEAL RESTCLIENT] Fallback countActiveUsers(): {}", ex.getMessage());
                    return -1L;
                }
        );
    }

    @Override
    public UserAnalyticsSummaryDTO getUserAnalyticsSummary(int days) {
        return circuitBreakerFactory.create("auth-service").run(
                () -> restClient.get()
                        .uri("/api/v1/auth/internal/users/stats?days={days}", days)
                        .retrieve()
                        .body(UserAnalyticsSummaryDTO.class),
                ex -> {
                    log.warn("[MEAL RESTCLIENT] Fallback getUserAnalyticsSummary({}): {}", days, ex.getMessage());
                    return null;
                }
        );
    }
}
