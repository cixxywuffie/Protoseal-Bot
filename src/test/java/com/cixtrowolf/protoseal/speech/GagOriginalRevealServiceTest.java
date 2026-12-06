package com.cixtrowolf.protoseal.speech;

import discord4j.common.util.Snowflake;
import discord4j.core.GatewayDiscordClient;
import discord4j.core.event.domain.guild.GuildDeleteEvent;
import discord4j.core.event.domain.guild.MemberLeaveEvent;
import discord4j.core.event.domain.message.MessageDeleteEvent;
import discord4j.core.event.domain.message.ReactionAddEvent;
import discord4j.core.object.emoji.Emoji;
import discord4j.core.object.entity.Member;
import discord4j.core.object.entity.Message;
import discord4j.core.object.entity.User;
import discord4j.core.object.entity.channel.TextChannel;
import discord4j.core.object.reaction.Reaction;
import discord4j.core.retriever.EntityRetrievalStrategy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Scheduler;

import java.util.Optional;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class GagOriginalRevealServiceTest {
    private static final Snowflake MESSAGE = Snowflake.of(1);
    private static final Snowflake WEBHOOK = Snowflake.of(2);
    private static final Snowflake BOT = Snowflake.of(3);
    private final GatewayDiscordClient client = mock(GatewayDiscordClient.class);
    private final WebhookProxyService webhooks = mock(WebhookProxyService.class);
    private final Scheduler scheduler = mock(Scheduler.class);
    private final Message replacement = mock(Message.class);
    private final Member author = mock(Member.class);
    private final ReactionAddEvent event = mock(ReactionAddEvent.class);
    private final TextChannel channel = mock(TextChannel.class);
    private final AtomicLong time = new AtomicLong();
    private GagOriginalRevealService service;

    @BeforeEach
    void setUp() {
        service = new GagOriginalRevealService(client, webhooks, scheduler, time::get);
        when(client.getSelfId()).thenReturn(BOT);
        when(replacement.getId()).thenReturn(MESSAGE);
        when(replacement.getWebhookId()).thenReturn(Optional.of(WEBHOOK));
        when(replacement.addReaction(any())).thenReturn(Mono.empty());
        when(replacement.removeReactions(any())).thenReturn(Mono.empty());
        when(replacement.removeReaction(any(), any())).thenReturn(Mono.empty());
        when(replacement.delete()).thenReturn(Mono.empty());
        when(author.getId()).thenReturn(Snowflake.of(4));
        when(author.getDisplayName()).thenReturn("Example");
        when(author.getEffectiveAvatarUrl()).thenReturn("https://example.com/avatar");
        when(event.getGuildId()).thenReturn(Optional.of(Snowflake.of(5)));
        when(event.getChannelId()).thenReturn(Snowflake.of(6));
        when(event.getMessageId()).thenReturn(MESSAGE);
        when(event.getUserId()).thenReturn(Snowflake.of(7));
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        when(event.getChannel()).thenReturn(Mono.just(channel));
        when(webhooks.reveal(any(), any(), any(), any(), anyString(), anyString(), anyString()))
                .thenReturn(Mono.empty());
    }

    private void prepare() {
        service.prepare(replacement, "5", "6", author, "hello world").block();
    }

    @Test
    void anyoneCanRevealOnceAfterActivation() {
        prepare();
        service.handle(event).block();
        verifyNoInteractions(webhooks);
        service.activate(MESSAGE).block();
        service.handle(event).block();
        service.handle(event).block();
        verify(replacement).addReaction(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        verify(replacement).addReaction(Emoji.unicode("\uD83D\uDCA3"));
        verify(replacement).addReaction(Emoji.unicode("\uD83D\uDE48"));
        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        verify(replacement, never()).removeSelfReaction(any());
        verify(webhooks).reveal(channel, BOT, WEBHOOK, MESSAGE, "Example",
                "https://example.com/avatar", "hello world");
        verifyNoMoreInteractions(webhooks);
    }

    @Test
    void anyoneCanHideRevealedMessageWithinDeadline() {
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).block();
        var reaction = mock(Reaction.class);
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        when(channel.getMessageById(MESSAGE, EntityRetrievalStrategy.REST)).thenReturn(Mono.just(replacement));
        when(replacement.getReactions()).thenReturn(List.of(reaction));
        when(reaction.selfReacted()).thenReturn(true);
        when(reaction.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        when(webhooks.hide(channel, BOT, replacement)).thenReturn(Mono.empty());

        service.handle(event).block();

        var order = inOrder(webhooks, replacement);
        order.verify(replacement).addReaction(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        order.verify(replacement).addReaction(Emoji.unicode("\uD83D\uDCA3"));
        order.verify(webhooks).reveal(channel, BOT, WEBHOOK, MESSAGE, "Example",
                "https://example.com/avatar", "hello world");
        order.verify(replacement).addReaction(Emoji.unicode("\uD83D\uDE48"));
        order.verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        order.verify(webhooks).hide(channel, BOT, replacement);
        order.verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        order.verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDE48"));
        order.verify(replacement).addReaction(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        verify(replacement, never()).removeSelfReaction(any());
        verify(replacement, never()).removeAllReactions();
    }

    @Test
    void revealAndHideCanRepeatUntilOriginalDeadline() {
        var reaction = mock(Reaction.class);
        when(channel.getMessageById(MESSAGE, EntityRetrievalStrategy.REST)).thenReturn(Mono.just(replacement));
        when(replacement.getReactions()).thenReturn(List.of(reaction));
        when(reaction.selfReacted()).thenReturn(true);
        when(reaction.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        when(webhooks.hide(channel, BOT, replacement)).thenReturn(Mono.empty());

        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        time.set(TimeUnit.SECONDS.toNanos(119));
        service.handle(event).block();
        verify(replacement, times(2)).addReaction(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        service.handle(event).block();
        verify(webhooks, times(2)).reveal(channel, BOT, WEBHOOK, MESSAGE, "Example",
                "https://example.com/avatar", "hello world");
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        time.set(TimeUnit.SECONDS.toNanos(120));
        service.handle(event).block();
        verify(webhooks, times(1)).hide(channel, BOT, replacement);
        verify(replacement, times(2)).addReaction(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        service.handle(event).block();
        verify(webhooks, times(2)).reveal(any(), any(), any(), any(), anyString(), anyString(), anyString());
    }

    @Test
    void expiryDuringHideDoesNotRestoreEye() {
        var reaction = mock(Reaction.class);
        when(channel.getMessageById(MESSAGE, EntityRetrievalStrategy.REST)).thenReturn(Mono.just(replacement));
        when(replacement.getReactions()).thenReturn(List.of(reaction));
        when(reaction.selfReacted()).thenReturn(true);
        when(reaction.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        var pending = Sinks.<Void>empty();
        when(webhooks.hide(channel, BOT, replacement)).thenReturn(pending.asMono());
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        service.handle(event).subscribe();
        time.set(TimeUnit.MINUTES.toNanos(2));
        pending.tryEmitEmpty();
        verify(webhooks).hide(channel, BOT, replacement);
        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDE48"));
        verify(replacement, times(1)).addReaction(Emoji.unicode("\uD83D\uDC41\uFE0F"));
    }

    @Test
    void hideDuringRevealIsProcessedAfterRevealCompletes() {
        var reaction = mock(Reaction.class);
        when(channel.getMessageById(MESSAGE, EntityRetrievalStrategy.REST)).thenReturn(Mono.just(replacement));
        when(replacement.getReactions()).thenReturn(List.of(reaction));
        when(reaction.selfReacted()).thenReturn(true);
        when(reaction.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        when(webhooks.hide(channel, BOT, replacement)).thenReturn(Mono.empty());
        var eyeEvent = mock(ReactionAddEvent.class);
        when(eyeEvent.getGuildId()).thenReturn(Optional.of(Snowflake.of(5)));
        when(eyeEvent.getChannelId()).thenReturn(Snowflake.of(6));
        when(eyeEvent.getMessageId()).thenReturn(MESSAGE);
        when(eyeEvent.getUserId()).thenReturn(Snowflake.of(7));
        when(eyeEvent.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        when(eyeEvent.getChannel()).thenReturn(Mono.just(channel));
        var pending = Sinks.<Void>empty();
        when(webhooks.reveal(any(), any(), any(), any(), anyString(), anyString(), anyString()))
                .thenReturn(pending.asMono());
        prepare();
        service.activate(MESSAGE).block();
        service.handle(eyeEvent).subscribe();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        service.handle(event).block();
        verify(webhooks, never()).hide(any(), any(), any());
        pending.tryEmitEmpty();
        verify(webhooks).hide(channel, BOT, replacement);
        verify(replacement, times(2)).addReaction(Emoji.unicode("\uD83D\uDC41\uFE0F"));
    }

    @Test
    void eyeReactionDuringHideIsProcessedAfterHideCompletes() {
        var reaction = mock(Reaction.class);
        when(channel.getMessageById(MESSAGE, EntityRetrievalStrategy.REST)).thenReturn(Mono.just(replacement));
        when(replacement.getReactions()).thenReturn(List.of(reaction));
        when(reaction.selfReacted()).thenReturn(true);
        when(reaction.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).block();
        var addEye = Sinks.<Void>empty();
        when(replacement.addReaction(Emoji.unicode("\uD83D\uDC41\uFE0F"))).thenReturn(addEye.asMono());
        when(webhooks.hide(channel, BOT, replacement)).thenReturn(Mono.empty());
        var hideEvent = mock(ReactionAddEvent.class);
        when(hideEvent.getGuildId()).thenReturn(Optional.of(Snowflake.of(5)));
        when(hideEvent.getChannelId()).thenReturn(Snowflake.of(6));
        when(hideEvent.getMessageId()).thenReturn(MESSAGE);
        when(hideEvent.getUserId()).thenReturn(Snowflake.of(7));
        when(hideEvent.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        when(hideEvent.getChannel()).thenReturn(Mono.just(channel));
        service.handle(hideEvent).subscribe();
        service.handle(event).block();
        verify(webhooks, times(1)).reveal(any(), any(), any(), any(), anyString(), anyString(), anyString());
        addEye.tryEmitEmpty();
        verify(webhooks, times(2)).reveal(any(), any(), any(), any(), anyString(), anyString(), anyString());
    }

    @Test
    void eyeRestorationCompletingAfterExpiryIsCleanedUp() {
        var reaction = mock(Reaction.class);
        when(channel.getMessageById(MESSAGE, EntityRetrievalStrategy.REST)).thenReturn(Mono.just(replacement));
        when(replacement.getReactions()).thenReturn(List.of(reaction));
        when(reaction.selfReacted()).thenReturn(true);
        when(reaction.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        when(webhooks.hide(channel, BOT, replacement)).thenReturn(Mono.empty());
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).block();
        var addEye = Sinks.<Void>empty();
        when(replacement.addReaction(Emoji.unicode("\uD83D\uDC41\uFE0F"))).thenReturn(addEye.asMono());
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        service.handle(event).subscribe();
        time.set(TimeUnit.MINUTES.toNanos(2));
        addEye.tryEmitEmpty();
        verify(replacement, times(3)).removeReactions(Emoji.unicode("\uD83D\uDC41\uFE0F"));
    }

    @Test
    void hideIgnoresReactionsNotAddedByBotAndNonWebhookMessages() {
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).block();
        clearInvocations(webhooks);
        var reaction = mock(Reaction.class);
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        when(channel.getMessageById(MESSAGE, EntityRetrievalStrategy.REST)).thenReturn(Mono.just(replacement));
        when(replacement.getReactions()).thenReturn(List.of(reaction));
        when(reaction.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        service.handle(event).block();
        when(reaction.selfReacted()).thenReturn(true);
        when(replacement.getWebhookId()).thenReturn(Optional.empty());
        service.handle(event).block();
        verifyNoInteractions(webhooks);
    }

    @Test
    void concurrentHideReactionRetriesAfterFailure() {
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).block();
        clearInvocations(webhooks);
        var reaction = mock(Reaction.class);
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        when(channel.getMessageById(MESSAGE, EntityRetrievalStrategy.REST)).thenReturn(Mono.just(replacement));
        when(replacement.getReactions()).thenReturn(List.of(reaction));
        when(reaction.selfReacted()).thenReturn(true);
        when(reaction.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        var pending = Sinks.<Void>empty();
        when(webhooks.hide(channel, BOT, replacement)).thenReturn(pending.asMono(), Mono.empty());
        var first = service.handle(event).subscribe();
        service.handle(event).block();
        verify(webhooks, times(1)).hide(channel, BOT, replacement);
        pending.tryEmitError(new IllegalStateException());
        verify(webhooks, times(2)).hide(channel, BOT, replacement);
        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDE48"));
        service.handle(event).block();
        verify(webhooks, times(2)).hide(channel, BOT, replacement);
        assertTrue(first.isDisposed());
    }

    @Test
    void botOwnHideReactionDoesNotTriggerHide() {
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        when(event.getUserId()).thenReturn(BOT);
        service.handle(event).block();
        verifyNoInteractions(webhooks);
        verify(event, never()).getChannel();
    }

    @Test
    void ignoresOtherEmojiSelfAndWrongChannel() {
        prepare();
        service.activate(MESSAGE).block();
        when(event.getUserId()).thenReturn(BOT);
        service.handle(event).block();
        when(event.getUserId()).thenReturn(Snowflake.of(7));
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDC40"));
        service.handle(event).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        when(event.getChannelId()).thenReturn(Snowflake.of(9));
        service.handle(event).block();
        verifyNoInteractions(webhooks);
    }

    @Test
    void expiresEvenWithoutFurtherActivity() {
        prepare();
        service.activate(MESSAGE).block();
        var task = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(task.capture(), eq(120000L), eq(TimeUnit.MILLISECONDS));
        task.getValue().run();
        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDE48"));
        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDCA3"));
        service.handle(event).block();
        verifyNoInteractions(webhooks);
    }

    @Test
    void scheduledExpiryRemovesHideControlWhileRevealed() {
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).block();
        var task = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(task.capture(), eq(120000L), eq(TimeUnit.MILLISECONDS));
        time.set(TimeUnit.SECONDS.toNanos(120));
        task.getValue().run();
        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDE48"));
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        service.handle(event).block();
        verify(webhooks, never()).hide(any(), any(), any());
    }

    @Test
    void hideDoesNotWorkAfterRestartOrAtDeadline() {
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        var restarted = new GagOriginalRevealService(client, webhooks, scheduler, time::get);
        restarted.handle(event).block();
        time.set(TimeUnit.SECONDS.toNanos(120));
        service.handle(event).block();
        verify(webhooks, never()).hide(any(), any(), any());
        verify(event, times(1)).getChannel();
        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDE48"));
        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDCA3"));
    }

    @Test
    void revealFinishingAfterExpiryDoesNotAddHideControl() {
        var pending = Sinks.<Void>empty();
        when(webhooks.reveal(any(), any(), any(), any(), anyString(), anyString(), anyString()))
                .thenReturn(pending.asMono());
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).subscribe();
        var task = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(task.capture(), eq(120000L), eq(TimeUnit.MILLISECONDS));
        time.set(TimeUnit.SECONDS.toNanos(120));
        task.getValue().run();
        pending.tryEmitEmpty();
        verify(replacement, never()).addReaction(Emoji.unicode("\uD83D\uDE48"));
        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDE48"));
    }

    @Test
    void hideControlAddedAfterExpiryIsRemoved() {
        var pending = Sinks.<Void>empty();
        when(replacement.addReaction(Emoji.unicode("\uD83D\uDE48"))).thenReturn(pending.asMono());
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).subscribe();
        var task = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(task.capture(), eq(120000L), eq(TimeUnit.MILLISECONDS));
        time.set(TimeUnit.SECONDS.toNanos(120));
        task.getValue().run();
        pending.tryEmitEmpty();
        verify(replacement, times(2)).removeReactions(Emoji.unicode("\uD83D\uDE48"));
    }

    @Test
    void hideControlAddedAfterDiscardIsRemoved() {
        var pending = Sinks.<Void>empty();
        when(replacement.addReaction(Emoji.unicode("\uD83D\uDE48"))).thenReturn(pending.asMono());
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).subscribe();
        service.discard(replacement).block();
        pending.tryEmitEmpty();
        verify(replacement, times(2)).removeReactions(Emoji.unicode("\uD83D\uDE48"));
    }

    @Test
    void queuedHideIsRejectedIfRevealFinishesAfterDeadline() {
        var pending = Sinks.<Void>empty();
        when(webhooks.reveal(any(), any(), any(), any(), anyString(), anyString(), anyString()))
                .thenReturn(pending.asMono());
        var hideEvent = mock(ReactionAddEvent.class);
        when(hideEvent.getGuildId()).thenReturn(Optional.of(Snowflake.of(5)));
        when(hideEvent.getChannelId()).thenReturn(Snowflake.of(6));
        when(hideEvent.getMessageId()).thenReturn(MESSAGE);
        when(hideEvent.getUserId()).thenReturn(Snowflake.of(7));
        when(hideEvent.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).subscribe();
        service.handle(hideEvent).block();
        time.set(TimeUnit.SECONDS.toNanos(120));
        pending.tryEmitEmpty();
        verify(webhooks, never()).hide(any(), any(), any());
        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDE48"));
    }

    @Test
    void hideRejectsWrongGuildAndChannel() {
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        when(event.getGuildId()).thenReturn(Optional.of(Snowflake.of(8)));
        service.handle(event).block();
        when(event.getGuildId()).thenReturn(Optional.of(Snowflake.of(5)));
        when(event.getChannelId()).thenReturn(Snowflake.of(9));
        service.handle(event).block();
        verify(webhooks, never()).hide(any(), any(), any());
        verify(event, times(1)).getChannel();
    }

    @Test
    void authorCanDeleteBeforeAndAfterReveal() {
        prepare();
        service.activate(MESSAGE).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDCA3"));
        when(event.getUserId()).thenReturn(Snowflake.of(4));
        service.handle(event).block();
        service.handle(event).block();
        verify(replacement, times(1)).delete();

        prepare();
        service.activate(MESSAGE).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        when(event.getUserId()).thenReturn(Snowflake.of(7));
        service.handle(event).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDCA3"));
        when(event.getUserId()).thenReturn(Snowflake.of(4));
        service.handle(event).block();
        verify(replacement, times(2)).delete();
    }

    @Test
    void othersCannotDeleteAndTheirReactionIsRemoved() {
        prepare();
        service.activate(MESSAGE).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDCA3"));
        service.handle(event).block();
        verify(replacement, never()).delete();
        verify(replacement).removeReaction(Emoji.unicode("\uD83D\uDCA3"), Snowflake.of(7));
    }

    @Test
    void earlyDeleteWaitsForActivationAndDiscardCancelsIt() {
        prepare();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDCA3"));
        when(event.getUserId()).thenReturn(Snowflake.of(4));
        service.handle(event).block();
        verify(replacement, never()).delete();
        service.activate(MESSAGE).block();
        verify(replacement).delete();

        prepare();
        service.handle(event).block();
        service.discard(replacement).block();
        service.activate(MESSAGE).block();
        verify(replacement, times(1)).delete();
    }

    @Test
    void deletionFailureAllowsRetryAndKeepsOriginalAvailable() {
        prepare();
        service.activate(MESSAGE).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDCA3"));
        when(event.getUserId()).thenReturn(Snowflake.of(4));
        when(replacement.delete()).thenReturn(Mono.error(new IllegalStateException()), Mono.empty());
        service.handle(event).block();
        verify(replacement).removeReaction(Emoji.unicode("\uD83D\uDCA3"), Snowflake.of(4));
        service.handle(event).block();
        verify(replacement, times(2)).delete();
    }

    @Test
    void concurrentDeleteReactionsOnlyDeleteOnce() {
        prepare();
        service.activate(MESSAGE).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDCA3"));
        when(event.getUserId()).thenReturn(Snowflake.of(4));
        var pending = Sinks.<Void>empty();
        when(replacement.delete()).thenReturn(pending.asMono());
        var first = service.handle(event).subscribe();
        service.handle(event).block();
        verify(replacement, times(1)).delete();
        pending.tryEmitEmpty();
        assertTrue(first.isDisposed());
        service.handle(event).block();
        verify(replacement, times(1)).delete();
    }

    @Test
    void failedDeleteReactionPreparationCleansUpBothControls() {
        when(replacement.addReaction(Emoji.unicode("\uD83D\uDCA3")))
                .thenReturn(Mono.error(new IllegalStateException()));
        assertThrows(IllegalStateException.class, this::prepare);
        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDCA3"));
        service.activate(MESSAGE).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDCA3"));
        when(event.getUserId()).thenReturn(Snowflake.of(4));
        service.handle(event).block();
        verify(replacement, never()).delete();
    }

    @Test
    void deleteExpiresAfterRevealAndDoesNotSurviveRestart() {
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDCA3"));
        when(event.getUserId()).thenReturn(Snowflake.of(4));
        var restarted = new GagOriginalRevealService(client, webhooks, scheduler, time::get);
        restarted.handle(event).block();
        time.set(TimeUnit.MINUTES.toNanos(2));
        service.handle(event).block();
        verify(replacement, never()).delete();
        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDCA3"));
    }

    @Test
    void deleteIsRejectedForWrongGuildAndChannel() {
        prepare();
        service.activate(MESSAGE).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDCA3"));
        when(event.getUserId()).thenReturn(Snowflake.of(4));
        when(event.getGuildId()).thenReturn(Optional.of(Snowflake.of(8)));
        service.handle(event).block();
        when(event.getGuildId()).thenReturn(Optional.of(Snowflake.of(5)));
        when(event.getChannelId()).thenReturn(Snowflake.of(9));
        service.handle(event).block();
        verify(replacement, never()).delete();
    }

    @Test
    void acceptsEyeWithoutEmojiVariationSelector() {
        prepare();
        service.activate(MESSAGE).block();
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDC41"));
        service.handle(event).block();
        verify(webhooks).reveal(any(), any(), any(), any(), anyString(), anyString(), eq("hello world"));
    }

    @Test
    void expiryIsEnforcedEvenIfTheScheduledCleanupIsDelayed() {
        prepare();
        service.activate(MESSAGE).block();
        time.set(TimeUnit.MINUTES.toNanos(2));
        service.handle(event).block();
        verifyNoInteractions(webhooks);
    }

    @Test
    void concurrentReactionsDoNotStartMultipleEditsAndFailureCanBeRetried() {
        prepare();
        service.activate(MESSAGE).block();
        var pending = Sinks.<Void>empty();
        when(webhooks.reveal(any(), any(), any(), any(), anyString(), anyString(), anyString()))
                .thenReturn(pending.asMono(), Mono.empty());
        var first = service.handle(event).subscribe();
        service.handle(event).block();
        verify(webhooks, times(1)).reveal(any(), any(), any(), any(), anyString(), anyString(), anyString());
        pending.tryEmitError(new IllegalStateException());
        service.handle(event).block();
        verify(webhooks, times(2)).reveal(any(), any(), any(), any(), anyString(), anyString(), anyString());
        assertTrue(first.isDisposed());
    }

    @Test
    void concurrentRevealReactionsAreClearedAfterSuccessfulReveal() {
        prepare();
        service.activate(MESSAGE).block();
        var pending = Sinks.<Void>empty();
        when(webhooks.reveal(any(), any(), any(), any(), anyString(), anyString(), anyString()))
                .thenReturn(pending.asMono());
        var first = service.handle(event).subscribe();
        service.handle(event).block();
        verify(replacement, never()).removeReactions(any());

        pending.tryEmitEmpty();

        verify(webhooks, times(1)).reveal(any(), any(), any(), any(), anyString(), anyString(), anyString());
        verify(replacement, times(1)).removeReactions(Emoji.unicode("\uD83D\uDC41\uFE0F"));
        verify(replacement, never()).removeReactions(Emoji.unicode("\uD83D\uDE48"));
        verify(replacement, never()).removeAllReactions();
        assertTrue(first.isDisposed());
    }

    @Test
    void cleanupFailureDoesNotPreventRemovingOtherControlReaction() {
        prepare();
        service.activate(MESSAGE).block();
        service.handle(event).block();
        clearInvocations(replacement);
        var reaction = mock(Reaction.class);
        when(event.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        when(channel.getMessageById(MESSAGE, EntityRetrievalStrategy.REST)).thenReturn(Mono.just(replacement));
        when(replacement.getReactions()).thenReturn(List.of(reaction));
        when(reaction.selfReacted()).thenReturn(true);
        when(reaction.getEmoji()).thenReturn(Emoji.unicode("\uD83D\uDE48"));
        when(webhooks.hide(channel, BOT, replacement)).thenReturn(Mono.empty());
        when(replacement.removeReactions(Emoji.unicode("\uD83D\uDC41\uFE0F")))
                .thenReturn(Mono.error(new IllegalStateException()));

        service.handle(event).block();

        verify(replacement).removeReactions(Emoji.unicode("\uD83D\uDE48"));
    }

    @Test
    void failedReactionAndDiscardRemoveOriginal() {
        when(replacement.addReaction(any())).thenReturn(Mono.error(new IllegalStateException()));
        assertThrows(IllegalStateException.class, () -> prepare());
        service.activate(MESSAGE).block();
        service.handle(event).block();
        verifyNoInteractions(webhooks);

        when(replacement.addReaction(any())).thenReturn(Mono.empty());
        when(replacement.removeReactions(any())).thenReturn(Mono.empty());
        prepare();
        service.activate(MESSAGE).block();
        service.discard(replacement).block();
        service.handle(event).block();
        verifyNoInteractions(webhooks);
    }

    @Test
    void deletionAndPrivacyCleanupForgetEntries() {
        prepare();
        service.activate(MESSAGE).block();
        var deletion = mock(MessageDeleteEvent.class);
        when(deletion.getMessageId()).thenReturn(MESSAGE);
        service.onMessageDelete(deletion).block();
        service.handle(event).block();

        prepare();
        service.activate(MESSAGE).block();
        var leave = mock(MemberLeaveEvent.class);
        var user = mock(User.class);
        when(leave.getGuildId()).thenReturn(Snowflake.of(5));
        when(leave.getUser()).thenReturn(user);
        when(user.getId()).thenReturn(Snowflake.of(4));
        service.onMemberLeave(leave).block();
        service.handle(event).block();

        prepare();
        service.activate(MESSAGE).block();
        var guild = mock(GuildDeleteEvent.class);
        when(guild.getGuildId()).thenReturn(Snowflake.of(5));
        service.onGuildDelete(guild).block();
        service.handle(event).block();
        verifyNoInteractions(webhooks);
    }
}
