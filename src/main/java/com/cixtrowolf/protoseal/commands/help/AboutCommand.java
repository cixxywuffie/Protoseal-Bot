package com.cixtrowolf.protoseal.commands.help;

import com.cixtrowolf.protoseal.commands.SlashCommandInterface;
import discord4j.core.event.domain.interaction.ChatInputInteractionEvent;
import discord4j.core.spec.EmbedCreateSpec;
import discord4j.rest.util.Color;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

@Component
public class AboutCommand implements SlashCommandInterface {

    private static final int EMBED_COLOR = 0x9B59B6;
    private static final String SOURCE_URL = "https://github.com/cixxywuffie/kinksterBot";
    private static final String AUTHOR_URL = "https://bsky.app/profile/cixtrowolf.com";

    private final VersionService versionService;

    public AboutCommand(VersionService versionService) {
        this.versionService = versionService;
    }

    @Override
    public String getName() {
        return "about";
    }

    @Override
    public Mono<Void> handle(ChatInputInteractionEvent event) {
        return event.deferReply().withEphemeral(true)
                .then(versionService.checkForUpdates())
                .flatMap(update -> event.editReply().withEmbeds(createEmbed(update)).then());
    }

    private EmbedCreateSpec createEmbed(VersionService.UpdateCheck update) {
        var embed = EmbedCreateSpec.builder()
                .color(Color.of(EMBED_COLOR))
                .title("About ProtoSeal")
                .description("A consent-focused Discord bot for adult restraint roleplay. "
                        + "ProtoSeal provides consent controls, owner invitations, restraints, locks and a safeword.")
                .addField("Source code", "[View the repository](" + SOURCE_URL + ")", false)
                .addField("Author", "[CixtroWolf](" + AUTHOR_URL + ")", true)
                .addField("License", "GNU AGPL-3.0", true)
                .addField("Version", versionService.currentVersion(), true)
                .addField("Updates", update.message(), false)
                .footer("Use ProtoSeal only between consenting adults.", null)
                .build();
        return embed;
    }
}
