package com.ikhsan.sakuin.reconciliation.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.ikhsan.sakuin.audit.dto.res.AuditHistoryResponse;
import com.ikhsan.sakuin.audit.service.IAudit;
import com.ikhsan.sakuin.enumerate.AuditAction;
import com.ikhsan.sakuin.reconciliation.dto.res.ReconciliationRunResponse;
import com.ikhsan.sakuin.reconciliation.entity.ReconciliationRunEntity;
import com.ikhsan.sakuin.reconciliation.repo.ReconciliationRunRepository;
import com.ikhsan.sakuin.support.PostgresTestBase;
import com.ikhsan.sakuin.transaction.dto.req.TopupRequest;
import com.ikhsan.sakuin.transaction.dto.req.WithdrawRequest;
import com.ikhsan.sakuin.transaction.service.ITransaction;
import com.ikhsan.sakuin.user.entity.UserEntity;

class ReconciliationAndAuditIntegrationTest extends PostgresTestBase {

    @Autowired
    private IReconciliation reconciliationService;

    @Autowired
    private ReconciliationService reconciliationServiceBean;

    @Autowired
    private ReconciliationRunRepository reconciliationRunRepository;

    @Autowired
    private IAudit auditService;

    @Autowired
    private ITransaction transactionService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Mengubah wallet.balance secara manual membuat rekonsiliasi melaporkan BALANCE_MISMATCH")
    void reconciliation_shouldDetectManualBalanceMismatch() {
        UserEntity user = newUserWithWallet();
        TopupRequest topup = new TopupRequest();
        topup.setAmount(new BigDecimal("100000.00"));
        transactionService.topUp(user.getId(), topup);

        UUID walletId = walletService.getWalletByUserId(user.getId()).getId();

        // Sengaja ubah snapshot langsung di DB untuk menguji deteksi R1
        jdbcTemplate.update("UPDATE wallet SET balance = ? WHERE id = ?", new BigDecimal("999999.00"), walletId);
        try {
            ReconciliationRunResponse run = reconciliationService.runReconciliation(null);

            assertEquals("COMPLETED", run.getStatus());
            assertTrue(run.getIssueCount() >= 1);
            assertTrue(run.getIssues().stream().anyMatch(i ->
                    "BALANCE_MISMATCH".equals(i.type())
                            && walletId.equals(i.referenceId())
                            && i.expected().compareTo(new BigDecimal("100000.00")) == 0
                            && i.actual().compareTo(new BigDecimal("999999.00")) == 0));
        } finally {
            jdbcTemplate.update("UPDATE wallet SET balance = ? WHERE id = ?", new BigDecimal("100000.00"), walletId);
        }
    }

    @Test
    @DisplayName("Aksi topup & withdraw tercatat di audit_log dan bisa dipaginasi dengan cursor")
    void audit_shouldRecordMoneyActionsAndSupportCursorPagination() {
        UserEntity user = newUserWithWallet();
        TopupRequest topup = new TopupRequest();
        topup.setAmount(new BigDecimal("50000.00"));
        transactionService.topUp(user.getId(), topup);
        transactionService.withdraw(user.getId(), new WithdrawRequest(new BigDecimal("10000.00"), "tarik"));

        AuditHistoryResponse page1 = auditService.list(user.getId(), null, 1, null);
        assertEquals(1, page1.items().size());
        assertNotNull(page1.nextCursor());

        AuditHistoryResponse page2 = auditService.list(user.getId(), null, 1, page1.nextCursor());
        assertEquals(1, page2.items().size());

        AuditHistoryResponse onlyTopup = auditService.list(user.getId(), AuditAction.TOPUP, 10, null);
        assertEquals(1, onlyTopup.items().size());
        assertEquals("TOPUP", onlyTopup.items().get(0).getAction());
    }

    @Test
    @DisplayName("BE-003: scheduledReconciliation menyimpan status COMPLETED, checked_count, dan finished_at ke DB")
    void scheduledReconciliation_shouldPersistCompletedStatusToDb() {
        newUserWithWallet();
        long countBefore = reconciliationRunRepository.count();

        reconciliationServiceBean.scheduledReconciliation();

        assertEquals(countBefore + 1, reconciliationRunRepository.count());
        ReconciliationRunEntity latest = reconciliationRunRepository.findAll().stream()
                .max((a, b) -> a.getStartedAt().compareTo(b.getStartedAt()))
                .orElseThrow();

        assertEquals("COMPLETED", latest.getStatus());
        assertTrue(latest.getCheckedCount() >= 1);
        assertNotNull(latest.getFinishedAt());
    }
}
