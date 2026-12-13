package com.cixtrowolf.protoseal.persistence.toysuit;

import com.cixtrowolf.protoseal.listeners.ToySuitButtonListener;
import discord4j.common.util.Snowflake;
import discord4j.core.GatewayDiscordClient;
import discord4j.core.object.entity.channel.MessageChannel;
import discord4j.core.spec.MessageCreateSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.time.Instant;

@Component
@EnableScheduling
public class ToySuitExpiryScheduler {
    private static final Logger LOGGER = LoggerFactory.getLogger(ToySuitExpiryScheduler.class);
    private final ToySuitSessionRepository sessions;
    private final ToySuitService service;
    private final GatewayDiscordClient client;

    public ToySuitExpiryScheduler(ToySuitSessionRepository sessions, ToySuitService service,
                                  GatewayDiscordClient client) {
        this.sessions = sessions;
        this.service = service;
        this.client = client;
    }

    @Scheduled(fixedDelay = 5000)
    public void expireSessions() {
        for (var target : sessions.findByExpiresAtLessThanEqual(Instant.now())) {
            try {
                if (service.expire(target.getGuildId(), target.getUserId())) {
                    announceExpiry(target);
                }
            } catch (RuntimeException error) {
                LOGGER.error("Failed to expire toy suit guildId={} userId={}",
                        target.getGuildId(), target.getUserId(), error);
            }
        }
    }

    private void announceExpiry(ToySuitSessionRepository.ExpiredTarget target) {
        String channelId = target.getChannelId();
        if (channelId == null || channelId.isBlank()) {
            LOGGER.warn("Unable to post toy suit expiry guildId={} userId={}: no original channel is available",
                    target.getGuildId(), target.getUserId());
            return;
        }
        client.getChannelById(Snowflake.of(channelId))
                .ofType(MessageChannel.class)
                .flatMap(channel -> channel.createMessage(MessageCreateSpec.builder()
                        .content(ToySuitButtonListener.removalMessage(target.getUserId())).build())
                        .thenReturn(true))
                .switchIfEmpty(Mono.just(false))
                .subscribe(published -> {
                    if (!published) {
                        LOGGER.warn("Unable to post toy suit expiry guildId={} userId={} channelId={}",
                                target.getGuildId(), target.getUserId(), channelId);
                    }
                }, error -> LOGGER.warn("Unable to post toy suit expiry guildId={} userId={} channelId={}",
                        target.getGuildId(), target.getUserId(), channelId, error));
    }
}
