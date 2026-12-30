package com.example.paymentservice.service;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.example.api.client.WalletClient;
import com.example.api.dto.AtomicTransferRequest;
import com.example.api.dto.TransactionEvent;
import com.example.api.dto.WalletBalanceRequest;
import com.example.paymentservice.dto.TransferResult;
import com.example.paymentservice.dto.factory.TransactionEventFactory;
import com.example.paymentservice.exception.TransferFailedException;
import com.example.paymentservice.model.OutboxEvent;
import com.example.paymentservice.model.Transaction;
import com.example.paymentservice.model.TransactionStatus;
import com.example.paymentservice.repository.OutboxEventRepository;
import com.example.paymentservice.repository.TransactionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class TransferService {

    private final TransactionRepository txnRepo;
    private final OutboxEventRepository outboxRepo;
    private final WalletClient walletClient;
    private final TransactionOperations tx;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    public TransferResult transfer(UUID senderId,
                                   UUID receiverId,
                                   BigDecimal amount,
                                   UUID clientTxnId) {
        InitOutcome init = initTransaction(senderId, receiverId, amount, clientTxnId);
        if (init.existingResult() != null) {
            return init.existingResult();
        }
        Transaction txn = init.transaction();

        // Execute remote wallet call outside any DB transaction to avoid pinning JDBC connections.
        Boolean transferSuccess;
        try {
            transferSuccess = walletClient.atomicTransfer(
                new AtomicTransferRequest(senderId, receiverId, amount)
            );
        } catch (Exception e) {
            finalizeTransfer(txn, TransactionStatus.FAILED);
            throw new TransferFailedException("Transfer failed: " + e.getMessage(), e);
        }

        TransactionStatus finalStatus = Boolean.TRUE.equals(transferSuccess)
            ? TransactionStatus.SUCCESS
            : TransactionStatus.FAILED;
        finalizeTransfer(txn, finalStatus);
        return new TransferResult(txn.getId(), finalStatus);
    }

    public TransferResult transferWithSaga(UUID senderId,
                                           UUID receiverId,
                                           BigDecimal amount,
                                           UUID clientTxnId) {
        InitOutcome init = initTransaction(senderId, receiverId, amount, clientTxnId);
        if (init.existingResult() != null) {
            return init.existingResult();
        }
        Transaction txn = init.transaction();

        boolean debitExecuted = false;
        try {
            Boolean debitSuccess = walletClient.debit(
                new WalletBalanceRequest(senderId, amount, "DEBIT")
            );
            if (!Boolean.TRUE.equals(debitSuccess)) {
                finalizeTransfer(txn, TransactionStatus.FAILED);
                return new TransferResult(txn.getId(), TransactionStatus.FAILED);
            }

            debitExecuted = true;
            walletClient.credit(new WalletBalanceRequest(receiverId, amount, "CREDIT"));
        } catch (Exception e) {
            if (debitExecuted) {
                try {
                    walletClient.credit(new WalletBalanceRequest(senderId, amount, "CREDIT"));
                } catch (RuntimeException compensationError) {
                    finalizeTransfer(txn, TransactionStatus.FAILED);
                    throw new TransferFailedException(
                        "CRITICAL: Transfer failed and compensation failed. Manual intervention required. "
                            + "Transaction ID: " + txn.getId() + ", Error: " + compensationError.getMessage(),
                        compensationError
                    );
                }

                finalizeTransfer(txn, TransactionStatus.FAILED);
                throw new TransferFailedException("Transfer failed and compensated: " + e.getMessage(), e);
            }

            finalizeTransfer(txn, TransactionStatus.FAILED);
            throw new TransferFailedException("Transfer failed: " + e.getMessage(), e);
        }

        finalizeTransfer(txn, TransactionStatus.SUCCESS);
        return new TransferResult(txn.getId(), TransactionStatus.SUCCESS);
    }

    private InitOutcome initTransaction(UUID senderId, UUID receiverId, BigDecimal amount, UUID clientTxnId) {
        try {
            return tx.execute(status -> {
                Optional<Transaction> existing = txnRepo.findByClientTransactionId(clientTxnId);
                if (existing.isPresent()) {
                    Transaction found = existing.get();
                    return new InitOutcome(null, new TransferResult(found.getId(), found.getStatus()));
                }

                Transaction txn = new Transaction(senderId, receiverId, amount, clientTxnId);
                txn.setStatus(TransactionStatus.PENDING);
                txnRepo.save(txn);
                return new InitOutcome(txn, null);
            });
        } catch (DataIntegrityViolationException e) {
            // Concurrent request inserted the same clientTransactionId first.
            Transaction existing = txnRepo.findByClientTransactionId(clientTxnId)
                .orElseThrow(() -> e);
            return new InitOutcome(null, new TransferResult(existing.getId(), existing.getStatus()));
        }
    }

    private void finalizeTransfer(Transaction txn, TransactionStatus status) {
        tx.executeWithoutResult(txStatus -> {
            txn.setStatus(status);
            txnRepo.save(txn);
            saveEventToOutbox(txn);
        });
    }

    private void saveEventToOutbox(Transaction txn) {
        try {
            TransactionEvent event = TransactionEventFactory.from(txn);
            String payload = objectMapper.writeValueAsString(event);

            OutboxEvent outboxEvent = new OutboxEvent(
                "TRANSACTION",
                txn.getId(),
                "transaction.completed",
                payload
            );
            outboxRepo.save(outboxEvent);
        } catch (Exception e) {
            throw new RuntimeException("Failed to save event to outbox: " + e.getMessage(), e);
        }
    }

    private record InitOutcome(Transaction transaction, TransferResult existingResult) {}
}
