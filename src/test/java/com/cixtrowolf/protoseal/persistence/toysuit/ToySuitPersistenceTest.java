package com.cixtrowolf.protoseal.persistence.toysuit;

import com.cixtrowolf.protoseal.model.restraint.GagIntensity;
import com.cixtrowolf.protoseal.model.restraint.RestraintLockType;
import com.cixtrowolf.protoseal.model.restraint.RestraintZone;
import com.cixtrowolf.protoseal.persistence.consent.ConsentMode;
import com.cixtrowolf.protoseal.persistence.consent.ConsentService;
import com.cixtrowolf.protoseal.persistence.consent.ConsentActionService;
import com.cixtrowolf.protoseal.persistence.restraint.RestraintStateService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Action.*;
import static com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Rank.*;
import static com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Result.*;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({ToySuitService.class, RestraintGuardService.class, ConsentService.class, ConsentActionService.class,
        RestraintStateService.class})
class ToySuitPersistenceTest {
    @Autowired ToySuitService toys;
    @Autowired RestraintStateService restraints;
    @Autowired ConsentService consent;
    @Autowired ToySuitSessionRepository sessions;
    @Autowired PlatformTransactionManager transactions;
    @Autowired ToySuitRequestRepository requests;
    @Autowired ConsentActionService actions;

    @Test
    void betaSnapshotsAndRestoresPreviousStatesAndGagPreference() {
        restraints.saveState("g", "u", RestraintZone.GAG, 2, "u", "bitgag", GagIntensity.STRONG);
        restraints.saveState("g", "u", RestraintZone.BLINDFOLD, 1, "u", "default");
        apply("u", BETA);
        var states = restraints.findActiveStates("g", "u").stream()
                .collect(Collectors.toMap(state -> state.getZone(), Function.identity()));
        assertEquals(7, states.size());
        assertFalse(states.containsKey(RestraintZone.BLINDFOLD));
        assertEquals("front cuffs", states.get(RestraintZone.ARMS).getName());
        assertEquals("taut cuffs", states.get(RestraintZone.LEGS).getName());
        assertEquals(RestraintStateService.StateUpdateResult.TOY_SUIT_ACTIVE,
                restraints.saveState("g", "u", RestraintZone.MITTS, 0, "u", "none"));
        assertEquals(RestraintStateService.StateUpdateResult.TOY_SUIT_ACTIVE,
                restraints.saveState("g", "u", RestraintZone.GAG, 0, "u", "none"));
        assertEquals(RestraintStateService.StateUpdateResult.UPDATED,
                restraints.saveState("g", "u", RestraintZone.GAG, 3, "u", "tape", GagIntensity.LIGHT));
        assertEquals(ALREADY_ACTIVE, toys.prepare("g", "u", "u", "c", APPLY, BETA).result());
        assertEquals(DIFFERENT_ACTIVE, toys.prepare("g", "u", "u", "c", APPLY, OMEGA).result());
        assertEquals(SELF_REMOVAL, toys.prepare("g", "u", "u", "c", REMOVE, null).result());
        consent.updateConsent("g", "u", ConsentMode.EXPOSED, null);
        var removal = toys.prepare("g", "u", "other", "c", REMOVE, null);
        assertEquals(REMOVED, toys.respond(removal.token(), "other", true));
        var restored = restraints.findActiveStates("g", "u").stream()
                .collect(Collectors.toMap(state -> state.getZone(), Function.identity()));
        assertEquals(2, restored.size());
        assertEquals(2, restored.get(RestraintZone.GAG).getLevel());
        assertTrue(restored.containsKey(RestraintZone.BLINDFOLD));
        assertEquals(GagIntensity.STRONG, consent.getGagIntensity("g", "u"));
        assertTrue(sessions.findByGuildIdAndUserId("g", "u").isEmpty());
        assertEquals(NOT_FOUND, toys.respond(removal.token(), "other", true));
    }

    @Test
    void ranksHaveExpectedZones() {
        for (var entry : Map.of(ALPHA, 5, BETA, 7, OMEGA, 7).entrySet()) {
            String user = entry.getKey().name();
            apply(user, entry.getKey());
            assertEquals(entry.getValue(), restraints.findActiveStates("g", user).size());
        }
    }

    @Test
    void safewordDiscardsSnapshotAndPendingRequests() {
        restraints.saveState("g", "u", RestraintZone.HOOD, 1, "u", "gimp hood");
        apply("u", ALPHA);
        consent.updateConsent("g", "u", ConsentMode.EXPOSED, null);
        var pending = toys.prepare("g", "u", "other", "c", REMOVE, null);
        restraints.clearStates("g", "u");
        assertEquals(NOT_FOUND, toys.respond(pending.token(), "other", true));
        assertTrue(restraints.findActiveStates("g", "u").isEmpty());
        assertTrue(sessions.findByGuildIdAndUserId("g", "u").isEmpty());
    }

