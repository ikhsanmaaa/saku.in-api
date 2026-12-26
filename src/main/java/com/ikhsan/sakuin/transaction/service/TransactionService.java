package com.ikhsan.sakuin.transaction.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.sakuin.audit.service.IAudit;
import com.ikhsan.sakuin.enumerate.AuditAction;
import com.ikhsan.sakuin.enumerate.EntryDirection;
import com.ikhsan.sakuin.enumerate.LedgerAccountType;
import com.ikhsan.sakuin.enumerate.TransactionStatus;
import com.ikhsan.sakuin.enumerate.TransactionType;
import com.ikhsan.sakuin.ledger.dto.req.EntryLine;
import com.ikhsan.sakuin.ledger.dto.res.PostedEntry;
import com.ikhsan.sakuin.ledger.service.ILedger;
import com.ikhsan.sakuin.outbox.event.TransactionCompletedEvent;
import com.ikhsan.sakuin.outbox.event.TransactionReversedEvent;
import com.ikhsan.sakuin.outbox.service.IOutbox;
import com.ikhsan.sakuin.risk.dto.RiskContext;
import com.ikhsan.sakuin.risk.dto.RiskDecision;
import com.ikhsan.sakuin.risk.service.IRisk;
import com.ikhsan.sakuin.transaction.dto.req.ReverseRequest;
import com.ikhsan.sakuin.transaction.dto.req.TopupRequest;
import com.ikhsan.sakuin.transaction.dto.req.TransferRequest;
import com.ikhsan.sakuin.transaction.dto.req.WithdrawRequest;
import com.ikhsan.sakuin.transaction.dto.res.TransactionHistoryResponse;
import com.ikhsan.sakuin.transaction.dto.res.TransactionResponse;
import com.ikhsan.sakuin.transaction.entity.TransactionEntity;
import com.ikhsan.sakuin.transaction.repo.TransactionRepository;
import com.ikhsan.sakuin.user.dto.res.UserResponse;
import com.ikhsan.sakuin.user.service.IUser;
import com.ikhsan.sakuin.wallet.dto.res.WalletBalanceResponse;
import com.ikhsan.sakuin.wallet.dto.res.WalletTransferResponse;
import com.ikhsan.sakuin.wallet.entity.WalletEntity;
import com.ikhsan.sakuin.wallet.service.IWallet;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.persistence.EntityManager;

@Service
public class TransactionService implements ITransaction {

    private static final ZoneId JAKARTA_ZONE = ZoneId.of("Asia/Jakarta");
    private static final List<TransactionType> OUTGOING_TYPES = List.of(
            TransactionType.TRANSFER,
            TransactionType.WITHDRAW);

    private final TransactionRepository transactionRepository;
    private final ILedger ledger;
    private final IWallet walletService;
    private final IUser userService;
    private final IRisk riskService;
    private final IOutbox outbox;
    private final IAudit audit;
    private final Clock clock;
    private final EntityManager entityManager;
    private final MeterRegistry meterRegistry;
    private final TransactionTemplate requiresNewTemplate;
    private final BigDecimal maxTopupAmount;
    private final BigDecimal transferFee;
    private final long velocityWindowMinutes;

    public TransactionService(TransactionRepository transactionRepository,
            ILedger ledger,
            IWallet walletService,
            IUser userService,
            IRisk riskService,
            IOutbox outbox,
            IAudit audit,
            Clock clock,
            EntityManager entityManager,
            MeterRegistry meterRegistry,
            PlatformTransactionManager transactionManager,
            @Value("${transaction.topup.max-amount:10000000}") BigDecimal maxTopupAmount,
            @Value("${transaction.transfer.fee:0}") BigDecimal transferFee,
            @Value("${risk.velocity.window-minutes:1}") long velocityWindowMinutes) {
        this.transactionRepository = transactionRepository;
        this.ledger = ledger;
        this.walletService = walletService;
        this.userService = userService;
        this.riskService = riskService;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
        this.entityManager = entityManager;
        this.meterRegistry = meterRegistry;
        this.requiresNewTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.maxTopupAmount = maxTopupAmount;
        this.transferFee = transferFee;
        this.velocityWindowMinutes = velocityWindowMinutes;
    }

