package com.cixtrowolf.protoseal.commands.toysuit;

import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Action;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Rank;
import discord4j.core.spec.EmbedCreateSpec;
import discord4j.core.spec.EmbedCreateFields;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToySuitCommandTest {
    @Test
    void activationWarningsDescribeEachPresetAndSafetyConsequences() {
        for (Rank rank : Rank.values()) {
            EmbedCreateSpec warning = ToySuitCommand.warning(Action.APPLY, rank, "<@1>", "<@2>", "Example", "3", null);
            assertTrue(warning.title().get().contains(rank.name()));
            for (String expected : new String[] {"<@1>", "<@2>", "Example", "3"}) {
                assertTrue(warning.description().get().contains(expected));
            }
            EmbedCreateFields.Footer footer = warning.footer();
            assertTrue(footer.text().contains("5 minutes"));
            assertEquals(3, warning.fields().size());

            String preset = field(warning, "Active restraints");
            for (String expected : new String[] {"toy suit " + rank.name(), "ballgag", "drone", "default", "rubber"}) {
                assertTrue(preset.contains(expected), rank + " missing: " + expected);
            }
            if (rank == Rank.BETA) {
                assertTrue(preset.contains("front cuffs"));
                assertTrue(preset.contains("taut cuffs"));
            } else if (rank == Rank.OMEGA) {
                assertTrue(preset.contains("armbinder"));
                assertTrue(preset.contains("spreader bar"));
            } else {
                assertFalse(preset.contains("Arms"));
                assertFalse(preset.contains("Legs"));
            }
            String restrictions = field(warning, "Restrictions");
            assertTrue(restrictions.contains("remaining restraints are disabled"));
            assertTrue(restrictions.contains("`/confine`"));
            assertTrue(restrictions.contains("`/encase`"));
            assertTrue(restrictions.contains("gag type and intensity"));
            assertTrue(restrictions.contains("gag cannot be removed"));
            assertTrue(restrictions.contains("Locks and timelocks cannot be changed"));
            String safety = field(warning, "Safety and restoration");
            assertTrue(safety.contains("wearer cannot remove"));
            assertTrue(safety.contains("`/safeword`"));
            assertTrue(safety.contains("without restoration"));
            assertTrue(safety.contains("automatic expiry"));
            assertTrue(safety.contains("`/confine`"));
            assertTrue(safety.contains("`/encase`"));
        }
    }

    @Test
    void removalWarningExplainsRestorationAndSafeword() {
        EmbedCreateSpec warning = ToySuitCommand.warning(Action.REMOVE, null, "<@1>", "<@2>", "Example", "3", null);
        assertTrue(warning.title().get().contains("removal"));
        assertTrue(warning.description().get().contains("<@1>"));
        assertTrue(warning.description().get().contains("<@2>"));
        assertTrue(warning.description().get().contains("Example"));
        EmbedCreateFields.Footer footer = warning.footer();
        assertTrue(footer.text().contains("5 minutes"));
        assertTrue(field(warning, "Restoration").contains("restores the restraints"));
        assertTrue(field(warning, "Restoration").contains("`/confine`"));
        assertTrue(field(warning, "Restoration").contains("`/encase`"));
        assertTrue(field(warning, "Safety").contains("`/safeword`"));
        assertTrue(field(warning, "Safety").contains("without restoration"));
    }

    @Test
    void timelockWarningExplainsDurationAndEarlyRelease() {
        var warning = ToySuitCommand.warning(Action.APPLY, Rank.ALPHA, "<@1>", "<@2>", "Example", "3", 60L);
        String safety = field(warning, "Safety and restoration");
        assertTrue(safety.contains("60 minutes"));
        assertTrue(safety.contains("starting on confirmation"));
        assertTrue(safety.contains("No one can remove"));
        assertTrue(safety.contains("`/safeword`"));
    }

    private String field(EmbedCreateSpec embed, String name) {
        return embed.fields().stream().filter(field -> field.name().equals(name))
                .findFirst().orElseThrow().value();
    }
}
