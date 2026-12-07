package com.cixtrowolf.protoseal.listeners;

import com.cixtrowolf.protoseal.persistence.toysuit.ToySuitService.Result;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToySuitButtonListenerTest {
    @Test
    void everyDomainResultHasAUserFacingMessage() {
        for (Result result : Result.values()) {
            assertFalse(ToySuitButtonListener.resultMessage(result).isBlank(), result.name());
        }
        assertTrue(ToySuitButtonListener.resultMessage(Result.NOT_CONFIRMING_USER).contains("designated user"));
        assertTrue(ToySuitButtonListener.resultMessage(Result.SELF_REMOVAL).contains("/safeword"));
        assertTrue(ToySuitButtonListener.resultMessage(Result.REMOVED).contains("restored"));
    }
}
