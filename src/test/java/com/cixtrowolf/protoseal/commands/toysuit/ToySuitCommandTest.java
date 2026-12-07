package com.cixtrowolf.protoseal.commands.toysuit;

import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Action;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Rank;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToySuitCommandTest {
    @Test
    void activationWarningsDescribeEachPresetAndSafetyConsequences() {
        for (Rank rank : Rank.values()) {
            String warning = ToySuitCommand.warning(Action.APPLY, rank, "<@1>", "<@2>", "Example", "3");
            for (String expected : new String[] {rank.name(), "<@1>", "<@2>", "Example", "3",
                    "5 minutes", "suit", "ballgag", "drone", "default", "rubber",
                    "remaining restraints are disabled", "gag type and intensity",
                    "gag cannot be removed", "No other changes", "wearer cannot remove",
                    "`/safeword`", "without restoration", "only on normal removal"}) {
                assertTrue(warning.contains(expected), rank + " missing: " + expected);
            }
            if (rank == Rank.BETA) {
                assertTrue(warning.contains("front cuffs"));
                assertTrue(warning.contains("taut cuffs"));
            } else if (rank == Rank.OMEGA) {
                assertTrue(warning.contains("armbinder"));
                assertTrue(warning.contains("spreader bar"));
            } else {
                assertFalse(warning.contains("arms:"));
                assertFalse(warning.contains("legs:"));
            }
        }
    }

    @Test
    void removalWarningExplainsRestorationAndSafeword() {
        String warning = ToySuitCommand.warning(Action.REMOVE, null, "<@1>", "<@2>", "Example", "3");
        assertTrue(warning.contains("<@1>"));
        assertTrue(warning.contains("<@2>"));
        assertTrue(warning.contains("Example"));
        assertTrue(warning.contains("5 minutes"));
        assertTrue(warning.contains("restores the restraints"));
        assertTrue(warning.contains("`/safeword`"));
        assertTrue(warning.contains("without restoration"));
    }
}
