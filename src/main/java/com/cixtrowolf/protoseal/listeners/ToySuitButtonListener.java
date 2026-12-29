package com.cixtrowolf.protoseal.listeners;

import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Result;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Response;
import discord4j.common.util.Snowflake;
import discord4j.core.GatewayDiscordClient;
import discord4j.core.event.domain.interaction.ButtonInteractionEvent;
import discord4j.core.object.entity.channel.MessageChannel;
import discord4j.core.spec.MessageCreateSpec;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@Component
public class ToySuitButtonListener {
    private static final String PREFIX = "toysuit:";
    private static final Logger LOGGER = LoggerFactory.getLogger(ToySuitButtonListener.class);
    private final ToySuitService service;
    private final GatewayDiscordClient client;

    public ToySuitButtonListener(ToySuitService service, GatewayDiscordClient client) {
        this.service = service;
        this.client = client;
        client.on(ButtonInteractionEvent.class, this::handle).subscribe();
    }

    Mono<Void> handle(ButtonInteractionEvent event) {
        String customId = event.getCustomId();
        if (!customId.startsWith(PREFIX)) return Mono.empty();
        String[] parts = customId.split(":", -1);
        if (parts.length != 3 || parts[2].isBlank()
                || !("confirm".equals(parts[1]) || "cancel".equals(parts[1]))) {
            return event.reply("Invalid Toy Suit request.").withEphemeral(true);
        }
        return event.deferEdit().then(Mono.fromCallable(() -> service.respond(parts[2],
                        event.getInteraction().getUser().getId().asString(), "confirm".equals(parts[1])))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(response -> {
                    if (response.result() == Result.NOT_CONFIRMING_USER) {
                        return event.createFollowup(resultMessage(response.result())).withEphemeral(true).then();
                    }
                    if (response.result() == Result.APPLIED) {
                        return publishMessage(response, transformationMessage(response.targetId()))
                                .flatMap(published -> event.editReply()
                                        .withContent(published ? "Toy Suit activated. The transformation was posted in the original channel."
                                                : "Toy Suit activated, but the transformation could not be posted in the original channel.")
                                        .withEmbeds().withComponents().then());
                    }
                    if (response.result() == Result.REMOVED) {
                        return publishMessage(response, removalMessage(response.targetId()))
                                .flatMap(published -> event.editReply()
                                        .withContent(published ? "Toy Suit removed. The release was posted in the original channel."
                                                : "Toy Suit removed, but the release could not be posted in the original channel.")
                                        .withEmbeds().withComponents().then());
                    }
                    if (response.result() == Result.CANCELLED && response.channelId() != null) {
                        return publishMessage(response, escapeMessage(response.targetId()))
                                .flatMap(published -> event.editReply()
                                        .withContent(published
                                                ? "Toy Suit request cancelled. No restraints were changed."
                                                : "Toy Suit request cancelled. No restraints were changed, "
                                                        + "but the cancellation could not be posted in the original channel.")
                                        .withEmbeds().withComponents().then());
                    }
                    return event.editReply().withContent(resultMessage(response.result())).withEmbeds().withComponents().then();
                })
                .onErrorResume(error -> {
                    LOGGER.error("Failed to process toy suit confirmation", error);
                    return event.createFollowup("The Toy Suit request could not be processed or displayed. "
                                + "Check the current state before retrying.")
                        .withEphemeral(true).then();
                }));
    }

    Mono<Boolean> publishMessage(Response response, String content) {
        return client.getChannelById(Snowflake.of(response.channelId()))
                .ofType(MessageChannel.class)
                .flatMap(channel -> channel.createMessage(MessageCreateSpec.builder()
                        .content(content).build()).thenReturn(true))
                .switchIfEmpty(Mono.just(false))
                .onErrorResume(error -> {
                    LOGGER.warn("Unable to post toy suit outcome channelId={} targetId={}",
                            response.channelId(), response.targetId(), error);
                    return Mono.just(false);
                });
    }

    static String transformationMessage(String targetId) {
        return "The Toy Suit envelops <@" + targetId + "> in latex, transforming them into a drone. "
                + "The drone stands ready, awaiting its master's instructions.";
    }

    static String escapeMessage(String targetId) {
        return "<@" + targetId + "> escapes the Toy Suit, fleeing their transformation into a latex toy.";
    }

    public static String removalMessage(String targetId) {
        return "The Toy Suit unlocks and peels away from <@" + targetId
                + ">, releasing them from their latex drone transformation as their previous restraints return.";
    }

    public static String resultMessage(Result result) {
        return switch (result) {
            case APPLIED -> "Toy Suit activated.";
            case REMOVED -> "Toy Suit removed. The previous restraints were restored.";
            case ALREADY_ACTIVE -> "That Toy Suit rank is already active.";
            case DIFFERENT_ACTIVE -> "A different Toy Suit rank is already active; remove it first.";
            case NOT_ACTIVE -> "That user does not have an active Toy Suit.";
            case SELF_REMOVAL -> "The wearer cannot normally remove their own Toy Suit. `/safeword` clears all restraints without restoration.";
            case LOCKED -> "The Toy Suit action could not be completed because restraints are locked.";
            case TIMELOCKED -> "The Toy Suit is timelocked until it expires. `/safeword` clears it immediately without restoration.";
            case CONSENT_DENIED -> "The Toy Suit action is not permitted by the current consent settings.";
            case SELF_REPLACEMENT -> "In public mode you cannot replace your own active restraints with a Toy Suit.";
            case EXPIRED -> "This Toy Suit request has expired.";
            case NOT_FOUND -> "This Toy Suit request is no longer active.";
            case NOT_CONFIRMING_USER -> "Only the designated user can confirm or cancel this Toy Suit request.";
            case CANCELLED -> "Toy Suit request cancelled. No restraints were changed.";
        };
    }
}
