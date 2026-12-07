package com.cixtrowolf.protoseal.listeners;

import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Result;
import discord4j.core.GatewayDiscordClient;
import discord4j.core.event.domain.interaction.ButtonInteractionEvent;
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

    public ToySuitButtonListener(ToySuitService service, GatewayDiscordClient client) {
        this.service = service;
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
                .flatMap(result -> result == Result.NOT_CONFIRMING_USER
                        ? event.createFollowup(resultMessage(result)).withEphemeral(true).then()
                        : event.editReply().withContent(resultMessage(result)).withComponents().then())
                .onErrorResume(error -> {
                    LOGGER.error("Failed to process toy suit confirmation", error);
                    return event.createFollowup("The Toy Suit request could not be processed or displayed. "
                                + "Check the current state before retrying.")
                        .withEphemeral(true).then();
                }));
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
            case CONSENT_DENIED -> "The Toy Suit action is not permitted by the current consent settings.";
            case EXPIRED -> "This Toy Suit request has expired.";
            case NOT_FOUND -> "This Toy Suit request is no longer active.";
            case NOT_CONFIRMING_USER -> "Only the designated user can confirm or cancel this Toy Suit request.";
            case CANCELLED -> "Toy Suit request cancelled. No restraints were changed.";
        };
    }
}
