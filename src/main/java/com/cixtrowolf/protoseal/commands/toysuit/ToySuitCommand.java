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
import discord4j.core.spec.EmbedCreateSpec;
import discord4j.rest.util.Color;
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
    private static final int WARNING_COLOR = 0xE67E22;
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
        Long minutes = event.getOption("minutes").flatMap(ApplicationCommandInteractionOption::getValue)
                .map(value -> value.asLong()).orElse(null);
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
        if (minutes != null && (action != Action.APPLY || minutes < 1 || minutes > 43200)) {
            return event.reply("Minutes is only available for apply and must be between 1 and 43200.")
                    .withEphemeral(true);
        }

        return event.getOption("target")
                .flatMap(ApplicationCommandInteractionOption::getValue)
                .map(value -> value.asUser()
                        .map(Optional::of).defaultIfEmpty(Optional.empty())
                        .flatMap(target -> target.isPresent()
                                ? prepare(event, guildId.get().asString(), target.get(), action, rank, minutes)
                                : event.reply("Could not find that target user.").withEphemeral(true)))
                .orElseGet(() -> event.reply("You must specify a target user.").withEphemeral(true));
    }

    private String option(ChatInputInteractionEvent event, String name) {
        return event.getOption(name).flatMap(ApplicationCommandInteractionOption::getValue)
                .map(value -> value.asString()).orElse(null);
    }

    private Mono<Void> prepare(ChatInputInteractionEvent event, String guildId, User target,
                               Action action, Rank rank, Long minutes) {
        String actorId = event.getInteraction().getUser().getId().asString();
        String channelId = event.getInteraction().getChannelId().asString();
        return event.deferReply().withEphemeral(true)
                .then(event.getInteraction().getGuild().map(guild -> guild.getName())
                        .onErrorReturn("Unknown server").defaultIfEmpty("Unknown server"))
                .flatMap(serverName -> Mono.fromCallable(() -> service.prepare(
                                guildId, target.getId().asString(), actorId, channelId, action, rank, minutes))
                        .subscribeOn(Schedulers.boundedElastic())
                        .flatMap(preparation -> {
                            if (preparation.result() != null) {
                                return event.editReply(ToySuitButtonListener.resultMessage(preparation.result())).then();
                            }
                            String token = preparation.token();
                            EmbedCreateSpec warning = warning(action, rank, target.getMention(),
                                    event.getInteraction().getUser().getMention(), serverName, guildId, minutes);
                            ActionRow buttons = ActionRow.of(
                                    Button.danger("toysuit:confirm:" + token, "Confirm"),
                                    Button.secondary("toysuit:cancel:" + token, "Cancel"));
                            if (!preparation.targetConfirmation()) {
                                return event.editReply().withEmbeds(warning).withComponents(buttons).then()
                                        .onErrorResume(error -> {
                                            LOGGER.error("Failed to display toy suit confirmation", error);
                                            return cancel(token).then(Mono.error(error));
                                        });
                            }
                            return target.getPrivateChannel()
                                    .flatMap(channel -> channel.createMessage()
                                            .withEmbeds(warning).withComponents(buttons))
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

    static EmbedCreateSpec warning(Action action, Rank rank, String target, String actor,
                                   String serverName, String guildId, Long minutes) {
        String context = "**Target:** " + target + "\n**Requested by:** " + actor
                + "\n**Server:** " + serverName + " (ID: " + guildId + ")";
        var embed = EmbedCreateSpec.builder()
                .color(Color.of(WARNING_COLOR))
                .description(context);
        if (action == Action.REMOVE) {
            return embed.title("Confirm Toy Suit removal")
                    .addField("Restoration", "Normal removal restores the restraints and gag preference saved "
                            + "before the Toy Suit was applied, including `/confine` and `/encase`.", false)
                    .addField("Safety", "`/safeword` instead clears all restraints without restoration.", false)
                    .footer("This request expires 5 minutes after it was created.", null)
                    .build();
        }
        String additional = switch (rank) {
            case ALPHA -> "";
            case BETA -> "\n**Arms:** front cuffs\n**Legs:** taut cuffs";
            case OMEGA -> "\n**Arms:** armbinder\n**Legs:** spreader bar";
        };
        return embed.title("Confirm Toy Suit activation — " + rank.name())
                .addField("Active restraints", "**Suit:** toy suit " + rank.name()
                        + "\n**Gag:** ballgag\n**Hood:** drone\n**Mitts:** default\n**Collar:** rubber"
                        + additional, false)
                .addField("Restrictions", "All remaining restraints are disabled on activation. `/confine` and "
                        + "`/encase` can be changed while the Toy Suit is active. The gag type and intensity "
                        + "can be modified, but the gag cannot be removed. Other restraint changes are blocked. "
                        + "Locks and timelocks cannot be changed while the Toy Suit is active.", false)
                .addField("Safety and restoration", "The wearer cannot remove their own Toy Suit except with "
                        + "`/safeword`. `/safeword` clears all restraints without restoration. Previous restraints "
                        + "and the gag preference, including `/confine` and `/encase`, are restored on normal removal "
                        + "or automatic expiry. " + (minutes == null
                        ? "No timelock: an authorized person can request removal."
                        : "Timelock: **" + minutes + " minutes** starting on confirmation. No one can remove "
                                + "the Toy Suit early except with `/safeword`."), false)
                .footer("This request expires 5 minutes after it was created.", null)
                .build();
    }
}
