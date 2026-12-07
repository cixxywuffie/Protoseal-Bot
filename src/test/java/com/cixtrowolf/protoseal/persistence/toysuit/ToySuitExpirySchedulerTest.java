package com.cixtrowolf.protoseal.persistence.toysuit;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ToySuitExpirySchedulerTest {
    @Test
    void processesExpiredSessionsIndependentlyAndRetriesFailuresOnNextRun() {
        var sessions = mock(ToySuitSessionRepository.class);
        var service = mock(ToySuitService.class);
        var first = mock(ToySuitSessionRepository.ExpiredTarget.class);
        var second = mock(ToySuitSessionRepository.ExpiredTarget.class);
        when(first.getGuildId()).thenReturn("guild");
        when(first.getUserId()).thenReturn("first");
        when(second.getGuildId()).thenReturn("guild");
        when(second.getUserId()).thenReturn("second");
        when(sessions.findByExpiresAtLessThanEqual(any(Instant.class))).thenReturn(List.of(first, second));
        when(service.expire("guild", "first")).thenThrow(new IllegalStateException("database failure"))
                .thenReturn(true);
        var scheduler = new ToySuitExpiryScheduler(sessions, service);
        scheduler.expireSessions();
        scheduler.expireSessions();
        verify(service, times(2)).expire("guild", "first");
        verify(service, times(2)).expire("guild", "second");
    }
}
