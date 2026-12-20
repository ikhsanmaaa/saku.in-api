# Saku.in Wallet API (`sakuin-api`)

**Saku.in** adalah backend API e-wallet berbasis **Spring Boot 3 (Java 17) + PostgreSQL 16** yang dirancang dengan arsitektur **Modular Monolith** dan **Double-Entry Ledger (append-only)** — bukan sekadar CRUD saldo. Setiap perpindahan uang dijamin seimbang secara akuntansi, aman terhadap *race condition* dan *retry* ganda, terlindungi oleh *risk engine*, dapat diaudit, serta direkonsiliasi secara otomatis.

---

## Arsitektur (Modular Monolith)

Batas antar-modul ditegakkan otomatis di setiap build lewat **26 aturan ArchUnit** (`ModuleBoundaryTest`): tidak ada akses silang antar-repository, komunikasi lintas modul hanya lewat interface (`I*`) dan DTO, serta bebas siklus dependensi.

```mermaid
flowchart LR
    Client --> API[Controllers + RateLimit + X-Request-Id]
    API --> Auth[auth / session]
    API --> Trx[transaction + idempotency]
    Trx --> Risk[risk rules]
    Trx --> Ledger[double-entry ledger]
    Trx --> Wallet[wallet snapshot + lock]
    Trx --> Outbox[outbox_event]
    Outbox -->|FOR UPDATE SKIP LOCKED + Spring Events| Notif[notification]
    Recon[reconciliation job] --> Ledger
    Audit[audit_log] -.-> Trx
    Audit -.-> Auth
    Audit -.-> Recon
```

---

## Fitur Utama & Jaminan

- **Double-Entry Ledger (Append-Only)**: `ledger_entry` tanpa `UPDATE`/`DELETE`; setiap transaksi wajib seimbang (`SUM(DEBIT) == SUM(CREDIT)`), `BigDecimal NUMERIC(19,2)`, teruji dengan 1.000 operasi acak (`LedgerInvariantPropertyTest`).
- **Concurrency & Anti-Deadlock**: `SELECT ... FOR UPDATE` dengan urutan lock deterministik (UUID lebih kecil dulu) + `entityManager.refresh` untuk mencegah *lost update* dan *deadlock*.
- **Idempotency**: Header wajib `Idempotency-Key` (8–64 karakter) pada `topup`, `transfer`, `withdraw`, `reverse`; disimpan atomik bersama operasi uang dengan `UNIQUE (user_id, key)`, replay menyertakan `Idempotent-Replay: true`, beda payload → `422`.
- **State Machine & Reversal**: Transisi status tervalidasi di `TransactionEntity.transitionTo`; reversal (`ADMIN` only) menulis entri ledger kebalikan tanpa menghapus data lama.
- **Risk & Limits**: Rule engine (`MaxAmountRule`, `DailyLimitRule` zona `Asia/Jakarta`, `VelocityRule`) dijalankan **setelah** lock wallet; penolakan mengembalikan `422` dan tetap mencatat transaksi `FAILED` untuk audit via `REQUIRES_NEW`.
- **Transactional Outbox & Notifikasi**: Event ditulis atomik bersama transaksi uang, di-publish dengan `FOR UPDATE SKIP LOCKED`, dikonsumsi modul `notification` secara idempotent (`UNIQUE source_event_id`) tanpa dependensi ke modul `transaction`.
- **Riwayat & Statement Mutasi**: Cursor pagination stabil (`GET /api/transactions`) dan rekening koran per periode (`GET /api/wallet/me/statement`, maks 92 hari).
- **Rekonsiliasi & Audit Log**: Job terjadwal memeriksa R1–R4 (`BALANCE_MISMATCH`, `UNBALANCED_TRANSACTION`, `GLOBAL_IMBALANCE`, `MISSING_ENTRIES`); audit log append-only untuk aksi uang, auth, profil, risiko, dan rekonsiliasi.
- **Observability & Hardening**: Actuator + Micrometer Prometheus, `X-Request-Id` MDC, rate limiting (429 + `Retry-After`), rotasi refresh token, profil `dev`/`prod` (Swagger off di `prod`), dan OpenAPI global (`bearerAuth`).

