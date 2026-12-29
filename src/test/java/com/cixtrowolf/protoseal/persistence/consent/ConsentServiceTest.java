package com.cixtrowolf.protoseal.persistence.consent;

import com.cixtrowolf.protoseal.model.restraint.GagIntensity;
import com.cixtrowolf.protoseal.model.restraint.RestraintZone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConsentServiceTest {

    @Mock
    private ConsentSettingRepository settingRepository;

    @Mock
    private ConsentOwnerRequestRepository ownerRequestRepository;

    @Mock
    private ConsentRestraintRequestRepository restraintRequestRepository;

    @Mock
    private com.cixtrowolf.protoseal.persistence.restraint.RestraintStateRepository restraintStateRepository;

    private ConsentService consentService;

    @BeforeEach
    void setUp() {
        consentService = new ConsentService(settingRepository, ownerRequestRepository, restraintRequestRepository,
                org.mockito.Mockito.mock(com.cixtrowolf.protoseal.persistence.toysuit.RestraintGuardService.class),
                org.mockito.Mockito.mock(com.cixtrowolf.protoseal.persistence.toysuit.ToySuitRequestRepository.class),
                restraintStateRepository);
    }

    @Test
    void activeRestraintsBlockConsentChangesButNotTheSafewordReset() {
        when(restraintStateRepository.findByGuildIdAndUserIdAndLevelGreaterThanOrderByZoneAsc("guild", "target", 0))
                .thenReturn(java.util.List.of(new com.cixtrowolf.protoseal.persistence.restraint.RestraintState(
                        "guild", "target", com.cixtrowolf.protoseal.model.restraint.RestraintZone.GAG, 1, "gag")));
        var setting = new ConsentSetting("guild", "target", ConsentMode.PUBLIC, null);
        when(settingRepository.findByGuildIdAndUserId("guild", "target")).thenReturn(Optional.of(setting));

        assertFalse(consentService.updateConsent("guild", "target", ConsentMode.ASK, null));
        assertTrue(consentService.createOwnerRequest("guild", "target", "owner").isEmpty());
        assertEquals(ConsentMode.PUBLIC, setting.getMode());

        consentService.resetConsent("guild", "target");
        assertEquals(ConsentMode.ASK, setting.getMode());
    }

    @Test
    void defaultsToAskForUsersWithoutSettings() {
        when(settingRepository.findByGuildIdAndUserId("guild", "target")).thenReturn(Optional.empty());

        assertTrue(consentService.canManageRestraints("guild", "target", "target"));
        assertFalse(consentService.canManageRestraints("guild", "target", "other"));
        assertTrue(consentService.requiresRestraintApproval("guild", "target", "other"));
    }

    @Test
    void userWithoutSettingsCanAcceptARequest() {
        var request = new ConsentRestraintRequest("token", "guild", "target", "actor", "channel",
                com.cixtrowolf.protoseal.model.restraint.RestraintZone.GAG, 1, "ball gag",
                Instant.now().plusSeconds(60));
        when(restraintRequestRepository.findByToken("token")).thenReturn(Optional.of(request));

        assertEquals(ConsentService.RestraintRequestResult.ACCEPTED,
                consentService.respondToRestraintRequest("token", "target", true).result());
    }

    @Test
    void statusDefaultsToAskWhenNoSettingExists() {
        when(settingRepository.findByGuildIdAndUserId("guild", "target")).thenReturn(Optional.empty());

        var status = consentService.getConsentStatus("guild", "target");

        assertEquals(ConsentMode.ASK, status.mode());
        assertEquals(null, status.ownerUserId());
    }

    @Test
    void statusIncludesTheSelectedOwner() {
        var setting = new ConsentSetting("guild", "target", ConsentMode.OWNER, "owner");
        when(settingRepository.findByGuildIdAndUserId("guild", "target")).thenReturn(Optional.of(setting));

        var status = consentService.getConsentStatus("guild", "target");

        assertEquals(ConsentMode.OWNER, status.mode());
        assertEquals("owner", status.ownerUserId());
    }

    @Test
    void publicAllowsEveryUserButBlocksSelfRemoval() {
        var setting = new ConsentSetting("guild", "target", ConsentMode.PUBLIC, null);
        when(settingRepository.findByGuildIdAndUserId("guild", "target")).thenReturn(Optional.of(setting));

        assertTrue(consentService.canManageRestraints("guild", "target", "other"));
        assertTrue(consentService.canManageRestraints("guild", "target", "target"));
        assertTrue(consentService.blocksSelfRemoval("guild", "target", "target"));
        assertFalse(consentService.blocksSelfRemoval("guild", "target", "other"));
    }

    @Test
    void exposedAllowsEveryUser() {
        var setting = new ConsentSetting("guild", "target", ConsentMode.EXPOSED, null);
        when(settingRepository.findByGuildIdAndUserId("guild", "target")).thenReturn(Optional.of(setting));

        assertTrue(consentService.canManageRestraints("guild", "target", "other"));
    }

    @Test
    void askAllowsSelfAndRequiresApprovalForOtherUsers() {
        var setting = new ConsentSetting("guild", "target", ConsentMode.ASK, null);
        when(settingRepository.findByGuildIdAndUserId("guild", "target")).thenReturn(Optional.of(setting));

        assertTrue(consentService.canManageRestraints("guild", "target", "target"));
        assertFalse(consentService.canManageRestraints("guild", "target", "other"));
        assertTrue(consentService.requiresRestraintApproval("guild", "target", "other"));
        assertFalse(consentService.requiresRestraintApproval("guild", "target", "target"));
    }

    @Test
    void acceptedAskRequestIsSingleUseAndReturnsTheApprovedAction() {
        var setting = new ConsentSetting("guild", "target", ConsentMode.ASK, null);
        var request = new ConsentRestraintRequest("token", "guild", "target", "actor", "channel",
                com.cixtrowolf.protoseal.model.restraint.RestraintZone.GAG, 1, "ball gag",
                Instant.now().plusSeconds(60));
        when(restraintRequestRepository.findByToken("token")).thenReturn(Optional.of(request));
        when(settingRepository.findByGuildIdAndUserId("guild", "target")).thenReturn(Optional.of(setting));

        var response = consentService.respondToRestraintRequest("token", "target", true);

        assertEquals(ConsentService.RestraintRequestResult.ACCEPTED, response.result());
        assertEquals(request, response.request());
        verify(restraintRequestRepository).delete(request);
    }

    @Test
    void askRequestPersistsTheRequestedIntensity() {
        consentService.createRestraintRequest("guild", "target", "actor", "channel",
                RestraintZone.GAG, 1, "ball gag", GagIntensity.STRONG);
        var captor = org.mockito.ArgumentCaptor.forClass(ConsentRestraintRequest.class);
        verify(restraintRequestRepository).save(captor.capture());
        assertEquals(GagIntensity.STRONG, captor.getValue().getGagIntensity());
    }

    @Test
    void intensityOnlyApprovalRequestDoesNotContainARestraintChange() {
        consentService.createGagIntensityRequest("guild", "target", "actor", "channel", GagIntensity.STRONG);
        var captor = org.mockito.ArgumentCaptor.forClass(ConsentRestraintRequest.class);
        verify(restraintRequestRepository).save(captor.capture());

        var request = captor.getValue();
        assertEquals(ConsentRestraintRequest.RequestType.GAG_INTENSITY, request.getRequestType());
        assertEquals(GagIntensity.STRONG, request.getGagIntensity());
        assertEquals(null, request.getZone());
        assertEquals(null, request.getName());
    }

    @Test
    void consentResetDoesNotEraseGagIntensity() {
        var setting = new ConsentSetting("guild", "target", ConsentMode.ASK, null);
        setting.setGagIntensity(GagIntensity.LIGHT);
        when(settingRepository.findByGuildIdAndUserId("guild", "target")).thenReturn(Optional.of(setting));
        consentService.resetConsent("guild", "target");
        assertEquals(GagIntensity.LIGHT, consentService.getGagIntensity("guild", "target"));
        assertEquals(ConsentMode.ASK, setting.getMode());
    }

    @Test
    void ownerAllowsOnlyTheSelectedOwner() {
        var setting = new ConsentSetting("guild", "target", ConsentMode.OWNER, "owner");
        when(settingRepository.findByGuildIdAndUserId("guild", "target")).thenReturn(Optional.of(setting));

        assertTrue(consentService.canManageRestraints("guild", "target", "owner"));
        assertFalse(consentService.canManageRestraints("guild", "target", "target"));
        assertFalse(consentService.canManageRestraints("guild", "target", "other"));
    }

    @Test
    void disabledRejectsEveryUser() {
        var setting = new ConsentSetting("guild", "target", ConsentMode.DISABLED, null);
        when(settingRepository.findByGuildIdAndUserId("guild", "target")).thenReturn(Optional.of(setting));

        assertFalse(consentService.canManageRestraints("guild", "target", "target"));
        assertFalse(consentService.canManageRestraints("guild", "target", "other"));
    }

    @Test
    void updatingConsentCancelsPendingRequestAndClearsAnOldOwner() {
        var setting = new ConsentSetting("guild", "target", ConsentMode.OWNER, "old-owner");
        when(settingRepository.findByGuildIdAndUserId("guild", "target")).thenReturn(Optional.of(setting));

        consentService.updateConsent("guild", "target", ConsentMode.EXPOSED, null);

        verify(ownerRequestRepository).deleteByGuildIdAndRequesterUserId("guild", "target");
        verify(restraintRequestRepository).deleteByGuildIdAndTargetUserId("guild", "target");
        assertEquals(ConsentMode.EXPOSED, setting.getMode());
        assertEquals(null, setting.getOwnerUserId());
        verify(settingRepository, never()).save(any());
    }

    @Test
    void creatingOwnerRequestPersistsATokenThatExpiresInTwentyFourHours() {
        when(ownerRequestRepository.findByGuildIdAndRequesterUserId("guild", "target"))
                .thenReturn(Optional.empty());
        var before = Instant.now().plusSeconds(24 * 60 * 60 - 2);

        String token = consentService.createOwnerRequest("guild", "target", "owner").orElseThrow();

        var captor = org.mockito.ArgumentCaptor.forClass(ConsentOwnerRequest.class);
        verify(ownerRequestRepository).save(captor.capture());
        var request = captor.getValue();
        assertNotNull(token);
        assertFalse(token.isBlank());
        assertEquals(token, request.getToken());
        assertEquals("guild", request.getGuildId());
        assertEquals("target", request.getRequesterUserId());
        assertEquals("owner", request.getOwnerUserId());
        assertTrue(request.getExpiresAt().isAfter(before));
        assertTrue(request.getExpiresAt().isBefore(Instant.now().plusSeconds(24 * 60 * 60 + 2)));
    }

    @Test
    void onlyInvitedOwnerCanAnswerARequest() {
        var request = requestExpiringAt(Instant.now().plusSeconds(60));
        stubRequester();
        when(ownerRequestRepository.findByToken("token")).thenReturn(Optional.of(request));

        var response = consentService.respondToOwnerRequest("token", "intruder", true);

        assertEquals(ConsentService.OwnerRequestResult.NOT_INVITED_USER, response.result());
        assertEquals("target", response.requesterUserId());
        verify(ownerRequestRepository, never()).delete(any());
        verify(settingRepository, never()).save(any());
    }

    @Test
    void expiredOwnerRequestCannotChangeConsent() {
        var request = requestExpiringAt(Instant.now().minusSeconds(1));
        stubRequester();
        when(ownerRequestRepository.findByToken("token")).thenReturn(Optional.of(request));

        var response = consentService.respondToOwnerRequest("token", "owner", true);

        assertEquals(ConsentService.OwnerRequestResult.EXPIRED, response.result());
        verify(ownerRequestRepository).delete(request);
        verify(settingRepository, never()).save(any());
    }

    @Test
    void rejectingOwnerRequestDeletesItWithoutChangingConsent() {
        var request = requestExpiringAt(Instant.now().plusSeconds(60));
        stubRequester();
        when(ownerRequestRepository.findByToken("token")).thenReturn(Optional.of(request));

        var response = consentService.respondToOwnerRequest("token", "owner", false);

        assertEquals(ConsentService.OwnerRequestResult.REJECTED, response.result());
        verify(ownerRequestRepository).delete(request);
        verify(settingRepository, never()).findByGuildIdAndUserId(any(), any());
        verify(settingRepository, never()).save(any());
    }

    @Test
    void acceptingOwnerRequestActivatesOwnerConsent() {
        var request = requestExpiringAt(Instant.now().plusSeconds(60));
        stubRequester();
        var setting = new ConsentSetting("guild", "target", ConsentMode.ASK, null);
        when(ownerRequestRepository.findByToken("token")).thenReturn(Optional.of(request));
        when(settingRepository.findByGuildIdAndUserId("guild", "target")).thenReturn(Optional.of(setting));

        var response = consentService.respondToOwnerRequest("token", "owner", true);

        assertEquals(ConsentService.OwnerRequestResult.ACCEPTED, response.result());
        assertEquals(ConsentMode.OWNER, setting.getMode());
        assertEquals("owner", setting.getOwnerUserId());
        verify(ownerRequestRepository).delete(request);
    }

    @Test
    void unknownOwnerRequestReturnsNotFound() {
        when(ownerRequestRepository.findRequester("missing")).thenReturn(Optional.empty());

        var response = consentService.respondToOwnerRequest("missing", "owner", true);

        assertEquals(ConsentService.OwnerRequestResult.NOT_FOUND, response.result());
        assertEquals(null, response.requesterUserId());
    }

    private ConsentOwnerRequest requestExpiringAt(Instant expiresAt) {
        return new ConsentOwnerRequest("token", "guild", "target", "owner", expiresAt);
    }

    private void stubRequester() {
        var requester = org.mockito.Mockito.mock(ConsentOwnerRequestRepository.Requester.class);
        when(requester.getGuildId()).thenReturn("guild");
        when(requester.getRequesterUserId()).thenReturn("target");
        when(ownerRequestRepository.findRequester("token")).thenReturn(Optional.of(requester));
    }
}
