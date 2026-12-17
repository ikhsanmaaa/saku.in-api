package com.ikhsan.sakuin.risk.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.ikhsan.sakuin.enumerate.TransactionType;
import com.ikhsan.sakuin.risk.component.DailyLimitRule;
import com.ikhsan.sakuin.risk.component.MaxAmountRule;
import com.ikhsan.sakuin.risk.component.VelocityRule;
import com.ikhsan.sakuin.risk.dto.RiskContext;
import com.ikhsan.sakuin.risk.dto.RiskDecision;

class RiskRulesUnitTest {

    @Test
    void maxAmountRule_shouldAllowAtBoundaryAndDenyAbove() {
        MaxAmountRule rule = new MaxAmountRule(new BigDecimal("50000"));

        assertTrue(rule.check(ctx("50000", "0", 0)).allowed());

        RiskDecision denied = rule.check(ctx("50000.01", "0", 0));
        assertFalse(denied.allowed());
        assertEquals("AMOUNT_LIMIT", denied.reasonCode());
    }

    @Test
    void dailyLimitRule_shouldAllowAtBoundaryAndDenyAbove() {
        DailyLimitRule rule = new DailyLimitRule(new BigDecimal("100000"));

        assertTrue(rule.check(ctx("40000", "60000", 1)).allowed());

        RiskDecision denied = rule.check(ctx("40000.01", "60000", 1));
        assertFalse(denied.allowed());
        assertEquals("DAILY_LIMIT", denied.reasonCode());
    }

    @Test
    void velocityRule_shouldAllowBelowMaxCountAndDenyAtMaxCount() {
        VelocityRule rule = new VelocityRule(3);

        assertTrue(rule.check(ctx("10000", "0", 2)).allowed());

        RiskDecision denied = rule.check(ctx("10000", "0", 3));
        assertFalse(denied.allowed());
        assertEquals("VELOCITY", denied.reasonCode());
    }

    @Test
    void riskService_shouldStopAtFirstDeny() {
        RiskService service = new RiskService(List.of(
                new MaxAmountRule(new BigDecimal("50000")),
                new DailyLimitRule(new BigDecimal("100000")),
                new VelocityRule(3)));

        RiskDecision allPass = service.evaluate(ctx("10000", "0", 0));
        assertTrue(allPass.allowed());
        assertNull(allPass.reasonCode());

        RiskDecision denied = service.evaluate(ctx("60000", "90000", 5));
        assertFalse(denied.allowed());
        assertEquals("AMOUNT_LIMIT", denied.reasonCode());
    }

    private RiskContext ctx(String amount, String dailySpent, long recentCount) {
        return new RiskContext(
                UUID.randomUUID(),
                UUID.randomUUID(),
                TransactionType.WITHDRAW,
                new BigDecimal(amount),
                new BigDecimal(dailySpent),
                recentCount);
    }
}
