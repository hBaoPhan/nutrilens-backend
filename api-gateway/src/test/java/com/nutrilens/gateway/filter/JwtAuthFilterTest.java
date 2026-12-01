package com.nutrilens.gateway.filter;

import com.nutrilens.common.security.JwtUtils;
import com.nutrilens.common.security.SecurityHeaderUtils;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Date;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JwtAuthFilterTest {

    private static final String TEST_SECRET = "test-jwt-secret-key-at-least-32-bytes-long-0123456789";
    private JwtAuthFilter filter;

    @BeforeEach
    void setUp() {
        filter = new JwtAuthFilter(TEST_SECRET);
    }

    private String createToken(String username, String role, Long userId, long ttlMs) {
        Date now = new Date();
        return Jwts.builder()
                .subject(username)
                .claims(Map.of("role", role, "userId", userId))
                .issuedAt(now)
                .expiration(new Date(now.getTime() + ttlMs))
                .signWith(JwtUtils.getSigningKey(TEST_SECRET))
                .compact();
    }

    @Test
    void publicGetTips_isAllowedAndStripsSpoofedHeaders() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/tips")
                .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_ADMIN")
                .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "spoofed_admin")
                .header(SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, "forged")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
        GatewayFilterChain chain = ex -> {
            forwarded.set(ex);
            return Mono.empty();
        };

        filter.filter(exchange, chain).block();

        assertNotNull(forwarded.get());
        HttpHeaders outHeaders = forwarded.get().getRequest().getHeaders();
        assertNull(outHeaders.getFirst(SecurityHeaderUtils.HEADER_USER_ROLE));
        assertNull(outHeaders.getFirst(SecurityHeaderUtils.HEADER_USER_USERNAME));
        assertNull(outHeaders.getFirst(SecurityHeaderUtils.HEADER_INTERNAL_TOKEN));
    }

    @Test
    void postTips_withoutToken_isRejectedWith401() {
        MockServerHttpRequest request = MockServerHttpRequest.post("/api/v1/tips").build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        filter.filter(exchange, ex -> Mono.empty()).block();

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }

    @Test
    void deleteTips_withRegularUserToken_isRejectedWith403() {
        String userToken = createToken("baophan", "ROLE_USER", 2L, 60_000L);
        MockServerHttpRequest request = MockServerHttpRequest.delete("/api/v1/tips/1")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        filter.filter(exchange, ex -> Mono.empty()).block();

        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
    }

    @Test
    void postTips_withNutritionistToken_isAllowed() {
        String nutriToken = createToken("dr_lan", "ROLE_NUTRITIONIST", 5L, 60_000L);
        MockServerHttpRequest request = MockServerHttpRequest.post("/api/v1/tips")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + nutriToken)
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
        filter.filter(exchange, ex -> {
            forwarded.set(ex);
            return Mono.empty();
        }).block();

        assertNotNull(forwarded.get());
        assertEquals("dr_lan", forwarded.get().getRequest().getHeaders().getFirst(SecurityHeaderUtils.HEADER_USER_USERNAME));
        assertEquals("ROLE_NUTRITIONIST", forwarded.get().getRequest().getHeaders().getFirst(SecurityHeaderUtils.HEADER_USER_ROLE));
        assertEquals("5", forwarded.get().getRequest().getHeaders().getFirst(SecurityHeaderUtils.HEADER_USER_ID));
    }

    @Test
    void internalEndpoint_evenWithAdminToken_isBlockedWith403() {
        String adminToken = createToken("admin", "ROLE_ADMIN", 1L, 60_000L);
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/auth/internal/users/admin")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        filter.filter(exchange, ex -> Mono.empty()).block();

        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
    }

    @Test
    void adminStats_withRegularUserToken_isBlockedWith403() {
        String userToken = createToken("baophan", "ROLE_USER", 2L, 60_000L);
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/admin/stats")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        filter.filter(exchange, ex -> Mono.empty()).block();

        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
    }

    @Test
    void adminAuthAuditEndpoints_allowOnlyAdminAndBlockNonAdminWith403() {
        String userToken = createToken("baophan", "ROLE_USER", 2L, 60_000L);
        MockServerHttpRequest userReq = MockServerHttpRequest.get("/api/v1/admin/auth/login-history")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                .build();
        MockServerWebExchange userExchange = MockServerWebExchange.from(userReq);
        filter.filter(userExchange, ex -> Mono.empty()).block();
        assertEquals(HttpStatus.FORBIDDEN, userExchange.getResponse().getStatusCode());

        String nutriToken = createToken("dr_lan", "ROLE_NUTRITIONIST", 5L, 60_000L);
        MockServerHttpRequest nutriReq = MockServerHttpRequest.get("/api/v1/admin/auth/sessions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + nutriToken)
                .build();
        MockServerWebExchange nutriExchange = MockServerWebExchange.from(nutriReq);
        filter.filter(nutriExchange, ex -> Mono.empty()).block();
        assertEquals(HttpStatus.FORBIDDEN, nutriExchange.getResponse().getStatusCode());

        String adminToken = createToken("admin", "ROLE_ADMIN", 1L, 60_000L);
        MockServerHttpRequest adminReq = MockServerHttpRequest.get("/api/v1/admin/auth/login-history")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .build();
        MockServerWebExchange adminExchange = MockServerWebExchange.from(adminReq);
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
        filter.filter(adminExchange, ex -> {
            forwarded.set(ex);
            return Mono.empty();
        }).block();

        assertNotNull(forwarded.get());
        assertEquals("ROLE_ADMIN", forwarded.get().getRequest().getHeaders().getFirst(SecurityHeaderUtils.HEADER_USER_ROLE));
    }

    @Test
    void spoofedAdminHeader_withValidUserJwt_isOverwrittenByRealJwtIdentity() {
        String userToken = createToken("baophan", "ROLE_USER", 2L, 60_000L);
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "admin")
                .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_ADMIN")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
        filter.filter(exchange, ex -> {
            forwarded.set(ex);
            return Mono.empty();
        }).block();

        assertNotNull(forwarded.get());
        HttpHeaders headers = forwarded.get().getRequest().getHeaders();
        assertEquals(1, headers.get(SecurityHeaderUtils.HEADER_USER_USERNAME).size());
        assertEquals("baophan", headers.getFirst(SecurityHeaderUtils.HEADER_USER_USERNAME));
        assertEquals(1, headers.get(SecurityHeaderUtils.HEADER_USER_ROLE).size());
        assertEquals("ROLE_USER", headers.getFirst(SecurityHeaderUtils.HEADER_USER_ROLE));
    }

    @Test
    void expiredToken_isRejectedWith401() {
        String expiredToken = createToken("baophan", "ROLE_USER", 2L, -5_000L);
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken)
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        filter.filter(exchange, ex -> Mono.empty()).block();

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }

    @Test
    void postAuthRefresh_isPubliclyAllowed() {
        MockServerHttpRequest request = MockServerHttpRequest.post("/api/v1/auth/refresh").build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
        filter.filter(exchange, ex -> {
            forwarded.set(ex);
            return Mono.empty();
        }).block();

        assertNotNull(forwarded.get());
    }

    @Test
    void blacklistedTokenInRedis_isRejectedWith401() {
        ReactiveStringRedisTemplate mockRedis = mock(ReactiveStringRedisTemplate.class);
        when(mockRedis.hasKey(anyString())).thenReturn(Mono.just(true));

        JwtAuthFilter redisAwareFilter = new JwtAuthFilter(TEST_SECRET, mockRedis);
        String validToken = createToken("baophan", "ROLE_USER", 2L, 60_000L);
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken)
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        redisAwareFilter.filter(exchange, ex -> Mono.empty()).block();

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }
}
