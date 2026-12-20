package com.ikhsan.sakuin.transaction.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.ikhsan.sakuin.auth.security.JwtAuthenticationFilter;
import com.ikhsan.sakuin.auth.security.JwtService;
import com.ikhsan.sakuin.auth.session.interceptor.SessionActivityInterceptor;
import com.ikhsan.sakuin.auth.session.service.SessionService;
import com.ikhsan.sakuin.common.config.SecurityConfig;
import com.ikhsan.sakuin.common.config.WebMvcConfig;
import com.ikhsan.sakuin.common.exception.GlobalExceptionHandler;
import com.ikhsan.sakuin.transaction.dto.res.TransactionHistoryResponse;
import com.ikhsan.sakuin.transaction.dto.res.TransactionResponse;
import com.ikhsan.sakuin.transaction.service.IdempotencyService;
import com.ikhsan.sakuin.transaction.service.IdempotencyService.IdempotentResult;
import com.ikhsan.sakuin.transaction.service.TransactionService;

@ActiveProfiles("test")
@WebMvcTest(controllers = TransactionController.class)
@ContextConfiguration(classes = {
        TransactionController.class,
        GlobalExceptionHandler.class,
        SecurityConfig.class,
        WebMvcConfig.class,
        JwtAuthenticationFilter.class,
        JwtService.class,
        SessionActivityInterceptor.class
})
@TestPropertySource(properties = {
        "jwt.secret=hwDe+1mWsxCXpK48PDrwlXCF2ioFhbSpmxcmWTvZbR0=",
        "jwt.access-token-expiration=900000"
})
class TransactionControllerWebMvcTest {

    private static final String VALID_IDEM_KEY = "idem-key-12345678";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private TransactionService transactionService;

    @MockitoBean
    private IdempotencyService idempotencyService;

    @MockitoBean
    private SessionService sessionService;

    @Test
    void topUp_shouldReturnUnauthorized_whenNoToken() throws Exception {
        mockMvc.perform(post("/api/transactions/topup")
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100000.00}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void topUp_shouldReturnCreated_whenRequestValid() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        TransactionResponse response = TransactionResponse.builder()
                .id(transactionId)
                .referenceNumber("TOPUP-" + transactionId)
                .type("TOPUP")
                .status("SUCCESS")
                .amount(new BigDecimal("100000.00"))
                .fee(BigDecimal.ZERO)
                .createdAt(Instant.now())
                .build();

        when(idempotencyService.execute(eq(userId), eq(VALID_IDEM_KEY), eq("TOPUP"), any(), any()))
                .thenReturn(new IdempotentResult(201, response, false));

        mockMvc.perform(post("/api/transactions/topup")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100000.00,\"description\":\"top up\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotent-Replay"))
                .andExpect(jsonPath("$.data.id").value(transactionId.toString()))
                .andExpect(jsonPath("$.data.type").value("TOPUP"))
                .andExpect(jsonPath("$.data.status").value("SUCCESS"))
                .andExpect(jsonPath("$.data.amount").value(100000.00));

