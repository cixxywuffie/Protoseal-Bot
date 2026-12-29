package com.cixtrowolf.protoseal.persistence.restraint;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.cixtrowolf.protoseal.persistence.consent.ConsentService;
import com.cixtrowolf.protoseal.model.restraint.RestraintZone;
import com.cixtrowolf.protoseal.model.restraint.RestraintLockType;
import com.cixtrowolf.protoseal.model.restraint.GagIntensity;
import com.cixtrowolf.protoseal.persistence.toysuit.RestraintGuardService;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitSessionRepository;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitRequestRepository;

import java.util.List;
import java.util.Optional;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService;
import java.time.Duration;
import java.time.Instant;

@Service
public class RestraintStateService {

    private final RestraintStateRepository repository;
    private final ConsentService consentService;
    private final RestraintGuardService guard;
    private final ToySuitSessionRepository toySuits;
    private final ToySuitRequestRepository toyRequests;

    public RestraintStateService(RestraintStateRepository repository, ConsentService consentService,
                                 RestraintGuardService guard, ToySuitSessionRepository toySuits,
                                 ToySuitRequestRepository toyRequests) {
        this.repository = repository;
        this.consentService = consentService;
        this.guard = guard;
        this.toySuits = toySuits;
        this.toyRequests = toyRequests;
    }

    @Transactional
    public StateUpdateResult saveState(String guildId, String userId, RestraintZone zone, int level, String actorId, String name) {
        return saveState(guildId, userId, zone, level, actorId, name, null);
    }

    @Transactional
    public StateUpdateResult saveState(String guildId, String userId, RestraintZone zone, int level, String actorId,
                                       String name, GagIntensity intensity) {
        guard.lock(guildId, userId);
        if (!consentService.canManageRestraints(guildId, userId, actorId)) {
            return StateUpdateResult.CONSENT_DENIED;
        }
        return saveStateApproved(guildId, userId, zone, level, actorId, name, intensity);
    }

    @Transactional
    public StateUpdateResult saveStateApproved(String guildId, String userId, RestraintZone zone, int level,
                                               String actorId, String name) {
        return saveStateApproved(guildId, userId, zone, level, actorId, name, null);
    }

    @Transactional
    public StateUpdateResult saveStateApproved(String guildId, String userId, RestraintZone zone, int level,
                                               String actorId, String name, GagIntensity intensity) {
        guard.lock(guildId, userId);
        if (intensity != null && zone != RestraintZone.GAG) {
            throw new IllegalArgumentException("Gag intensity requires the gag zone");
        }
        var activeStates = repository
                .findByGuildIdAndUserIdAndLevelGreaterThanOrderByZoneAsc(guildId, userId, 0);
        boolean toySuitActive = toySuits.findByGuildIdAndUserId(guildId, userId).isPresent();
        if (toySuitActive && zone != RestraintZone.CONFINE && zone != RestraintZone.ENCASE
                && (zone != RestraintZone.GAG || level <= 0)) {
            return StateUpdateResult.TOY_SUIT_ACTIVE;
        }
        if (!toySuitActive && zone != RestraintZone.MITTS
                && activeStates.stream().anyMatch(state -> state.getZone() == RestraintZone.MITTS)) {
            return StateUpdateResult.MITTS_ACTIVE;
        }
        var activeLock = activeStates
                .stream()
                .filter(RestraintState::isLocked)
                .findFirst();
        var existingState = repository.findByGuildIdAndUserIdAndZone(guildId, userId, zone);
        if (existingState.isPresent()) {
            var state = existingState.get();
            if (state.isLocked()) {
                return StateUpdateResult.LOCKED;
            }
            if (zone != RestraintZone.NAMETAG && state.getLevel() > 0
                    && consentService.blocksSelfRemoval(guildId, userId, actorId)) {
                return StateUpdateResult.SELF_REMOVAL_DENIED;
            }
            state.updateLevel(level,name);
            if (level > 0 && activeLock.isPresent()) {
                var lock = activeLock.get();
                inheritLock(state, lock);
            }
        } else {
            var state = new RestraintState(guildId, userId, zone, level, name);
            if (level > 0 && activeLock.isPresent()) {
                var lock = activeLock.get();
                inheritLock(state, lock);
            }
            repository.save(state);
        }
        if (intensity != null) consentService.setGagIntensity(guildId, userId, intensity);
        return StateUpdateResult.UPDATED;
    }

    @Transactional
    public GagIntensityUpdateResult updateGagIntensity(String guildId, String userId, String actorId,
                                                       GagIntensity intensity) {
        guard.lock(guildId, userId);
        if (!consentService.canManageRestraints(guildId, userId, actorId)) {
            return GagIntensityUpdateResult.CONSENT_DENIED;
        }
        return updateGagIntensityApproved(guildId, userId, intensity);
    }

    @Transactional
    public GagIntensityUpdateResult updateGagIntensityApproved(String guildId, String userId,
                                                               GagIntensity intensity) {
        guard.lock(guildId, userId);
        if (toySuits.findByGuildIdAndUserId(guildId, userId).isPresent()
                && repository.findByGuildIdAndUserIdAndZone(guildId, userId, RestraintZone.GAG)
                .filter(RestraintState::isLocked).isPresent()) {
            return GagIntensityUpdateResult.LOCKED;
        }
        consentService.setGagIntensity(guildId, userId, intensity);
        return GagIntensityUpdateResult.UPDATED;
    }

    private void inheritLock(RestraintState state, RestraintState source) {
        if (source.getLockType() == RestraintLockType.TIMELOCK) {
            state.applyTimelock(source.getLockedByUserId(), source.getLockExpiresAt());
        } else {
            state.applyLock(source.getLockType(), source.getLockedByUserId());
        }
    }