    @Override
    @Transactional
    public TransactionResponse topUp(UUID userId, TopupRequest request) {
        BigDecimal amount = requireValidTopupAmount(request);

        WalletBalanceResponse wallet = walletService.increaseBalanceWithLock(userId, amount);

        TransactionEntity tx = buildTransaction(amount, BigDecimal.ZERO, request.getDescription(), TransactionType.TOPUP);
        tx.setReceiverWallet(entityManager.getReference(WalletEntity.class, wallet.getWalletId()));
        TransactionEntity saved = transactionRepository.saveAndFlush(tx);

        ledger.post(saved.getId(), List.of(
                new EntryLine(ledger.systemAccountId(LedgerAccountType.SYSTEM_CASH), EntryDirection.DEBIT, amount),
                new EntryLine(ledger.walletAccountId(wallet.getWalletId()), EntryDirection.CREDIT, amount)));

        saved.transitionTo(TransactionStatus.SUCCESS);
        outbox.append("TRANSACTION", saved.getId(), "TransactionCompleted",
                new TransactionCompletedEvent(UUID.randomUUID(), saved.getId(), TransactionType.TOPUP.name(),
                        null, userId, amount, clock.instant()));
        audit.record(userId, AuditAction.TOPUP, "TRANSACTION", saved.getId(), Map.of("amount", amount));
        meterRegistry.counter("transactions.completed", "type", "TOPUP").increment();
        return toResponse(saved, wallet.getWalletId());
    }

    @Override
    @Transactional
    public TransactionResponse transfer(UUID senderUserId, TransferRequest request) {
        Timer.Sample sample = Timer.start(meterRegistry);
        try {
            BigDecimal amount = requireValidTransferAmount(request);

            UserResponse receiver = userService.getUserByUsername(request.getReceiverUsername());
            if (receiver.getId().equals(senderUserId)) {
                throw new IllegalArgumentException("tidak bisa transfer ke wallet sendiri");
            }

            WalletTransferResponse wallets = walletService.lockAndTransfer(senderUserId, receiver.getId(), amount,
                    transferFee);

            evaluateRiskOrFail(senderUserId, wallets.getSenderWalletId(), TransactionType.TRANSFER,
                    amount, transferFee, request.getDescription());

            TransactionEntity tx = buildTransaction(amount, transferFee, request.getDescription(),
                    TransactionType.TRANSFER);
            tx.setSenderWallet(entityManager.getReference(WalletEntity.class, wallets.getSenderWalletId()));
            tx.setReceiverWallet(entityManager.getReference(WalletEntity.class, wallets.getReceiverWalletId()));
            TransactionEntity saved = transactionRepository.saveAndFlush(tx);

            List<EntryLine> lines = new ArrayList<>();
            lines.add(new EntryLine(ledger.walletAccountId(wallets.getSenderWalletId()), EntryDirection.DEBIT,
                    amount.add(transferFee)));
            lines.add(new EntryLine(ledger.walletAccountId(wallets.getReceiverWalletId()), EntryDirection.CREDIT, amount));
            if (transferFee.signum() > 0) {
                lines.add(new EntryLine(ledger.systemAccountId(LedgerAccountType.SYSTEM_FEE), EntryDirection.CREDIT,
                        transferFee));
            }

            ledger.post(saved.getId(), lines);

            saved.transitionTo(TransactionStatus.SUCCESS);
            outbox.append("TRANSACTION", saved.getId(), "TransactionCompleted",
                    new TransactionCompletedEvent(UUID.randomUUID(), saved.getId(), TransactionType.TRANSFER.name(),
                            senderUserId, receiver.getId(), amount, clock.instant()));
            audit.record(senderUserId, AuditAction.TRANSFER, "TRANSACTION", saved.getId(),
                    Map.of("amount", amount, "receiverUserId", receiver.getId()));
            meterRegistry.counter("transactions.completed", "type", "TRANSFER").increment();
            return toResponse(saved, wallets.getSenderWalletId());
        } finally {
            sample.stop(meterRegistry.timer("transfer.duration"));
        }
    }

