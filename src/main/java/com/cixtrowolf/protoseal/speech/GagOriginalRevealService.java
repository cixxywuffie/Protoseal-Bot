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
import discord4j.core.object.entity.channel.TextChannel;
import discord4j.core.retriever.EntityRetrievalStrategy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

@Service
public class GagOriginalRevealService {
    private static final Logger LOGGER = LoggerFactory.getLogger(GagOriginalRevealService.class);
    private static final Emoji EYE = Emoji.unicode("\uD83D\uDC41\uFE0F");
    private static final Emoji HIDE = Emoji.unicode("\uD83D\uDE48");
    private static final Emoji DELETE = Emoji.unicode("\uD83D\uDCA3");
    private static final Duration RETENTION = Duration.ofMinutes(2);
    private static final int MAX_ENTRIES = 10000;

    private final GatewayDiscordClient client;
    private final WebhookProxyService webhooks;
    private final Scheduler scheduler;
    private final LongSupplier nanoTime;
    private final Map<Snowflake, Entry> entries = new HashMap<>();

    @Autowired
    public GagOriginalRevealService(GatewayDiscordClient client, WebhookProxyService webhooks) {
        this(client, webhooks, Schedulers.parallel());
        client.on(ReactionAddEvent.class, this::handle).subscribe();
        client.on(MessageDeleteEvent.class, this::onMessageDelete).subscribe();
        client.on(MemberLeaveEvent.class, this::onMemberLeave).subscribe();
        client.on(GuildDeleteEvent.class, this::onGuildDelete).subscribe();
    }

    GagOriginalRevealService(GatewayDiscordClient client, WebhookProxyService webhooks, Scheduler scheduler) {
        this(client, webhooks, scheduler, System::nanoTime);
    }

    GagOriginalRevealService(GatewayDiscordClient client, WebhookProxyService webhooks, Scheduler scheduler,
                             LongSupplier nanoTime) {
        this.client = client;
        this.webhooks = webhooks;
        this.scheduler = scheduler;
        this.nanoTime = nanoTime;
    }

    public Mono<Void> prepare(Message replacement, String guildId, String channelId,
                              Member author, String original) {
        return Mono.defer(() -> {
            Snowflake messageId = replacement.getId();
            Snowflake webhookId = replacement.getWebhookId()
                    .orElseThrow(() -> new IllegalStateException("Speech replacement has no webhook ID"));
            var entry = new Entry(guildId, channelId, author.getId().asString(), webhookId,
                    author.getDisplayName(), author.getEffectiveAvatarUrl(), original, nanoTime.getAsLong(),
                    replacement);
            synchronized (entries) {
                if (entries.size() >= MAX_ENTRIES || entries.containsKey(messageId)) {
                    return Mono.error(new IllegalStateException("Original message cache unavailable"));
                }
                entries.put(messageId, entry);
            }
            try {
                scheduler.schedule(() -> {
                    Entry removed = forget(messageId);
                    if (removed != null) removeTemporaryControls(removed.replacement).subscribe();
                }, RETENTION.toMillis(), TimeUnit.MILLISECONDS);
            } catch (RuntimeException error) {
                forget(messageId);
                throw error;
            }
            return replacement.addReaction(EYE)
                    .then(Mono.defer(() -> replacement.addReaction(DELETE)))
                    .onErrorResume(error -> {
                        forget(messageId);
                        return removeTemporaryControls(replacement).then(Mono.error(error));
                    });
        });
    }

    public Mono<Void> activate(Snowflake messageId) {
        return Mono.defer(() -> {
            ReactionAddEvent pending;
            synchronized (entries) {
                Entry entry = entries.get(messageId);
                if (entry == null) return Mono.empty();
                if (expired(entry)) {
                    entries.remove(messageId);
                    return removeTemporaryControls(entry.replacement);
                }
                entry.active = true;
                pending = entry.pendingDelete != null ? entry.pendingDelete : entry.pending;
                entry.pendingDelete = null;
                entry.pending = null;
            }
            return pending == null ? Mono.empty() : handle(pending);
        });
    }

    public Mono<Void> discard(Message replacement) {
        forget(replacement.getId());
        return removeTemporaryControls(replacement);
    }

    private Mono<Void> removeTemporaryControls(Message replacement) {
        return removeControlReaction(replacement, EYE)
                .then(removeControlReaction(replacement, HIDE))
                .then(removeControlReaction(replacement, DELETE));
    }

    private Mono<Void> removeControlReaction(Message replacement, Emoji emoji) {
        return Mono.defer(() -> replacement.removeReactions(emoji))
                .onErrorResume(error -> {
                    LOGGER.warn("Failed to remove gag control reactions messageId={} emoji={} errorType={}",
                            replacement.getId(), emoji, error.getClass().getSimpleName());
                    return Mono.empty();
                });
    }

