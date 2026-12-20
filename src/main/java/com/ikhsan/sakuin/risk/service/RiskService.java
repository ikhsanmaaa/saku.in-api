package com.ikhsan.sakuin.risk.service;

import java.util.List;

import org.springframework.stereotype.Service;

import com.ikhsan.sakuin.risk.dto.RiskContext;
import com.ikhsan.sakuin.risk.dto.RiskDecision;

@Service
public class RiskService implements IRisk {

    private final List<RiskRule> rules;

    public RiskService(List<RiskRule> rules) {
        this.rules = rules;
    }

    @Override
    public RiskDecision evaluate(RiskContext context) {
        for (RiskRule rule : rules) {
            RiskDecision decision = rule.check(context);
            if (!decision.allowed()) {
                return decision;
            }
        }
        return RiskDecision.allow();
    }
}
