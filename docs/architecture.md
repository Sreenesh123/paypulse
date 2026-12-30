# PayPulse Architecture

## System Topology

```mermaid
flowchart LR
    Client -->|"POST /api/payments/*"| Payment["payment-service (:8082)"]
    Client -->|"GET/POST /api/wallets/*"| Wallet["wallet-service (:8081)"]
    Payment -->|"Feign (Eureka lookup)"| Wallet
    Payment --> PaymentDB[("paymentdb (PostgreSQL)")]
    Wallet --> WalletDB[("walletdb (PostgreSQL)")]
    Payment -->|"OutboxEventPoller (1s)"| Kafka[("Kafka: transaction.completed")]
    Kafka -->|"Consumer: wallet-notification-group"| Wallet
    Payment -.->|"Register / Discover"| Eureka["eureka-server (:8761)"]
    Wallet -.->|"Register"| Eureka
```

## Transfer Flows

### Atomic Transfer (`POST /api/payments/transfer`)

1. `TransferService.transfer` runs an initial short transaction (`TransactionOperations`) to check `transactions.client_transaction_id` for idempotency (handling concurrent duplicate-key races via `DataIntegrityViolationException`) and insert a `PENDING` `Transaction` row.
2. With no DB connection held, `payment-service` calls `wallet-service` (`POST /api/wallets/atomic-transfer`) over OpenFeign.
3. `WalletService.atomicTransfer` rejects self-transfers and non-positive amounts, then acquires `PESSIMISTIC_WRITE` locks on both wallets in ascending UUID order (`senderId` vs `receiverId`) to prevent circular lock waits.
4. A second short transaction atomically commits the final status (`SUCCESS` or `FAILED`) and writes the `OutboxEvent` to `paymentdb`. If the remote call threw, `TransferFailedException` is raised after the `FAILED` + outbox transaction has already committed.

### Saga Transfer (`POST /api/payments/transfer-saga`)

1. `WalletClient.debit` debits the sender wallet. If it returns `false`, the transaction is marked `FAILED` with no compensation needed.
2. `WalletClient.credit` credits the receiver wallet.
3. If step 2 throws after step 1 succeeded, `TransferService` issues a compensating `WalletClient.credit` on the sender wallet, persists `FAILED` + outbox failure event, and throws `TransferFailedException`. If compensation itself fails, the thrown message flags manual intervention.

## Transactional Outbox and Event Delivery

- `TransferService` never publishes directly to Kafka during request handling; it writes an `OutboxEvent` (`PENDING`) to `paymentdb` inside the transfer transaction.
- `OutboxEventPoller.pollAndPublish` runs every `1000ms` (`@Scheduled(fixedDelay = 1000)`), fetches up to 100 `PENDING` events (`retryCount < 5`), and blocks on `kafkaTemplate.send(...).get(10, TimeUnit.SECONDS)` outside a long transaction before calling `markAsSent()`.
- Transient publish failures increment `retryCount` and preserve `PENDING` status until `retryCount >= 5`, at which point the event transitions to `FAILED`.
- `OutboxEventPoller.cleanupOldEvents` deletes `SENT` events older than 7 days daily at `02:00`.
- `TransactionEventConsumer` in `wallet-service` consumes `transaction.completed` and writes `SENDER` and `RECEIVER` rows into `notification_log`.

## Rate Limiting

Per-user Resilience4j token buckets (1-minute refresh period, fail-fast `0s` wait timeout, bounded LRU tracking of up to 10,000 keys per service):
- `payment-service`: `5 req/min` per `senderId` on transfer endpoints.
- `wallet-service`: `5 req/min` per `senderId` on `/atomic-transfer`, `10 req/min` per `userId` on wallet creation/debit/credit, `100 req/min` per `userId` on balance reads.
- Exceeding a bucket returns HTTP `429 Too Many Requests`.

## Current Constraints and Trade-offs

- Schema management uses `spring.jpa.hibernate.ddl-auto=update`; production deployments should replace this with versioned migrations (Flyway/Liquibase).
- `OutboxEventPoller` polls sequentially in batches of 100 without `FOR UPDATE SKIP LOCKED`; scaling `payment-service` horizontally requires row-level locking on outbox claims or partitioning.
- Services have no authentication/authorization layer or API gateway in front of them; rate limiting keys off request `userId`/`senderId` values.
