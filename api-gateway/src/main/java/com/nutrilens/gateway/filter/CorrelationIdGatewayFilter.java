package com.nutrilens.gateway.filter;

import com.nutrilens.common.security.SecurityHeaderUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * Ensures every request entering the API Gateway carries a bounded X-Correlation-ID header
 * forwarded to downstream services and echoed back in the HTTP response for end-to-end tracing.
 */
@Component
@Slf4j
public class CorrelationIdGatewayFilter implements GlobalFilter, Ordered {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String incoming = exchange.getRequest().getHeaders().getFirst(SecurityHeaderUtils.HEADER_CORRELATION_ID);
        String correlationId = (incoming != null && !incoming.isBlank())
                ? incoming.trim().substring(0, Math.min(incoming.trim().length(), 64))
                : UUID.randomUUID().toString().replace("-", "").substring(0, 16);

        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                .header(SecurityHeaderUtils.HEADER_CORRELATION_ID, correlationId)
                .build();

        exchange.getResponse().getHeaders().set(SecurityHeaderUtils.HEADER_CORRELATION_ID, correlationId);
        long startNanos = System.nanoTime();

        return chain.filter(exchange.mutate().request(mutatedRequest).build())
                .doFinally(signalType -> {
                    long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
                    if (log.isDebugEnabled() || elapsedMs > 2000) {
                        log.info("[GATEWAY] [cid={}] {} {} -> {} ({} ms)",
                                correlationId,
                                exchange.getRequest().getMethod(),
                                exchange.getRequest().getURI().getPath(),
                                exchange.getResponse().getStatusCode(),
                                elapsedMs);
                    }
                });
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
