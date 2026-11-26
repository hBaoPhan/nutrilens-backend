package com.nutrilens.gateway.config;

import com.nutrilens.common.security.SecurityHeaderUtils;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;

@Configuration
public class RateLimitConfig {

    @Bean
    public KeyResolver clientIdentityKeyResolver() {
        return exchange -> {
            String username = exchange.getRequest().getHeaders().getFirst(SecurityHeaderUtils.HEADER_USER_USERNAME);
            if (username != null && !username.isBlank()) {
                return Mono.just("user:" + username.trim().toLowerCase());
            }
            InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
            String ip = (remote != null && remote.getAddress() != null)
                    ? remote.getAddress().getHostAddress()
                    : "unknown";
            return Mono.just("ip:" + ip);
        };
    }
}
