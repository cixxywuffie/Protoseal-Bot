package com.cixtrowolf.protoseal.persistence.restraint;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import com.cixtrowolf.protoseal.model.restraint.RestraintZone;

import java.util.List;
import java.util.Optional;

public interface RestraintStateRepository extends JpaRepository<RestraintState, Long> {

    Optional<RestraintState> findByGuildIdAndUserIdAndZone(String guildId, String userId, RestraintZone zone);

    List<RestraintState> findByGuildIdAndUserId(String guildId, String userId);

    List<RestraintState> findByGuildIdAndUserIdAndLevelGreaterThanOrderByZoneAsc(
            String guildId, String userId, int level);

    void deleteByGuildIdAndUserId(String guildId, String userId);

    void deleteAllByGuildId(String guildId);

    List<RestraintState> findByGuildIdAndLockedByUserId(String guildId, String lockedByUserId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("UPDATE RestraintState state SET state.name = :newName "
            + "WHERE state.zone = :zone AND state.level = :level AND state.name = :oldName")
    int renameLevelName(@Param("zone") RestraintZone zone, @Param("level") int level,
                        @Param("oldName") String oldName, @Param("newName") String newName);
}
