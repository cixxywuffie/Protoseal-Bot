package com.cixtrowolf.protoseal.persistence.toysuit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
@EnableScheduling
public class ToySuitExpiryScheduler {
    private static final Logger LOGGER = LoggerFactory.getLogger(ToySuitExpiryScheduler.class);
    private final ToySuitSessionRepository sessions;
    private final ToySuitService service;

    public ToySuitExpiryScheduler(ToySuitSessionRepository sessions, ToySuitService service) {
        this.sessions = sessions;
        this.service = service;
    }

    @Scheduled(fixedDelay = 5000)
    public void expireSessions() {
        for (var target : sessions.findByExpiresAtLessThanEqual(Instant.now())) {
            try {
                service.expire(target.getGuildId(), target.getUserId());
            } catch (RuntimeException error) {
                LOGGER.error("Failed to expire toy suit guildId={} userId={}",
                        target.getGuildId(), target.getUserId(), error);
            }
        }
    }
}
