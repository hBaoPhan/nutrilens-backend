package com.nutrilens.recommendation.config;

import com.nutrilens.common.security.SecurityHeaderUtils;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.web.client.RestClientBuilderConfigurer;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Configures a LoadBalanced, Micrometer-instrumented RestClient.Builder that automatically
 * attaches X-Internal-Token and propagates X-Correlation-ID on all internal service calls.
 */
@Configuration
public class InternalRestClientConfig {

    @Bean
    @LoadBalanced
    public RestClient.Builder loadBalancedRestClientBuilder(
            RestClientBuilderConfigurer configurer,
            @Value("${security.internal-token}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(5));

        return configurer.configure(RestClient.builder())
                .requestFactory(factory)
                .requestInterceptor((request, body, execution) -> {
                    request.getHeaders().set(SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, internalServiceToken);
                    String correlationId = MDC.get(SecurityHeaderUtils.MDC_CORRELATION_ID);
                    if (correlationId != null && !correlationId.isBlank()) {
                        request.getHeaders().set(SecurityHeaderUtils.HEADER_CORRELATION_ID, correlationId);
                    }
                    return execution.execute(request, body);
                });
    }

    /**
     * Direct (non-Eureka) RestClient for Python FastAPI ai-service RAG recommendations.
     */
    @Bean("aiServiceRestClient")
    public RestClient aiServiceRestClient(
            RestClientBuilderConfigurer configurer,
            @Value("${nutrilens.ai.service-url:http://localhost:8000}") String aiServiceUrl,
            @Value("${security.internal-token}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(12));

        return configurer.configure(RestClient.builder())
                .baseUrl(aiServiceUrl)
                .requestFactory(factory)
                .requestInterceptor((request, body, execution) -> {
                    request.getHeaders().set(SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, internalServiceToken);
                    String correlationId = MDC.get(SecurityHeaderUtils.MDC_CORRELATION_ID);
                    if (correlationId != null && !correlationId.isBlank()) {
                        request.getHeaders().set(SecurityHeaderUtils.HEADER_CORRELATION_ID, correlationId);
                    }
                    return execution.execute(request, body);
                })
                .build();
    }
}
