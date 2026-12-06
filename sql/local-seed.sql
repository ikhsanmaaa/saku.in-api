-- Seed data untuk database LOCAL (bukan untuk produksi, bukan migrasi Flyway).
-- Cara pakai:
--   psql "postgresql://postgres:password@localhost:5432/securepay-wallet-api" -f sql/local-seed.sql
--
-- Isi: 3 user, 3 wallet, 5 akun ledger (3 wallet + 2 akun sistem), 10 sesi,
--      10 transaksi (5 posted + 5 gagal/pending), 10 entri ledger (5 x 2 baris seimbang).
--
-- Login user seed: username di bawah, password semuanya "Password123".
-- Aman diulang: semua INSERT memakai ON CONFLICT DO NOTHING.

BEGIN;

-- ============================================================
-- users (3)
-- ============================================================
INSERT INTO users (id, username, name, email, phone_number, password, role, created_at, updated_at) VALUES
    ('11111111-1111-1111-1111-000000000001', 'alice', 'Alice Pratiwi', 'alice@securepay.local', '+628110000001', '$2a$10$nzxGWK.PawQYrYJRmwgGae1ObMpRyWWSGDSw4y2uispT8s0qVPGMq', 'USER',  now() - interval '30 days', NULL),
    ('11111111-1111-1111-1111-000000000002', 'budi',  'Budi Santoso',  'budi@securepay.local',  '+628110000002', '$2a$10$nzxGWK.PawQYrYJRmwgGae1ObMpRyWWSGDSw4y2uispT8s0qVPGMq', 'USER',  now() - interval '21 days', NULL),
    ('11111111-1111-1111-1111-000000000003', 'citra', 'Citra Lestari', 'citra@securepay.local', '+628110000003', '$2a$10$nzxGWK.PawQYrYJRmwgGae1ObMpRyWWSGDSw4y2uispT8s0qVPGMq', 'ADMIN', now() - interval '14 days', NULL)
ON CONFLICT DO NOTHING;

-- ============================================================
-- wallet (3) -- uk_wallet_user_id: satu wallet per user.
-- balance = snapshot; nilainya HARUS sama dengan saldo ledger (I5).
-- ============================================================
INSERT INTO wallet (id, user_id, balance, status, created_at, updated_at) VALUES
    ('22222222-2222-2222-2222-000000000001', '11111111-1111-1111-1111-000000000001',  310000.00, 'ACTIVE', now() - interval '30 days', now() - interval '2 days'),
    ('22222222-2222-2222-2222-000000000002', '11111111-1111-1111-1111-000000000002',  400000.00, 'ACTIVE', now() - interval '21 days', now() - interval '3 days'),
    ('22222222-2222-2222-2222-000000000003', '11111111-1111-1111-1111-000000000003',   50000.00, 'ACTIVE', now() - interval '14 days', now() - interval '3 days')
ON CONFLICT DO NOTHING;

-- ============================================================
-- ledger_account (5) -- uk_ledger_account_code + uk_ledger_account_wallet.
-- 2 akun sistem memakai id kanonik dari migrasi V2.1; kode akun sistem = nama tipe.
-- ============================================================
INSERT INTO ledger_account (id, code, type, wallet_id, created_at, updated_at) VALUES
    ('00000000-0000-0000-0000-000000000001', 'SYSTEM_CASH', 'SYSTEM_CASH', NULL, now(), NULL),
    ('00000000-0000-0000-0000-000000000002', 'SYSTEM_FEE',  'SYSTEM_FEE',  NULL, now(), NULL),
    ('33333333-3333-3333-3333-000000000001', 'W-22222222-2222-2222-2222-000000000001', 'USER_WALLET', '22222222-2222-2222-2222-000000000001', now() - interval '30 days', NULL),
    ('33333333-3333-3333-3333-000000000002', 'W-22222222-2222-2222-2222-000000000002', 'USER_WALLET', '22222222-2222-2222-2222-000000000002', now() - interval '21 days', NULL),
    ('33333333-3333-3333-3333-000000000003', 'W-22222222-2222-2222-2222-000000000003', 'USER_WALLET', '22222222-2222-2222-2222-000000000003', now() - interval '14 days', NULL)
ON CONFLICT DO NOTHING;

