import http from 'k6/http';
import { check } from 'k6';
import { uuidv4 } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const TOKEN = __ENV.ACCESS_TOKEN || '';
const RECEIVER = __ENV.RECEIVER_USERNAME || 'budi';

export const options = {
  scenarios: {
    hot_wallet_transfer: {
      executor: 'constant-vus',
      vus: 20,
      duration: '30s',
      exec: 'hotWalletTransfer',
    },
    idempotency_retry_storm: {
      executor: 'shared-iterations',
      vus: 20,
      iterations: 20,
      exec: 'retryStorm',
    },
  },
  thresholds: {
    http_req_duration: ['p(95)<500'],
  },
};

const STORM_KEY = `k6-storm-${Date.now()}`;

export function hotWalletTransfer() {
  const res = http.post(
    `${BASE}/api/transactions/transfer`,
    JSON.stringify({ receiverUsername: RECEIVER, amount: 1000.00, description: 'k6 load' }),
    {
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${TOKEN}`,
        'Idempotency-Key': `k6-tx-${uuidv4()}`,
      },
    }
  );
  check(res, { 'transfer 201 or 409/422': (r) => [201, 409, 422, 429].includes(r.status) });
}

export function retryStorm() {
  const res = http.post(
    `${BASE}/api/transactions/topup`,
    JSON.stringify({ amount: 5000.00, description: 'k6 storm' }),
    {
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${TOKEN}`,
        'Idempotency-Key': STORM_KEY,
      },
    }
  );
  check(res, { 'storm returns 201': (r) => r.status === 201 });
}
