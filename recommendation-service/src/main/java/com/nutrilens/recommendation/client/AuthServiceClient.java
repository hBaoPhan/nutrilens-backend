package com.nutrilens.recommendation.client;

import com.nutrilens.common.dto.response.UserSummaryDTO;

public interface AuthServiceClient {

    UserSummaryDTO getUserSummary(String username);
}
