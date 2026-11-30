package com.nutrilens.meal.client;

import com.nutrilens.common.dto.response.UserSummaryDTO;

public interface AuthServiceClient {

    UserSummaryDTO getUserSummary(String username);

    UserSummaryDTO getUserSummaryById(Long id);

    Long countActiveUsers();
}
