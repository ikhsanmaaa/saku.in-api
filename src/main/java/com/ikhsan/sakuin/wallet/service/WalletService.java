package com.ikhsan.sakuin.wallet.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.sakuin.enumerate.EntryDirection;
import com.ikhsan.sakuin.enumerate.WalletStatus;
import com.ikhsan.sakuin.ledger.dto.res.StatementLedgerEntry;
import com.ikhsan.sakuin.ledger.service.ILedger;
import com.ikhsan.sakuin.user.entity.UserEntity;
import com.ikhsan.sakuin.wallet.dto.res.StatementResponse;
import com.ikhsan.sakuin.wallet.dto.res.StatementResponse.StatementEntry;
import com.ikhsan.sakuin.wallet.dto.res.WalletBalanceResponse;
import com.ikhsan.sakuin.wallet.dto.res.WalletResponse;
import com.ikhsan.sakuin.wallet.dto.res.WalletTransferResponse;
import com.ikhsan.sakuin.wallet.entity.WalletEntity;
import com.ikhsan.sakuin.wallet.repo.WalletRepository;

import jakarta.persistence.EntityManager;

@Service
public class WalletService implements IWallet {

    private final WalletRepository walletRepository;
    private final ILedger ledger;
    private final EntityManager entityManager;

    public WalletService(WalletRepository walletRepository, ILedger ledger, EntityManager entityManager) {
        this.walletRepository = walletRepository;
        this.ledger = ledger;
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public WalletEntity createWallet(UserEntity user) {
        return walletRepository.findByUserId(user.getId())
                .orElseGet(() -> {
                    WalletEntity wallet = new WalletEntity();
                    wallet.setUser(user);
                    wallet.setBalance(BigDecimal.ZERO);
                    wallet.setStatus(WalletStatus.ACTIVE);
                    WalletEntity saved = walletRepository.saveAndFlush(wallet);
                    ledger.createWalletAccount(saved.getId());
                    return saved;
                });
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public WalletBalanceResponse increaseBalanceWithLock(UUID userId, BigDecimal amount) {
        if (userId == null || amount == null) {
            throw new IllegalArgumentException("userId dan amount wajib diisi");
        }

        WalletEntity wallet = walletRepository.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "wallet not found for this id: " + userId));
        entityManager.refresh(wallet);

        requireActive(wallet);

        BigDecimal newBalance = wallet.getBalance().add(amount);
        wallet.setBalance(newBalance);

        return WalletBalanceResponse.builder()
                .walletId(wallet.getId())
                .balance(newBalance)
                .build();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public WalletTransferResponse lockAndTransfer(UUID senderUserId, UUID receiverUserId, BigDecimal amount,
            BigDecimal fee) {
        if (senderUserId == null || receiverUserId == null || amount == null || fee == null) {
            throw new IllegalArgumentException("senderUserId, receiverUserId, amount, dan fee wajib diisi");
        }

        UUID senderWalletId = walletIdOf(senderUserId);
        UUID receiverWalletId = walletIdOf(receiverUserId);
        if (senderWalletId.equals(receiverWalletId)) {
            throw new IllegalArgumentException("wallet pengirim dan penerima tidak boleh sama");
        }

        boolean senderIsFirst = senderWalletId.compareTo(receiverWalletId) < 0;
        WalletEntity firstWallet = lockWallet(senderIsFirst ? senderWalletId : receiverWalletId);
        WalletEntity secondWallet = lockWallet(senderIsFirst ? receiverWalletId : senderWalletId);

        WalletEntity sender = senderIsFirst ? firstWallet : secondWallet;
        WalletEntity receiver = senderIsFirst ? secondWallet : firstWallet;

        requireActive(sender);
        requireActive(receiver);

        BigDecimal total = totalOut(sender, amount, fee);

        sender.setBalance(sender.getBalance().subtract(total));
        receiver.setBalance(receiver.getBalance().add(amount));

        return WalletTransferResponse.builder()
                .senderWalletId(senderWalletId)
                .receiverWalletId(receiverWalletId)
                .build();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public WalletBalanceResponse decreaseBalanceWithLock(UUID userId, BigDecimal amount, BigDecimal fee) {
        if (userId == null || amount == null || fee == null) {
            throw new IllegalArgumentException("userId, amount, dan fee wajib diisi");
        }

        WalletEntity wallet = walletRepository.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "wallet not found for this id: " + userId));
        entityManager.refresh(wallet);

        requireActive(wallet);

        BigDecimal total = totalOut(wallet, amount, fee);

        BigDecimal newBalance = wallet.getBalance().subtract(total);
        wallet.setBalance(newBalance);

        return WalletBalanceResponse.builder()
                .walletId(wallet.getId())
                .balance(newBalance)
                .build();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void applyBalanceAdjustmentsWithLock(Map<UUID, BigDecimal> walletDeltas) {
        if (walletDeltas == null || walletDeltas.isEmpty()) {
            return;
        }

        List<UUID> sortedWalletIds = new ArrayList<>(walletDeltas.keySet());
        sortedWalletIds.sort(UUID::compareTo);

        List<WalletEntity> lockedWallets = new ArrayList<>(sortedWalletIds.size());
        for (UUID walletId : sortedWalletIds) {
            WalletEntity wallet = lockWallet(walletId);
            requireActive(wallet);
            BigDecimal newBalance = wallet.getBalance().add(walletDeltas.get(walletId));
            if (newBalance.signum() < 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "saldo tidak cukup untuk reversal pada wallet: " + walletId);
            }
            lockedWallets.add(wallet);
        }

        for (WalletEntity wallet : lockedWallets) {
            wallet.setBalance(wallet.getBalance().add(walletDeltas.get(wallet.getId())));
        }
    }

