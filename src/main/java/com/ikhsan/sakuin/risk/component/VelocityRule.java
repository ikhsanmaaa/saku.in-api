package com.ikhsan.sakuin.risk.component;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.ikhsan.sakuin.risk.dto.RiskContext;
import com.ikhsan.sakuin.risk.dto.RiskDecision;
import com.ikhsan.sakuin.risk.service.RiskRule;

@Order(3)
@Component
public class VelocityRule implements RiskRule {

    private final long maxCount;

    public VelocityRule(@Value("${risk.velocity.max-count:10}") long maxCount) {
        this.maxCount = maxCount;
    }

    @Override
    public RiskDecision check(RiskContext context) {
        if (context.recentCount() >= maxCount) {
            return RiskDecision.deny("VELOCITY");
        }
        return RiskDecision.allow();
    }
}