-- ============================================================
-- sessions (10) -- 4 aktif, 3 kedaluwarsa, 3 dicabut
-- ============================================================
INSERT INTO sessions (id, user_id, created_at, last_activity_at, expires_at, revoked_at) VALUES
    ('66666666-6666-6666-6666-000000000001', '11111111-1111-1111-1111-000000000001', now() - interval '2 days',  now() - interval '5 minutes', now() + interval '1 day',  NULL),
    ('66666666-6666-6666-6666-000000000002', '11111111-1111-1111-1111-000000000001', now() - interval '10 days', now() - interval '10 days',   now() - interval '9 days',  NULL),
    ('66666666-6666-6666-6666-000000000003', '11111111-1111-1111-1111-000000000001', now() - interval '5 days',  now() - interval '5 days',    now() + interval '1 day',   now() - interval '4 days'),
    ('66666666-6666-6666-6666-000000000004', '11111111-1111-1111-1111-000000000001', now() - interval '1 hour',  now() - interval '10 minutes', now() + interval '1 day',  NULL),
    ('66666666-6666-6666-6666-000000000005', '11111111-1111-1111-1111-000000000002', now() - interval '3 days',  now() - interval '1 hour',    now() + interval '1 day',   NULL),
    ('66666666-6666-6666-6666-000000000006', '11111111-1111-1111-1111-000000000002', now() - interval '8 days',  now() - interval '8 days',    now() - interval '7 days',  NULL),
    ('66666666-6666-6666-6666-000000000007', '11111111-1111-1111-1111-000000000002', now() - interval '6 days',  now() - interval '6 days',    now() + interval '1 day',   now() - interval '6 days'),
    ('66666666-6666-6666-6666-000000000008', '11111111-1111-1111-1111-000000000003', now() - interval '12 hours', now() - interval '2 hours',  now() + interval '1 day',   NULL),
    ('66666666-6666-6666-6666-000000000009', '11111111-1111-1111-1111-000000000003', now() - interval '20 days', now() - interval '20 days',   now() - interval '19 days', NULL),
    ('66666666-6666-6666-6666-000000000010', '11111111-1111-1111-1111-000000000003', now() - interval '4 days',  now() - interval '4 days',    now() + interval '1 day',   now() - interval '4 days')
ON CONFLICT DO NOTHING;

-- ============================================================
-- transaction (10) -- 5 posted (punya entri ledger) + 5 gagal/pending (tanpa entri)
-- ============================================================
INSERT INTO transaction (id, sender_wallet_id, receiver_wallet_id, reference_number, type, status, amount, fee, description, created_at, updated_at) VALUES
    -- posted: TOPUP tidak punya pengirim, WITHDRAW tidak punya penerima
    ('44444444-4444-4444-4444-000000000001', NULL, '22222222-2222-2222-2222-000000000001', 'TOPUP-SEED-0001',    'TOPUP',    'SUCCESS', 500000.00, 0.00, 'Top up awal Alice',            now() - interval '28 days', NULL),
    ('44444444-4444-4444-4444-000000000002', NULL, '22222222-2222-2222-2222-000000000002', 'TOPUP-SEED-0002',    'TOPUP',    'SUCCESS', 300000.00, 0.00, 'Top up awal Budi',             now() - interval '20 days', NULL),
    ('44444444-4444-4444-4444-000000000003', '22222222-2222-2222-2222-000000000001', '22222222-2222-2222-2222-000000000002', 'TRANSFER-SEED-0003', 'TRANSFER', 'SUCCESS', 150000.00, 0.00, 'Transfer Alice ke Budi',       now() - interval '10 days', NULL),
    ('44444444-4444-4444-4444-000000000004', '22222222-2222-2222-2222-000000000002', '22222222-2222-2222-2222-000000000003', 'TRANSFER-SEED-0004', 'TRANSFER', 'SUCCESS',  50000.00, 0.00, 'Transfer Budi ke Citra',       now() - interval '5 days',  NULL),
    ('44444444-4444-4444-4444-000000000005', '22222222-2222-2222-2222-000000000001', NULL, 'WITHDRAW-SEED-0005', 'WITHDRAW', 'SUCCESS',  40000.00, 0.00, 'Withdraw Alice',               now() - interval '2 days',  NULL),
    -- tidak posted: tidak boleh punya entri ledger
    ('44444444-4444-4444-4444-000000000006', '22222222-2222-2222-2222-000000000001', '22222222-2222-2222-2222-000000000002', 'TRANSFER-SEED-0006', 'TRANSFER', 'FAILED',  999999.00, 0.00, 'Gagal: saldo tidak cukup',     now() - interval '9 days',  NULL),
    ('44444444-4444-4444-4444-000000000007', '22222222-2222-2222-2222-000000000002', '22222222-2222-2222-2222-000000000003', 'TRANSFER-SEED-0007', 'TRANSFER', 'PENDING',  10000.00, 0.00, 'Menunggu diproses',            now() - interval '1 day',   NULL),
    ('44444444-4444-4444-4444-000000000008', '22222222-2222-2222-2222-000000000001', '22222222-2222-2222-2222-000000000003', 'TRANSFER-SEED-0008', 'TRANSFER', 'CANCELLED', 5000.00, 0.00, 'Dibatalkan pengguna',          now() - interval '6 days',  NULL),
    ('44444444-4444-4444-4444-000000000009', '22222222-2222-2222-2222-000000000002', NULL, 'WITHDRAW-SEED-0009', 'WITHDRAW', 'FAILED',   77777.00, 0.00, 'Gagal: rekening tujuan ditolak', now() - interval '4 days', NULL),
    ('44444444-4444-4444-4444-000000000010', NULL, '22222222-2222-2222-2222-000000000003', 'TOPUP-SEED-0010',    'TOPUP',    'FAILED',   12345.00, 0.00, 'Gagal: kanal pembayaran error', now() - interval '3 days',  NULL)
