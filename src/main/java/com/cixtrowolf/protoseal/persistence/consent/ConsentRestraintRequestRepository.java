package com.cixtrowolf.protoseal.persistence.consent;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ConsentRestraintRequestRepository extends JpaRepository<ConsentRestraintRequest, Long> {
    interface Target {
        String getGuildId();
        String getTargetUserId();
    }

    @Query("select r.guildId as guildId, r.targetUserId as targetUserId from ConsentRestraintRequest r where r.token = :token")
    Optional<Target> findTarget(@Param("token") String token);
    Optional<ConsentRestraintRequest> findByToken(String token);
    void deleteByGuildIdAndTargetUserId(String guildId, String targetUserId);
    void deleteByGuildIdAndActorUserId(String guildId, String actorUserId);
    void deleteAllByGuildId(String guildId);
}
