package com.cixtrowolf.protoseal.listeners;

import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Result;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Response;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService;
import discord4j.common.util.Snowflake;
import discord4j.core.GatewayDiscordClient;
import discord4j.core.event.domain.interaction.ButtonInteractionEvent;
import discord4j.core.object.entity.Message;
import discord4j.core.object.entity.channel.MessageChannel;
import discord4j.core.spec.MessageCreateSpec;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ToySuitButtonListenerTest {
    @Test
    void everyDomainResultHasAUserFacingMessage() {
        for (Result result : Result.values()) {
            assertFalse(ToySuitButtonListener.resultMessage(result).isBlank(), result.name());
        }
        assertTrue(ToySuitButtonListener.resultMessage(Result.NOT_CONFIRMING_USER).contains("designated user"));
        assertTrue(ToySuitButtonListener.resultMessage(Result.SELF_REMOVAL).contains("/safeword"));
        assertTrue(ToySuitButtonListener.resultMessage(Result.REMOVED).contains("restored"));
    }

    @Test
    void successfulActivationDescribesTheTransformation() {
        String message = ToySuitButtonListener.transformationMessage("123");
        assertTrue(message.contains("<@123>"));
        assertTrue(message.contains("latex"));
        assertTrue(message.contains("drone"));
        assertTrue(message.contains("master's instructions"));
    }

    @Test
    void successfulRemovalDescribesTheRelease() {
        String message = ToySuitButtonListener.removalMessage("123");
        assertTrue(message.contains("<@123>"));
        assertTrue(message.contains("unlocks and peels away"));
        assertTrue(message.contains("previous restraints return"));
    }

    @Test
    void postsTransformationToTheOriginalChannel() {
        var client = mock(GatewayDiscordClient.class);
        when(client.on(eq(ButtonInteractionEvent.class), any())).thenReturn(Flux.empty());
        var channel = mock(MessageChannel.class);
        when(client.getChannelById(Snowflake.of("123"))).thenReturn(Mono.just(channel));
        when(channel.createMessage(any(MessageCreateSpec.class))).thenReturn(Mono.just(mock(Message.class)));
        var listener = new ToySuitButtonListener(mock(ToySuitService.class), client);

        assertEquals(Boolean.TRUE, listener.publishMessage(new Response(Result.APPLIED, "123", "456"),
                ToySuitButtonListener.transformationMessage("456")).block());
        var spec = ArgumentCaptor.forClass(MessageCreateSpec.class);
        verify(channel).createMessage(spec.capture());
        assertEquals(ToySuitButtonListener.transformationMessage("456"), spec.getValue().content().get());
    }

    @Test
    void missingOrUnwritableChannelIsReportedAsFailure() {
        var client = mock(GatewayDiscordClient.class);
        when(client.on(eq(ButtonInteractionEvent.class), any())).thenReturn(Flux.empty());
        when(client.getChannelById(Snowflake.of("123"))).thenReturn(Mono.empty());
        var listener = new ToySuitButtonListener(mock(ToySuitService.class), client);
        assertEquals(Boolean.FALSE, listener.publishMessage(new Response(Result.APPLIED, "123", "456"),
                ToySuitButtonListener.transformationMessage("456")).block());

        var channel = mock(MessageChannel.class);
        when(client.getChannelById(Snowflake.of("123"))).thenReturn(Mono.just(channel));
        when(channel.createMessage(any(MessageCreateSpec.class))).thenReturn(Mono.error(new IllegalStateException("no access")));
        assertEquals(Boolean.FALSE, listener.publishMessage(new Response(Result.APPLIED, "123", "456"),
                ToySuitButtonListener.transformationMessage("456")).block());
    }

    @Test
    void postsEscapeToTheOriginalChannel() {
        var client = mock(GatewayDiscordClient.class);
        when(client.on(eq(ButtonInteractionEvent.class), any())).thenReturn(Flux.empty());
        var channel = mock(MessageChannel.class);
        when(client.getChannelById(Snowflake.of("123"))).thenReturn(Mono.just(channel));
        when(channel.createMessage(any(MessageCreateSpec.class))).thenReturn(Mono.just(mock(Message.class)));
        var listener = new ToySuitButtonListener(mock(ToySuitService.class), client);
        String message = ToySuitButtonListener.escapeMessage("456");

        assertTrue(message.contains("<@456>"));
        assertTrue(message.contains("latex toy"));
        assertEquals(Boolean.TRUE, listener.publishMessage(new Response(Result.CANCELLED, "123", "456"), message).block());
        var spec = ArgumentCaptor.forClass(MessageCreateSpec.class);
        verify(channel).createMessage(spec.capture());
        assertEquals(message, spec.getValue().content().get());
    }

    @Test
    void postsReleaseToTheOriginalChannel() {
        var client = mock(GatewayDiscordClient.class);
        when(client.on(eq(ButtonInteractionEvent.class), any())).thenReturn(Flux.empty());
        var channel = mock(MessageChannel.class);
        when(client.getChannelById(Snowflake.of("123"))).thenReturn(Mono.just(channel));
        when(channel.createMessage(any(MessageCreateSpec.class))).thenReturn(Mono.just(mock(Message.class)));
        var listener = new ToySuitButtonListener(mock(ToySuitService.class), client);
        String message = ToySuitButtonListener.removalMessage("456");

        assertEquals(Boolean.TRUE, listener.publishMessage(new Response(Result.REMOVED, "123", "456"), message).block());
        var spec = ArgumentCaptor.forClass(MessageCreateSpec.class);
        verify(channel).createMessage(spec.capture());
        assertEquals(message, spec.getValue().content().get());
    }
}
