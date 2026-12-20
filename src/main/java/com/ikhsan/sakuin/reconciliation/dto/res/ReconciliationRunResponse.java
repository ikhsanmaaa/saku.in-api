package com.ikhsan.sakuin.reconciliation.dto.res;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class ReconciliationRunResponse {

    private UUID runId;
    private String status;
    private int checkedCount;
    private int issueCount;
    private Instant startedAt;
    private Instant finishedAt;
    private List<IssueItem> issues;

    public record IssueItem(String type, UUID referenceId, BigDecimal expected, BigDecimal actual) {
    }
}
