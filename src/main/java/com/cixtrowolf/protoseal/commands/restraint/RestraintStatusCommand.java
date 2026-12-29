package com.cixtrowolf.protoseal.commands.restraint;

import discord4j.core.event.domain.interaction.ChatInputInteractionEvent;
import discord4j.core.object.command.ApplicationCommandInteractionOption;
import discord4j.core.object.entity.User;
import discord4j.core.spec.EmbedCreateSpec;
import discord4j.rest.util.Color;
import com.cixtrowolf.protoseal.commands.SlashCommandInterface;
import com.cixtrowolf.protoseal.persistence.consent.ConsentService;
import com.cixtrowolf.protoseal.persistence.restraint.RestraintState;
import com.cixtrowolf.protoseal.persistence.restraint.RestraintStateService;
import com.cixtrowolf.protoseal.model.restraint.RestraintZone;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.List;
import java.time.Duration;
import java.time.Instant;

@Component
public class RestraintStatusCommand implements SlashCommandInterface {

    private static final Logger LOGGER = LoggerFactory.getLogger(RestraintStatusCommand.class);
    private static final int EMBED_COLOR = 0x9B59B6;

    private final RestraintStateService restraintStateService;
    public RestraintStatusCommand(RestraintStateService restraintStateService) {
        this.restraintStateService = restraintStateService;
    }

    @Override
    public String getName() {
        return "rdstatus";
    }

    @Override
    public Mono<Void> handle(ChatInputInteractionEvent event) {
        var guildId = event.getInteraction().getGuildId();
        if (guildId.isEmpty()) {
            return event.reply("This command can only be used in a server.").withEphemeral(true);
        }

        Mono<User> target = event.getOption("target")
                .flatMap(ApplicationCommandInteractionOption::getValue)
                .map(value -> value.asUser())
                .orElse(Mono.just(event.getInteraction().getUser()));

        return target.flatMap(user -> Mono.fromCallable(() -> restraintStateService.getStatus(
                        guildId.get().asString(), user.getId().asString()))
                .subscribeOn(Schedulers.boundedElastic())
                .doOnNext(status -> LOGGER.debug(
                        "Restraint status loaded guildId={} requesterId={} targetId={} activeStates={} consentMode={}",
                        guildId.get(), event.getInteraction().getUser().getId(), user.getId(),
                        status.states().size(), status.consent().mode()))
                .flatMap(status -> event.reply()
                        .withEmbeds(createStatusEmbed(user, status))));
    }

    EmbedCreateSpec createStatusEmbed(User user, RestraintStateService.StatusSnapshot status) {
        List<RestraintState> states = status.states();
        var embed = EmbedCreateSpec.builder()
                .color(Color.of(EMBED_COLOR))
                .title("Active restraints")
                .description("Status for " + user.getMention());

        embed.addField("🤝 Consent", formatConsent(status.consent()), false);
        embed.addField("Gag speech preference", status.intensity().name().toLowerCase(java.util.Locale.ROOT), false);
        status.toySuit().ifPresent(rank -> embed.addField("Toy suit: " + rank.name(),
                "Toy suit components cannot be changed individually. `/confine` and `/encase` can be changed. "
                        + "The gag type and intensity may be changed, but the gag cannot be removed. "
                        + "`/safeword` remains available.", false));

        var activeLock = states.stream()
                .filter(RestraintState::isLocked)
                .findFirst();
        if (status.toySuit().isPresent()) {
            embed.addField("🔐 Lock status", status.toySuitExpiresAt()
                    .map(expiry -> "**Timed toy suit lock** — expires <t:" + expiry.getEpochSecond() + ":R>")
                    .orElse("**Toy suit lock**")
                    + activeLock.map(state -> "\n" + formatLock(state)).orElse(""), false);
        } else if (activeLock.isPresent()) {
            embed.addField("🔐 Lock status", formatLock(activeLock.get()), false);
        } else if (!states.isEmpty()) {
            embed.addField("🔓 Lock status", "Unlocked", false);
        }

        if (states.isEmpty()) {
            return embed.addField("Status", "✅ No active restraints.", false).build();
        }

        states.forEach(state -> embed.addField(
                state.getZone().getEmoji() + " " + state.getZone().getDisplayName(),
                formatRestraint(state),
                true));

        return embed.build();
    }

    private String formatRestraint(RestraintState state) {
        if (state.getZone() == RestraintZone.LEASH
                && state.getName().startsWith("held by <@")) {
            return "Type " + state.getName();
        }
        return "Type `" + state.getName() + "`";
    }

    private String formatLock(RestraintState state) {
        String value = state.getLockType().getEmoji() + " **" + state.getLockType().getDisplayName()
                + "** by <@" + state.getLockedByUserId() + ">";
        if (state.getLockExpiresAt() == null) return value;
        long seconds = Math.max(0, Duration.between(Instant.now(), state.getLockExpiresAt()).toSeconds());
        long hours = seconds / 3600;
        long minutes = (seconds % 3600 + 59) / 60;
        return value + " — " + (hours > 0 ? hours + "h " : "") + minutes + "m remaining";
    }

    private String formatConsent(ConsentService.ConsentStatus consent) {
        return switch (consent.mode()) {
            case ASK -> "🙋 **Ask** — restraint and lock changes requested by others require this user's approval.";
            case EXPOSED -> "🌐 **Exposed** — other users may manage their restraints and locks.";
            case PUBLIC -> "📢 **Public** — others may manage their restraints and locks, "
                    + "but this user cannot remove their own restraints.";
            case OWNER -> "👤 **Owner** — only "
                    + (consent.ownerUserId() == null ? "the selected owner" : "<@" + consent.ownerUserId() + ">")
                    + " may manage their restraints and locks.";
            case DISABLED -> "⛔ **Disabled** — restraint interactions are disabled; `/safeword` remains available.";
        };
    }

}
