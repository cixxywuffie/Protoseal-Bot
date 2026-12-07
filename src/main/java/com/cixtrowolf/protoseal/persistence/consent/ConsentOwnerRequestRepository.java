package com.cixtrowolf.protoseal.persistence.consent;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ConsentOwnerRequestRepository extends JpaRepository<ConsentOwnerRequest, Long> {
    interface Requester {
        String getGuildId();
        String getRequesterUserId();
    }

    @Query("select r.guildId as guildId, r.requesterUserId as requesterUserId from ConsentOwnerRequest r where r.token = :token")
    Optional<Requester> findRequester(@Param("token") String token);

    Optional<ConsentOwnerRequest> findByToken(String token);

    Optional<ConsentOwnerRequest> findByGuildIdAndRequesterUserId(String guildId, String requesterUserId);

    void deleteByGuildIdAndRequesterUserId(String guildId, String requesterUserId);

    void deleteByGuildIdAndOwnerUserId(String guildId, String ownerUserId);

    void deleteAllByGuildId(String guildId);
}
