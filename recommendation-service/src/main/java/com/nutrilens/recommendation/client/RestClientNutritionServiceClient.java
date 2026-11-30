package com.nutrilens.recommendation.client;

import com.nutrilens.common.dto.response.FoodItemDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Component
@Slf4j
public class RestClientNutritionServiceClient implements NutritionServiceClient {

    private static final ParameterizedTypeReference<List<FoodItemDTO>> FOOD_LIST_TYPE =
            new ParameterizedTypeReference<>() {};

    private final RestClient restClient;
    private final CircuitBreakerFactory<?, ?> circuitBreakerFactory;

    public RestClientNutritionServiceClient(
            @LoadBalanced RestClient.Builder restClientBuilder,
            CircuitBreakerFactory<?, ?> circuitBreakerFactory) {
        this.restClient = restClientBuilder.baseUrl("http://nutrition-service").build();
        this.circuitBreakerFactory = circuitBreakerFactory;
    }

    @Override
    public List<FoodItemDTO> getFoods(String category) {
        return circuitBreakerFactory.create("nutrition-service").run(
                () -> {
                    List<FoodItemDTO> foods = restClient.get()
                            .uri(uriBuilder -> uriBuilder
                                    .path("/api/v1/nutrition/internal/foods")
                                    .queryParamIfPresent("category", Optional.ofNullable(category).filter(s -> !s.isBlank()))
                                    .build())
                            .retrieve()
                            .body(FOOD_LIST_TYPE);
                    return foods != null ? foods : Collections.emptyList();
                },
                ex -> {
                    log.warn("[REC RESTCLIENT] Fallback getFoods('{}'): {}", category, ex.getMessage());
                    return Collections.emptyList();
                }
        );
    }
}
