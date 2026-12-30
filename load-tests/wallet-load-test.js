import http from "k6/http";
import { check, sleep } from "k6";
import { Counter, Rate, Trend } from "k6/metrics";

const transferSuccess = new Counter("transfer_success_count");
const rateLimitedCount = new Counter("rate_limited_count");
const serverErrorRate = new Rate("server_error_rate");
const transferDuration = new Trend("transfer_duration_ms", true);

const MAX_VUS = Number(__ENV.MAX_VUS || 2000);
const USER_POOL_SIZE = Number(__ENV.USER_POOL_SIZE || 2500);

export const options = {
  setupTimeout: "120s",
  summaryTrendStats: ["avg", "min", "med", "p(90)", "p(95)", "p(99)", "max"],
  stages: [
    { duration: "15s", target: Math.min(100, MAX_VUS) },
    { duration: "20s", target: Math.min(500, MAX_VUS) },
    { duration: "20s", target: Math.min(1000, MAX_VUS) },
    { duration: "20s", target: Math.min(1500, MAX_VUS) },
    { duration: "30s", target: MAX_VUS },
    { duration: "15s", target: 0 },
  ],
  thresholds: {
    http_req_duration: ["p(95)<1500", "p(99)<3000"],
    server_error_rate: ["rate<0.02"],
  },
};

const WALLET_BASE_URL = __ENV.WALLET_BASE_URL || "http://localhost:8081";
const PAYMENT_BASE_URL = __ENV.PAYMENT_BASE_URL || "http://localhost:8082";

function makeUUID(prefix, index) {
  const pad = String(index).padStart(12, "0");
  return `00000000-0000-0000-${prefix}-${pad}`;
}

function makeClientTxnId() {
  const vuHex = (__VU & 0xffff).toString(16).padStart(4, "0");
  const iterHex = (__ITER & 0xffffffff).toString(16).padStart(8, "0");
  const randHex = Math.floor(Math.random() * 0xffffffff)
    .toString(16)
    .padStart(8, "0");
  return `${iterHex}-${vuHex}-4000-8000-${randHex}0000`;
}

export function setup() {
  const senders = [];
  const receivers = [];
  const headers = { "Content-Type": "application/json" };
  const batchSize = 50;

  for (let i = 1; i <= USER_POOL_SIZE; i += batchSize) {
    const requests = [];
    const end = Math.min(i + batchSize - 1, USER_POOL_SIZE);

    for (let j = i; j <= end; j++) {
      const sId = makeUUID("0001", j);
      const rId = makeUUID("0002", j);
      senders.push(sId);
      receivers.push(rId);

      requests.push([
        "POST",
        `${WALLET_BASE_URL}/api/wallets?userId=${sId}&initialBalance=50000.00&currency=USD`,
        null,
        { headers },
      ]);
      requests.push([
        "POST",
        `${WALLET_BASE_URL}/api/wallets?userId=${rId}&initialBalance=1000.00&currency=USD`,
        null,
        { headers },
      ]);
    }

    http.batch(requests);
  }

  return { senders, receivers };
}

export default function (data) {
  const headers = { "Content-Type": "application/json" };

  // Partition wallet pair per VU to avoid artificial cross-VU lock contention on the same sender.
  const idx = (__VU - 1) % data.senders.length;
  const senderId = data.senders[idx];
  const receiverId = data.receivers[idx];

  const balanceRes = http.get(`${WALLET_BASE_URL}/api/wallets/${senderId}`);
  check(balanceRes, {
    "wallet balance status 200 or 429": (r) => r.status === 200 || r.status === 429,
  });
  if (balanceRes.status === 429) {
    rateLimitedCount.add(1);
  }
  serverErrorRate.add(balanceRes.status >= 500);

  sleep(0.05);

  const transferPayload = JSON.stringify({
    senderId,
    receiverId,
    amount: 5.0,
    clientTransactionId: makeClientTxnId(),
  });

  const start = Date.now();
  const transferRes = http.post(
    `${PAYMENT_BASE_URL}/api/payments/transfer`,
    transferPayload,
    { headers }
  );
  transferDuration.add(Date.now() - start);

  check(transferRes, {
    "payment transfer status 200 or 429": (r) => r.status === 200 || r.status === 429,
  });

  if (transferRes.status === 200) {
    transferSuccess.add(1);
  } else if (transferRes.status === 429) {
    rateLimitedCount.add(1);
  }
  serverErrorRate.add(transferRes.status >= 500);

  sleep(0.1);
}
