package com.nutrilens.recommendation.client;

import com.nutrilens.recommendation.dto.RagRecommendationRequestDTO;
import com.nutrilens.recommendation.dto.RagRecommendationResponseDTO;

import java.util.Optional;

public interface AiServiceClient {
    Optional<RagRecommendationResponseDTO> suggestNextMeal(RagRecommendationRequestDTO request);
}
