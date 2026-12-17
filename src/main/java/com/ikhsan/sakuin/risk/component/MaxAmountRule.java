package com.ikhsan.sakuin.risk.component;

import java.math.BigDecimal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.ikhsan.sakuin.risk.dto.RiskContext;
import com.ikhsan.sakuin.risk.dto.RiskDecision;
import com.ikhsan.sakuin.risk.service.RiskRule;

@Order(1)
@Component
public class MaxAmountRule implements RiskRule {

    private final BigDecimal maxAmount;

    public MaxAmountRule(@Value("${risk.max-amount:15000000}") BigDecimal maxAmount) {
        this.maxAmount = maxAmount;
    }

    @Override
    public RiskDecision check(RiskContext context) {
        if (context.amount().compareTo(maxAmount) > 0) {
            return RiskDecision.deny("AMOUNT_LIMIT");
        }
        return RiskDecision.allow();
    }

}
