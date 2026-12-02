package com.nutrilens.auth.scheduler;

import com.nutrilens.auth.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Periodically purges expired refresh tokens from MySQL using idx_refresh_tokens_expires_at.
 * Keeps a configurable post-expiry grace window (default 7 days) so replay detection stays active
 * throughout every token's natural lifetime while preventing unbounded table growth.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RefreshTokenCleanupJob {

    private final RefreshTokenRepository refreshTokenRepository;

    @Value("${nutrilens.auth.refresh-cleanup.grace-days:7}")
    private int graceDays = 7;

    @Scheduled(cron = "${nutrilens.auth.refresh-cleanup.cron:0 0 3 * * *}", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public int purgeExpiredRefreshTokens() {
        int safeGraceDays = Math.max(0, graceDays);
        LocalDateTime cutoff = LocalDateTime.now().minusDays(safeGraceDays);
        int deleted = refreshTokenRepository.deleteExpiredBefore(cutoff);
        if (deleted > 0) {
            log.info("[AUTH CLEANUP] Purged {} expired refresh token(s) with expiresAt < {}", deleted, cutoff);
        } else {
            log.debug("[AUTH CLEANUP] No expired refresh tokens to purge (cutoff={})", cutoff);
        }
        return deleted;
    }
}
