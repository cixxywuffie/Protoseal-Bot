package com.cixtrowolf.protoseal.persistence.toysuit;

import com.cixtrowolf.protoseal.model.restraint.GagIntensity;
import com.cixtrowolf.protoseal.model.restraint.RestraintDefinition;
import com.cixtrowolf.protoseal.model.restraint.RestraintLockType;
import com.cixtrowolf.protoseal.model.restraint.RestraintZone;
import com.cixtrowolf.protoseal.persistence.consent.ConsentMode;
import com.cixtrowolf.protoseal.persistence.consent.ConsentService;
import com.cixtrowolf.protoseal.persistence.restraint.RestraintState;
import com.cixtrowolf.protoseal.persistence.restraint.RestraintStateRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ToySuitService {
    public enum Rank { ALPHA, BETA, OMEGA }
    public enum Action { APPLY, REMOVE }
    public enum Result { APPLIED, REMOVED, ALREADY_ACTIVE, DIFFERENT_ACTIVE, NOT_ACTIVE, SELF_REMOVAL,
        LOCKED, TIMELOCKED, CONSENT_DENIED, EXPIRED, NOT_FOUND, NOT_CONFIRMING_USER, CANCELLED,
        SELF_REPLACEMENT }
    public record Preparation(Result result, String token, boolean targetConfirmation) {}
    public record Response(Result result, String channelId, String targetId) {
        private static Response of(Result result) {
            return new Response(result, null, null);
        }
    }
    public record Snapshot(RestraintZone zone, int level, String name, RestraintLockType lockType,
                           String lockedBy, Long expiresAtMillis) {}

    private final RestraintGuardService guard;
    private final RestraintStateRepository states;
    private final ToySuitSessionRepository sessions;
    private final ToySuitRequestRepository requests;
    private final ConsentService consent;
    private final ObjectMapper mapper = new ObjectMapper();

    public ToySuitService(RestraintGuardService guard, RestraintStateRepository states,
                          ToySuitSessionRepository sessions, ToySuitRequestRepository requests,
                          ConsentService consent) {
        this.guard = guard;
        this.states = states;
        this.sessions = sessions;
        this.requests = requests;
        this.consent = consent;
    }

    @Transactional
    public Preparation prepare(String guildId, String targetId, String actorId, String channelId,
                               Action action, Rank rank) {
        return prepare(guildId, targetId, actorId, channelId, action, rank, null);
    }

    @Transactional
    public Preparation prepare(String guildId, String targetId, String actorId, String channelId,
                               Action action, Rank rank, Long durationMinutes) {
        if (action == null || (action == Action.APPLY) != (rank != null)) {
            throw new IllegalArgumentException("Invalid toy suit request");
        }
        if (durationMinutes != null && (action != Action.APPLY || durationMinutes < 1 || durationMinutes > 43200)) {
            throw new IllegalArgumentException("Toy suit duration must be between 1 minute and 30 days and only for apply");
        }
        guard.lock(guildId, targetId);
        if (action == Action.REMOVE && actorId.equals(targetId)) {
            return new Preparation(Result.SELF_REMOVAL, null, false);
        }
        boolean ask = consent.requiresRestraintApproval(guildId, targetId, actorId);
        if (!ask && !consent.canManageRestraints(guildId, targetId, actorId)) {
            return new Preparation(Result.CONSENT_DENIED, null, false);
        }
        Result stateResult = checkState(guildId, targetId, action, rank);
        if (stateResult != null) return new Preparation(stateResult, null, false);
        if (replacesOwnRestraints(guildId, targetId, actorId, action)) {
            return new Preparation(Result.SELF_REPLACEMENT, null, false);
        }
        String token = UUID.randomUUID().toString();
        requests.save(new ToySuitRequest(token, guildId, targetId, actorId, ask ? targetId : actorId,
                channelId, action, rank, Instant.now().plus(Duration.ofMinutes(5)), durationMinutes));
        return new Preparation(null, token, ask);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Response respond(String token, String clickingUserId, boolean confirm) {
        var initial = requests.findTarget(token).orElse(null);
        if (initial == null) return Response.of(Result.NOT_FOUND);
        guard.lock(initial.getGuildId(), initial.getTargetId());
        var request = requests.findLocked(token).orElse(null);
        if (request == null) return Response.of(Result.NOT_FOUND);
        if (!request.getConfirmingId().equals(clickingUserId)) return Response.of(Result.NOT_CONFIRMING_USER);
        requests.delete(request);
        if (request.getExpiresAt().isBefore(Instant.now())) return Response.of(Result.EXPIRED);
        if (!confirm) return request.getAction() == Action.APPLY
                ? new Response(Result.CANCELLED, request.getChannelId(), request.getTargetId())
                : Response.of(Result.CANCELLED);
        boolean targetConfirmed = !request.getActorId().equals(request.getTargetId())
                && request.getConfirmingId().equals(request.getTargetId());
        if (targetConfirmed) {
            if (consent.getConsentStatus(request.getGuildId(), request.getTargetId()).mode() != ConsentMode.ASK) {
                return Response.of(Result.CONSENT_DENIED);
            }
        } else if (!consent.canManageRestraints(request.getGuildId(), request.getTargetId(), request.getActorId())) {
            return Response.of(Result.CONSENT_DENIED);
        }
        Result stateResult = checkState(request.getGuildId(), request.getTargetId(), request.getAction(), request.getRank());
        if (stateResult != null) return Response.of(stateResult);
        if (replacesOwnRestraints(request.getGuildId(), request.getTargetId(), request.getActorId(),
                request.getAction())) {
            return Response.of(Result.SELF_REPLACEMENT);
        }
        if (request.getAction() == Action.APPLY) {
            apply(request.getGuildId(), request.getTargetId(), request.getRank(), request.getDurationMinutes(),
                    request.getChannelId());
            return new Response(Result.APPLIED, request.getChannelId(), request.getTargetId());
        }
        restore(request.getGuildId(), request.getTargetId());
        return new Response(Result.REMOVED, request.getChannelId(), request.getTargetId());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void cancel(String token) {
        var target = requests.findTarget(token).orElse(null);
        if (target == null) return;
        guard.lock(target.getGuildId(), target.getTargetId());
        requests.findLocked(token).ifPresent(requests::delete);
    }

    private Result checkState(String guildId, String userId, Action action, Rank rank) {
        var session = sessions.findByGuildIdAndUserId(guildId, userId);
        if (action == Action.APPLY && session.isPresent()) {
            return session.get().getRank() == rank ? Result.ALREADY_ACTIVE : Result.DIFFERENT_ACTIVE;
        }
        if (action == Action.REMOVE && session.isEmpty()) return Result.NOT_ACTIVE;
        if (action == Action.REMOVE && session.get().getExpiresAt() != null
                && session.get().getExpiresAt().isAfter(Instant.now())) return Result.TIMELOCKED;
        if (states.findByGuildIdAndUserIdAndLevelGreaterThanOrderByZoneAsc(guildId, userId, 0)
                .stream().anyMatch(RestraintState::isLocked)) return Result.LOCKED;
        return null;
    }

    private boolean replacesOwnRestraints(String guildId, String targetId, String actorId, Action action) {
        return action == Action.APPLY && consent.blocksSelfRemoval(guildId, targetId, actorId)
                && states.findByGuildIdAndUserIdAndLevelGreaterThanOrderByZoneAsc(guildId, targetId, 0)
                .stream().anyMatch(state -> state.getZone() != RestraintZone.NAMETAG);
    }

    private void apply(String guildId, String userId, Rank rank, Long durationMinutes, String channelId) {
        List<RestraintState> existing = states.findByGuildIdAndUserId(guildId, userId);
        List<Snapshot> snapshot = existing.stream().map(state -> new Snapshot(state.getZone(), state.getLevel(),
                state.getName(), state.isLocked() ? state.getLockType() : null,
                state.isLocked() ? state.getLockedByUserId() : null,
                state.isLocked() && state.getLockExpiresAt() != null ? state.getLockExpiresAt().toEpochMilli() : null)).toList();
        sessions.save(new ToySuitSession(guildId, userId, rank, writeSnapshot(snapshot),
                consent.getGagIntensity(guildId, userId),
                durationMinutes == null ? null : Instant.now().plus(Duration.ofMinutes(durationMinutes)),
                durationMinutes == null ? null : channelId));
        Map<RestraintZone, Component> preset = preset(rank);
        for (RestraintState state : existing) {
            Component component = preset.remove(state.getZone());
            state.updateLevel(component == null ? 0 : component.level(), component == null ? "none" : component.name());
        }

        preset.forEach((zone, component) -> states.save(new RestraintState(
                guildId, userId, zone, component.level(), component.name())));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean expire(String guildId, String userId) {
        guard.lock(guildId, userId);
        var session = sessions.findByGuildIdAndUserId(guildId, userId);
        if (session.isEmpty() || session.get().getExpiresAt() == null
                || session.get().getExpiresAt().isAfter(Instant.now())) return false;
        restore(guildId, userId);
        return true;
    }

    private void restore(String guildId, String userId) {
        ToySuitSession session = sessions.findByGuildIdAndUserId(guildId, userId).orElseThrow();
        List<Snapshot> snapshots = readSnapshot(session.getSnapshot());
        states.deleteByGuildIdAndUserId(guildId, userId);
        states.flush();
        for (Snapshot snapshot : snapshots) {
            var state = new RestraintState(guildId, userId, snapshot.zone(), snapshot.level(), snapshot.name());
            if (snapshot.lockType() == RestraintLockType.TIMELOCK) {
                state.applyTimelock(snapshot.lockedBy(), snapshot.expiresAtMillis() == null
                        ? null : Instant.ofEpochMilli(snapshot.expiresAtMillis()));
            } else if (snapshot.lockType() != null) {
                state.applyLock(snapshot.lockType(), snapshot.lockedBy());
            }
            states.save(state);
        }
        consent.setGagIntensity(guildId, userId, session.getGagIntensity());
        sessions.delete(session);
    }

    private record Component(int level, String name) {}

    private Map<RestraintZone, Component> preset(Rank rank) {
        Map<RestraintZone, Component> result = new EnumMap<>(RestraintZone.class);
        result.put(RestraintZone.SUIT, new Component(11, "toy suit " + rank.name().toLowerCase(java.util.Locale.ROOT)));
        add(result, RestraintDefinition.GAG, 1);
        add(result, RestraintDefinition.HOOD, 8);
        add(result, RestraintDefinition.MITTS, 1);
        add(result, RestraintDefinition.COLLAR, 3);
        add(result, RestraintDefinition.CHASTITY, 3);
        if (rank == Rank.BETA) {
            add(result, RestraintDefinition.ARM_CUFFS, 7);
            add(result, RestraintDefinition.LEG_CUFFS, 2);
        } else if (rank == Rank.OMEGA) {
            add(result, RestraintDefinition.ARM_CUFFS, 1);
            add(result, RestraintDefinition.LEG_CUFFS, 7);
        }
        return result;
    }

    private void add(Map<RestraintZone, Component> components, RestraintDefinition definition, int level) {
        components.put(definition.getZone(), new Component(level, definition.getLevel(level).name()));
    }

    private String writeSnapshot(List<Snapshot> snapshot) {
        try {
            return mapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not save toy suit snapshot", e);
        }
    }

    private List<Snapshot> readSnapshot(String snapshot) {
        try {
            return mapper.readValue(snapshot, new TypeReference<ArrayList<Snapshot>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read toy suit snapshot", e);
        }
    }
}