    @Transactional(readOnly = true)
    public WalletResponse getWalletByUserId(UUID userId) {

        WalletEntity wallet = walletRepository.findByUserId(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "wallet not found for this id: " + userId));

        return WalletResponse.builder()
                .id(wallet.getId())
                .userId(userId)
                .balance(wallet.getBalance())
                .status(wallet.getStatus().toString())
                .createdAt(wallet.getCreatedAt())
                .updatedAt(wallet.getUpdatedAt())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public StatementResponse getStatement(UUID userId, LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new IllegalArgumentException("parameter from dan to wajib diisi");
        }
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("tanggal from tidak boleh setelah to");
        }
        if (ChronoUnit.DAYS.between(from, to) > 92) {
            throw new IllegalArgumentException("rentang statement maksimal 92 hari");
        }

        UUID walletId = walletIdOf(userId);
        ZoneId jakarta = ZoneId.of("Asia/Jakarta");
        Instant fromInstant = from.atStartOfDay(jakarta).toInstant();
        Instant toExclusive = to.plusDays(1).atStartOfDay(jakarta).toInstant();

        BigDecimal opening = ledger.balanceBefore(walletId, fromInstant);
        List<StatementLedgerEntry> rawEntries = ledger.entriesBetween(walletId, fromInstant, toExclusive);

        BigDecimal running = opening;
        BigDecimal totalCredit = BigDecimal.ZERO;
        BigDecimal totalDebit = BigDecimal.ZERO;
        List<StatementEntry> entries = new ArrayList<>(rawEntries.size());

        for (StatementLedgerEntry item : rawEntries) {
            if (item.direction() == EntryDirection.CREDIT) {
                running = running.add(item.amount());
                totalCredit = totalCredit.add(item.amount());
            } else {
                running = running.subtract(item.amount());
                totalDebit = totalDebit.add(item.amount());
            }
            entries.add(new StatementEntry(
                    item.transactionId(),
                    item.type(),
                    item.direction().name(),
                    item.amount(),
                    running,
                    item.createdAt()));
        }

        return new StatementResponse(opening, running, totalCredit, totalDebit, entries);
    }

    private BigDecimal totalOut(WalletEntity wallet, BigDecimal amount, BigDecimal fee) {
        BigDecimal totalOut = amount.add(fee);
        if (wallet.getBalance().compareTo(totalOut) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "saldo tidak cukup: " + wallet.getBalance() + " < " + totalOut);
        }
        return totalOut;
    }

    private WalletEntity lockWallet(UUID walletId) {
        WalletEntity wallet = walletRepository.findByIdForUpdate(walletId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "wallet not found for this id: " + walletId));
        entityManager.refresh(wallet);
        return wallet;
    }

    private UUID walletIdOf(UUID userId) {
        return walletRepository.findWalletIdByUserId(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "wallet not found for this id: " + userId));
    }

    private void requireActive(WalletEntity wallet) {
        if (wallet.getStatus() != WalletStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "wallet tidak aktif: " + wallet.getStatus());
        }
    }
}
