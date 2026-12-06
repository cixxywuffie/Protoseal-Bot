package com.cixtrowolf.protoseal.speech;

import discord4j.common.util.Snowflake;
import discord4j.core.object.entity.Member;
import discord4j.core.object.entity.Message;
import discord4j.core.object.entity.Webhook;
import discord4j.core.object.entity.channel.TextChannel;
import discord4j.core.spec.EmbedCreateSpec;
import discord4j.core.spec.MessageEditSpec;
import discord4j.core.spec.WebhookExecuteSpec;
import discord4j.core.spec.WebhookMessageEditSpec;
import discord4j.rest.util.AllowedMentions;
import discord4j.rest.util.Color;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
public class WebhookProxyService {
    private static final String WEBHOOK_NAME = "ProtoSeal speech";

    public Mono<Message> publish(TextChannel channel, Snowflake botId, Member author, String content) {
        return channel.getWebhooks()
                .filter(webhook -> webhook.getName().filter(WEBHOOK_NAME::equals).isPresent()
                        && webhook.getCreator().map(user -> user.getId().equals(botId)).orElse(false)
                        && webhook.getToken().isPresent())
                .next()
                .switchIfEmpty(Mono.defer(() -> channel.createWebhook(WEBHOOK_NAME)))
                .flatMap(webhook -> execute(webhook, author, content));
    }

    public Mono<Void> reveal(TextChannel channel, Snowflake botId, Snowflake webhookId, Snowflake messageId,
                             String authorName, String avatarUrl, String original) {
        var embed = EmbedCreateSpec.builder()
                .author(authorName, null, avatarUrl)
                .description(original)
                .color(Color.BLUE)
                .build();
        var spec = WebhookMessageEditSpec.create()
                .withEmbeds(embed)
                .withAllowedMentions(AllowedMentions.suppressAll());
        return channel.getWebhooks()
                .filter(webhook -> webhook.getId().equals(webhookId)
                        && webhook.getCreator().map(user -> user.getId().equals(botId)).orElse(false)
                        && webhook.getToken().isPresent())
                .next()
                .switchIfEmpty(Mono.error(new IllegalStateException("Speech webhook unavailable")))
                .flatMap(webhook -> webhook.editMessage(messageId, spec))
                .flatMap(message -> {
                    // The initial webhook message suppresses all embeds, including this one.
                    var flags = message.getFlags();
                    flags.remove(Message.Flag.SUPPRESS_EMBEDS);
                    return message.edit(MessageEditSpec.create().withFlags(flags));
                })
                .then();
    }

    public Mono<Void> hide(TextChannel channel, Snowflake botId, Message message) {
        return Mono.justOrEmpty(message.getWebhookId())
                .flatMap(webhookId -> channel.getWebhooks()
                        .filter(webhook -> webhook.getId().equals(webhookId)
                                && webhook.getName().filter(WEBHOOK_NAME::equals).isPresent()
                                && webhook.getCreator().map(user -> user.getId().equals(botId)).orElse(false)
                                && webhook.getToken().isPresent())
                        .next()
                        .switchIfEmpty(Mono.error(new IllegalStateException("Speech webhook unavailable"))))
                .flatMap(webhook -> {
                    var flags = message.getFlags();
                    flags.add(Message.Flag.SUPPRESS_EMBEDS);
                    return message.edit(MessageEditSpec.create().withFlags(flags))
                            .then(webhook.editMessage(message.getId(), WebhookMessageEditSpec.create()
                                    .withEmbeds()
                                    .withAllowedMentions(AllowedMentions.suppressAll())));
                })
                .then();
    }

    private Mono<Message> execute(Webhook webhook, Member author, String content) {
        var spec = WebhookExecuteSpec.create()
                .withContent(content)
                .withUsername(author.getDisplayName())
                .withAvatarUrl(author.getEffectiveAvatarUrl())
                .withAllowedMentions(AllowedMentions.suppressAll())
                .withFlags(Message.Flag.SUPPRESS_EMBEDS);
        return webhook.executeAndWait(spec);
    }
}
