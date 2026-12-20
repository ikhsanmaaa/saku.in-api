package com.ikhsan.sakuin.transaction.controller;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ikhsan.sakuin.auth.session.annotation.SessionActivity;
import com.ikhsan.sakuin.common.dto.WebResponse;
import com.ikhsan.sakuin.enumerate.TransactionStatus;
import com.ikhsan.sakuin.enumerate.TransactionType;
import com.ikhsan.sakuin.transaction.dto.req.ReverseRequest;
import com.ikhsan.sakuin.transaction.dto.req.TopupRequest;
import com.ikhsan.sakuin.transaction.dto.req.TransferRequest;
import com.ikhsan.sakuin.transaction.dto.req.WithdrawRequest;
import com.ikhsan.sakuin.transaction.dto.res.TransactionHistoryResponse;
import com.ikhsan.sakuin.transaction.dto.res.TransactionResponse;
import com.ikhsan.sakuin.transaction.service.IdempotencyService;
import com.ikhsan.sakuin.transaction.service.IdempotencyService.IdempotentResult;
import com.ikhsan.sakuin.transaction.service.TransactionService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "Transaction", description = "Money movement APIs")
@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final TransactionService transactionService;
    private final IdempotencyService idempotencyService;

    public TransactionController(TransactionService transactionService, IdempotencyService idempotencyService) {
        this.transactionService = transactionService;
        this.idempotencyService = idempotencyService;
    }

    @SessionActivity
    @Operation(summary = "Top up wallet", description = "Adds balance to the authenticated user wallet (simulated)")
    @PostMapping(path = "/topup", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<WebResponse<TransactionResponse>> topUp(Authentication authentication,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TopupRequest request) {

        UUID userId = (UUID) authentication.getPrincipal();
        String key = IdempotencyService.requireValidKey(idempotencyKey);
        IdempotentResult result = idempotencyService.execute(userId, key, "TOPUP", request,
                () -> transactionService.topUp(userId, request));

        return toResponseEntity(result);
    }

    @SessionActivity
    @Operation(summary = "Transfer", description = "Moves balance from the authenticated user wallet to another user wallet")
    @PostMapping(path = "/transfer", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<WebResponse<TransactionResponse>> transfer(Authentication authentication,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {

        UUID userId = (UUID) authentication.getPrincipal();
        String key = IdempotencyService.requireValidKey(idempotencyKey);
        IdempotentResult result = idempotencyService.execute(userId, key, "TRANSFER", request,
                () -> transactionService.transfer(userId, request));

        return toResponseEntity(result);
    }

    @SessionActivity
    @Operation(summary = "Withdraw", description = "withdraw balance from wallet")
    @PostMapping(path = "/withdraw", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<WebResponse<TransactionResponse>> withdraw(Authentication authentication,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody WithdrawRequest request) {

        UUID userId = (UUID) authentication.getPrincipal();
        String key = IdempotencyService.requireValidKey(idempotencyKey);
        IdempotentResult result = idempotencyService.execute(userId, key, "WITHDRAW", request,
                () -> transactionService.withdraw(userId, request));

        return toResponseEntity(result);
    }

    @SessionActivity
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Reverse transaction", description = "Reverses a successful transaction by posting opposite ledger entries (ADMIN only)")
    @PostMapping(path = "/{id}/reverse", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<WebResponse<TransactionResponse>> reverse(Authentication authentication,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @PathVariable("id") UUID transactionId,
            @Valid @RequestBody ReverseRequest request) {

        UUID userId = (UUID) authentication.getPrincipal();
        String key = IdempotencyService.requireValidKey(idempotencyKey);
        IdempotentResult result = idempotencyService.execute(userId, key, "REVERSE:" + transactionId, request,
                () -> transactionService.reverse(userId, transactionId, request));

        return toResponseEntity(result);
    }

    @SessionActivity
    @Operation(summary = "List transaction history", description = "Returns paginated transactions owned by the authenticated user using cursor pagination")
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public WebResponse<TransactionHistoryResponse> list(Authentication authentication,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) TransactionStatus status) {

        UUID userId = (UUID) authentication.getPrincipal();
        return WebResponse.<TransactionHistoryResponse>builder()
                .data(transactionService.getHistory(userId, limit, cursor, type, status))
                .build();
    }

    @SessionActivity
    @Operation(summary = "Get transaction detail", description = "Returns a single transaction owned by the authenticated user")
    @GetMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    public WebResponse<TransactionResponse> getById(Authentication authentication,
            @PathVariable("id") UUID transactionId) {

        UUID userId = (UUID) authentication.getPrincipal();
        return WebResponse.<TransactionResponse>builder()
                .data(transactionService.getById(userId, transactionId))
                .build();
    }

    private ResponseEntity<WebResponse<TransactionResponse>> toResponseEntity(IdempotentResult result) {
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(result.statusCode());
        if (result.replayed()) {
            builder.header("Idempotent-Replay", "true");
        }
        return builder.body(WebResponse.<TransactionResponse>builder().data(result.body()).build());
    }
}
