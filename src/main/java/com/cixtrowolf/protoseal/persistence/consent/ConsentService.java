package com.cixtrowolf.protoseal.persistence.consent;

import com.cixtrowolf.protoseal.model.restraint.GagIntensity;
import com.cixtrowolf.protoseal.model.restraint.RestraintZone;
import com.cixtrowolf.protoseal.persistence.restraint.RestraintStateRepository;
import com.cixtrowolf.protoseal.persistence.toysuit.RestraintGuardService;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitRequestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class ConsentService {

    private final ConsentSettingRepository repository;
    private final ConsentOwnerRequestRepository ownerRequestRepository;
    private final ConsentRestraintRequestRepository restraintRequestRepository;
    private final RestraintGuardService guard;
    private final ToySuitRequestRepository toyRequests;
    private final RestraintStateRepository restraintStates;

    public ConsentService(ConsentSettingRepository repository,
                          ConsentOwnerRequestRepository ownerRequestRepository,
                          ConsentRestraintRequestRepository restraintRequestRepository,
                          RestraintGuardService guard, ToySuitRequestRepository toyRequests,
                          RestraintStateRepository restraintStates) {
        this.restraintStates = restraintStates;
        this.repository = repository;
        this.ownerRequestRepository = ownerRequestRepository;
        this.restraintRequestRepository = restraintRequestRepository;
        this.guard = guard;
        this.toyRequests = toyRequests;
    }

    @Transactional(readOnly = true)
    public boolean canManageRestraints(String guildId, String targetUserId, String actorUserId) {
        var setting = repository.findByGuildIdAndUserId(guildId, targetUserId).orElse(null);
        ConsentMode mode = setting == null ? ConsentMode.ASK : setting.getMode();

        return switch (mode) {
            case ASK -> targetUserId.equals(actorUserId);
            case EXPOSED, PUBLIC -> true;
            case OWNER -> setting != null && actorUserId.equals(setting.getOwnerUserId());
            case DISABLED -> false;
        };
    }

    /** Public users may put restraints on themselves, but cannot remove or replace active ones. */
    @Transactional(readOnly = true)
    public boolean blocksSelfRemoval(String guildId, String targetUserId, String actorUserId) {
        return targetUserId.equals(actorUserId)
                && getConsentStatus(guildId, targetUserId).mode() == ConsentMode.PUBLIC;
    }

    @Transactional(readOnly = true)
    public ConsentStatus getConsentStatus(String guildId, String userId) {
        return repository.findByGuildIdAndUserId(guildId, userId)
                .map(setting -> new ConsentStatus(setting.getMode(), setting.getOwnerUserId()))
                .orElseGet(() -> new ConsentStatus(ConsentMode.ASK, null));
    }

    @Transactional(readOnly = true)
    public GagIntensity getGagIntensity(String guildId, String userId) {
        return repository.findByGuildIdAndUserId(guildId, userId)
                .map(ConsentSetting::getGagIntensity).orElse(GagIntensity.DEFAULT);
    }

    @Transactional
    public void setGagIntensity(String guildId, String userId, GagIntensity intensity) {
        guard.lock(guildId, userId);
        var setting = repository.findByGuildIdAndUserId(guildId, userId)
                .orElseGet(() -> repository.save(new ConsentSetting(guildId, userId, ConsentMode.ASK, null)));
        setting.setGagIntensity(intensity);
    }

    private boolean hasActiveRestraints(String guildId, String userId) {
        return restraintStates.findByGuildIdAndUserIdAndLevelGreaterThanOrderByZoneAsc(guildId, userId, 0)
                .stream().anyMatch(state -> state.getZone() != RestraintZone.NAMETAG);
    }

    /** Changes consent on the user's behalf; returns false while they have active restraints. */
    @Transactional
    public boolean updateConsent(String guildId, String userId, ConsentMode mode, String ownerUserId) {
        guard.lock(guildId, userId);
        if (hasActiveRestraints(guildId, userId)) return false;
        replaceConsent(guildId, userId, mode, ownerUserId);
        return true;
    }

    private void replaceConsent(String guildId, String userId, ConsentMode mode, String ownerUserId) {
        ownerRequestRepository.deleteByGuildIdAndRequesterUserId(guildId, userId);
        restraintRequestRepository.deleteByGuildIdAndTargetUserId(guildId, userId);
        toyRequests.deleteByGuildIdAndTargetId(guildId, userId);
        repository.findByGuildIdAndUserId(guildId, userId)
                .ifPresentOrElse(
                        setting -> setting.update(mode, ownerUserId),
                        () -> repository.save(new ConsentSetting(guildId, userId, mode, ownerUserId)));
    }

    /** Unconditional reset for safeword and administrator moderation. */
    @Transactional
    public void resetConsent(String guildId, String userId) {
        guard.lock(guildId, userId);
        replaceConsent(guildId, userId, ConsentMode.ASK, null);
    }

    @Transactional
    public Optional<String> createOwnerRequest(String guildId, String requesterUserId, String ownerUserId) {
        guard.lock(guildId, requesterUserId);
        if (hasActiveRestraints(guildId, requesterUserId)) return Optional.empty();
        String token = UUID.randomUUID().toString();
        Instant expiresAt = Instant.now().plus(Duration.ofHours(24));
        ownerRequestRepository.findByGuildIdAndRequesterUserId(guildId, requesterUserId)
                .ifPresentOrElse(
                        request -> request.update(token, ownerUserId, expiresAt),
                        () -> ownerRequestRepository.save(new ConsentOwnerRequest(
                                token, guildId, requesterUserId, ownerUserId, expiresAt)));
        return Optional.of(token);
    }

    @Transactional
    public void cancelOwnerRequest(String guildId, String requesterUserId) {
        guard.lock(guildId, requesterUserId);
        ownerRequestRepository.deleteByGuildIdAndRequesterUserId(guildId, requesterUserId);
    }

    @Transactional(readOnly = true)
    public boolean requiresRestraintApproval(String guildId, String targetUserId, String actorUserId) {
        if (targetUserId.equals(actorUserId)) return false;
        return getConsentStatus(guildId, targetUserId).mode() == ConsentMode.ASK;
    }

    @Transactional
    public String createRestraintRequest(String guildId, String targetUserId, String actorUserId, String channelId,
                                         com.cixtrowolf.protoseal.model.restraint.RestraintZone zone,
                                         int level, String name) {
        return createRestraintRequest(guildId, targetUserId, actorUserId, channelId, zone, level, name, null);
    }

    @Transactional
    public String createRestraintRequest(String guildId, String targetUserId, String actorUserId, String channelId,
                                         com.cixtrowolf.protoseal.model.restraint.RestraintZone zone,
                                         int level, String name, GagIntensity intensity) {
        guard.lock(guildId, targetUserId);
        String token = UUID.randomUUID().toString();
        var request = new ConsentRestraintRequest(token, guildId, targetUserId, actorUserId, channelId,
                zone, level, name, Instant.now().plus(Duration.ofMinutes(5)));
        request.setGagIntensity(intensity);
        restraintRequestRepository.save(request);
        return token;
    }

    @Transactional
    public String createGagIntensityRequest(String guildId, String targetUserId, String actorUserId, String channelId,
                                            GagIntensity intensity) {
        guard.lock(guildId, targetUserId);
        String token = UUID.randomUUID().toString();
        var request = new ConsentRestraintRequest(token, guildId, targetUserId, actorUserId, channelId,
                ConsentRestraintRequest.RequestType.GAG_INTENSITY, null, null,
                Instant.now().plus(Duration.ofMinutes(5)));
        request.setGagIntensity(intensity);
        restraintRequestRepository.save(request);
        return token;
    }

    @Transactional
    public void cancelRestraintRequest(String token) {
        restraintRequestRepository.findByToken(token).ifPresent(restraintRequestRepository::delete);
    }

    @Transactional
    public void cancelRequestsForTarget(String guildId, String targetUserId) {
        restraintRequestRepository.deleteByGuildIdAndTargetUserId(guildId, targetUserId);
    }

    @Transactional
    public String createLockRequest(String guildId, String targetUserId, String actorUserId, String channelId,
                                    com.cixtrowolf.protoseal.model.restraint.RestraintLockType lockType) {
        guard.lock(guildId, targetUserId);
        String token = UUID.randomUUID().toString();
        restraintRequestRepository.save(new ConsentRestraintRequest(token, guildId, targetUserId, actorUserId,
                channelId, ConsentRestraintRequest.RequestType.LOCK, lockType, null,
                Instant.now().plus(Duration.ofMinutes(5))));
        return token;
    }

    @Transactional
    public String createTimelockRequest(String guildId, String targetUserId, String actorUserId, String channelId,
                                        long minutes) {
        guard.lock(guildId, targetUserId);
        String token = UUID.randomUUID().toString();
        restraintRequestRepository.save(new ConsentRestraintRequest(token, guildId, targetUserId, actorUserId,
                channelId, ConsentRestraintRequest.RequestType.TIMELOCK, null, minutes,
                Instant.now().plus(Duration.ofMinutes(5))));
        return token;
    }

    @Transactional
    public RestraintRequestResponse respondToRestraintRequest(String token, String actorUserId, boolean accepted) {
        var request = restraintRequestRepository.findByToken(token).orElse(null);
        if (request == null) return new RestraintRequestResponse(RestraintRequestResult.NOT_FOUND, null);
        if (!request.getTargetUserId().equals(actorUserId)) {
            return new RestraintRequestResponse(RestraintRequestResult.NOT_TARGET_USER, null);
        }
        restraintRequestRepository.delete(request);
        if (request.getExpiresAt().isBefore(Instant.now())) {
            return new RestraintRequestResponse(RestraintRequestResult.EXPIRED, null);
        }
        if (getConsentStatus(request.getGuildId(), request.getTargetUserId()).mode() != ConsentMode.ASK) {
            return new RestraintRequestResponse(RestraintRequestResult.CONSENT_CHANGED, null);
        }
        return new RestraintRequestResponse(
                accepted ? RestraintRequestResult.ACCEPTED : RestraintRequestResult.REJECTED, request);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OwnerRequestResponse respondToOwnerRequest(String token, String actorUserId, boolean accepted) {
        var requester = ownerRequestRepository.findRequester(token).orElse(null);
        if (requester == null) return new OwnerRequestResponse(OwnerRequestResult.NOT_FOUND, null);
        guard.lock(requester.getGuildId(), requester.getRequesterUserId());
        var request = ownerRequestRepository.findByToken(token).orElse(null);
        if (request == null) {
            return new OwnerRequestResponse(OwnerRequestResult.NOT_FOUND, null);
        }
        if (!request.getOwnerUserId().equals(actorUserId)) {
            return new OwnerRequestResponse(OwnerRequestResult.NOT_INVITED_USER, request.getRequesterUserId());
        }
        if (request.getExpiresAt().isBefore(Instant.now())) {
            ownerRequestRepository.delete(request);
            return new OwnerRequestResponse(OwnerRequestResult.EXPIRED, request.getRequesterUserId());
        }

        ownerRequestRepository.delete(request);
        if (!accepted) {
            return new OwnerRequestResponse(OwnerRequestResult.REJECTED, request.getRequesterUserId());
        }

        if (!updateConsent(request.getGuildId(), request.getRequesterUserId(), ConsentMode.OWNER,
                request.getOwnerUserId())) {
            return new OwnerRequestResponse(OwnerRequestResult.RESTRAINED, request.getRequesterUserId());
        }
        return new OwnerRequestResponse(OwnerRequestResult.ACCEPTED, request.getRequesterUserId());
    }

    public enum OwnerRequestResult {
        ACCEPTED,
        REJECTED,
        EXPIRED,
        NOT_FOUND,
        NOT_INVITED_USER,
        RESTRAINED
    }

    public record OwnerRequestResponse(OwnerRequestResult result, String requesterUserId) {
    }

    public enum RestraintRequestResult { ACCEPTED, REJECTED, EXPIRED, NOT_FOUND, NOT_TARGET_USER, CONSENT_CHANGED }
    public record RestraintRequestResponse(RestraintRequestResult result, ConsentRestraintRequest request) {}

    public record ConsentStatus(ConsentMode mode, String ownerUserId) {
    }
}
