package dev.rew1nd.sableschematicapi.api.blueprint.survival;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CostQuoteTest {
    @Test
    void denialSurvivesEmptyBatchesInEitherOrder() {
        var empty = CostQuote.empty(CostTiming.IMMEDIATE_BLOCK);
        var denied = CostQuote.denied(CostTiming.COMMIT);
        var warning = new CostQuote(List.of(), CostTiming.INFORMATIONAL, CostSeverity.WARNING);

        assertEquals(CostSeverity.DENY, empty.merge(denied).compact().severity());
        assertEquals(CostSeverity.DENY, denied.merge(empty).merge(warning).severity());
        assertEquals(CostSeverity.DENY, warning.merge(denied).withTiming(CostTiming.INFORMATIONAL).severity());
        assertEquals(CostSeverity.WARNING, empty.merge(warning).severity());
    }
}