---

## Keputusan Arsitektur (ADR)

- [ADR 001 — Modular Monolith](architecture/adr/001-modular-monolith.md)
- [ADR 002 — Double-Entry Ledger](architecture/adr/002-double-entry-ledger.md)
- [ADR 003 — Representasi Uang dengan BigDecimal](architecture/adr/003-uang-bigdecimal.md)
- [ADR 004 — Transactional Outbox Sendiri](architecture/adr/004-outbox-sendiri.md)
- [ADR 005 — Penegakan Boundary dengan ArchUnit](architecture/adr/005-archunit-boundary.md)

---

## Cara Menjalankan

### 1. Jalankan Semua Test (Embedded PostgreSQL 16.15 — Tanpa Setup DB Manual)
```bash
./mvnw test
```
Seluruh **203 test** (unit, WebMvcTest, integrasi PostgreSQL + Flyway `V1`–`V9` + `ddl-auto=validate`, concurrency, dan 26 aturan ArchUnit) berjalan otomatis.

### 2. Jalankan Aplikasi via Docker / Podman Compose
```bash
cp .env.example .env
docker compose up -d
# Dengan Prometheus:
docker compose --profile observability up -d
```
Cek kesehatan aplikasi:
```bash
curl http://localhost:8080/actuator/health
```
Swagger UI (profil `dev`): `http://localhost:8080/swagger-ui.html`.

### 3. Jalankan Skrip Demo (3 Menit)
```bash
chmod +x scripts/demo.sh
./scripts/demo.sh
```

---

## Hasil Verifikasi Concurrency & Load Test

Bukti nyata pada PostgreSQL 16.15 (Embedded Postgres, 16 thread paralel):
- **100 Transfer Paralel Dua Arah (`TransferConcurrencyTest`)**: lulus **5x berturut-turut** (~333–334 ms per 100 transfer), 0 deadlock, 0 lost update, total saldo konstan (`snapshot == ledger`).
- **50 Withdraw Paralel Saldo Terbatas (`WithdrawConcurrencyTest`)**: tepat 10 sukses, 40 ditolak `409 Conflict`, saldo akhir `0.00` (`snapshot == ledger`).
- **20 Retry Paralel Key Sama (`IdempotencyIntegrationTest`)**: tepat 1 transaksi tercipta, 19 lainnya mendapat replay identik.
- **10 Withdraw Paralel vs Daily Limit (`RiskDailyLimitConcurrencyTest`)**: tepat 2 lolos sesuai limit harian, 8 ditolak `422 RISK_DENIED`.

Skrip load test **k6** tersedia di [`loadtest/transfer-load.js`](loadtest/transfer-load.js):
```bash
k6 run -e BASE_URL=http://localhost:8080 -e ACCESS_TOKEN=<jwt> loadtest/transfer-load.js
```

---

## Rencana Evolusi & Batasan

- **Kandidat Ekstraksi Microservice**: Modul `notification` sudah 100% terpisah dari `transaction` (hanya mendengarkan kontrak event di `outbox.event`). Untuk diekstrak ke service terpisah, cukup ganti `ApplicationEventPublisher` di `OutboxPublisher` dengan message broker (Kafka/RabbitMQ) dan ganti `@EventListener` dengan consumer broker. Modul inti uang (`wallet`, `ledger`, `transaction`, `risk`) tetap satu monolith agar menjaga transaksi ACID tanpa *distributed transaction*.
- **Batasan Saat Ini**: Single-currency (IDR), top-up/withdraw disimulasikan terhadap `SYSTEM_CASH`, `RateLimitFilter` bersifat in-memory per instance (pindah ke Redis bila scale-out), belum termasuk integrasi payment gateway nyata, merchant/webhook, atau KYC.
