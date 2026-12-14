package com.ikhsan.sakuin.transaction.service;

import java.util.UUID;

import com.ikhsan.sakuin.transaction.dto.req.ReverseRequest;
import com.ikhsan.sakuin.transaction.dto.req.TopupRequest;
import com.ikhsan.sakuin.transaction.dto.req.TransferRequest;
import com.ikhsan.sakuin.transaction.dto.req.WithdrawRequest;
import com.ikhsan.sakuin.transaction.dto.res.TransactionResponse;

public interface ITransaction {

    TransactionResponse topUp(UUID userId, TopupRequest request);

    TransactionResponse transfer(UUID userId, TransferRequest request);

    TransactionResponse withdraw(UUID userId, WithdrawRequest request);

    TransactionResponse reverse(UUID transactionId, ReverseRequest request);
}
