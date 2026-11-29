package com.nutrilens.auth.security;

import com.nutrilens.common.security.JwtUtils;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Date;

/**
 * Stores revoked JWT identifiers (JTI or SHA-256 fallback) in Redis until their natural expiration
 * so API Gateway immediately rejects logged-out or revoked tokens.
 */
@Service
@Slf4j
public class TokenBlacklistService {

    private final JwtTokenProvider jwtTokenProvider;
    private final StringRedisTemplate redisTemplate;

    public TokenBlacklistService(
            JwtTokenProvider jwtTokenProvider,
            @Autowired(required = false) StringRedisTemplate redisTemplate) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.redisTemplate = redisTemplate;
    }

    public void blacklistAccessToken(String rawAccessToken) {
        if (rawAccessToken == null || rawAccessToken.isBlank() || redisTemplate == null) {
            return;
        }
        String token = rawAccessToken.startsWith("Bearer ")
                ? rawAccessToken.substring(7).trim()
                : rawAccessToken.trim();
        if (token.isEmpty()) {
            return;
        }

        try {
            Claims claims = jwtTokenProvider.extractAllClaims(token);
            Date expiration = claims.getExpiration();
            long remainingMs = expiration != null ? (expiration.getTime() - System.currentTimeMillis()) : 0L;
            if (remainingMs <= 0L) {
                return;
            }
            String identifier = JwtUtils.resolveBlacklistIdentifier(claims, token);
            redisTemplate.opsForValue().set(
                    JwtUtils.REDIS_BLACKLIST_PREFIX + identifier,
                    "revoked",
                    Duration.ofMillis(remainingMs)
            );
            log.info("[AUTH SERVICE] Blacklisted JWT id={} for {} ms", identifier, remainingMs);
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("[AUTH SERVICE] Skipping blacklist for already invalid/expired token: {}", ex.getMessage());
        } catch (Exception ex) {
            log.warn("[AUTH SERVICE] Redis unavailable while blacklisting JWT: {}", ex.getMessage());
        }
    }
}
