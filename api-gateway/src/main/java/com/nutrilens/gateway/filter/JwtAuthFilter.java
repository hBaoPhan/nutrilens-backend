package com.nutrilens.gateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.nutrilens.common.dto.response.ErrorResponseDTO;
import com.nutrilens.common.security.JwtUtils;
import com.nutrilens.common.security.SecurityHeaderUtils;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class JwtAuthFilter implements GlobalFilter, Ordered {

    private final String jwtSecret;
    private final ObjectMapper objectMapper;
    private final ReactiveStringRedisTemplate redisTemplate;

    public JwtAuthFilter(String jwtSecret) {
        this(jwtSecret, null);
    }

    @Autowired
    public JwtAuthFilter(
            @Value("${jwt.secret}") String jwtSecret,
            @Autowired(required = false) ReactiveStringRedisTemplate redisTemplate) {
        if (jwtSecret == null || jwtSecret.isBlank() || jwtSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET environment variable must be configured with at least 32 bytes");
        }
        this.jwtSecret = jwtSecret;
        this.redisTemplate = redisTemplate;
        this.objectMapper = new ObjectMapper();
        this.objectMapper.registerModule(new JavaTimeModule());
    }

    private static final List<String> PUBLIC_GET_EXACT_OR_PREFIX = List.of(
            "/api/v1/nutrition/foods",
            "/api/v1/tips",
            "/swagger-ui",
            "/swagger-ui.html",
            "/v3/api-docs",
            "/webjars",
            "/actuator/health",
            "/actuator/info"
    );

    private static final List<String> PUBLIC_POST_PATHS = List.of(
            "/api/v1/auth/login",
            "/api/v1/auth/register",
            "/api/v1/auth/google",
            "/api/v1/auth/refresh",
            "/api/v1/nutrition/volumetric-analyze",
            "/api/v1/nutrition/multi-volumetric-analyze",
            "/api/v1/vision/segment"
    );

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();
        HttpMethod method = request.getMethod();

        // 0. Always strip any client-supplied internal/identity headers to prevent spoofing
        ServerHttpRequest sanitizedRequest = stripSpoofedHeaders(request);

        // Allow CORS preflight requests
        if (HttpMethod.OPTIONS.equals(method)) {
            return chain.filter(exchange.mutate().request(sanitizedRequest).build());
        }

        // 1. Block all internal microservice endpoints from external Gateway access
        if (isInternalPath(path)) {
            return onError(exchange, "Forbidden: Internal endpoints are not externally accessible", HttpStatus.FORBIDDEN);
        }

        String authHeader = sanitizedRequest.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);

        // 2. Method-aware public endpoint check (optional JWT relay if token is provided)
        if (isPublicEndpoint(method, path)) {
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                String token = authHeader.substring(7);
                try {
                    Claims claims = JwtUtils.extractAllClaims(token, jwtSecret);
                    ServerHttpRequest mutatedRequest = attachIdentityHeaders(sanitizedRequest, claims);
                    return chain.filter(exchange.mutate().request(mutatedRequest).build());
                } catch (JwtException | IllegalArgumentException ignored) {
                    // Non-blocking for strictly public endpoints; spoofed headers are already stripped
                }
            }
            return chain.filter(exchange.mutate().request(sanitizedRequest).build());
        }

        // 3. Strict Authentication: Protected endpoints MUST provide a valid Bearer JWT
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return onError(exchange, "Unauthorized: Missing or invalid Authorization header", HttpStatus.UNAUTHORIZED);
        }

        String token = authHeader.substring(7);

        // 4. Single-pass cryptographic signature & expiry validation + RBAC Enforcement
        try {
            Claims claims = JwtUtils.extractAllClaims(token, jwtSecret);
            String role = claims.get("role", String.class);

            if (isAdminOnlyPath(path) && !SecurityHeaderUtils.isAdmin(role)) {
                return onError(exchange, "Forbidden: Administrative privileges required", HttpStatus.FORBIDDEN);
            }

            if (isTipsMutation(method, path) && !SecurityHeaderUtils.hasAnyRole(
                    role, SecurityHeaderUtils.ROLE_ADMIN, SecurityHeaderUtils.ROLE_NUTRITIONIST)) {
                return onError(exchange, "Forbidden: Nutritionist or Administrative privileges required", HttpStatus.FORBIDDEN);
            }

            if (isNutritionistPath(path) && !SecurityHeaderUtils.hasAnyRole(
                    role, SecurityHeaderUtils.ROLE_ADMIN, SecurityHeaderUtils.ROLE_NUTRITIONIST)) {
                return onError(exchange, "Forbidden: Nutritionist or Administrative privileges required", HttpStatus.FORBIDDEN);
            }

            ServerHttpRequest mutatedRequest = attachIdentityHeaders(sanitizedRequest, claims);
            if (redisTemplate != null) {
                String blacklistKey = JwtUtils.REDIS_BLACKLIST_PREFIX
                        + JwtUtils.resolveBlacklistIdentifier(claims, token);
                return redisTemplate.hasKey(blacklistKey)
                        .timeout(Duration.ofMillis(800))
                        .onErrorReturn(false)
                        .flatMap(revoked -> {
                            if (Boolean.TRUE.equals(revoked)) {
                                return onError(exchange, "Unauthorized: Token has been revoked", HttpStatus.UNAUTHORIZED);
                            }
                            return chain.filter(exchange.mutate().request(mutatedRequest).build());
                        });
            }
            return chain.filter(exchange.mutate().request(mutatedRequest).build());
        } catch (JwtException | IllegalArgumentException e) {
            return onError(exchange, "Unauthorized: Token is expired or signature is invalid", HttpStatus.UNAUTHORIZED);
        }
    }

    private ServerHttpRequest stripSpoofedHeaders(ServerHttpRequest request) {
        return request.mutate()
                .headers(headers -> {
                    headers.remove(SecurityHeaderUtils.HEADER_USER_USERNAME);
                    headers.remove(SecurityHeaderUtils.HEADER_USER_ROLE);
                    headers.remove(SecurityHeaderUtils.HEADER_USER_ID);
                    headers.remove(SecurityHeaderUtils.HEADER_INTERNAL_TOKEN);
                })
                .build();
    }

    private ServerHttpRequest attachIdentityHeaders(ServerHttpRequest sanitizedRequest, Claims claims) {
        String username = claims.getSubject();
        String role = claims.get("role", String.class);
        Object userIdClaim = claims.get("userId");
        String userId = userIdClaim != null ? String.valueOf(userIdClaim) : "";

        return sanitizedRequest.mutate()
                .headers(headers -> {
                    headers.set(SecurityHeaderUtils.HEADER_USER_USERNAME, username != null ? username : "");
                    headers.set(SecurityHeaderUtils.HEADER_USER_ROLE, role != null ? role : "");
                    headers.set(SecurityHeaderUtils.HEADER_USER_ID, userId);
                })
                .build();
    }

    private boolean isInternalPath(String path) {
        return path != null && (path.contains("/internal/") || path.endsWith("/internal"));
    }

    private boolean isPublicEndpoint(HttpMethod method, String path) {
        if (method == null || path == null) {
            return false;
        }
        if (HttpMethod.GET.equals(method)) {
            return PUBLIC_GET_EXACT_OR_PREFIX.stream().anyMatch(prefix ->
                    path.equals(prefix) || path.startsWith(prefix + "/"));
        }
        if (HttpMethod.POST.equals(method)) {
            return PUBLIC_POST_PATHS.stream().anyMatch(prefix ->
                    prefix.endsWith("/") ? path.startsWith(prefix) : (path.equals(prefix) || path.startsWith(prefix + "/")));
        }
        return false;
    }

    private boolean isAdminOnlyPath(String path) {
        return path.startsWith("/api/v1/admin/");
    }

    private boolean isTipsMutation(HttpMethod method, String path) {
        if (method == null || HttpMethod.GET.equals(method) || HttpMethod.HEAD.equals(method) || HttpMethod.OPTIONS.equals(method)) {
            return false;
        }
        return path.equals("/api/v1/tips") || path.startsWith("/api/v1/tips/");
    }

    private boolean isNutritionistPath(String path) {
        return path.startsWith("/api/v1/nutritionist/");
    }

    private Mono<Void> onError(ServerWebExchange exchange, String message, HttpStatus httpStatus) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(httpStatus);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        ErrorResponseDTO errorBody = ErrorResponseDTO.builder()
                .timestamp(LocalDateTime.now())
                .status(httpStatus.value())
                .error(httpStatus.getReasonPhrase())
                .message(message)
                .path(exchange.getRequest().getURI().getPath())
                .build();

        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(errorBody);
        } catch (JsonProcessingException e) {
            bytes = ("{\"status\":" + httpStatus.value() + ",\"error\":\"" + httpStatus.getReasonPhrase()
                    + "\",\"message\":\"" + message + "\"}").getBytes(StandardCharsets.UTF_8);
        }
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
