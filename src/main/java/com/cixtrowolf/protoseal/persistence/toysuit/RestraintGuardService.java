package com.cixtrowolf.protoseal.persistence.toysuit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RestraintGuardService {
    private final RestraintGuardRepository repository;

    public RestraintGuardService(RestraintGuardRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(String guildId, String userId) {
        String id = guildId + ":" + userId;
        if (repository.lockById(id).isEmpty()) {
            repository.saveAndFlush(new RestraintGuard(id));
        }
    }
}
