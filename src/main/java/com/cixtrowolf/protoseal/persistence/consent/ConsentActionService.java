package com.cixtrowolf.protoseal.persistence.consent;

import com.cixtrowolf.protoseal.persistence.restraint.RestraintStateService;
import com.cixtrowolf.protoseal.persistence.toysuit.RestraintGuardService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.time.Duration;

@Service
public class ConsentActionService {
    private final ConsentRestraintRequestRepository requests;
    private final ConsentService consent;
    private final RestraintStateService states;
    private final RestraintGuardService guard;

    public ConsentActionService(ConsentRestraintRequestRepository requests, ConsentService consent,
                                RestraintStateService states, RestraintGuardService guard) {
        this.requests = requests;
        this.consent = consent;
        this.states = states;
        this.guard = guard;
    }

    public record Outcome(ConsentService.RestraintRequestResponse response,
                          RestraintStateService.StateUpdateResult restraint,
                          RestraintStateService.GagIntensityUpdateResult gag,
                          RestraintStateService.LockResult lock,
                          RestraintStateService.TimelockResult timelock) {
        private static Outcome noAction(ConsentService.RestraintRequestResponse response) {
            return new Outcome(response, null, null, null, null);
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Outcome respond(String token, String userId, boolean accepted) {
        var target = requests.findTarget(token).orElse(null);
        if (target == null) {
            return Outcome.noAction(new ConsentService.RestraintRequestResponse(
                    ConsentService.RestraintRequestResult.NOT_FOUND, null));
        }
        guard.lock(target.getGuildId(), target.getTargetUserId());
        var response = consent.respondToRestraintRequest(token, userId, accepted);
        if (response.result() != ConsentService.RestraintRequestResult.ACCEPTED) return Outcome.noAction(response);
        var request = response.request();
        return switch (request.getRequestType()) {
            case RESTRAINT -> new Outcome(response, states.saveStateApproved(request.getGuildId(), request.getTargetUserId(),
                    request.getZone(), request.getLevel(), request.getActorUserId(), request.getName(),
                    request.getGagIntensity()), null, null, null);
            case GAG_INTENSITY -> new Outcome(response, null, states.updateGagIntensityApproved(request.getGuildId(),
                    request.getTargetUserId(), request.getGagIntensity()), null, null);
            case LOCK -> new Outcome(response, null, null, states.updateLocksApproved(request.getGuildId(),
                    request.getTargetUserId(), request.getLockType(), request.getActorUserId()), null);
            case TIMELOCK -> new Outcome(response, null, null, null, states.applyTimelockApproved(request.getGuildId(),
                    request.getTargetUserId(), request.getActorUserId(), Duration.ofMinutes(request.getDurationMinutes())));
        };
    }
}
