#!/usr/bin/env bash
set -euo pipefail

BASE="${BASE_URL:-http://localhost:8080}"
SUFFIX="$(date +%s)"
ALICE="alice_${SUFFIX}"
BUDI="budi_${SUFFIX}"

echo "=== 1. Register & Login ${ALICE} dan ${BUDI} ==="
curl -sSf -X POST "${BASE}/api/auth/register" -H "Content-Type: application/json" \
  -d "{\"username\":\"${ALICE}\",\"name\":\"Alice Demo\",\"email\":\"${ALICE}@mail.com\",\"phoneNumber\":\"0811${SUFFIX: -8}\",\"password\":\"Password123\"}" > /dev/null
curl -sSf -X POST "${BASE}/api/auth/register" -H "Content-Type: application/json" \
  -d "{\"username\":\"${BUDI}\",\"name\":\"Budi Demo\",\"email\":\"${BUDI}@mail.com\",\"phoneNumber\":\"0812${SUFFIX: -8}\",\"password\":\"Password123\"}" > /dev/null

TOKEN=$(curl -sSf -X POST "${BASE}/api/auth/login" -H "Content-Type: application/json" \
  -d "{\"username\":\"${ALICE}\",\"password\":\"Password123\"}" | python3 -c "import sys,json; print(json.load(sys.stdin)['data']['accessToken'])")

echo "=== 2. Top-up Rp 100.000 (dengan Idempotency-Key) ==="
KEY1="demo-topup-${SUFFIX}"
curl -sSf -X POST "${BASE}/api/transactions/topup" \
  -H "Authorization: Bearer ${TOKEN}" -H "Idempotency-Key: ${KEY1}" -H "Content-Type: application/json" \
  -d '{"amount":100000.00,"description":"demo topup"}' | head -c 200 && echo ""

echo "=== 3. Retry Top-up dengan Key Sama (harus Idempotent-Replay: true) ==="
curl -sSi -X POST "${BASE}/api/transactions/topup" \
  -H "Authorization: Bearer ${TOKEN}" -H "Idempotency-Key: ${KEY1}" -H "Content-Type: application/json" \
  -d '{"amount":100000.00,"description":"demo topup"}' | grep -i "Idempotent-Replay"

echo "=== 4. Transfer Rp 30.000 ke ${BUDI} ==="
curl -sSf -X POST "${BASE}/api/transactions/transfer" \
  -H "Authorization: Bearer ${TOKEN}" -H "Idempotency-Key: demo-tf-${SUFFIX}" -H "Content-Type: application/json" \
  -d "{\"receiverUsername\":\"${BUDI}\",\"amount\":30000.00,\"description\":\"demo transfer\"}" | head -c 200 && echo ""

echo "=== 5. Cek Saldo & Statement Hari Ini ==="
TODAY=$(date +%Y-%m-%d)
curl -sSf "${BASE}/api/wallet/me/statement?from=${TODAY}&to=${TODAY}" \
  -H "Authorization: Bearer ${TOKEN}" | head -c 300 && echo ""

echo "=== Demo selesai! ==="