        verify(idempotencyService).execute(eq(userId), eq(VALID_IDEM_KEY), eq("TOPUP"), any(), any());
    }

    @Test
    void topUp_shouldReturnBadRequest_whenIdempotencyKeyMissing() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        mockMvc.perform(post("/api/transactions/topup")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100000.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors").exists());
    }

    @Test
    void topUp_shouldReturnBadRequest_whenIdempotencyKeyTooShort() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        mockMvc.perform(post("/api/transactions/topup")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "short")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100000.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors").exists());
    }

    @Test
    void topUp_shouldReturnBadRequest_whenIdempotencyKeyTooLong() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        mockMvc.perform(post("/api/transactions/topup")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "a".repeat(65))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100000.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors").exists());
    }

    @Test
    void topUp_shouldReturnBadRequest_whenAmountMissing() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        mockMvc.perform(post("/api/transactions/topup")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void topUp_shouldReturnBadRequest_whenAmountHasTooManyDecimals() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        mockMvc.perform(post("/api/transactions/topup")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100.001}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void transfer_shouldReturnUnauthorized_whenNoToken() throws Exception {
        mockMvc.perform(post("/api/transactions/transfer")
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"receiverUsername\":\"budi\",\"amount\":1000.00}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void transfer_shouldReturnCreated_whenRequestValid() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        TransactionResponse response = TransactionResponse.builder()
                .id(transactionId)
                .referenceNumber("TRANSFER-" + transactionId)
                .type("TRANSFER")
                .status("SUCCESS")
                .amount(new BigDecimal("1000.00"))
                .fee(BigDecimal.ZERO)
                .createdAt(Instant.now())
                .build();

        when(idempotencyService.execute(eq(userId), eq(VALID_IDEM_KEY), eq("TRANSFER"), any(), any()))
                .thenReturn(new IdempotentResult(201, response, false));

        mockMvc.perform(post("/api/transactions/transfer")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"receiverUsername\":\"budi\",\"amount\":1000.00}"))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotent-Replay"))
                .andExpect(jsonPath("$.data.type").value("TRANSFER"))
                .andExpect(jsonPath("$.data.amount").value(1000.00));

        verify(idempotencyService).execute(eq(userId), eq(VALID_IDEM_KEY), eq("TRANSFER"), any(), any());
    }

    @Test
    void transfer_shouldIncludeReplayHeader_whenIdempotentReplay() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        TransactionResponse response = TransactionResponse.builder()
                .id(transactionId)
                .referenceNumber("TRANSFER-" + transactionId)
                .type("TRANSFER")
                .status("SUCCESS")
                .amount(new BigDecimal("1000.00"))
                .fee(BigDecimal.ZERO)
                .createdAt(Instant.now())
                .build();

        when(idempotencyService.execute(eq(userId), eq(VALID_IDEM_KEY), eq("TRANSFER"), any(), any()))
                .thenReturn(new IdempotentResult(201, response, true));

        mockMvc.perform(post("/api/transactions/transfer")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"receiverUsername\":\"budi\",\"amount\":1000.00}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replay", "true"))
                .andExpect(jsonPath("$.data.id").value(transactionId.toString()));
    }

    @Test
    void transfer_shouldReturnBadRequest_whenReceiverUsernameBlank() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        mockMvc.perform(post("/api/transactions/transfer")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"receiverUsername\":\"  \",\"amount\":1000.00}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void withdraw_shouldReturnUnauthorized_whenNoToken() throws Exception {
        mockMvc.perform(post("/api/transactions/withdraw")
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":25000.00}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void withdraw_shouldReturnCreated_whenRequestValid() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        TransactionResponse response = TransactionResponse.builder()
                .id(transactionId)
                .referenceNumber("WITHDRAW-" + transactionId)
                .type("WITHDRAW")
                .status("SUCCESS")
                .amount(new BigDecimal("25000.00"))
                .fee(BigDecimal.ZERO)
                .createdAt(Instant.now())
                .build();

        when(idempotencyService.execute(eq(userId), eq(VALID_IDEM_KEY), eq("WITHDRAW"), any(), any()))
                .thenReturn(new IdempotentResult(201, response, false));

        mockMvc.perform(post("/api/transactions/withdraw")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":25000.00,\"description\":\"tarik tunai\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotent-Replay"))
                .andExpect(jsonPath("$.data.id").value(transactionId.toString()))
                .andExpect(jsonPath("$.data.type").value("WITHDRAW"))
                .andExpect(jsonPath("$.data.status").value("SUCCESS"))
                .andExpect(jsonPath("$.data.amount").value(25000.00));

        verify(idempotencyService).execute(eq(userId), eq(VALID_IDEM_KEY), eq("WITHDRAW"), any(), any());
    }

    @Test
    void withdraw_shouldReturnBadRequest_whenAmountMissing() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        mockMvc.perform(post("/api/transactions/withdraw")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void withdraw_shouldReturnBadRequest_whenAmountHasTooManyDecimals() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        mockMvc.perform(post("/api/transactions/withdraw")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100.001}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reverse_shouldReturnForbidden_whenRoleIsUser() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        mockMvc.perform(post("/api/transactions/" + txId + "/reverse")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"salah kirim\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void reverse_shouldReturnCreated_whenRoleIsAdmin() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID originalTxId = UUID.randomUUID();
        UUID reversalTxId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(adminId, "ADMIN", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        TransactionResponse response = TransactionResponse.builder()
                .id(reversalTxId)
                .referenceNumber("TRANSFER-" + reversalTxId)
                .type("TRANSFER")
                .status("SUCCESS")
                .amount(new BigDecimal("30000.00"))
                .fee(BigDecimal.ZERO)
                .reversalOf(originalTxId)
                .createdAt(Instant.now())
                .build();

        when(idempotencyService.execute(eq(adminId), eq(VALID_IDEM_KEY), eq("REVERSE:" + originalTxId), any(), any()))
                .thenReturn(new IdempotentResult(201, response, false));

        mockMvc.perform(post("/api/transactions/" + originalTxId + "/reverse")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"salah kirim\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(reversalTxId.toString()))
                .andExpect(jsonPath("$.data.reversalOf").value(originalTxId.toString()));

        verify(idempotencyService).execute(eq(adminId), eq(VALID_IDEM_KEY), eq("REVERSE:" + originalTxId), any(), any());
    }

    @Test
    void reverse_shouldReturnBadRequest_whenReasonBlank() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(adminId, "ADMIN", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        mockMvc.perform(post("/api/transactions/" + txId + "/reverse")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", VALID_IDEM_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"  \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void list_shouldReturnHistoryPage_whenAuthenticated() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        TransactionResponse item = TransactionResponse.builder()
                .id(txId)
                .referenceNumber("TOPUP-" + txId)
                .type("TOPUP")
                .status("SUCCESS")
                .amount(new BigDecimal("10000.00"))
                .fee(BigDecimal.ZERO)
                .createdAt(Instant.now())
                .build();
        when(transactionService.getHistory(userId, 20, null, null, null))
                .thenReturn(new TransactionHistoryResponse(java.util.List.of(item), "next-cursor-token"));

        mockMvc.perform(get("/api/transactions")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(txId.toString()))
                .andExpect(jsonPath("$.data.nextCursor").value("next-cursor-token"));
    }

    @Test
    void getById_shouldReturnTransactionDetail_whenAuthenticated() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);

        TransactionResponse item = TransactionResponse.builder()
                .id(txId)
                .referenceNumber("TOPUP-" + txId)
                .type("TOPUP")
                .status("SUCCESS")
                .amount(new BigDecimal("10000.00"))
                .fee(BigDecimal.ZERO)
                .createdAt(Instant.now())
                .build();
        when(transactionService.getById(userId, txId)).thenReturn(item);

        mockMvc.perform(get("/api/transactions/" + txId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(txId.toString()));
    }
}
