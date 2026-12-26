package com.ikhsan.sakuin.reconciliation.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ikhsan.sakuin.audit.service.IAudit;
import com.ikhsan.sakuin.enumerate.AuditAction;
import com.ikhsan.sakuin.reconciliation.dto.res.ReconciliationRunResponse;
import com.ikhsan.sakuin.reconciliation.dto.res.ReconciliationRunResponse.IssueItem;
import com.ikhsan.sakuin.reconciliation.entity.ReconciliationIssueEntity;
import com.ikhsan.sakuin.reconciliation.entity.ReconciliationRunEntity;
import com.ikhsan.sakuin.reconciliation.repo.ReconciliationIssueRepository;
import com.ikhsan.sakuin.reconciliation.repo.ReconciliationRunRepository;

import io.micrometer.core.instrument.MeterRegistry;

@Service
public class ReconciliationService implements IReconciliation {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);

    private final ReconciliationRunRepository runRepository;
    private final ReconciliationIssueRepository issueRepository;
    private final JdbcTemplate jdbcTemplate;
    private final IAudit audit;
    private final Clock clock;
    private final MeterRegistry meterRegistry;

    public ReconciliationService(ReconciliationRunRepository runRepository,
            ReconciliationIssueRepository issueRepository,
            JdbcTemplate jdbcTemplate,
            IAudit audit,
            Clock clock,
            MeterRegistry meterRegistry) {
        this.runRepository = runRepository;
        this.issueRepository = issueRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.audit = audit;
        this.clock = clock;
        this.meterRegistry = meterRegistry;
    }

    @Scheduled(cron = "${reconciliation.cron:0 0 2 * * *}", zone = "Asia/Jakarta")
    @Transactional
    public void scheduledReconciliation() {
        runReconciliation(null);
    }

    @Override
    @Transactional
    public ReconciliationRunResponse runReconciliation(UUID actorUserId) {
        Instant startedAt = clock.instant();
        ReconciliationRunEntity run = new ReconciliationRunEntity();
        run.setStartedAt(startedAt);
        run.setStatus("RUNNING");
        ReconciliationRunEntity savedRun = runRepository.saveAndFlush(run);

        List<ReconciliationIssueEntity> issues = new ArrayList<>();
        Instant now = clock.instant();

        // R1: wallet.balance vs SUM(CREDIT) - SUM(DEBIT) per wallet
        Integer walletCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM wallet", Integer.class);
        jdbcTemplate.query("""
                SELECT w.id,
                       COALESCE(SUM(CASE WHEN le.direction = 'CREDIT' THEN le.amount ELSE -le.amount END), 0) AS ledger_balance,
                       w.balance AS snapshot_balance
                FROM wallet w
                JOIN ledger_account la ON la.wallet_id = w.id
                LEFT JOIN ledger_entry le ON le.account_id = la.id
                GROUP BY w.id, w.balance
                HAVING w.balance <> COALESCE(SUM(CASE WHEN le.direction = 'CREDIT' THEN le.amount ELSE -le.amount END), 0)
                """, rs -> {
            issues.add(buildIssue(savedRun.getId(), "BALANCE_MISMATCH",
                    UUID.fromString(rs.getString("id")),
                    rs.getBigDecimal("ledger_balance"),
                    rs.getBigDecimal("snapshot_balance"),
                    now));
        });

        // R2: SUM(DEBIT) vs SUM(CREDIT) per transaction_id
        jdbcTemplate.query("""
                SELECT transaction_id,
                       COALESCE(SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE 0 END), 0) AS total_debit,
                       COALESCE(SUM(CASE WHEN direction = 'CREDIT' THEN amount ELSE 0 END), 0) AS total_credit
                FROM ledger_entry
                GROUP BY transaction_id
                HAVING COALESCE(SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE 0 END), 0)
                    <> COALESCE(SUM(CASE WHEN direction = 'CREDIT' THEN amount ELSE 0 END), 0)
                """, rs -> {
            issues.add(buildIssue(savedRun.getId(), "UNBALANCED_TRANSACTION",
                    UUID.fromString(rs.getString("transaction_id")),
                    rs.getBigDecimal("total_debit"),
                    rs.getBigDecimal("total_credit"),
                    now));
        });

        // R3: SUM(DEBIT) vs SUM(CREDIT) global
        jdbcTemplate.query("""
                SELECT COALESCE(SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE 0 END), 0) AS total_debit,
                       COALESCE(SUM(CASE WHEN direction = 'CREDIT' THEN amount ELSE 0 END), 0) AS total_credit
                FROM ledger_entry
                """, rs -> {
            BigDecimal debit = rs.getBigDecimal("total_debit");
            BigDecimal credit = rs.getBigDecimal("total_credit");
            if (debit.compareTo(credit) != 0) {
                issues.add(buildIssue(savedRun.getId(), "GLOBAL_IMBALANCE", null, debit, credit, now));
            }
        });

        // R4: transaksi SUCCESS tanpa entri ledger
        jdbcTemplate.query("""
                SELECT t.id, t.amount
                FROM transaction t
                LEFT JOIN ledger_entry le ON le.transaction_id = t.id
                WHERE t.status = 'SUCCESS'
                GROUP BY t.id, t.amount
                HAVING COUNT(le.id) = 0
                """, rs -> {
            issues.add(buildIssue(savedRun.getId(), "MISSING_ENTRIES",
                    UUID.fromString(rs.getString("id")),
                    rs.getBigDecimal("amount"),
                    BigDecimal.ZERO,
                    now));
        });

        if (!issues.isEmpty()) {
            issueRepository.saveAll(issues);
            meterRegistry.counter("reconciliation.issues").increment(issues.size());
            log.warn("Rekonsiliasi {} menemukan {} selisih/isu!", savedRun.getId(), issues.size());
        }

        savedRun.setCheckedCount(walletCount != null ? walletCount : 0);
        savedRun.setIssueCount(issues.size());
        savedRun.setStatus("COMPLETED");
        savedRun.setFinishedAt(clock.instant());
        runRepository.save(savedRun);

        audit.record(actorUserId, AuditAction.RECONCILIATION_RUN, "RECONCILIATION_RUN", savedRun.getId(),
                Map.of("checkedCount", savedRun.getCheckedCount(), "issueCount", savedRun.getIssueCount()));

        return ReconciliationRunResponse.builder()
                .runId(savedRun.getId())
                .status(savedRun.getStatus())
                .checkedCount(savedRun.getCheckedCount())
                .issueCount(savedRun.getIssueCount())
                .startedAt(savedRun.getStartedAt())
                .finishedAt(savedRun.getFinishedAt())
                .issues(issues.stream()
                        .map(i -> new IssueItem(i.getType(), i.getReferenceId(), i.getExpected(), i.getActual()))
                        .toList())
                .build();
    }

    private ReconciliationIssueEntity buildIssue(UUID runId, String type, UUID refId,
            BigDecimal expected, BigDecimal actual, Instant createdAt) {
        ReconciliationIssueEntity issue = new ReconciliationIssueEntity();
        issue.setRunId(runId);
        issue.setType(type);
        issue.setReferenceId(refId);
        issue.setExpected(expected);
        issue.setActual(actual);
        issue.setCreatedAt(createdAt);
        return issue;
    }
}
