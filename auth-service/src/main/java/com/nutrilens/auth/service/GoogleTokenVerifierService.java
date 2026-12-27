package com.nutrilens.auth.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutrilens.common.exception.BadRequestException;
import com.nutrilens.common.exception.UnauthorizedException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Cryptographically verifies Google OAuth2 / OpenID Connect ID Tokens (RS256)
 * directly against Google's official JWKS certificates.
 * Validates: RS256 signature, exp, iss, aud in GOOGLE_CLIENT_IDS, sub, and email_verified=true.
 */
@Service
@Slf4j
public class GoogleTokenVerifierService {

    private static final Set<String> VALID_ISSUERS = Set.of(
            "https://accounts.google.com",
            "accounts.google.com"
    );
    private static final long JWKS_CACHE_TTL_MS = 3_600_000L; // 1 hour
    private static final long JWKS_MIN_REFRESH_INTERVAL_MS = 30_000L;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final Set<String> allowedClientIds;
    private final String jwksUrl;

    private final Map<String, RSAPublicKey> jwksCache = new ConcurrentHashMap<>();
    private volatile long lastJwksFetchMs = 0L;

    public GoogleTokenVerifierService(
            ObjectMapper objectMapper,
            @Value("${nutrilens.google.client-ids:}") String clientIdsCsv,
            @Value("${nutrilens.google.jwks-url:https://www.googleapis.com/oauth2/v3/certs}") String jwksUrl) {
        this.restClient = RestClient.builder().build();
        this.objectMapper = objectMapper;
        this.allowedClientIds = Arrays.stream((clientIdsCsv != null ? clientIdsCsv : "").split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
        this.jwksUrl = (jwksUrl != null && !jwksUrl.isBlank())
                ? jwksUrl.trim()
                : "https://www.googleapis.com/oauth2/v3/certs";
    }

    public VerifiedGoogleUser verifyIdToken(String idToken) {
        if (allowedClientIds.isEmpty()) {
            log.error("[GOOGLE AUTH] GOOGLE_CLIENT_IDS is not configured on auth-service");
            throw new BadRequestException("Đăng nhập Google chưa được cấu hình trên máy chủ (thiếu GOOGLE_CLIENT_IDS)");
        }
        if (idToken == null || idToken.isBlank()) {
            throw new UnauthorizedException("Google ID token không hợp lệ");
        }

        String trimmed = idToken.trim();
        String kid = extractKeyIdAndAssertRs256(trimmed);
        RSAPublicKey publicKey = resolveGooglePublicKey(kid);
        if (publicKey == null) {
            throw new UnauthorizedException("Không thể xác thực chữ ký Google ID token");
        }

        Claims claims;
        try {
            claims = Jwts.parser()
                    .verifyWith(publicKey)
                    .build()
                    .parseSignedClaims(trimmed)
                    .getPayload();
        } catch (JwtException | IllegalArgumentException ex) {
            log.warn("[GOOGLE AUTH] Rejected invalid/expired Google ID token: {}", ex.getMessage());
            throw new UnauthorizedException("Google ID token đã hết hạn hoặc không hợp lệ");
        }

        String issuer = claims.getIssuer();
        if (issuer == null || !VALID_ISSUERS.contains(issuer)) {
            throw new UnauthorizedException("Google ID token có nguồn phát hành (iss) không hợp lệ");
        }

        Set<String> audiences = claims.getAudience();
        boolean audMatched = audiences != null && audiences.stream().anyMatch(allowedClientIds::contains);
        if (!audMatched) {
            log.warn("[GOOGLE AUTH] Audience mismatch for Google ID token");
            throw new UnauthorizedException("Google ID token không thuộc ứng dụng AR-NutriLens");
        }

        String sub = claims.getSubject();
        String email = claims.get("email", String.class);
        Object emailVerifiedObj = claims.get("email_verified");
        boolean emailVerified = Boolean.TRUE.equals(emailVerifiedObj)
                || "true".equalsIgnoreCase(String.valueOf(emailVerifiedObj));
        String fullName = claims.get("name", String.class);
        String picture = claims.get("picture", String.class);

        if (sub == null || sub.isBlank() || email == null || email.isBlank()) {
            throw new UnauthorizedException("Google ID token thiếu thông tin định danh tài khoản");
        }
        if (!emailVerified) {
            throw new UnauthorizedException("Email Google chưa được xác thực");
        }

        String resolvedName = (fullName != null && !fullName.isBlank())
                ? fullName.trim()
                : email.split("@", 2)[0];

        return new VerifiedGoogleUser(sub.trim(), email.trim().toLowerCase(), resolvedName, picture);
    }

    private String extractKeyIdAndAssertRs256(String jwt) {
        String[] parts = jwt.split("\\.");
        if (parts.length != 3) {
            throw new UnauthorizedException("Định dạng Google ID token không hợp lệ");
        }
        try {
            byte[] headerBytes = Base64.getUrlDecoder().decode(parts[0]);
            JsonNode header = objectMapper.readTree(new String(headerBytes, StandardCharsets.UTF_8));
            String alg = header.path("alg").asText("");
            String kid = header.path("kid").asText("");
            if (!"RS256".equalsIgnoreCase(alg) || kid.isBlank()) {
                throw new UnauthorizedException("Thuật toán hoặc khóa Google ID token không được hỗ trợ");
            }
            return kid;
        } catch (UnauthorizedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new UnauthorizedException("Không thể đọc header của Google ID token");
        }
    }

    private RSAPublicKey resolveGooglePublicKey(String kid) {
        long now = System.currentTimeMillis();
        RSAPublicKey cached = jwksCache.get(kid);
        if (cached != null && (now - lastJwksFetchMs) < JWKS_CACHE_TTL_MS) {
            return cached;
        }
        if (cached == null || (now - lastJwksFetchMs) >= JWKS_MIN_REFRESH_INTERVAL_MS) {
            refreshJwks();
        }
        return jwksCache.get(kid);
    }

    private synchronized void refreshJwks() {
        long now = System.currentTimeMillis();
        if (!jwksCache.isEmpty() && (now - lastJwksFetchMs) < JWKS_MIN_REFRESH_INTERVAL_MS) {
            return;
        }
        try {
            String rawJson = restClient.get()
                    .uri(jwksUrl)
                    .retrieve()
                    .body(String.class);
            if (rawJson == null || rawJson.isBlank()) {
                return;
            }
            JsonNode root = objectMapper.readTree(rawJson);
            JsonNode keys = root.path("keys");
            if (!keys.isArray()) {
                return;
            }

            Map<String, RSAPublicKey> loaded = new ConcurrentHashMap<>();
            KeyFactory rsaFactory = KeyFactory.getInstance("RSA");
            for (JsonNode k : keys) {
                if (!"RSA".equalsIgnoreCase(k.path("kty").asText())) continue;
                String kid = k.path("kid").asText("");
                String nB64 = k.path("n").asText("");
                String eB64 = k.path("e").asText("");
                if (kid.isBlank() || nB64.isBlank() || eB64.isBlank()) continue;

                BigInteger modulus = new BigInteger(1, Base64.getUrlDecoder().decode(nB64));
                BigInteger exponent = new BigInteger(1, Base64.getUrlDecoder().decode(eB64));
                RSAPublicKey pub = (RSAPublicKey) rsaFactory.generatePublic(new RSAPublicKeySpec(modulus, exponent));
                loaded.put(kid, pub);
            }
            if (!loaded.isEmpty()) {
                jwksCache.clear();
                jwksCache.putAll(loaded);
                lastJwksFetchMs = System.currentTimeMillis();
                log.debug("[GOOGLE AUTH] Loaded {} RSA public keys from Google JWKS", loaded.size());
            }
        } catch (Exception ex) {
            log.error("[GOOGLE AUTH] Failed to fetch Google JWKS certificates: {}", ex.getMessage());
        }
    }

    /** Package-private helper for deterministic unit testing with generated RSA keys. */
    void putCachedKeyForTest(String kid, RSAPublicKey key) {
        jwksCache.put(kid, key);
        lastJwksFetchMs = System.currentTimeMillis();
    }

    public record VerifiedGoogleUser(String sub, String email, String fullName, String pictureUrl) {}
}