    @Override
    @Transactional
    public TransactionResponse withdraw(UUID userId, WithdrawRequest request) {
        BigDecimal amount = requireValidWithdrawAmount(request);

        WalletBalanceResponse wallet = walletService.decreaseBalanceWithLock(userId, amount, BigDecimal.ZERO);

        evaluateRiskOrFail(userId, wallet.getWalletId(), TransactionType.WITHDRAW,
                amount, BigDecimal.ZERO, request.getDescription());

        TransactionEntity tx = buildTransaction(amount, BigDecimal.ZERO, request.getDescription(),
                TransactionType.WITHDRAW);
        tx.setSenderWallet(entityManager.getReference(WalletEntity.class, wallet.getWalletId()));
        TransactionEntity saved = transactionRepository.saveAndFlush(tx);

        ledger.post(saved.getId(), List.of(
                new EntryLine(ledger.walletAccountId(wallet.getWalletId()), EntryDirection.DEBIT, amount),
                new EntryLine(ledger.systemAccountId(LedgerAccountType.SYSTEM_CASH), EntryDirection.CREDIT, amount)));

        saved.transitionTo(TransactionStatus.SUCCESS);
        outbox.append("TRANSACTION", saved.getId(), "TransactionCompleted",
                new TransactionCompletedEvent(UUID.randomUUID(), saved.getId(), TransactionType.WITHDRAW.name(),
                        userId, null, amount, clock.instant()));
        audit.record(userId, AuditAction.WITHDRAW, "TRANSACTION", saved.getId(), Map.of("amount", amount));
        meterRegistry.counter("transactions.completed", "type", "WITHDRAW").increment();
        return toResponse(saved, wallet.getWalletId());
    }

    @Override
    @Transactional
    public TransactionResponse reverse(UUID actorUserId, UUID transactionId, ReverseRequest request) {
        if (transactionId == null || request == null || request.getReason() == null || request.getReason().isBlank()) {
            throw new IllegalArgumentException("transactionId dan reason wajib diisi");
        }

        TransactionEntity original = transactionRepository.findByIdForUpdate(transactionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "transaksi tidak ditemukan: " + transactionId));

