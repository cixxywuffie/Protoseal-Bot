package com.cixtrowolf.protoseal.persistence.toysuit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

@Entity
@Table(name = "toy_suit_requests")
public class ToySuitRequest {
    @Id
    @Column(length = 36)
    private String token;
    @Column(name = "guild_id", nullable = false, length = 32)
    private String guildId;
    @Column(name = "target_id", nullable = false, length = 32)
    private String targetId;
    @Column(name = "actor_id", nullable = false, length = 32)
    private String actorId;
    @Column(name = "confirming_id", nullable = false, length = 32)
    private String confirmingId;
    @Column(name = "channel_id", nullable = false, length = 32)
    private String channelId;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private ToySuitService.Action action;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16)
    private ToySuitService.Rank rank;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "duration_minutes")
    private Long durationMinutes;

    protected ToySuitRequest() {}

    public ToySuitRequest(String token, String guildId, String targetId, String actorId, String confirmingId,
                          String channelId, ToySuitService.Action action, ToySuitService.Rank rank, Instant expiresAt) {
        this(token, guildId, targetId, actorId, confirmingId, channelId, action, rank, expiresAt, null);
    }

    public ToySuitRequest(String token, String guildId, String targetId, String actorId, String confirmingId,
                          String channelId, ToySuitService.Action action, ToySuitService.Rank rank,
                          Instant expiresAt, Long durationMinutes) {
        this.token = token;
        this.guildId = guildId;
        this.targetId = targetId;
        this.actorId = actorId;
        this.confirmingId = confirmingId;
        this.channelId = channelId;
        this.action = action;
        this.rank = rank;
        this.expiresAt = expiresAt;
        this.durationMinutes = durationMinutes;
    }

    public String getGuildId() { return guildId; }
    public String getTargetId() { return targetId; }
    public String getActorId() { return actorId; }
    public String getChannelId() { return channelId; }
    public String getConfirmingId() { return confirmingId; }
    public ToySuitService.Action getAction() { return action; }
    public ToySuitService.Rank getRank() { return rank; }
    public Instant getExpiresAt() { return expiresAt; }
    public Long getDurationMinutes() { return durationMinutes; }
}
