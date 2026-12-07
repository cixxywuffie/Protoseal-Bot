package com.cixtrowolf.protoseal.commands.restraint;

import com.cixtrowolf.protoseal.model.restraint.GagIntensity;
import com.cixtrowolf.protoseal.model.restraint.RestraintLockType;
import com.cixtrowolf.protoseal.model.restraint.RestraintZone;
import com.cixtrowolf.protoseal.persistence.consent.ConsentMode;
import com.cixtrowolf.protoseal.persistence.consent.ConsentService;
import com.cixtrowolf.protoseal.persistence.restraint.RestraintState;
import com.cixtrowolf.protoseal.persistence.restraint.RestraintStateService;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Rank;
import discord4j.core.object.entity.User;
import discord4j.core.spec.EmbedCreateSpec;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RestraintStatusCommandTest {
    private final RestraintStatusCommand command = new RestraintStatusCommand(mock(RestraintStateService.class));

    @Test
    void toySuitShowsItsLockInsteadOfUnlocked() {
        var embed = status(List.of(state()), Optional.of(Rank.ALPHA));
        assertEquals("**Toy suit lock**", field(embed, "🔐 Lock status"));
        assertFalse(embed.fields().stream().anyMatch(field -> field.name().equals("🔓 Lock status")));
        assertTrue(field(embed, "Toy suit: ALPHA").contains("gag"));
        assertTrue(field(embed, "Toy suit: ALPHA").contains("`/confine`"));
        assertTrue(field(embed, "Toy suit: ALPHA").contains("`/encase`"));
    }

    @Test
    void toySuitDoesNotHideAnActualLock() {
        var state = state();
        state.applyTimelock("locker", Instant.now().plusSeconds(120));
        String value = field(status(List.of(state), Optional.of(Rank.BETA)), "🔐 Lock status");
        assertTrue(value.contains("Toy suit lock"));
        assertTrue(value.contains("locker"));
        assertTrue(value.contains("remaining"));
    }

    @Test
    void toySuitShowsTimelockExpiry() {
        var user = mock(User.class);
        when(user.getMention()).thenReturn("<@user>");
        var snapshot = new RestraintStateService.StatusSnapshot(List.of(state()),
                new ConsentService.ConsentStatus(ConsentMode.SELF_ONLY, null), GagIntensity.DEFAULT,
                Optional.of(Rank.ALPHA), Optional.of(Instant.ofEpochSecond(2000000000)));
        var embed = command.createStatusEmbed(user, snapshot);
        assertEquals("**Timed toy suit lock** — expires <t:2000000000:R>", field(embed, "🔐 Lock status"));
        assertFalse(field(embed, "Toy suit: ALPHA").contains("<t:2000000000:R>"));
    }

    @Test
    void timedToySuitDoesNotHideAnActualLock() {
        var locked = state();
        locked.applyLock(RestraintLockType.PADLOCK, "locker");
        var user = mock(User.class);
        when(user.getMention()).thenReturn("<@user>");
        var snapshot = new RestraintStateService.StatusSnapshot(List.of(locked),
                new ConsentService.ConsentStatus(ConsentMode.SELF_ONLY, null), GagIntensity.DEFAULT,
                Optional.of(Rank.ALPHA), Optional.of(Instant.ofEpochSecond(2000000000)));
        String value = field(command.createStatusEmbed(user, snapshot), "🔐 Lock status");
        assertTrue(value.contains("**Timed toy suit lock**"));
        assertTrue(value.contains("<t:2000000000:R>"));
        assertTrue(value.contains("locker"));
    }

    @Test
    void normalLockAndUnlockedStatusRemainUnchanged() {
        var state = state();
        assertEquals("Unlocked", field(status(List.of(state), Optional.empty()), "🔓 Lock status"));
        state.applyLock(RestraintLockType.PADLOCK, "locker");
        String value = field(status(List.of(state), Optional.empty()), "🔐 Lock status");
        assertTrue(value.contains("locker"));
        assertFalse(value.contains("Toy suit lock"));
    }

    @Test
    void emptyStatusDoesNotInventALock() {
        var embed = status(List.of(), Optional.empty());
        assertEquals("✅ No active restraints.", field(embed, "Status"));
        assertFalse(embed.fields().stream().anyMatch(field -> field.name().contains("Lock status")));
    }

    private RestraintState state() {
        return new RestraintState("guild", "user", RestraintZone.GAG, 1, "ballgag");
    }

    private EmbedCreateSpec status(List<RestraintState> states, Optional<Rank> rank) {
        var user = mock(User.class);
        when(user.getMention()).thenReturn("<@user>");
        return command.createStatusEmbed(user, new RestraintStateService.StatusSnapshot(states,
                new ConsentService.ConsentStatus(ConsentMode.SELF_ONLY, null), GagIntensity.DEFAULT, rank,
                Optional.empty()));
    }

    private String field(EmbedCreateSpec embed, String name) {
        return embed.fields().stream().filter(field -> field.name().equals(name))
                .findFirst().orElseThrow().value();
    }
}
