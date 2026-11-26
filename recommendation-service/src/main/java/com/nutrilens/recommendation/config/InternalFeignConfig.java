package com.nutrilens.recommendation.config;

import com.nutrilens.common.security.SecurityHeaderUtils;
import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class InternalFeignConfig {

    @Value("${security.internal-token}")
    private String internalServiceToken;

    @Bean
    public RequestInterceptor internalTokenRequestInterceptor() {
        return requestTemplate -> requestTemplate.header(
                SecurityHeaderUtils.HEADER_INTERNAL_TOKEN,
                internalServiceToken
        );
    }
}
