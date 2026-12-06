package com.ikhsan.securepaywallet.transaction.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ikhsan.securepaywallet.enumerate.IdempotencyStatus;
import com.ikhsan.securepaywallet.transaction.dto.res.TransactionResponse;
import com.ikhsan.securepaywallet.transaction.entity.IdempotencyKeyEntity;
import com.ikhsan.securepaywallet.transaction.repo.IdempotencyKeyRepository;

@Service
public class IdempotencyService {

    private static final int MIN_KEY_LENGTH = 8;
    private static final int MAX_KEY_LENGTH = 64;

    private final IdempotencyKeyRepository idempotencyKeyRepository;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    public IdempotencyService(IdempotencyKeyRepository idempotencyKeyRepository,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper) {
        this.idempotencyKeyRepository = idempotencyKeyRepository;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
    }

    public record IdempotentResult(int statusCode, TransactionResponse body, boolean replayed) {
    }

    public static String requireValidKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new IllegalArgumentException("Header Idempotency-Key wajib diisi");
        }
        String key = rawKey.trim();
        if (key.length() < MIN_KEY_LENGTH || key.length() > MAX_KEY_LENGTH) {
            throw new IllegalArgumentException(
                    "Panjang Idempotency-Key harus antara " + MIN_KEY_LENGTH + " sampai " + MAX_KEY_LENGTH + " karakter");
        }
        return key;
    }

    public IdempotentResult execute(UUID userId, String rawKey, String operation, Object request,
            Supplier<TransactionResponse> action) {
        String key = requireValidKey(rawKey);
        String requestHash = sha256(operation, request);

        Optional<IdempotencyKeyEntity> existing = idempotencyKeyRepository.findByUserIdAndKey(userId, key);
        if (existing.isPresent()) {
            return resolveExisting(existing.get(), requestHash);
        }

        try {
            return transactionTemplate.execute(status -> {
                IdempotencyKeyEntity record = new IdempotencyKeyEntity();
                record.setUserId(userId);
                record.setKey(key);
                record.setRequestHash(requestHash);
                record.setStatus(IdempotencyStatus.IN_PROGRESS);
                record.setCreatedAt(Instant.now());
                idempotencyKeyRepository.saveAndFlush(record);

                TransactionResponse response = action.get();

                record.setStatus(IdempotencyStatus.COMPLETED);
                record.setTransactionId(response.getId());
                record.setResponseCode(HttpStatus.CREATED.value());
                record.setResponseBody(serialize(response));

                return new IdempotentResult(HttpStatus.CREATED.value(), response, false);
            });
        } catch (DataIntegrityViolationException ex) {
            return idempotencyKeyRepository.findByUserIdAndKey(userId, key)
                    .map(found -> resolveExisting(found, requestHash))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                            "Request dengan Idempotency-Key ini sedang diproses"));
        }
    }

    private IdempotentResult resolveExisting(IdempotencyKeyEntity existing, String requestHash) {
        if (!existing.getRequestHash().equals(requestHash)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Idempotency-Key sudah digunakan untuk request yang berbeda");
        }
        if (existing.getStatus() == IdempotencyStatus.IN_PROGRESS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Request dengan Idempotency-Key ini sedang diproses");
        }
        TransactionResponse body = deserialize(existing.getResponseBody());
        int statusCode = existing.getResponseCode() != null ? existing.getResponseCode() : HttpStatus.CREATED.value();
        return new IdempotentResult(statusCode, body, true);
    }

    private String sha256(String operation, Object request) {
        try {
            String payload = operation + ":" + objectMapper.writeValueAsString(request);
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (JsonProcessingException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Gagal menghitung hash request idempotency", ex);
        }
    }

    private String serialize(TransactionResponse response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Gagal serialisasi respons idempotency", ex);
        }
    }

    private TransactionResponse deserialize(String json) {
        try {
            return objectMapper.readValue(json, TransactionResponse.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Gagal deserialisasi respons idempotency", ex);
        }
    }
}
