package com.ikhsan.securepaywallet.transaction.entity;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.securepaywallet.common.baseclass.BaseEntity;
import com.ikhsan.securepaywallet.enumerate.TransactionStatus;
import com.ikhsan.securepaywallet.enumerate.TransactionType;
import com.ikhsan.securepaywallet.wallet.entity.WalletEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "transaction")
public class TransactionEntity extends BaseEntity {

    @ManyToOne
    @JoinColumn(name = "sender_wallet_id")
    private WalletEntity senderWallet;

    @ManyToOne
    @JoinColumn(name = "receiver_wallet_id")
    private WalletEntity receiverWallet;

    @Column(name = "reference_number", nullable = false, unique = true, length = 50)
    private String referenceNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionStatus status;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal fee;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "reversal_of", unique = true)
    private UUID reversalOf;

    public void transitionTo(TransactionStatus next) {
        if (this.status == null || next == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Status transaksi tidak valid");
        }

        boolean allowed = switch (this.status) {
            case PENDING -> next == TransactionStatus.SUCCESS
                    || next == TransactionStatus.FAILED
                    || next == TransactionStatus.CANCELLED;
            case SUCCESS -> next == TransactionStatus.REVERSED;
            case FAILED, CANCELLED, REVERSED -> false;
        };

        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Transisi status tidak diizinkan: " + this.status + " -> " + next);
        }

        this.status = next;
    }

}