    Mono<Void> handle(ReactionAddEvent event) {
        if (event.getGuildId().isEmpty() || event.getUserId().equals(client.getSelfId())) return Mono.empty();
        if (HIDE.equals(event.getEmoji())) return hide(event);
        if (DELETE.equals(event.getEmoji())) return delete(event);
        if (!event.getEmoji().asUnicodeEmoji()
                .map(emoji -> "\uD83D\uDC41".equals(emoji.getRaw().replace("\uFE0F", "")))
                .orElse(false)) return Mono.empty();
        Entry entry;
        synchronized (entries) {
            entry = entries.get(event.getMessageId());
            if (entry == null) return Mono.empty();
            if (expired(entry)) {
                entries.remove(event.getMessageId());
                return removeTemporaryControls(entry.replacement);
            }
            if (entry.deleting || !entry.guildId.equals(event.getGuildId().get().asString())
                    || !entry.channelId.equals(event.getChannelId().asString())) return Mono.empty();
            if (entry.inFlight) {
                if (!entry.revealed) entry.pending = event;
                return Mono.empty();
            }
            if (entry.revealed) return Mono.empty();
            if (!entry.active) {
                entry.pending = event;
                return Mono.empty();
            }
            entry.inFlight = true;
        }
        return event.getChannel().ofType(TextChannel.class)
                .switchIfEmpty(Mono.error(new IllegalStateException("Speech channel unavailable")))
                .flatMap(channel -> webhooks.reveal(channel, client.getSelfId(), entry.webhookId,
                        event.getMessageId(), entry.authorName, entry.avatarUrl, entry.original))
                .then(Mono.defer(() -> {
                    synchronized (entries) {
                        entry.revealed = true;
                    }
                    return restoreControl(entry.replacement, entry, HIDE)
                            .then(removeControlReaction(entry.replacement, EYE));
                }))
                .onErrorResume(error -> {
                    LOGGER.warn("Failed to reveal gag speech channelId={} messageId={} errorType={}",
                            event.getChannelId(), event.getMessageId(), error.getClass().getSimpleName());
                    return Mono.empty();
                })
                .then(Mono.defer(() -> finishTransition(event.getMessageId(), entry)))
                .doOnCancel(() -> releaseTransition(event.getMessageId(), entry));
    }

    private Mono<Void> delete(ReactionAddEvent event) {
        return Mono.defer(() -> {
            Entry entry;
            synchronized (entries) {
                entry = entries.get(event.getMessageId());
                if (entry == null) return Mono.empty();
                if (expired(entry)) {
                    entries.remove(event.getMessageId());
                    return removeTemporaryControls(entry.replacement);
                }
                if (!entry.guildId.equals(event.getGuildId().get().asString())
                        || !entry.channelId.equals(event.getChannelId().asString())) return Mono.empty();
                if (!entry.authorId.equals(event.getUserId().asString())) {
                    return removeUserReaction(entry.replacement, event.getUserId());
                }
                if (!entry.active) {
                    entry.pendingDelete = event;
                    return Mono.empty();
                }
                if (entry.deleting) return Mono.empty();
                entry.deleting = true;
            }
            return entry.replacement.delete()
                    .doOnSuccess(ignored -> forget(event.getMessageId()))
                    .onErrorResume(error -> {
                        LOGGER.warn("Failed to delete gag speech channelId={} messageId={} errorType={}",
                                event.getChannelId(), event.getMessageId(), error.getClass().getSimpleName());
                        return removeUserReaction(entry.replacement, event.getUserId());
                    })
                    .doFinally(signal -> {
                        synchronized (entries) {
                            if (entries.get(event.getMessageId()) == entry) entry.deleting = false;
                        }
                    });
        });
    }

    private Mono<Void> removeUserReaction(Message message, Snowflake userId) {
        return Mono.defer(() -> message.removeReaction(DELETE, userId))
                .onErrorResume(error -> {
                    LOGGER.warn("Failed to remove delete reaction messageId={} errorType={}",
                            message.getId(), error.getClass().getSimpleName());
                    return Mono.empty();
                });
    }

