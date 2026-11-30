package com.nutrilens.meal.client;

import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.dto.response.NutritionResolutionDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Collections;
import java.util.List;
import java.util.Map;

@Component
@Slf4j
public class RestClientNutritionServiceClient implements NutritionServiceClient {

    private static final ParameterizedTypeReference<List<FoodItemDTO>> FOOD_LIST_TYPE =
            new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<Map<String, Long>> COUNTS_MAP_TYPE =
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
    public FoodItemDTO getFoodByCode(String foodCode) {
        return circuitBreakerFactory.create("nutrition-service").run(
                () -> restClient.get()
                        .uri("/api/v1/nutrition/internal/foods/{foodCode}", foodCode)
                        .retrieve()
                        .body(FoodItemDTO.class),
                ex -> {
                    log.warn("[MEAL RESTCLIENT] Fallback getFoodByCode('{}'): {}", foodCode, ex.getMessage());
                    return null;
                }
        );
    }

    @Override
    public List<FoodItemDTO> getFoodsByCodes(List<String> foodCodes) {
        return circuitBreakerFactory.create("nutrition-service").run(
                () -> {
                    List<FoodItemDTO> result = restClient.post()
                            .uri("/api/v1/nutrition/internal/foods/batch")
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(foodCodes)
                            .retrieve()
                            .body(FOOD_LIST_TYPE);
                    return result != null ? result : Collections.emptyList();
                },
                ex -> {
                    log.warn("[MEAL RESTCLIENT] Fallback getFoodsByCodes(size={}): {}",
                            foodCodes != null ? foodCodes.size() : 0, ex.getMessage());
                    return Collections.emptyList();
                }
        );
    }

    @Override
    public FoodItemDTO getFoodById(Long id) {
        return circuitBreakerFactory.create("nutrition-service").run(
                () -> restClient.get()
                        .uri("/api/v1/nutrition/internal/foods/id/{id}", id)
                        .retrieve()
                        .body(FoodItemDTO.class),
                ex -> {
                    log.warn("[MEAL RESTCLIENT] Fallback getFoodById({}): {}", id, ex.getMessage());
                    return null;
                }
        );
    }

    @Override
    public Map<String, Long> getNutritionCounts() {
        return circuitBreakerFactory.create("nutrition-service").run(
                () -> {
                    Map<String, Long> result = restClient.get()
                            .uri("/api/v1/nutrition/internal/stats/counts")
                            .retrieve()
                            .body(COUNTS_MAP_TYPE);
                    return result != null ? result : Collections.emptyMap();
                },
                ex -> {
                    log.warn("[MEAL RESTCLIENT] Fallback getNutritionCounts(): {}", ex.getMessage());
                    return Collections.emptyMap();
                }
        );
    }

    @Override
    public NutritionResolutionDTO resolveFood(
            String foodCode,
            Double volumeCm3,
            Double portionRatio,
            Double userWeightKg) {
        return circuitBreakerFactory.create("nutrition-service").run(
                () -> restClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/api/v1/nutrition/internal/resolve")
                                .queryParam("foodCode", foodCode)
                                .queryParam("volumeCm3", volumeCm3)
                                .queryParam("portionRatio", portionRatio)
                                .queryParam("userWeightKg", userWeightKg)
                                .build())
                        .retrieve()
                        .body(NutritionResolutionDTO.class),
                ex -> {
                    log.warn("[MEAL RESTCLIENT] Fallback resolveFood('{}'): {}", foodCode, ex.getMessage());
                    return null;
                }
        );
    }
}
