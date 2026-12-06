package com.cixtrowolf.protoseal.speech;

import discord4j.common.util.Snowflake;
import discord4j.core.object.entity.Member;
import discord4j.core.object.entity.Message;
import discord4j.core.object.entity.User;
import discord4j.core.object.entity.Webhook;
import discord4j.core.object.entity.channel.TextChannel;
import discord4j.core.spec.WebhookExecuteSpec;
import discord4j.core.spec.WebhookMessageEditSpec;
import discord4j.core.spec.MessageEditSpec;
import discord4j.rest.util.AllowedMentions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Optional;
import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class WebhookProxyServiceTest {
    @Test
    void onlyUsesBotOwnedWebhookAndSuppressesMentionsAndEmbeds() {
        var channel = mock(TextChannel.class);
        var bot = mock(User.class);
        var webhook = mock(Webhook.class);
        var author = mock(Member.class);
        var result = mock(Message.class);
        var botId = Snowflake.of(1);
        when(channel.getWebhooks()).thenReturn(Flux.just(webhook));
        when(webhook.getName()).thenReturn(Optional.of("ProtoSeal speech"));
        when(webhook.getCreator()).thenReturn(Optional.of(bot));
        when(bot.getId()).thenReturn(botId);
        when(webhook.getToken()).thenReturn(Optional.of("token"));
        when(author.getDisplayName()).thenReturn("Example");
        when(author.getEffectiveAvatarUrl()).thenReturn("https://example.com/avatar");
        when(webhook.executeAndWait(any(WebhookExecuteSpec.class))).thenReturn(Mono.just(result));

        assertSame(result, new WebhookProxyService().publish(channel, botId, author, "@everyone hello").block());
        var captor = ArgumentCaptor.forClass(WebhookExecuteSpec.class);
        verify(webhook).executeAndWait(captor.capture());
        var spec = captor.getValue();
        assertEquals(AllowedMentions.suppressAll().toData(), spec.allowedMentions().get().toData());
        assertTrue(spec.flags().get().contains(Message.Flag.SUPPRESS_EMBEDS));
        assertEquals("@everyone hello", spec.content().get());
    }

    @Test
    void revealEditsOnlyMatchingOwnedWebhookAndMakesEmbedVisible() {
        var channel = mock(TextChannel.class);
        var bot = mock(User.class);
        var webhook = mock(Webhook.class);
        var edited = mock(Message.class);
        var botId = Snowflake.of(1);
        var webhookId = Snowflake.of(2);
        var messageId = Snowflake.of(3);
        when(channel.getWebhooks()).thenReturn(Flux.just(webhook));
        when(webhook.getId()).thenReturn(webhookId);
        when(webhook.getCreator()).thenReturn(Optional.of(bot));
        when(bot.getId()).thenReturn(botId);
        when(webhook.getToken()).thenReturn(Optional.of("token"));
        when(webhook.editMessage(eq(messageId), any(WebhookMessageEditSpec.class))).thenReturn(Mono.just(edited));
        when(edited.getFlags()).thenReturn(EnumSet.of(Message.Flag.SUPPRESS_EMBEDS, Message.Flag.SUPPRESS_NOTIFICATIONS));
        when(edited.edit(any(MessageEditSpec.class))).thenReturn(Mono.just(edited));

        new WebhookProxyService().reveal(channel, botId, webhookId, messageId,
                "Example", "https://example.com/avatar", "@everyone hello").block();

        var spec = ArgumentCaptor.forClass(WebhookMessageEditSpec.class);
        verify(webhook).editMessage(eq(messageId), spec.capture());
        assertEquals(AllowedMentions.suppressAll().toData(), spec.getValue().allowedMentions().get().get().toData());
        assertEquals("@everyone hello", spec.getValue().embeds().get(0).description().get());
        var flags = ArgumentCaptor.forClass(MessageEditSpec.class);
        verify(edited).edit(flags.capture());
        assertEquals(java.util.List.of(Message.Flag.SUPPRESS_NOTIFICATIONS), flags.getValue().flags().get().get());
    }

    @Test
    void revealRejectsWebhookOwnedByAnotherUser() {
        var channel = mock(TextChannel.class);
        var creator = mock(User.class);
        var webhook = mock(Webhook.class);
        when(channel.getWebhooks()).thenReturn(Flux.just(webhook));
        when(webhook.getId()).thenReturn(Snowflake.of(2));
        when(webhook.getCreator()).thenReturn(Optional.of(creator));
        when(creator.getId()).thenReturn(Snowflake.of(9));
        assertThrows(IllegalStateException.class, () -> new WebhookProxyService().reveal(
                channel, Snowflake.of(1), Snowflake.of(2), Snowflake.of(3),
                "Example", "https://example.com/avatar", "hello").block());
        verify(webhook, never()).editMessage(any(), any(WebhookMessageEditSpec.class));
    }

    @Test
    void hideSuppressesEmbedsBeforeRemovingOriginal() {
        var channel = mock(TextChannel.class);
        var bot = mock(User.class);
        var webhook = mock(Webhook.class);
        var message = mock(Message.class);
        var botId = Snowflake.of(1);
        var webhookId = Snowflake.of(2);
        var messageId = Snowflake.of(3);
        when(message.getWebhookId()).thenReturn(Optional.of(webhookId));
        when(message.getId()).thenReturn(messageId);
        when(message.getFlags()).thenReturn(EnumSet.of(Message.Flag.SUPPRESS_NOTIFICATIONS));
        when(channel.getWebhooks()).thenReturn(Flux.just(webhook));
        when(webhook.getId()).thenReturn(webhookId);
        when(webhook.getName()).thenReturn(Optional.of("ProtoSeal speech"));
        when(webhook.getCreator()).thenReturn(Optional.of(bot));
        when(bot.getId()).thenReturn(botId);
        when(webhook.getToken()).thenReturn(Optional.of("token"));
        when(message.edit(any(MessageEditSpec.class))).thenReturn(Mono.just(message));
        when(webhook.editMessage(eq(messageId), any(WebhookMessageEditSpec.class))).thenReturn(Mono.just(message));

        new WebhookProxyService().hide(channel, botId, message).block();

        var flags = ArgumentCaptor.forClass(MessageEditSpec.class);
        var spec = ArgumentCaptor.forClass(WebhookMessageEditSpec.class);
        var order = inOrder(message, webhook);
        order.verify(message).edit(flags.capture());
        order.verify(webhook).editMessage(eq(messageId), spec.capture());
        assertTrue(flags.getValue().flags().get().get().containsAll(
                java.util.List.of(Message.Flag.SUPPRESS_EMBEDS, Message.Flag.SUPPRESS_NOTIFICATIONS)));
        assertTrue(spec.getValue().embeds().isEmpty());
        assertEquals(AllowedMentions.suppressAll().toData(), spec.getValue().allowedMentions().get().get().toData());
    }

    @Test
    void hideRejectsDifferentWebhook() {
        var channel = mock(TextChannel.class);
        var webhook = mock(Webhook.class);
        var message = mock(Message.class);
        when(message.getWebhookId()).thenReturn(Optional.of(Snowflake.of(2)));
        when(channel.getWebhooks()).thenReturn(Flux.just(webhook));
        when(webhook.getId()).thenReturn(Snowflake.of(2));
        when(webhook.getName()).thenReturn(Optional.of("Another webhook"));

        assertThrows(IllegalStateException.class, () -> new WebhookProxyService()
                .hide(channel, Snowflake.of(1), message).block());
        verify(message, never()).edit(any(MessageEditSpec.class));
        verify(webhook, never()).editMessage(any(), any(WebhookMessageEditSpec.class));
    }
}