ON CONFLICT DO NOTHING;

-- ============================================================
-- ledger_entry (10) -- 2 baris seimbang per transaksi posted.
-- Total debit HARUS sama dengan total kredit (I6). Semua amount > 0 (ck_ledger_entry_amount).
-- ============================================================
INSERT INTO ledger_entry (id, transaction_id, account_id, direction, amount, created_at) VALUES
    -- 0001 TOPUP 500000 Alice: SYSTEM_CASH debit, wallet Alice kredit
    ('55555555-5555-5555-5555-000000000001', '44444444-4444-4444-4444-000000000001', '00000000-0000-0000-0000-000000000001', 'DEBIT',  500000.00, now() - interval '28 days'),
    ('55555555-5555-5555-5555-000000000002', '44444444-4444-4444-4444-000000000001', '33333333-3333-3333-3333-000000000001', 'CREDIT', 500000.00, now() - interval '28 days'),
    -- 0002 TOPUP 300000 Budi
    ('55555555-5555-5555-5555-000000000003', '44444444-4444-4444-4444-000000000002', '00000000-0000-0000-0000-000000000001', 'DEBIT',  300000.00, now() - interval '20 days'),
    ('55555555-5555-5555-5555-000000000004', '44444444-4444-4444-4444-000000000002', '33333333-3333-3333-3333-000000000002', 'CREDIT', 300000.00, now() - interval '20 days'),
    -- 0003 TRANSFER 150000 Alice -> Budi
    ('55555555-5555-5555-5555-000000000005', '44444444-4444-4444-4444-000000000003', '33333333-3333-3333-3333-000000000001', 'DEBIT',  150000.00, now() - interval '10 days'),
    ('55555555-5555-5555-5555-000000000006', '44444444-4444-4444-4444-000000000003', '33333333-3333-3333-3333-000000000002', 'CREDIT', 150000.00, now() - interval '10 days'),
    -- 0004 TRANSFER 50000 Budi -> Citra
    ('55555555-5555-5555-5555-000000000007', '44444444-4444-4444-4444-000000000004', '33333333-3333-3333-3333-000000000002', 'DEBIT',   50000.00, now() - interval '5 days'),
    ('55555555-5555-5555-5555-000000000008', '44444444-4444-4444-4444-000000000004', '33333333-3333-3333-3333-000000000003', 'CREDIT',  50000.00, now() - interval '5 days'),
    -- 0005 WITHDRAW 40000 Alice: wallet Alice debit, SYSTEM_CASH kredit
    ('55555555-5555-5555-5555-000000000009', '44444444-4444-4444-4444-000000000005', '33333333-3333-3333-3333-000000000001', 'DEBIT',   40000.00, now() - interval '2 days'),
    ('55555555-5555-5555-5555-000000000010', '44444444-4444-4444-4444-000000000005', '00000000-0000-0000-0000-000000000001', 'CREDIT',  40000.00, now() - interval '2 days')
ON CONFLICT DO NOTHING;

COMMIT;

-- ============================================================
-- Verifikasi setelah seed (harus lurus semua)
-- ============================================================
-- I5: snapshot wallet == saldo ledger
-- SELECT u.username, w.balance AS snapshot,
--        (SELECT COALESCE(SUM(CASE WHEN e.direction = 'CREDIT' THEN e.amount ELSE -e.amount END), 0)
--           FROM ledger_entry e JOIN ledger_account a ON a.id = e.account_id
--          WHERE a.wallet_id = w.id) AS dari_ledger
--   FROM wallet w JOIN users u ON u.id = w.user_id ORDER BY u.username;
--
-- I6: total debit == total kredit
-- SELECT SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE 0 END) AS total_debit,
--        SUM(CASE WHEN direction = 'CREDIT' THEN amount ELSE 0 END) AS total_kredit
--   FROM ledger_entry;