        if (original.getReversalOf() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "transaksi reversal tidak dapat di-reverse kembali: " + transactionId);
        }

        if (original.getStatus() != TransactionStatus.SUCCESS || transactionRepository.existsByReversalOf(transactionId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "transaksi tidak dapat di-reverse: status=" + original.getStatus());
        }

        List<PostedEntry> originalEntries = ledger.entriesOf(transactionId);
        if (originalEntries.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "transaksi tidak memiliki entri ledger untuk di-reverse: " + transactionId);
        }

        List<EntryLine> reversedLines = new ArrayList<>(originalEntries.size());
        Map<UUID, BigDecimal> walletDeltas = new HashMap<>();
        for (PostedEntry entry : originalEntries) {
            EntryDirection opposite = entry.direction() == EntryDirection.DEBIT
                    ? EntryDirection.CREDIT
                    : EntryDirection.DEBIT;
            reversedLines.add(new EntryLine(entry.accountId(), opposite, entry.amount()));

            if (entry.walletId() != null) {
                BigDecimal delta = opposite == EntryDirection.CREDIT ? entry.amount() : entry.amount().negate();
                walletDeltas.merge(entry.walletId(), delta, BigDecimal::add);
            }
        }

        walletService.applyBalanceAdjustmentsWithLock(walletDeltas);

        TransactionEntity reversal = buildTransaction(
                original.getAmount(), original.getFee(), request.getReason().trim(), original.getType());
        // Arah arus dana reversal berlawanan dengan transaksi asal
        reversal.setSenderWallet(original.getReceiverWallet());
        reversal.setReceiverWallet(original.getSenderWallet());
        reversal.setReversalOf(original.getId());
        TransactionEntity savedReversal = transactionRepository.saveAndFlush(reversal);

        ledger.post(savedReversal.getId(), reversedLines);

        savedReversal.transitionTo(TransactionStatus.SUCCESS);
        original.transitionTo(TransactionStatus.REVERSED);

        Set<UUID> affectedUserIds = new LinkedHashSet<>();
        if (original.getSenderWallet() != null) {
            affectedUserIds.add(original.getSenderWallet().getUser().getId());
        }
        if (original.getReceiverWallet() != null) {
            affectedUserIds.add(original.getReceiverWallet().getUser().getId());
        }
        Instant occurredAt = clock.instant();
        for (UUID targetUserId : affectedUserIds) {
            outbox.append("TRANSACTION", savedReversal.getId(), "TransactionReversed",
                    new TransactionReversedEvent(UUID.randomUUID(), savedReversal.getId(), original.getId(),
                            targetUserId, original.getType().name(), original.getAmount(),
                            request.getReason().trim(), occurredAt));
        }
        audit.record(actorUserId, AuditAction.REVERSAL, "TRANSACTION", savedReversal.getId(),
                Map.of("originalTransactionId", original.getId(), "amount", original.getAmount()));

        return toResponse(savedReversal, null);
    }

    @Override
    @Transactional(readOnly = true)
    public TransactionHistoryResponse getHistory(UUID userId, int limit, String cursor,
            TransactionType type, TransactionStatus status) {
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("limit harus antara 1 sampai 100");
        }

        UUID walletId = walletService.getWalletByUserId(userId).getId();
        PageRequest page = PageRequest.of(0, limit + 1);

        List<TransactionEntity> rows;
        if (cursor == null || cursor.isBlank()) {
            rows = transactionRepository.findHistoryFirstPage(walletId, type, status, page);
        } else {
            String[] parts = decodeCursor(cursor);
            Instant cursorTime = Instant.parse(parts[0]);
            UUID cursorId = UUID.fromString(parts[1]);
            rows = transactionRepository.findHistoryAfterCursor(walletId, type, status, cursorTime, cursorId, page);
        }

        boolean hasNext = rows.size() > limit;
        List<TransactionEntity> pageItems = hasNext ? rows.subList(0, limit) : rows;
        String nextCursor = hasNext ? encodeCursor(pageItems.get(pageItems.size() - 1)) : null;

        List<TransactionResponse> items = pageItems.stream().map(tx -> toResponse(tx, walletId)).toList();
        return new TransactionHistoryResponse(items, nextCursor);
    }

    @Override
    @Transactional(readOnly = true)
    public TransactionResponse getById(UUID userId, UUID transactionId) {
        UUID walletId = walletService.getWalletByUserId(userId).getId();
        TransactionEntity tx = transactionRepository.findByIdAndWallet(transactionId, walletId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "transaksi tidak ditemukan: " + transactionId));
        return toResponse(tx, walletId);
    }

    private String encodeCursor(TransactionEntity tx) {
        String raw = tx.getCreatedAt().toString() + "|" + tx.getId();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private String[] decodeCursor(String cursor) {
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(cursor.trim()), StandardCharsets.UTF_8);
            String[] parts = decoded.split("\\|");
            if (parts.length != 2) {
                throw new IllegalArgumentException("cursor tidak valid");
            }
            return parts;
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("cursor tidak valid");
        }
    }

    private void evaluateRiskOrFail(UUID userId, UUID senderWalletId, TransactionType type,
            BigDecimal amount, BigDecimal fee, String description) {
        Instant now = clock.instant();
        Instant startOfDay = now.atZone(JAKARTA_ZONE).toLocalDate().atStartOfDay(JAKARTA_ZONE).toInstant();
        Instant windowStart = now.minus(velocityWindowMinutes, ChronoUnit.MINUTES);

        BigDecimal dailySpent = transactionRepository.sumOutgoingAmountSince(
                senderWalletId, TransactionStatus.SUCCESS, OUTGOING_TYPES, startOfDay);
        long recentCount = transactionRepository.countOutgoingSince(
                senderWalletId, TransactionStatus.SUCCESS, OUTGOING_TYPES, windowStart);

        RiskDecision decision = riskService.evaluate(
                new RiskContext(userId, senderWalletId, type, amount, dailySpent, recentCount));

        if (!decision.allowed()) {
            meterRegistry.counter("transactions.denied", "reason", decision.reasonCode()).increment();
            recordFailedTransaction(userId, senderWalletId, type, amount, fee, description, decision.reasonCode());
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "RISK_DENIED: " + decision.reasonCode());
        }
    }

    private void recordFailedTransaction(UUID userId, UUID senderWalletId, TransactionType type,
            BigDecimal amount, BigDecimal fee, String description, String reasonCode) {
        requiresNewTemplate.executeWithoutResult(status -> {
            String desc = description == null || description.isBlank()
                    ? "RISK_DENIED: " + reasonCode
                    : description + " (RISK_DENIED: " + reasonCode + ")";
            TransactionEntity failed = buildTransaction(amount, fee, desc, type);
            failed.setSenderWallet(entityManager.getReference(WalletEntity.class, senderWalletId));
            failed.transitionTo(TransactionStatus.FAILED);
            TransactionEntity saved = transactionRepository.saveAndFlush(failed);
            audit.record(userId, AuditAction.RISK_DENIED, "TRANSACTION", saved.getId(),
                    Map.of("reasonCode", reasonCode, "amount", amount));
        });
    }

    private BigDecimal requireValidWithdrawAmount(WithdrawRequest request) {
        if (request == null || request.getAmount() == null) {
            throw new IllegalArgumentException("amount wajib diisi");
        }

        BigDecimal amount = request.getAmount();
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("amount harus lebih besar dari 0, diterima: " + amount);
        }
        return amount;
    }

    private BigDecimal requireValidTopupAmount(TopupRequest request) {
        if (request == null || request.getAmount() == null) {
            throw new IllegalArgumentException("amount wajib diisi");
        }

        BigDecimal amount = request.getAmount();
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("amount harus lebih besar dari 0, diterima: " + amount);
        }
        if (amount.compareTo(maxTopupAmount) > 0) {
            throw new IllegalArgumentException("amount melebihi batas maksimum top-up: " + maxTopupAmount);
        }
        return amount;
    }

    private BigDecimal requireValidTransferAmount(TransferRequest request) {
        if (request == null || request.getAmount() == null) {
            throw new IllegalArgumentException("amount wajib diisi");
        }

        BigDecimal amount = request.getAmount();
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("amount harus lebih besar dari 0, diterima: " + amount);
        }
        return amount;
    }

    private TransactionEntity buildTransaction(BigDecimal amount, BigDecimal fee, String description,
            TransactionType type) {
        TransactionEntity transaction = new TransactionEntity();
        transaction.setReferenceNumber(type.name() + "-" + UUID.randomUUID());
        transaction.setType(type);
        transaction.setStatus(TransactionStatus.PENDING);
        transaction.setAmount(amount);
        transaction.setFee(fee);
        transaction.setDescription(description);
        return transaction;
    }

    private TransactionResponse toResponse(TransactionEntity transaction, UUID viewerWalletId) {
        UUID senderWalletId = transaction.getSenderWallet() != null ? transaction.getSenderWallet().getId() : null;
        UUID receiverWalletId = transaction.getReceiverWallet() != null ? transaction.getReceiverWallet().getId() : null;
        String direction = null;
        if (viewerWalletId != null) {
            if (viewerWalletId.equals(receiverWalletId)) {
                direction = EntryDirection.CREDIT.name();
            } else if (viewerWalletId.equals(senderWalletId)) {
                direction = EntryDirection.DEBIT.name();
            }
        }
        return TransactionResponse.builder()
                .id(transaction.getId())
                .referenceNumber(transaction.getReferenceNumber())
                .type(transaction.getType().name())
                .status(transaction.getStatus().name())
                .amount(transaction.getAmount())
                .fee(transaction.getFee())
                .senderWalletId(senderWalletId)
                .receiverWalletId(receiverWalletId)
                .direction(direction)
                .reversalOf(transaction.getReversalOf())
                .createdAt(transaction.getCreatedAt())
                .build();
    }
}
