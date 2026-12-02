package com.nutrilens.auth.scheduler;

import com.nutrilens.auth.repository.RefreshTokenRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenCleanupJobTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Test
    void purgeExpiredRefreshTokens_deletesTokensOlderThanGraceWindow() {
        RefreshTokenCleanupJob job = new RefreshTokenCleanupJob(refreshTokenRepository);
        ReflectionTestUtils.setField(job, "graceDays", 7);
        when(refreshTokenRepository.deleteExpiredBefore(any(LocalDateTime.class))).thenReturn(14);

        LocalDateTime before = LocalDateTime.now().minusDays(7).minusSeconds(2);
        int deleted = job.purgeExpiredRefreshTokens();
        LocalDateTime after = LocalDateTime.now().minusDays(7).plusSeconds(2);

        assertEquals(14, deleted);
        ArgumentCaptor<LocalDateTime> cutoffCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(refreshTokenRepository).deleteExpiredBefore(cutoffCaptor.capture());
        LocalDateTime cutoff = cutoffCaptor.getValue();
        assertTrue(cutoff.isAfter(before) && cutoff.isBefore(after));
    }

    @Test
    void purgeExpiredRefreshTokens_clampsNegativeGraceDaysToZero() {
        RefreshTokenCleanupJob job = new RefreshTokenCleanupJob(refreshTokenRepository);
        ReflectionTestUtils.setField(job, "graceDays", -5);
        when(refreshTokenRepository.deleteExpiredBefore(any(LocalDateTime.class))).thenReturn(0);

        LocalDateTime nowBefore = LocalDateTime.now();
        int deleted = job.purgeExpiredRefreshTokens();
        LocalDateTime nowAfter = LocalDateTime.now().plusSeconds(2);

        assertEquals(0, deleted);
        ArgumentCaptor<LocalDateTime> cutoffCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(refreshTokenRepository).deleteExpiredBefore(cutoffCaptor.capture());
        LocalDateTime cutoff = cutoffCaptor.getValue();
        assertFalse(cutoff.isAfter(nowAfter));
        assertFalse(cutoff.isBefore(nowBefore.minusSeconds(2)));
    }
}
