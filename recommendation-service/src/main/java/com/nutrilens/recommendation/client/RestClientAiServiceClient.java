package com.nutrilens.recommendation.client;

import com.nutrilens.recommendation.dto.RagRecommendationRequestDTO;
import com.nutrilens.recommendation.dto.RagRecommendationResponseDTO;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Optional;

@Component
@Slf4j
public class RestClientAiServiceClient implements AiServiceClient {

    private final RestClient aiRestClient;

    public RestClientAiServiceClient(@Qualifier("aiServiceRestClient") RestClient aiRestClient) {
        this.aiRestClient = aiRestClient;
    }

    @Override
    @CircuitBreaker(name = "aiService", fallbackMethod = "suggestNextMealFallback")
    public Optional<RagRecommendationResponseDTO> suggestNextMeal(RagRecommendationRequestDTO request) {
        RagRecommendationResponseDTO response = aiRestClient.post()
                .uri("/api/v1/recommendations/rag-suggest")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(RagRecommendationResponseDTO.class);

        if (response == null || response.getAiReasoningSummary() == null || response.getAiReasoningSummary().isBlank()) {
            log.warn("[RECOMMENDATION -> AI] RAG endpoint returned empty reasoning summary; falling back to local clinical rules");
            return Optional.empty();
        }
        return Optional.of(response);
    }

    @SuppressWarnings("unused")
    private Optional<RagRecommendationResponseDTO> suggestNextMealFallback(
            RagRecommendationRequestDTO request, Throwable cause) {
        log.warn("[RECOMMENDATION -> AI] RAG suggestion unavailable, falling back to local clinical rules: {}",
                cause != null ? cause.getMessage() : "unknown");
        return Optional.empty();
    }
}