    private Mono<Void> hide(ReactionAddEvent event) {
        return Mono.defer(() -> {
            Entry entry;
            synchronized (entries) {
                entry = entries.get(event.getMessageId());
                if (entry == null) return Mono.empty();
                if (!entry.guildId.equals(event.getGuildId().get().asString())
                        || !entry.channelId.equals(event.getChannelId().asString()) || entry.deleting) {
                    return Mono.empty();
                }
                if (expired(entry)) {
                    entries.remove(event.getMessageId());
                    return removeTemporaryControls(entry.replacement);
                }
                if (entry.inFlight) {
                    entry.pendingHide = event;
                    return Mono.empty();
                }
                if (!entry.revealed) return Mono.empty();
                entry.inFlight = true;
            }
            return event.getChannel().ofType(TextChannel.class)
                    .switchIfEmpty(Mono.error(new IllegalStateException("Speech channel unavailable")))
                    .flatMap(channel -> channel.getMessageById(event.getMessageId(), EntityRetrievalStrategy.REST)
                            .filter(message -> message.getWebhookId().isPresent()
                                    && message.getReactions().stream()
                                    .anyMatch(reaction -> reaction.selfReacted() && HIDE.equals(reaction.getEmoji())))
                            .flatMap(message -> webhooks.hide(channel, client.getSelfId(), message)
                                    .then(Mono.defer(() -> {
                                        synchronized (entries) {
                                            entry.revealed = false;
                                        }
                                        return removeControlReaction(message, EYE)
                                                .then(removeControlReaction(message, HIDE))
                                                .then(restoreControl(message, entry, EYE));
                                    }))))
                    .onErrorResume(error -> {
                        LOGGER.warn("Failed to hide gag speech channelId={} messageId={} errorType={}",
                                event.getChannelId(), event.getMessageId(), error.getClass().getSimpleName());
                        return Mono.empty();
                    })
                    .then(Mono.defer(() -> finishTransition(event.getMessageId(), entry)))
                    .doOnCancel(() -> releaseTransition(event.getMessageId(), entry));
        });
    }

    private Mono<Void> restoreControl(Message message, Entry entry, Emoji emoji) {
        return Mono.defer(() -> {
            synchronized (entries) {
                if (entries.get(message.getId()) != entry || expired(entry)
                        || entry.deleting) return Mono.empty();
            }
            return message.addReaction(emoji)
                    .then(Mono.defer(() -> {
                        synchronized (entries) {
                            if (entries.get(message.getId()) == entry && !expired(entry)) return Mono.empty();
                        }
                        return removeControlReaction(message, emoji);
                    }))
                    .onErrorResume(error -> {
                        LOGGER.warn("Failed to add gag control reaction messageId={} emoji={} errorType={}",
                                message.getId(), emoji, error.getClass().getSimpleName());
                        return Mono.empty();
                    });
        });
    }

    private Mono<Void> finishTransition(Snowflake messageId, Entry entry) {
        ReactionAddEvent pending;
        synchronized (entries) {
            if (entries.get(messageId) != entry) return Mono.empty();
            entry.inFlight = false;
            pending = entry.pendingHide != null ? entry.pendingHide : entry.pending;
            entry.pendingHide = null;
            entry.pending = null;
        }
        return pending == null ? Mono.empty() : handle(pending);
    }

    private void releaseTransition(Snowflake messageId, Entry entry) {
        synchronized (entries) {
            if (entries.get(messageId) == entry) entry.inFlight = false;
        }
    }

    Mono<Void> onMessageDelete(MessageDeleteEvent event) {
        forget(event.getMessageId());
        return Mono.empty();
    }

    Mono<Void> onMemberLeave(MemberLeaveEvent event) {
        synchronized (entries) {
            entries.values().removeIf(entry -> entry.guildId.equals(event.getGuildId().asString())
                    && entry.authorId.equals(event.getUser().getId().asString()));
        }
        return Mono.empty();
    }

    Mono<Void> onGuildDelete(GuildDeleteEvent event) {
        if (!event.isUnavailable()) {
            synchronized (entries) {
                entries.values().removeIf(entry -> entry.guildId.equals(event.getGuildId().asString()));
            }
        }
        return Mono.empty();
    }

    private Entry forget(Snowflake messageId) {
        synchronized (entries) {
            return entries.remove(messageId);
        }
    }

    private boolean expired(Entry entry) {
        return nanoTime.getAsLong() - entry.createdAt >= RETENTION.toNanos();
    }

    private static final class Entry {
        private final String guildId;
        private final String channelId;
        private final String authorId;
        private final Snowflake webhookId;
        private final String authorName;
        private final String avatarUrl;
        private final String original;
        private final long createdAt;
        private final Message replacement;
        private boolean active;
        private boolean inFlight;
        private boolean revealed;
        private boolean deleting;
        private ReactionAddEvent pending;
        private ReactionAddEvent pendingHide;
        private ReactionAddEvent pendingDelete;

        private Entry(String guildId, String channelId, String authorId, Snowflake webhookId,
                      String authorName, String avatarUrl, String original, long createdAt, Message replacement) {
            this.guildId = guildId;
            this.channelId = channelId;
            this.authorId = authorId;
            this.webhookId = webhookId;
            this.authorName = authorName;
            this.avatarUrl = avatarUrl;
            this.original = original;
            this.createdAt = createdAt;
            this.replacement = replacement;
        }
    }
}
