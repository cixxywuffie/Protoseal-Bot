package com.cixtrowolf.protoseal.speech;

import com.cixtrowolf.protoseal.model.restraint.GagIntensity;
import com.cixtrowolf.protoseal.model.restraint.RestraintDefinition;
import com.cixtrowolf.protoseal.model.restraint.RestraintZone;
import com.cixtrowolf.protoseal.persistence.consent.ConsentService;
import com.cixtrowolf.protoseal.persistence.restraint.RestraintStateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class GagSpeechService {
    private static final String TRANSFORM_ESCAPE_PREFIX = "/>";

    private final RestraintStateRepository restraints;
    private final ConsentService consent;
    private final GagSpeechTransformer transformer;

    public GagSpeechService(RestraintStateRepository restraints, ConsentService consent,
                            GagSpeechTransformer transformer) {
        this.restraints = restraints;
        this.consent = consent;
        this.transformer = transformer;
    }

    @Transactional(readOnly = true)
    public boolean hasActiveEffect(String guildId, String userId) {
        var state = restraints.findByGuildIdAndUserIdAndZone(guildId, userId, RestraintZone.GAG);
        if (state.isEmpty() || state.get().getLevel() <= 0) return false;
        int level = state.get().getLevel();
        return level == RestraintDefinition.REINDEER_MUZZLE_LEVEL
                || consent.getGagIntensity(guildId, userId).resolve(level) != GagIntensity.NONE;
    }

    @Transactional(readOnly = true)
    public Optional<String> transform(String guildId, String userId, String content) {
        var state = restraints.findByGuildIdAndUserIdAndZone(guildId, userId, RestraintZone.GAG);
        if (state.isEmpty() || state.get().getLevel() <= 0) return Optional.empty();
        int level = state.get().getLevel();
        if (content.startsWith(TRANSFORM_ESCAPE_PREFIX)) {
            String untransformed = content.substring(TRANSFORM_ESCAPE_PREFIX.length());
            if (untransformed.startsWith(" ")) untransformed = untransformed.substring(1);
            return untransformed.isBlank() ? Optional.empty() : Optional.of(untransformed);
        }
        if (level == RestraintDefinition.REINDEER_MUZZLE_LEVEL) return Optional.of("Hrrn! Hrrn!");
        GagIntensity intensity = consent.getGagIntensity(guildId, userId).resolve(level);
        if (intensity == GagIntensity.NONE) return Optional.empty();
        String transformed = transformer.transform(content, intensity);
        return transformed.equals(content) ? Optional.empty() : Optional.of(transformed);
    }
}
