package com.ikhsan.sakuin.wallet.controller;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ikhsan.sakuin.auth.session.annotation.SessionActivity;
import com.ikhsan.sakuin.common.dto.WebResponse;
import com.ikhsan.sakuin.wallet.dto.res.StatementResponse;
import com.ikhsan.sakuin.wallet.dto.res.WalletResponse;
import com.ikhsan.sakuin.wallet.service.WalletService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Wallet", description = "Wallet management APIs")
@RestController
@RequestMapping("/api/wallet")
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @SessionActivity
    @Operation(summary = "Get current user wallet", description = "Returns wallet information for authenticated user")
    @GetMapping(path = "/me", produces = MediaType.APPLICATION_JSON_VALUE)
    public WebResponse<WalletResponse> getWallet(Authentication authentication) {

        UUID userId = (UUID) authentication.getPrincipal();
        WalletResponse result = walletService.getWalletByUserId(userId);

        return WebResponse.<WalletResponse>builder().data(result).build();
    }

    @SessionActivity
    @Operation(summary = "Get wallet statement", description = "Returns opening/closing balance and ledger entries for the given date range (max 92 days, Asia/Jakarta)")
    @GetMapping(path = "/me/statement", produces = MediaType.APPLICATION_JSON_VALUE)
    public WebResponse<StatementResponse> getStatement(Authentication authentication,
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {

        UUID userId = (UUID) authentication.getPrincipal();
        return WebResponse.<StatementResponse>builder()
                .data(walletService.getStatement(userId, from, to))
                .build();
    }
}
