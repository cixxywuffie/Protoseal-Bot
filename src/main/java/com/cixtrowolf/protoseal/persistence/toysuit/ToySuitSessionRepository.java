package com.cixtrowolf.protoseal.persistence.toysuit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.List;
import java.time.Instant;

public interface ToySuitSessionRepository extends JpaRepository<ToySuitSession, String> {
    interface ExpiredTarget {
        String getGuildId();
        String getUserId();
        String getChannelId();
    }

    List<ExpiredTarget> findByExpiresAtLessThanEqual(Instant now);
    Optional<ToySuitSession> findByGuildIdAndUserId(String guildId, String userId);
    void deleteByGuildIdAndUserId(String guildId, String userId);
    void deleteAllByGuildId(String guildId);
}
