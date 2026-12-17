package com.ikhsan.sakuin.risk.component;

import java.math.BigDecimal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.ikhsan.sakuin.risk.dto.RiskContext;
import com.ikhsan.sakuin.risk.dto.RiskDecision;
import com.ikhsan.sakuin.risk.service.RiskRule;

@Order(2)
@Component
public class DailyLimitRule implements RiskRule {

    private final BigDecimal dailyLimit;

    public DailyLimitRule(@Value("${risk.daily-limit:100000000}") BigDecimal dailyLimit) {
        this.dailyLimit = dailyLimit;
    }

    @Override
    public RiskDecision check(RiskContext context) {
        if (context.dailySpent().add(context.amount()).compareTo(dailyLimit) > 0) {
            return RiskDecision.deny("DAILY_LIMIT");
        }
        return RiskDecision.allow();
    }
}
