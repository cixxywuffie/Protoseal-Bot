package com.cixtrowolf.protoseal.persistence.privacy;

import com.cixtrowolf.protoseal.persistence.channel.BlockedGuildChannelRepository;
import com.cixtrowolf.protoseal.persistence.channel.GuildChannelRepository;
import com.cixtrowolf.protoseal.persistence.channel.GuildSpeechSettingsRepository;
import com.cixtrowolf.protoseal.persistence.consent.ConsentOwnerRequestRepository;
import com.cixtrowolf.protoseal.persistence.consent.ConsentRestraintRequestRepository;
import com.cixtrowolf.protoseal.persistence.consent.ConsentSettingRepository;
import com.cixtrowolf.protoseal.persistence.restraint.RestraintStateRepository;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitSessionRepository;
import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitRequestRepository;
import com.cixtrowolf.protoseal.persistence.toysuit.RestraintGuardRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GuildDataCleanupService {

    private final RestraintStateRepository restraintStateRepository;
    private final ConsentSettingRepository consentSettingRepository;
    private final ConsentOwnerRequestRepository ownerRequestRepository;
    private final ConsentRestraintRequestRepository restraintRequestRepository;
    private final GuildChannelRepository guildChannelRepository;
    private final BlockedGuildChannelRepository blockedGuildChannelRepository;
    private final GuildSpeechSettingsRepository speechSettingsRepository;
    private final ToySuitSessionRepository toySuits;
    private final ToySuitRequestRepository toyRequests;
    private final RestraintGuardRepository guards;

    public GuildDataCleanupService(RestraintStateRepository restraintStateRepository,
                                   ConsentSettingRepository consentSettingRepository,
                                   ConsentOwnerRequestRepository ownerRequestRepository,
                                   ConsentRestraintRequestRepository restraintRequestRepository,
                                   GuildChannelRepository guildChannelRepository,
                                   BlockedGuildChannelRepository blockedGuildChannelRepository,
                                   GuildSpeechSettingsRepository speechSettingsRepository,
                                   ToySuitSessionRepository toySuits, ToySuitRequestRepository toyRequests,
                                   RestraintGuardRepository guards) {
        this.restraintStateRepository = restraintStateRepository;
        this.consentSettingRepository = consentSettingRepository;
        this.ownerRequestRepository = ownerRequestRepository;
        this.restraintRequestRepository = restraintRequestRepository;
        this.guildChannelRepository = guildChannelRepository;
        this.blockedGuildChannelRepository = blockedGuildChannelRepository;
        this.speechSettingsRepository = speechSettingsRepository;
        this.toySuits = toySuits;
        this.toyRequests = toyRequests;
        this.guards = guards;
    }

    @Transactional
    public void deleteForGuild(String guildId) {
        toyRequests.deleteAllByGuildId(guildId);
        toySuits.deleteAllByGuildId(guildId);
        restraintRequestRepository.deleteAllByGuildId(guildId);
        ownerRequestRepository.deleteAllByGuildId(guildId);
        restraintStateRepository.deleteAllByGuildId(guildId);
        consentSettingRepository.deleteAllByGuildId(guildId);
        guildChannelRepository.deleteAllByGuildId(guildId);
        blockedGuildChannelRepository.deleteAllByGuildId(guildId);
        speechSettingsRepository.deleteById(guildId);
        guards.deleteByGuild(guildId);
    }
}
