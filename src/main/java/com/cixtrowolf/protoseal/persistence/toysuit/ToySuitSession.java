package com.cixtrowolf.protoseal.persistence.toysuit;

import com.cixtrowolf.protoseal.model.restraint.GagIntensity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;

@Entity
@Table(name = "toy_suit_sessions")
public class ToySuitSession {
    @Id
    @Column(length = 65)
    private String id;
    @Column(name = "guild_id", nullable = false, length = 32)
    private String guildId;
    @Column(name = "user_id", nullable = false, length = 32)
    private String userId;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private ToySuitService.Rank rank;
    @Lob
    @Column(nullable = false)
    private String snapshot;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "gag_intensity", nullable = false, length = 16)
    private GagIntensity gagIntensity;
    @Column(name = "expires_at")
    private Instant expiresAt;
    @Column(name = "channel_id", length = 32)
    private String channelId;

    protected ToySuitSession() {}

    public ToySuitSession(String guildId, String userId, ToySuitService.Rank rank,
                          String snapshot, GagIntensity gagIntensity, Instant expiresAt, String channelId) {
        this.id = guildId + ":" + userId;
        this.guildId = guildId;
        this.userId = userId;
        this.rank = rank;
        this.snapshot = snapshot;
        this.gagIntensity = gagIntensity;
        this.expiresAt = expiresAt;
        this.channelId = channelId;
    }

    public ToySuitService.Rank getRank() { return rank; }
    public String getSnapshot() { return snapshot; }
    public GagIntensity getGagIntensity() { return gagIntensity; }
    public Instant getExpiresAt() { return expiresAt; }
    public String getChannelId() { return channelId; }
}
