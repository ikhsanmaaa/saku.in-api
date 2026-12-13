package com.ikhsan.securepaywallet.transaction.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.securepaywallet.enumerate.TransactionStatus;

class TransactionStateMachineTest {

    private static final Map<TransactionStatus, Set<TransactionStatus>> ALLOWED = Map.of(
            TransactionStatus.PENDING, Set.of(
                    TransactionStatus.SUCCESS,
                    TransactionStatus.FAILED,
                    TransactionStatus.CANCELLED),
            TransactionStatus.SUCCESS, Set.of(TransactionStatus.REVERSED),
            TransactionStatus.FAILED, Set.of(),
            TransactionStatus.CANCELLED, Set.of(),
            TransactionStatus.REVERSED, Set.of());

    @Test
    @DisplayName("Semua 25 pasangan transisi (dari, ke): yang valid sukses, yang ilegal melempar 409")
    void transitionTo_shouldEnforceAllStatusTransitions() {
        for (TransactionStatus from : TransactionStatus.values()) {
            for (TransactionStatus to : TransactionStatus.values()) {
                TransactionEntity tx = new TransactionEntity();
                tx.setStatus(from);

                if (ALLOWED.get(from).contains(to)) {
                    tx.transitionTo(to);
                    assertEquals(to, tx.getStatus(), "transisi valid gagal: " + from + " -> " + to);
                } else {
                    ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                            () -> tx.transitionTo(to),
                            "transisi ilegal harus ditolak: " + from + " -> " + to);
                    assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
                    assertEquals(from, tx.getStatus());
                }
            }
        }
    }
}
