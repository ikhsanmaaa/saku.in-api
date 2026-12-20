package com.ikhsan.sakuin.reconciliation.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "reconciliation_issue")
@Getter
@Setter
@NoArgsConstructor
public class ReconciliationIssueEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "run_id", nullable = false, updatable = false)
    private UUID runId;

    @Column(name = "type", nullable = false, length = 50)
    private String type;

    @Column(name = "reference_id")
    private UUID referenceId;

    @Column(name = "expected", precision = 19, scale = 2)
    private BigDecimal expected;

    @Column(name = "actual", precision = 19, scale = 2)
    private BigDecimal actual;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
