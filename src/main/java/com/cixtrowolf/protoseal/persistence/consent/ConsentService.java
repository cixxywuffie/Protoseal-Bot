package com.cixtrowolf.protoseal.persistence.consent;

import com.cixtrowolf.protoseal.model.restraint.GagIntensity;
import com.cixtrowolf.protoseal.persistence.toysuit.RestraintGuardService;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitRequestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Service
public class ConsentService {

    private final ConsentSettingRepository repository;
    private final ConsentOwnerRequestRepository ownerRequestRepository;
    private final ConsentRestraintRequestRepository restraintRequestRepository;
    private final RestraintGuardService guard;
    private final ToySuitRequestRepository toyRequests;

    public ConsentService(ConsentSettingRepository repository,
                          ConsentOwnerRequestRepository ownerRequestRepository,
                          ConsentRestraintRequestRepository restraintRequestRepository,
                          RestraintGuardService guard, ToySuitRequestRepository toyRequests) {
        this.repository = repository;
        this.ownerRequestRepository = ownerRequestRepository;
        this.restraintRequestRepository = restraintRequestRepository;
        this.guard = guard;
        this.toyRequests = toyRequests;
    }

    @Transactional(readOnly = true)
    public boolean canManageRestraints(String guildId, String targetUserId, String actorUserId) {
        var setting = repository.findByGuildIdAndUserId(guildId, targetUserId).orElse(null);
        ConsentMode mode = setting == null ? ConsentMode.SELF_ONLY : setting.getMode();

        return switch (mode) {
            case SELF_ONLY -> targetUserId.equals(actorUserId);
            case ASK -> targetUserId.equals(actorUserId);
            case EXPOSED -> true;
            case OWNER -> setting != null && actorUserId.equals(setting.getOwnerUserId());
            case DISABLED -> false;
        };
    }

    @Transactional(readOnly = true)
    public ConsentStatus getConsentStatus(String guildId, String userId) {
        return repository.findByGuildIdAndUserId(guildId, userId)
                .map(setting -> new ConsentStatus(setting.getMode(), setting.getOwnerUserId()))
                .orElseGet(() -> new ConsentStatus(ConsentMode.SELF_ONLY, null));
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
                .orElseGet(() -> repository.save(new ConsentSetting(guildId, userId, ConsentMode.SELF_ONLY, null)));
        setting.setGagIntensity(intensity);
    }

    @Transactional
    public void updateConsent(String guildId, String userId, ConsentMode mode, String ownerUserId) {
        guard.lock(guildId, userId);
        ownerRequestRepository.deleteByGuildIdAndRequesterUserId(guildId, userId);
        restraintRequestRepository.deleteByGuildIdAndTargetUserId(guildId, userId);
        toyRequests.deleteByGuildIdAndTargetId(guildId, userId);
        repository.findByGuildIdAndUserId(guildId, userId)
                .ifPresentOrElse(
                        setting -> setting.update(mode, ownerUserId),
                        () -> repository.save(new ConsentSetting(guildId, userId, mode, ownerUserId)));
    }

    @Transactional
    public void resetConsent(String guildId, String userId) {
        updateConsent(guildId, userId, ConsentMode.SELF_ONLY, null);
    }

    @Transactional
    public String createOwnerRequest(String guildId, String requesterUserId, String ownerUserId) {
        guard.lock(guildId, requesterUserId);
        String token = UUID.randomUUID().toString();
        Instant expiresAt = Instant.now().plus(Duration.ofHours(24));
        ownerRequestRepository.findByGuildIdAndRequesterUserId(guildId, requesterUserId)
                .ifPresentOrElse(
                        request -> request.update(token, ownerUserId, expiresAt),
                        () -> ownerRequestRepository.save(new ConsentOwnerRequest(
                                token, guildId, requesterUserId, ownerUserId, expiresAt)));
        return token;
    }

    @Transactional
    public void cancelOwnerRequest(String guildId, String requesterUserId) {
        guard.lock(guildId, requesterUserId);
        ownerRequestRepository.deleteByGuildIdAndRequesterUserId(guildId, requesterUserId);
    }

    @Transactional(readOnly = true)
    public boolean requiresRestraintApproval(String guildId, String targetUserId, String actorUserId) {
        if (targetUserId.equals(actorUserId)) return false;
        return repository.findByGuildIdAndUserId(guildId, targetUserId)
                .map(setting -> setting.getMode() == ConsentMode.ASK)
                .orElse(false);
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
        var setting = repository.findByGuildIdAndUserId(request.getGuildId(), request.getTargetUserId()).orElse(null);
        if (setting == null || setting.getMode() != ConsentMode.ASK) {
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

        updateConsent(request.getGuildId(), request.getRequesterUserId(), ConsentMode.OWNER, request.getOwnerUserId());
        return new OwnerRequestResponse(OwnerRequestResult.ACCEPTED, request.getRequesterUserId());
    }

    public enum OwnerRequestResult {
        ACCEPTED,
        REJECTED,
        EXPIRED,
        NOT_FOUND,
        NOT_INVITED_USER
    }

    public record OwnerRequestResponse(OwnerRequestResult result, String requesterUserId) {
    }

    public enum RestraintRequestResult { ACCEPTED, REJECTED, EXPIRED, NOT_FOUND, NOT_TARGET_USER, CONSENT_CHANGED }
    public record RestraintRequestResponse(RestraintRequestResult result, ConsentRestraintRequest request) {}

    public record ConsentStatus(ConsentMode mode, String ownerUserId) {
    }
}
