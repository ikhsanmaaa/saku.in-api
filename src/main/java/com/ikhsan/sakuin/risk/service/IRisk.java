package com.ikhsan.sakuin.risk.service;

import com.ikhsan.sakuin.risk.dto.RiskContext;
import com.ikhsan.sakuin.risk.dto.RiskDecision;

public interface IRisk {
    RiskDecision evaluate(RiskContext context);

}
