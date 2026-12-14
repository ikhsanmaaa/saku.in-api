package com.ikhsan.sakuin.support;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.ikhsan.sakuin.enumerate.LedgerAccountType;
import com.ikhsan.sakuin.enumerate.Role;
import com.ikhsan.sakuin.enumerate.TransactionStatus;
import com.ikhsan.sakuin.enumerate.TransactionType;
import com.ikhsan.sakuin.ledger.entity.LedgerAccountEntity;
import com.ikhsan.sakuin.ledger.repo.LedgerAccountRepository;
import com.ikhsan.sakuin.transaction.entity.TransactionEntity;
import com.ikhsan.sakuin.transaction.repo.TransactionRepository;
import com.ikhsan.sakuin.user.entity.UserEntity;
import com.ikhsan.sakuin.user.repo.UserRepository;
import com.ikhsan.sakuin.wallet.entity.WalletEntity;
import com.ikhsan.sakuin.wallet.service.IWallet;

@SpringBootTest
@Import(EmbeddedPostgresTestConfig.class)
public abstract class PostgresTestBase {

    @Autowired
    protected IWallet walletService;

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected TransactionRepository transactionRepository;

    @Autowired
    protected LedgerAccountRepository ledgerAccountRepository;

    protected UserEntity newUser() {
        String suffix = UUID.randomUUID().toString();
        UserEntity user = new UserEntity();
        user.setUsername("it-" + suffix);
        user.setName("Integration Test User");
        user.setEmail(suffix + "@securepay.test");
        user.setPassword("hashed");
        user.setRole(Role.USER);
        return userRepository.save(user);
    }

    protected UserEntity newUserWithWallet() {
        UserEntity user = newUser();
        walletService.createWallet(user);
        return user;
    }

    protected WalletEntity newWallet() {
        return walletService.createWallet(newUser());
    }

    protected LedgerAccountEntity newWalletAccount() {
        WalletEntity wallet = newWallet();
        return ledgerAccountRepository.findByWalletId(wallet.getId()).orElseThrow();
    }

    protected LedgerAccountEntity systemAccount(LedgerAccountType type) {
        return ledgerAccountRepository.findByCode(type.name()).orElseThrow();
    }

    protected UUID newTransactionId(BigDecimal amount) {
        TransactionEntity transaction = new TransactionEntity();
        transaction.setReferenceNumber("TEST-" + UUID.randomUUID());
        transaction.setType(TransactionType.TRANSFER);
        transaction.setStatus(TransactionStatus.SUCCESS);
        transaction.setAmount(amount);
        transaction.setFee(BigDecimal.ZERO);
        return transactionRepository.saveAndFlush(transaction).getId();
    }
}