    @Test
    void askConfirmationIsSingleUseAndRestrictedToTarget() {
        consent.updateConsent("g", "u", ConsentMode.ASK, null);
        var pending = toys.prepare("g", "u", "actor", "c", APPLY, ALPHA);
        assertTrue(pending.targetConfirmation());
        assertEquals(NOT_CONFIRMING_USER, toys.respond(pending.token(), "actor", true));
        assertEquals(APPLIED, toys.respond(pending.token(), "u", true));
        assertEquals(NOT_FOUND, toys.respond(pending.token(), "u", true));
    }

    @Test
    void expiredRejectedAndRevokedRequestsDoNotChangeState() {
        requests.save(new ToySuitRequest("expired", "g", "u", "u", "u", "c",
                APPLY, ALPHA, Instant.now().minusSeconds(1)));
        assertEquals(EXPIRED, toys.respond("expired", "u", true));
        var rejected = toys.prepare("g", "u", "u", "c", APPLY, ALPHA);
        assertEquals(CANCELLED, toys.respond(rejected.token(), "u", false));
        var revoked = toys.prepare("g", "u", "u", "c", APPLY, ALPHA);
        consent.updateConsent("g", "u", ConsentMode.DISABLED, null);
        assertEquals(NOT_FOUND, toys.respond(revoked.token(), "u", true));
        assertTrue(restraints.findActiveStates("g", "u").isEmpty());
    }

    @Test
    void acceptedIndividualRequestCannotBypassToySuitOrSafeword() {
        consent.updateConsent("g", "u", ConsentMode.ASK, null);
        String oldRequest = consent.createRestraintRequest("g", "u", "actor", "c",
                RestraintZone.HOOD, 1, "gimp hood");
        apply("u", ALPHA);
        var blocked = actions.respond(oldRequest, "u", true);
        assertEquals(RestraintStateService.StateUpdateResult.TOY_SUIT_ACTIVE, blocked.restraint());
        String laterRequest = consent.createRestraintRequest("g", "u", "actor", "c",
                RestraintZone.GAG, 2, "bitgag");
        restraints.clearStates("g", "u");
        assertEquals(ConsentService.RestraintRequestResult.NOT_FOUND,
                actions.respond(laterRequest, "u", true).response().result());
        assertTrue(restraints.findActiveStates("g", "u").isEmpty());
    }

    @Test
    void lockChangesAreUnavailableWhileSuitIsActive() {
        apply("u", ALPHA);
        assertEquals(RestraintStateService.LockResult.TOY_SUIT_ACTIVE,
                restraints.updateLocks("g", "u", RestraintLockType.PADLOCK, "u"));
    }

    @Test
    void lockBlocksActivationWithoutWriting() {
        restraints.saveState("g", "u", RestraintZone.HOOD, 1, "u", "gimp hood");
        restraints.updateLocks("g", "u", RestraintLockType.PADLOCK, "u");
        assertEquals(LOCKED, toys.prepare("g", "u", "u", "c", APPLY, OMEGA).result());
        assertEquals(1, restraints.findActiveStates("g", "u").size());
        assertTrue(sessions.findByGuildIdAndUserId("g", "u").isEmpty());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void failureRollsBackCompositionAndRequestConsumption() {
        var pending = toys.prepare("rollback", "u", "u", "c", APPLY, ALPHA);
        assertThrows(IllegalStateException.class, () -> new TransactionTemplate(transactions).execute(status -> {
            assertEquals(APPLIED, toys.respond(pending.token(), "u", true));
            throw new IllegalStateException("simulate persistence failure");
        }));
        assertTrue(restraints.findActiveStates("rollback", "u").isEmpty());
        assertTrue(sessions.findByGuildIdAndUserId("rollback", "u").isEmpty());
        assertEquals(APPLIED, toys.respond(pending.token(), "u", true));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentSafewordAndConfirmationNeverReinstateStates() throws Exception {
        var pending = toys.prepare("race", "u", "u", "c", APPLY, ALPHA);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var apply = executor.submit(() -> {
                start.await();
                return toys.respond(pending.token(), "u", true);
            });
            var safe = executor.submit(() -> {
                start.await();
                restraints.clearStates("race", "u");
                return null;
            });
            start.countDown();
            var result = apply.get(15, TimeUnit.SECONDS);
            safe.get(15, TimeUnit.SECONDS);
            assertTrue(result == APPLIED || result == NOT_FOUND);
        }
        assertTrue(restraints.findActiveStates("race", "u").isEmpty());
        assertTrue(sessions.findByGuildIdAndUserId("race", "u").isEmpty());
    }

    private void apply(String user, ToySuitService.Rank rank) {
        var pending = toys.prepare("g", user, user, "c", APPLY, rank);
        assertNull(pending.result());
        assertEquals(APPLIED, toys.respond(pending.token(), user, true));
    }
}
