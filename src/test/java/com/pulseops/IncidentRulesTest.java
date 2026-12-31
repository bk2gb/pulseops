package com.pulseops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import com.pulseops.IncidentRules.Action;
import org.junit.jupiter.api.Test;

class IncidentRulesTest {
    @Test void opensOnThirdFailure() {
        assertEquals(Action.NONE, IncidentRules.apply(1, 0, false, false).action());
        assertEquals(Action.OPEN, IncidentRules.apply(2, 0, false, false).action());
    }
    @Test void closesOnSecondSuccess() {
        assertEquals(Action.NONE, IncidentRules.apply(0, 0, true, true).action());
        assertEquals(Action.CLOSE, IncidentRules.apply(0, 1, true, true).action());
    }
}
