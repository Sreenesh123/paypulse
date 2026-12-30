# PayPulse

Multi-module Spring Boot payment and wallet system backed by PostgreSQL, Apache Kafka, Eureka, and Resilience4j.

## Modules

| Module | Port | Responsibility |
| --- | --- | --- |
| `api-common` | — | Shared DTOs and Feign client (`WalletClient`) |
| `eureka-server` | `8761` | Service discovery server |
| `wallet-service` | `8081` | Wallet accounts, pessimistic-locked transfers, Kafka notification consumer |
| `payment-service` | `8082` | Idempotent payment orchestration, Saga endpoint, transactional outbox poller |

## Prerequisites

- JDK 25
- Docker and Docker Compose (for PostgreSQL 17 and Kafka, or local instances)
- `k6` (optional, for load testing)

## Build and Test

Run unit tests and package all modules:

```bash
./mvnw clean verify -B -DskipITs
```

On Windows PowerShell:

```powershell
.\mvnw.cmd clean verify -B -DskipITs
```

`WalletServiceIntegrationTest` (Testcontainers `2.0.3` / PostgreSQL 17) uses `@Testcontainers(disabledWithoutDocker = true)`, so it runs automatically when Docker is available and skips cleanly when Docker is not running.

## Running with Docker Compose

```bash
DB_PASSWORD=postgres docker compose up --build
```

Exposed ports:
- Eureka Dashboard: `http://localhost:8761`
- Wallet Service: `http://localhost:8081`
- Payment Service: `http://localhost:8082`
- Wallet Postgres: `localhost:5433`
- Payment Postgres: `localhost:5434`
- Kafka: `localhost:9092`

## Running Locally

Start PostgreSQL (`walletdb`, `paymentdb`) and Kafka on `localhost:9092`, then set `DB_PASSWORD` before starting the services:

```powershell
$env:DB_PASSWORD = "your-db-password"
.\mvnw.cmd -pl eureka-server spring-boot:run
.\mvnw.cmd -pl wallet-service spring-boot:run
.\mvnw.cmd -pl payment-service spring-boot:run
```

Configuration environment variables (`payment-service` and `wallet-service`):
- `DB_PASSWORD` — database password (defaults to empty string)
- `DB_USERNAME` — database user (default: `postgres`)
- `PAYMENT_DB_URL` — JDBC URL for `paymentdb` (default: `jdbc:postgresql://localhost:5432/paymentdb`)
- `WALLET_DB_URL` — JDBC URL for `walletdb` (default: `jdbc:postgresql://localhost:5432/walletdb`)

## API Endpoints

### Payment Service (`:8082`)
- `POST /api/payments/transfer` — idempotent transfer using `wallet-service` atomic transfer
- `POST /api/payments/transfer-saga` — debit-then-credit transfer with compensating credit on failure

Request body:
```json
{
  "senderId": "00000000-0000-0000-0000-000000000001",
  "receiverId": "00000000-0000-0000-0000-000000000002",
  "amount": 100.00,
  "clientTransactionId": "00000000-0000-0000-0000-000000000101"
}
```

### Wallet Service (`:8081`)
- `POST /api/wallets?userId=<uuid>&initialBalance=1000.00&currency=USD`
- `GET /api/wallets/{userId}`
- `POST /api/wallets/debit`
- `POST /api/wallets/credit`
- `POST /api/wallets/atomic-transfer`
- `GET /api/notifications`, `GET /api/notifications/user/{userId}`, `GET /api/notifications/transaction/{transactionId}`

## Load Testing & Measured Benchmarks

With both `wallet-service` and `payment-service` running:

```bash
k6 run load-tests/wallet-load-test.js
```

Defaults ramp `100 -> 500 -> 1,000 -> 1,500 -> 2,000` VUs over 2 minutes across `2,500` partitioned wallet pairs (each iteration runs `GET /api/wallets/{senderId}` followed by `POST /api/payments/transfer`). Override with `-e MAX_VUS=500 -e USER_POOL_SIZE=600 -e WALLET_BASE_URL=... -e PAYMENT_BASE_URL=...`.

Measured locally on Docker Compose (single 12-CPU / ~7.43 GiB Docker VM host, `-Xmx512m` per service, `DB_POOL_SIZE=30`, `TOMCAT_MAX_THREADS=200`):

| Scenario | Peak VUs | Total RPS (`http_reqs`) | Successful Transfers | Server Error Rate | `http_req_duration` p95 / p99 | Transfer p95 / p99 |
| --- | --- | --- | --- | --- | --- | --- |
| Unthrottled capacity (`*_RATE_LIMIT=100000`) | 2,000 | 463.24 req/s (62,984 reqs) | 28,990 (213.22/s) | 0.00% (2/57,984) | 6.76 s / 7.72 s (`med=90.91 ms`) | 7.33 s / 8.09 s (`med=4.23 s`) |
| Default rate limits (`5/min` transfer, `100/min` read) | 1,995 | 818.03 req/s (107,216 reqs) | 13,001 (99.19/s) + 38,822 `429`s | 0.15% (155/102,216) | 4.29 s / 5.47 s (`med=193.14 ms`) | 4.97 s / 5.93 s (`med=1.61 s`) |

End-to-end transfer throughput plateaued around ~215–258 transfers/s (~430–516 req/s) past 500 VUs, with latency growing from Little's Law queueing across the single-node Tomcat/HikariCP/PostgreSQL pools.

## Further Documentation

- [Architecture Overview](docs/architecture.md)
