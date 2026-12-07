package com.cixtrowolf.protoseal.persistence.toysuit;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RestraintGuardRepository extends JpaRepository<RestraintGuard, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from RestraintGuard g where g.id = :id")
    Optional<RestraintGuard> lockById(@Param("id") String id);

    @Modifying
    @Query("delete from RestraintGuard g where g.id like concat(:guildId, ':%')")
    void deleteByGuild(@Param("guildId") String guildId);
}