    @Transactional
    public LockResult updateLocks(String guildId, String userId, RestraintLockType lockType, String actorId) {
        guard.lock(guildId, userId);
        if (!consentService.canManageRestraints(guildId, userId, actorId)) {
            return LockResult.CONSENT_DENIED;
        }
        return updateLocksApproved(guildId, userId, lockType, actorId);
    }

    @Transactional
    public LockResult updateLocksApproved(String guildId, String userId, RestraintLockType lockType, String actorId) {
        guard.lock(guildId, userId);
        if (toySuits.findByGuildIdAndUserId(guildId, userId).isPresent()) return LockResult.TOY_SUIT_ACTIVE;
        var states = repository.findByGuildIdAndUserIdAndLevelGreaterThanOrderByZoneAsc(guildId, userId, 0);
        if (states.isEmpty()) {
            return LockResult.NO_ACTIVE_RESTRAINT;
        }
        if (states.stream().anyMatch(state -> state.getLockType() == RestraintLockType.PERMALOCK)) {
            return LockResult.PERMALOCKED;
        }
        if (states.stream().anyMatch(state -> state.getLockType() == RestraintLockType.TIMELOCK && state.isLocked())) {
            return LockResult.TIMELOCKED;
        }
        if (states.stream().anyMatch(state -> state.isLocked()
                && !state.getLockedByUserId().equals(actorId))) {
            return LockResult.LOCKED_BY_ANOTHER_USER;
        }
        if (lockType == null) {
            if (states.stream().noneMatch(RestraintState::isLocked)) {
                return LockResult.NOT_LOCKED;
            }
            states.stream().filter(RestraintState::isLocked).forEach(RestraintState::removeLock);
            return LockResult.REMOVED;
        }
        states.forEach(state -> state.applyLock(lockType, actorId));
        return LockResult.APPLIED;
    }

    @Transactional
    public TimelockResult applyTimelock(String guildId, String userId, String actorId, Duration duration) {
        guard.lock(guildId, userId);
        if (!consentService.canManageRestraints(guildId, userId, actorId)) {
            return TimelockResult.CONSENT_DENIED;
        }
        return applyTimelockApproved(guildId, userId, actorId, duration);
    }

    @Transactional
    public TimelockResult applyTimelockApproved(String guildId, String userId, String actorId, Duration duration) {
        guard.lock(guildId, userId);
        if (toySuits.findByGuildIdAndUserId(guildId, userId).isPresent()) return TimelockResult.TOY_SUIT_ACTIVE;
        if (duration.isNegative() || duration.isZero() || duration.compareTo(Duration.ofDays(30)) > 0) {
            return TimelockResult.INVALID_DURATION;
        }
        var states = repository.findByGuildIdAndUserIdAndLevelGreaterThanOrderByZoneAsc(guildId, userId, 0);
        if (states.isEmpty()) return TimelockResult.NO_ACTIVE_RESTRAINT;
        if (states.stream().anyMatch(state -> state.getLockType() == RestraintLockType.PERMALOCK)) {
            return TimelockResult.PERMALOCKED;
        }
        if (states.stream().anyMatch(RestraintState::isLocked)) return TimelockResult.ALREADY_LOCKED;

        Instant expiresAt = Instant.now().plus(duration);
        states.forEach(state -> state.applyTimelock(actorId, expiresAt));
        return TimelockResult.APPLIED;
    }

    @Transactional
    public void clearStates(String guildId, String userId) {
        guard.lock(guildId, userId);
        toyRequests.deleteByGuildIdAndTargetId(guildId, userId);
        consentService.resetConsent(guildId, userId);
        toySuits.deleteByGuildIdAndUserId(guildId, userId);
        repository.deleteByGuildIdAndUserId(guildId, userId);
    }

    @Transactional(readOnly = true)
    public List<RestraintState> findActiveStates(String guildId, String userId) {
        return repository.findByGuildIdAndUserIdAndLevelGreaterThanOrderByZoneAsc(guildId, userId, 0);
    }

    @Transactional
    public StatusSnapshot getStatus(String guildId, String userId) {
        guard.lock(guildId, userId);
        var session = toySuits.findByGuildIdAndUserId(guildId, userId);
        return new StatusSnapshot(findActiveStates(guildId, userId),
                consentService.getConsentStatus(guildId, userId), consentService.getGagIntensity(guildId, userId),
                session.map(suit -> suit.getRank()), session.map(suit -> suit.getExpiresAt()));
    }

    public record StatusSnapshot(List<RestraintState> states, ConsentService.ConsentStatus consent,
                                 GagIntensity intensity, Optional<ToySuitService.Rank> toySuit,
                                 Optional<Instant> toySuitExpiresAt) {}

    public enum LockResult {
        APPLIED,
        REMOVED,
        NO_ACTIVE_RESTRAINT,
        NOT_LOCKED,
        PERMALOCKED,
        TIMELOCKED,
        LOCKED_BY_ANOTHER_USER,
        TOY_SUIT_ACTIVE,
        CONSENT_DENIED
    }

    public enum StateUpdateResult {
        UPDATED,
        LOCKED,
        MITTS_ACTIVE,
        TOY_SUIT_ACTIVE,
        CONSENT_DENIED,
        SELF_REMOVAL_DENIED
    }

    public enum GagIntensityUpdateResult {
        UPDATED,
        LOCKED,
        CONSENT_DENIED
    }

    public enum TimelockResult {
        APPLIED, NO_ACTIVE_RESTRAINT, ALREADY_LOCKED, PERMALOCKED, INVALID_DURATION, CONSENT_DENIED, TOY_SUIT_ACTIVE
    }
}
