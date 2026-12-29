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
import jakarta.persistence.EntityManager;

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
    @Autowired EntityManager entityManager;

    @Test
    void betaSnapshotsAndRestoresPreviousStatesAndGagPreference() {
        consent.updateConsent("g", "u", ConsentMode.EXPOSED, null);
        restraints.saveState("g", "u", RestraintZone.GAG, 2, "u", "bitgag", GagIntensity.STRONG);
        restraints.saveState("g", "u", RestraintZone.BLINDFOLD, 1, "u", "default");
        restraints.saveState("g", "u", RestraintZone.CHASTITY, 1, "u", "cage");
        apply("u", BETA);
        var states = restraints.findActiveStates("g", "u").stream()
                .collect(Collectors.toMap(state -> state.getZone(), Function.identity()));
        assertEquals(8, states.size());
        assertFalse(states.containsKey(RestraintZone.BLINDFOLD));
        assertEquals(3, states.get(RestraintZone.CHASTITY).getLevel());
        assertEquals("null bulge", states.get(RestraintZone.CHASTITY).getName());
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
        var removal = toys.prepare("g", "u", "other", "c", REMOVE, null);
        var response = toys.respond(removal.token(), "other", true);
        assertEquals(REMOVED, response.result());
        assertEquals("c", response.channelId());
        assertEquals("u", response.targetId());
        var restored = restraints.findActiveStates("g", "u").stream()
                .collect(Collectors.toMap(state -> state.getZone(), Function.identity()));
        assertEquals(3, restored.size());
        assertEquals(2, restored.get(RestraintZone.GAG).getLevel());
        assertTrue(restored.containsKey(RestraintZone.BLINDFOLD));
        assertEquals(1, restored.get(RestraintZone.CHASTITY).getLevel());
        assertEquals("cage", restored.get(RestraintZone.CHASTITY).getName());
        assertEquals(GagIntensity.STRONG, consent.getGagIntensity("g", "u"));
        assertTrue(sessions.findByGuildIdAndUserId("g", "u").isEmpty());
        assertEquals(NOT_FOUND, toys.respond(removal.token(), "other", true).result());
    }

    @Test
    void publicUserCannotReplaceOwnRestraintsWithAToySuit() {
        consent.updateConsent("g", "u", ConsentMode.PUBLIC, null);
        restraints.saveState("g", "u", RestraintZone.BLINDFOLD, 1, "u", "default");
        assertEquals(SELF_REPLACEMENT, toys.prepare("g", "u", "u", "c", APPLY, BETA).result());
        assertNull(toys.prepare("g", "u", "other", "c", APPLY, BETA).result());
    }

    @Test
    void ranksHaveExpectedZones() {
        for (var entry : Map.of(ALPHA, 6, BETA, 8, OMEGA, 8).entrySet()) {
            String user = entry.getKey().name();
            apply(user, entry.getKey());
            assertEquals(entry.getValue(), restraints.findActiveStates("g", user).size());
        }
    }

    @Test
    void confineAndEncaseCanBeChangedDuringEachRankAndPreviousStatesAreRestored() {
        for (var rank : ToySuitService.Rank.values()) {
            String user = rank.name();
            consent.updateConsent("g", user, ConsentMode.EXPOSED, null);
            assertEquals(RestraintStateService.StateUpdateResult.UPDATED,
                    restraints.saveState("g", user, RestraintZone.CONFINE, 1, user, "cell"));
            apply(user, rank);
            for (var zone : new RestraintZone[] {RestraintZone.CONFINE, RestraintZone.ENCASE}) {
                assertEquals(RestraintStateService.StateUpdateResult.UPDATED,
                        restraints.saveState("g", user, zone, 1, user, "first"));
                assertEquals(RestraintStateService.StateUpdateResult.UPDATED,
                        restraints.saveState("g", user, zone, 2, user, "second"));
                assertEquals(RestraintStateService.StateUpdateResult.UPDATED,
                        restraints.saveState("g", user, zone, 0, user, "none"));
                assertEquals(RestraintStateService.StateUpdateResult.UPDATED,
                        restraints.saveState("g", user, zone, 2, user, "second"));
            }
            assertEquals(RestraintStateService.StateUpdateResult.TOY_SUIT_ACTIVE,
                    restraints.saveState("g", user, RestraintZone.HOOD, 1, user, "gimp hood"));
            var removal = toys.prepare("g", user, "other", "c", REMOVE, null);
            assertEquals(REMOVED, toys.respond(removal.token(), "other", true).result());
            var restored = restraints.findActiveStates("g", user);
            assertEquals(1, restored.size());
            assertEquals(RestraintZone.CONFINE, restored.getFirst().getZone());
            assertEquals("cell", restored.getFirst().getName());
        }
    }

    @Test
    void confineAndEncaseStillRequireConsentAndRespectSafeword() {
        consent.updateConsent("g", "u", ConsentMode.ASK, null);
        apply("u", ALPHA);
        for (var zone : new RestraintZone[] {RestraintZone.CONFINE, RestraintZone.ENCASE}) {
            assertEquals(RestraintStateService.StateUpdateResult.CONSENT_DENIED,
                    restraints.saveState("g", "u", zone, 1, "actor", "first"));
        }
        for (var zone : new RestraintZone[] {RestraintZone.CONFINE, RestraintZone.ENCASE}) {
            String request = consent.createRestraintRequest("g", "u", "actor", "c", zone, 1, "first");
            assertEquals(RestraintStateService.StateUpdateResult.UPDATED,
                    actions.respond(request, "u", true).restraint());
        }
        assertEquals(8, restraints.findActiveStates("g", "u").size());
        restraints.clearStates("g", "u");
        assertTrue(restraints.findActiveStates("g", "u").isEmpty());
        assertTrue(sessions.findByGuildIdAndUserId("g", "u").isEmpty());
    }

    @Test
    void mittsStillBlockConfineAndEncaseWithoutToySuit() {
        restraints.saveState("g", "u", RestraintZone.MITTS, 1, "u", "default");
        for (var zone : new RestraintZone[] {RestraintZone.CONFINE, RestraintZone.ENCASE}) {
            assertEquals(RestraintStateService.StateUpdateResult.MITTS_ACTIVE,
                    restraints.saveState("g", "u", zone, 1, "u", "first"));
        }
    }

    @Test
    void safewordDiscardsSnapshotAndPendingRequests() {
        consent.updateConsent("g", "u", ConsentMode.EXPOSED, null);
        restraints.saveState("g", "u", RestraintZone.HOOD, 1, "u", "gimp hood");
        apply("u", ALPHA);
        var pending = toys.prepare("g", "u", "other", "c", REMOVE, null);
        restraints.clearStates("g", "u");
        assertEquals(NOT_FOUND, toys.respond(pending.token(), "other", true).result());
        assertTrue(restraints.findActiveStates("g", "u").isEmpty());
        assertTrue(sessions.findByGuildIdAndUserId("g", "u").isEmpty());
    }

    @Test
    void askConfirmationIsSingleUseAndRestrictedToTarget() {
        consent.updateConsent("g", "u", ConsentMode.ASK, null);
        var pending = toys.prepare("g", "u", "actor", "c", APPLY, ALPHA);
        assertTrue(pending.targetConfirmation());
        assertEquals(NOT_CONFIRMING_USER, toys.respond(pending.token(), "actor", true).result());
        var response = toys.respond(pending.token(), "u", true);
        assertEquals(APPLIED, response.result());
        assertEquals("c", response.channelId());
        assertEquals("u", response.targetId());
        assertEquals(NOT_FOUND, toys.respond(pending.token(), "u", true).result());
    }

    @Test
    void expiredRejectedAndRevokedRequestsDoNotChangeState() {
        requests.save(new ToySuitRequest("expired", "g", "u", "u", "u", "c",
                APPLY, ALPHA, Instant.now().minusSeconds(1)));
        assertEquals(EXPIRED, toys.respond("expired", "u", true).result());
        var rejected = toys.prepare("g", "u", "u", "c", APPLY, ALPHA);
        var cancellation = toys.respond(rejected.token(), "u", false);
        assertEquals(CANCELLED, cancellation.result());
        assertEquals("c", cancellation.channelId());
        assertEquals("u", cancellation.targetId());
        assertEquals(NOT_FOUND, toys.respond(rejected.token(), "u", false).result());
        var revoked = toys.prepare("g", "u", "u", "c", APPLY, ALPHA);
        consent.updateConsent("g", "u", ConsentMode.DISABLED, null);
        assertEquals(NOT_FOUND, toys.respond(revoked.token(), "u", true).result());
        assertTrue(restraints.findActiveStates("g", "u").isEmpty());
    }

    @Test
    void cancellingRemovalDoesNotAnnounceAnEscapeOrChangeState() {
        consent.updateConsent("g", "u", ConsentMode.ASK, null);
        apply("u", ALPHA);
        var pending = toys.prepare("g", "u", "actor", "c", REMOVE, null);
        var cancellation = toys.respond(pending.token(), "u", false);
        assertEquals(CANCELLED, cancellation.result());
        assertNull(cancellation.channelId());
        assertNull(cancellation.targetId());
        assertEquals(6, restraints.findActiveStates("g", "u").size());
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
    void timedSuitExpiresAndRestoresSnapshotAndGagPreference() {
        consent.updateConsent("g", "u", ConsentMode.EXPOSED, null);
        restraints.saveState("g", "u", RestraintZone.GAG, 2, "u", "bitgag", GagIntensity.STRONG);
        var pending = toys.prepare("g", "u", "u", "c", APPLY, ALPHA, 60L);
        assertNull(pending.result());
        assertEquals(60L, requests.findById(pending.token()).orElseThrow().getDurationMinutes());
        Instant before = Instant.now();
        assertEquals(APPLIED, toys.respond(pending.token(), "u", true).result());
        var session = sessions.findByGuildIdAndUserId("g", "u").orElseThrow();
        var expiry = session.getExpiresAt();
        assertEquals("c", session.getChannelId());
        assertFalse(expiry.isBefore(before.plusSeconds(3600)));
        assertFalse(expiry.isAfter(Instant.now().plusSeconds(3600)));
        assertEquals(expiry, restraints.getStatus("g", "u").toySuitExpiresAt().orElseThrow());
        assertFalse(toys.expire("g", "u"));
        assertEquals(TIMELOCKED, toys.prepare("g", "u", "other", "c", REMOVE, null).result());
        assertEquals(SELF_REMOVAL, toys.prepare("g", "u", "u", "c", REMOVE, null).result());
        restraints.saveState("g", "u", RestraintZone.GAG, 3, "u", "tape", GagIntensity.LIGHT);

        expireSessionInDatabase("g", "u");
        assertEquals(1, sessions.findByExpiresAtLessThanEqual(Instant.now()).size());
        assertTrue(toys.expire("g", "u"));
        assertFalse(toys.expire("g", "u"));
        var restored = restraints.findActiveStates("g", "u");
        assertEquals(1, restored.size());
        assertEquals("bitgag", restored.getFirst().getName());
        assertEquals(GagIntensity.STRONG, consent.getGagIntensity("g", "u"));
        assertTrue(sessions.findByGuildIdAndUserId("g", "u").isEmpty());
    }

    @Test
    void timedSuitSafewordDiscardsSnapshotAndCannotBeRestoredByExpiry() {
        restraints.saveState("g", "u", RestraintZone.HOOD, 1, "u", "gimp hood");
        var pending = toys.prepare("g", "u", "u", "c", APPLY, ALPHA, 1L);
        assertEquals(APPLIED, toys.respond(pending.token(), "u", true).result());
        restraints.clearStates("g", "u");
        assertFalse(toys.expire("g", "u"));
        assertTrue(restraints.findActiveStates("g", "u").isEmpty());
    }

    @Test
    void validatesDurationAndAskConfirmationStartsTimelock() {
        assertThrows(IllegalArgumentException.class, () -> toys.prepare("g", "u", "u", "c", APPLY, ALPHA, 0L));
        assertThrows(IllegalArgumentException.class, () -> toys.prepare("g", "u", "u", "c", APPLY, ALPHA, 43201L));
        assertThrows(IllegalArgumentException.class, () -> toys.prepare("g", "u", "u", "c", REMOVE, null, 1L));
        consent.updateConsent("g", "u", ConsentMode.ASK, null);
        var pending = toys.prepare("g", "u", "actor", "c", APPLY, BETA, 1L);
        assertTrue(pending.targetConfirmation());
        assertTrue(sessions.findByGuildIdAndUserId("g", "u").isEmpty());
        assertEquals(NOT_CONFIRMING_USER, toys.respond(pending.token(), "actor", true).result());
        assertEquals(APPLIED, toys.respond(pending.token(), "u", true).result());
        assertNotNull(sessions.findByGuildIdAndUserId("g", "u").orElseThrow().getExpiresAt());
    }

    private void expireSessionInDatabase(String guildId, String userId) {
        entityManager.flush();
        entityManager.createQuery("update ToySuitSession s set s.expiresAt = :expiry "
                        + "where s.guildId = :guildId and s.userId = :userId")
                .setParameter("expiry", Instant.now().minusSeconds(1))
                .setParameter("guildId", guildId)
                .setParameter("userId", userId)
                .executeUpdate();
        entityManager.clear();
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
            assertEquals(APPLIED, toys.respond(pending.token(), "u", true).result());
            throw new IllegalStateException("simulate persistence failure");
        }));
        assertTrue(restraints.findActiveStates("rollback", "u").isEmpty());
        assertTrue(sessions.findByGuildIdAndUserId("rollback", "u").isEmpty());
        assertEquals(APPLIED, toys.respond(pending.token(), "u", true).result());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentSafewordAndConfirmationNeverReinstateStates() throws Exception {
        var pending = toys.prepare("race", "u", "u", "c", APPLY, ALPHA);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var apply = executor.submit(() -> {
                start.await();
                return toys.respond(pending.token(), "u", true).result();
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

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentSafewordAndExpiryNeverReinstateStates() throws Exception {
        restraints.saveState("expiry-race", "u", RestraintZone.HOOD, 1, "u", "gimp hood");
        var pending = toys.prepare("expiry-race", "u", "u", "c", APPLY, ALPHA, 1L);
        assertEquals(APPLIED, toys.respond(pending.token(), "u", true).result());
        new TransactionTemplate(transactions).executeWithoutResult(status -> expireSessionInDatabase("expiry-race", "u"));
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var expiry = executor.submit(() -> {
                start.await();
                return toys.expire("expiry-race", "u");
            });
            var safe = executor.submit(() -> {
                start.await();
                restraints.clearStates("expiry-race", "u");
                return null;
            });
            start.countDown();
            expiry.get(15, TimeUnit.SECONDS);
            safe.get(15, TimeUnit.SECONDS);
        }
        assertTrue(restraints.findActiveStates("expiry-race", "u").isEmpty());
        assertTrue(sessions.findByGuildIdAndUserId("expiry-race", "u").isEmpty());
    }

    private void apply(String user, ToySuitService.Rank rank) {
        var pending = toys.prepare("g", user, user, "c", APPLY, rank);
        assertNull(pending.result());
        assertEquals(APPLIED, toys.respond(pending.token(), user, true).result());
    }
}
