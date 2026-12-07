package com.cixtrowolf.protoseal.persistence.toysuit;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.Optional;

public interface ToySuitRequestRepository extends JpaRepository<ToySuitRequest, String> {
    interface Target {
        String getGuildId();
        String getTargetId();
    }

    @Query("select r.guildId as guildId, r.targetId as targetId from ToySuitRequest r where r.token = :token")
    Optional<Target> findTarget(@Param("token") String token);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ToySuitRequest r where r.token = :token")
    Optional<ToySuitRequest> findLocked(@Param("token") String token);
    void deleteByGuildIdAndTargetId(String guildId, String targetId);
    void deleteByGuildIdAndActorId(String guildId, String actorId);
    void deleteAllByGuildId(String guildId);
}
