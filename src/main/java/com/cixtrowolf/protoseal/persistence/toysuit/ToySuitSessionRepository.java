package com.cixtrowolf.protoseal.persistence.toysuit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ToySuitSessionRepository extends JpaRepository<ToySuitSession, String> {
    Optional<ToySuitSession> findByGuildIdAndUserId(String guildId, String userId);
    void deleteByGuildIdAndUserId(String guildId, String userId);
    void deleteAllByGuildId(String guildId);
}
