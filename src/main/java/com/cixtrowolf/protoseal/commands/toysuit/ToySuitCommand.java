package com.cixtrowolf.protoseal.commands.toysuit;

import com.cixtrowolf.protoseal.commands.SlashCommandInterface;
import com.cixtrowolf.protoseal.listeners.ToySuitButtonListener;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Action;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Rank;
import discord4j.core.event.domain.interaction.ChatInputInteractionEvent;
import discord4j.core.object.command.ApplicationCommandInteractionOption;
import discord4j.core.object.component.ActionRow;
import discord4j.core.object.component.Button;
import discord4j.core.object.entity.User;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.Locale;
import java.util.Optional;

@Component
public class ToySuitCommand implements SlashCommandInterface {
    private static final Logger LOGGER = LoggerFactory.getLogger(ToySuitCommand.class);
    private final ToySuitService service;

    public ToySuitCommand(ToySuitService service) {
        this.service = service;
    }

    @Override
    public String getName() {
        return "toysuit";
    }

    @Override
    public Mono<Void> handle(ChatInputInteractionEvent event) {
        var guildId = event.getInteraction().getGuildId();
        if (guildId.isEmpty()) {
            return event.reply("This command can only be used in a server.").withEphemeral(true);
        }

        String actionValue = option(event, "action");
        String rankValue = option(event, "rank");
        Action action;
        Rank rank;
        try {
            action = actionValue == null ? null : Action.valueOf(actionValue.toUpperCase(Locale.ROOT));
            rank = rankValue == null ? null : Rank.valueOf(rankValue.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return event.reply("Select a valid Toy Suit action and rank.").withEphemeral(true);
        }
        if (action == null) {
            return event.reply("You must select apply or remove.").withEphemeral(true);
        }
        if (action == Action.APPLY && rank == null) {
            return event.reply("Select a rank when applying a Toy Suit.").withEphemeral(true);
        }
        if (action == Action.REMOVE && rank != null) {
            return event.reply("Do not select a rank when removing a Toy Suit.").withEphemeral(true);
        }

        return event.getOption("target")
                .flatMap(ApplicationCommandInteractionOption::getValue)
                .map(value -> value.asUser()
                        .map(Optional::of).defaultIfEmpty(Optional.empty())
                        .flatMap(target -> target.isPresent()
                                ? prepare(event, guildId.get().asString(), target.get(), action, rank)
                                : event.reply("Could not find that target user.").withEphemeral(true)))
                .orElseGet(() -> event.reply("You must specify a target user.").withEphemeral(true));
    }

    private String option(ChatInputInteractionEvent event, String name) {
        return event.getOption(name).flatMap(ApplicationCommandInteractionOption::getValue)
                .map(value -> value.asString()).orElse(null);
    }

    private Mono<Void> prepare(ChatInputInteractionEvent event, String guildId, User target,
                               Action action, Rank rank) {
        String actorId = event.getInteraction().getUser().getId().asString();
        String channelId = event.getInteraction().getChannelId().asString();
        return event.deferReply().withEphemeral(true)
                .then(event.getInteraction().getGuild().map(guild -> guild.getName())
                        .onErrorReturn("Unknown server").defaultIfEmpty("Unknown server"))
                .flatMap(serverName -> Mono.fromCallable(() -> service.prepare(
                                guildId, target.getId().asString(), actorId, channelId, action, rank))
                        .subscribeOn(Schedulers.boundedElastic())
                        .flatMap(preparation -> {
                            if (preparation.result() != null) {
                                return event.editReply(ToySuitButtonListener.resultMessage(preparation.result())).then();
                            }
                            String token = preparation.token();
                            String warning = warning(action, rank, target.getMention(),
                                    event.getInteraction().getUser().getMention(), serverName, guildId);
                            ActionRow buttons = ActionRow.of(
                                    Button.danger("toysuit:confirm:" + token, "Confirm"),
                                    Button.secondary("toysuit:cancel:" + token, "Cancel"));
                            if (!preparation.targetConfirmation()) {
                                return event.editReply().withContent(warning).withComponents(buttons).then()
                                        .onErrorResume(error -> {
                                            LOGGER.error("Failed to display toy suit confirmation", error);
                                            return cancel(token).then(Mono.error(error));
                                        });
                            }
                            return target.getPrivateChannel()
                                    .flatMap(channel -> channel.createMessage()
                                            .withContent(warning).withComponents(buttons))
                                    .switchIfEmpty(Mono.error(new IllegalStateException("DM unavailable")))
                                    .thenReturn("Toy Suit confirmation sent privately to " + target.getMention() + ".")
                                    .onErrorResume(error -> cancel(token)
                                            .thenReturn("I could not send the target a DM. The Toy Suit request was cancelled.")
                                            .onErrorReturn("I could not send the target a DM or cancel the request. "
                                                    + "It will expire in 5 minutes."))
                                    .flatMap(message -> event.editReply(message)
                                            .then());
                        }))
                .onErrorResume(error -> {
                    LOGGER.error("Failed to prepare toy suit request guildId={} actorId={} targetId={}",
                            guildId, actorId, target.getId(), error);
                    return event.editReply("The Toy Suit request could not be completed. "
                                + "Check the current state before retrying.")
                        .then();
                });
    }

    private Mono<Void> cancel(String token) {
        return Mono.fromRunnable(() -> service.cancel(token))
                .subscribeOn(Schedulers.boundedElastic()).then();
    }

    static String warning(Action action, Rank rank, String target, String actor, String serverName, String guildId) {
        String context = "**Target:** " + target + "\n**Requested by:** " + actor
                + "\n**Server:** " + serverName + " (ID: " + guildId + ")\n"
                + "**Expires:** 5 minutes after the request was created.\n\n";
        if (action == Action.REMOVE) {
            return "**Confirm Toy Suit removal**\n" + context
                    + "Normal removal restores the restraints saved before the Toy Suit was applied. "
                    + "`/safeword` instead clears all restraints without restoration.";
        }
        String additional = switch (rank) {
            case ALPHA -> "";
            case BETA -> "; arms: front cuffs; legs: taut cuffs";
            case OMEGA -> "; arms: armbinder; legs: spreader bar";
        };
        return "**Confirm Toy Suit activation — " + rank.name() + "**\n" + context
                + "**Preset:** suit; gag: ballgag; hood: drone; mitts: default; collar: rubber"
                + additional + ". All remaining restraints are disabled.\n\n"
                + "The gag type and intensity can be modified, but the gag cannot be removed. "
                + "No other changes are allowed. The wearer cannot remove the Toy Suit except with `/safeword`. "
                + "`/safeword` clears all restraints without restoration; previous restraints are restored "
                + "only on normal removal.";
    }
}
