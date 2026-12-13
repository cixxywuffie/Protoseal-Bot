package com.cixtrowolf.protoseal.persistence.toysuit;

import com.cixtrowolf.protoseal.listeners.ToySuitButtonListener;
import discord4j.common.util.Snowflake;
import discord4j.core.GatewayDiscordClient;
import discord4j.core.object.entity.Message;
import discord4j.core.object.entity.channel.MessageChannel;
import discord4j.core.spec.MessageCreateSpec;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ToySuitExpirySchedulerTest {
    @Test
    void processesExpiredSessionsIndependentlyAndRetriesFailuresOnNextRun() {
        var sessions = mock(ToySuitSessionRepository.class);
        var service = mock(ToySuitService.class);
        var client = mock(GatewayDiscordClient.class);
        var channel = mock(MessageChannel.class);
        var first = mock(ToySuitSessionRepository.ExpiredTarget.class);
        var second = mock(ToySuitSessionRepository.ExpiredTarget.class);
        when(first.getGuildId()).thenReturn("guild");
        when(first.getUserId()).thenReturn("first");
        when(first.getChannelId()).thenReturn("123");
        when(second.getGuildId()).thenReturn("guild");
        when(second.getUserId()).thenReturn("second");
        when(second.getChannelId()).thenReturn("456");
        when(client.getChannelById(Snowflake.of("123"))).thenReturn(Mono.just(channel));
        when(client.getChannelById(Snowflake.of("456"))).thenReturn(Mono.just(channel));
        when(channel.createMessage(any(MessageCreateSpec.class))).thenReturn(Mono.just(mock(Message.class)));
        when(sessions.findByExpiresAtLessThanEqual(any(Instant.class))).thenReturn(List.of(first, second));
        when(service.expire("guild", "first")).thenThrow(new IllegalStateException("database failure"))
                .thenReturn(true);
        when(service.expire("guild", "second")).thenReturn(true);
        var scheduler = new ToySuitExpiryScheduler(sessions, service, client);
        scheduler.expireSessions();
        scheduler.expireSessions();
        verify(service, times(2)).expire("guild", "first");
        verify(service, times(2)).expire("guild", "second");
        var messages = ArgumentCaptor.forClass(MessageCreateSpec.class);
        verify(channel, times(3)).createMessage(messages.capture());
        assertTrue(messages.getAllValues().stream()
                .allMatch(message -> message.content().get().contains("peels away")));
    }
}
