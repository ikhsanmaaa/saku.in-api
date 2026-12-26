package com.ikhsan.sakuin.transaction.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.sakuin.enumerate.TransactionStatus;
import com.ikhsan.sakuin.enumerate.TransactionType;
import com.ikhsan.sakuin.support.PostgresTestBase;
import com.ikhsan.sakuin.transaction.dto.req.TopupRequest;
import com.ikhsan.sakuin.transaction.dto.req.TransferRequest;
import com.ikhsan.sakuin.transaction.dto.req.WithdrawRequest;
import com.ikhsan.sakuin.transaction.dto.res.TransactionHistoryResponse;
import com.ikhsan.sakuin.transaction.dto.res.TransactionResponse;
import com.ikhsan.sakuin.user.entity.UserEntity;

class TransactionHistoryIntegrationTest extends PostgresTestBase {

    @Autowired
    private ITransaction transactionService;

    @Test
    @DisplayName("Cursor pagination stabil tanpa duplikat/hilang walau ada transaksi baru di tengah penelusuran")
    void getHistory_shouldPaginateWithoutDuplicatesDuringConcurrentInserts() {
        UserEntity user = newUserWithWallet();
        Set<UUID> initialIds = new HashSet<>();
        for (int i = 0; i < 5; i++) {
            TopupRequest req = new TopupRequest();
            req.setAmount(new BigDecimal("10000.00"));
            initialIds.add(transactionService.topUp(user.getId(), req).getId());
        }

        TransactionHistoryResponse page1 = transactionService.getHistory(user.getId(), 2, null, null, null);
        assertEquals(2, page1.items().size());
        assertNotNull(page1.nextCursor());

        // Insert transaksi baru di tengah penelusuran halaman
        TopupRequest newInsert = new TopupRequest();
        newInsert.setAmount(new BigDecimal("5000.00"));
        UUID newlyInsertedId = transactionService.topUp(user.getId(), newInsert).getId();

        Set<UUID> seen = new HashSet<>();
        page1.items().forEach(tx -> assertTrue(seen.add(tx.getId())));

        String cursor = page1.nextCursor();
        while (cursor != null) {
            TransactionHistoryResponse next = transactionService.getHistory(user.getId(), 2, cursor, null, null);
            for (TransactionResponse tx : next.items()) {
                assertTrue(seen.add(tx.getId()), "ditemukan duplikat pada halaman berikutnya: " + tx.getId());
            }
            cursor = next.nextCursor();
        }

        assertEquals(initialIds, seen, "seluruh 5 transaksi awal harus muncul tepat sekali");
        assertTrue(!seen.contains(newlyInsertedId));
    }

    @Test
    @DisplayName("Filter type/status bekerja dan getById mengembalikan 404 untuk user lain")
    void getHistoryAndGetById_shouldFilterAndEnforceOwnership() {
        UserEntity alice = newUserWithWallet();
        UserEntity bob = newUserWithWallet();

        TopupRequest topup = new TopupRequest();
        topup.setAmount(new BigDecimal("50000.00"));
        TransactionResponse topupTx = transactionService.topUp(alice.getId(), topup);
        TransactionResponse withdrawTx = transactionService.withdraw(alice.getId(),
                new WithdrawRequest(new BigDecimal("10000.00"), "tarik"));

        TransactionHistoryResponse onlyWithdraw = transactionService.getHistory(
                alice.getId(), 10, null, TransactionType.WITHDRAW, TransactionStatus.SUCCESS);
        assertEquals(1, onlyWithdraw.items().size());
        assertEquals(withdrawTx.getId(), onlyWithdraw.items().get(0).getId());
        assertNull(onlyWithdraw.nextCursor());

        TransactionResponse detail = transactionService.getById(alice.getId(), topupTx.getId());
        assertEquals(topupTx.getId(), detail.getId());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> transactionService.getById(bob.getId(), topupTx.getId()));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }

    @Test
    @DisplayName("BE-006: Transfer P2P menampilkan direction DEBIT untuk pengirim dan CREDIT untuk penerima beserta wallet IDs")
    void getHistoryAndGetById_shouldExposeDirectionAndWalletIds() {
        UserEntity alice = newUserWithWallet();
        UserEntity bob = newUserWithWallet();
        UUID aliceWalletId = walletService.getWalletByUserId(alice.getId()).getId();
        UUID bobWalletId = walletService.getWalletByUserId(bob.getId()).getId();

        TopupRequest topup = new TopupRequest();
        topup.setAmount(new BigDecimal("50000.00"));
        TransactionResponse topupTx = transactionService.topUp(alice.getId(), topup);
        assertEquals("CREDIT", topupTx.getDirection());
        assertNull(topupTx.getSenderWalletId());
        assertEquals(aliceWalletId, topupTx.getReceiverWalletId());

        TransferRequest transfer = new TransferRequest();
        transfer.setReceiverUsername(bob.getUsername());
        transfer.setAmount(new BigDecimal("20000.00"));
        TransactionResponse transferTx = transactionService.transfer(alice.getId(), transfer);
        assertEquals("DEBIT", transferTx.getDirection());
        assertEquals(aliceWalletId, transferTx.getSenderWalletId());
        assertEquals(bobWalletId, transferTx.getReceiverWalletId());

        TransactionResponse aliceDetail = transactionService.getById(alice.getId(), transferTx.getId());
        assertEquals("DEBIT", aliceDetail.getDirection());
        assertEquals(aliceWalletId, aliceDetail.getSenderWalletId());
        assertEquals(bobWalletId, aliceDetail.getReceiverWalletId());

        TransactionResponse bobDetail = transactionService.getById(bob.getId(), transferTx.getId());
        assertEquals("CREDIT", bobDetail.getDirection());
        assertEquals(aliceWalletId, bobDetail.getSenderWalletId());
        assertEquals(bobWalletId, bobDetail.getReceiverWalletId());

        TransactionHistoryResponse bobHistory = transactionService.getHistory(bob.getId(), 10, null, null, null);
        assertEquals(1, bobHistory.items().size());
        assertEquals("CREDIT", bobHistory.items().get(0).getDirection());
        assertEquals(aliceWalletId, bobHistory.items().get(0).getSenderWalletId());
        assertEquals(bobWalletId, bobHistory.items().get(0).getReceiverWalletId());
    }
}
