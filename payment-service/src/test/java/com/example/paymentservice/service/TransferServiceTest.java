package com.example.paymentservice.service;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import org.mockito.Mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionOperations;

import com.example.api.client.WalletClient;
import com.example.api.dto.AtomicTransferRequest;
import com.example.api.dto.WalletBalanceRequest;
import com.example.paymentservice.dto.TransferResult;
import com.example.paymentservice.exception.TransferFailedException;
import com.example.paymentservice.model.OutboxEvent;
import com.example.paymentservice.model.Transaction;
import com.example.paymentservice.model.TransactionStatus;
import com.example.paymentservice.repository.OutboxEventRepository;
import com.example.paymentservice.repository.TransactionRepository;

@ExtendWith(MockitoExtension.class)
@DisplayName("TransferService Unit Tests")
public class TransferServiceTest {

    @Mock
    private TransactionRepository txnRepo;

    @Mock
    private OutboxEventRepository outboxRepo;

    @Mock
    private WalletClient walletClient;

    private TransferService transferService;

    @BeforeEach
    public void setUp() {
        transferService = new TransferService(
            txnRepo,
            outboxRepo,
            walletClient,
            TransactionOperations.withoutTransaction()
        );
    }

    @DisplayName("Should successfully transfer with sufficient balance")
    @Test
    public void testTransferSuccess() {
        UUID senderId = UUID.randomUUID();
        UUID receiverId = UUID.randomUUID();
        UUID clientTxnId = UUID.randomUUID();
        BigDecimal amount = BigDecimal.valueOf(500);

        when(txnRepo.findByClientTransactionId(clientTxnId)).thenReturn(Optional.empty());
        when(walletClient.atomicTransfer(any(AtomicTransferRequest.class))).thenReturn(true);

        TransferResult result = transferService.transfer(senderId, receiverId, amount, clientTxnId);

        assertThat(result.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
        verify(txnRepo, times(2)).save(any(Transaction.class));
        verify(outboxRepo).save(any(OutboxEvent.class));
        verify(walletClient).atomicTransfer(any(AtomicTransferRequest.class));
    }

    @DisplayName("Should reject transfer with insufficient balance")
    @Test
    public void testTransferInsufficientBalance() {
        UUID senderId = UUID.randomUUID();
        UUID receiverId = UUID.randomUUID();
        UUID clientTxnId = UUID.randomUUID();

        when(txnRepo.findByClientTransactionId(clientTxnId)).thenReturn(Optional.empty());
        when(walletClient.atomicTransfer(any(AtomicTransferRequest.class))).thenReturn(false);

        TransferResult result = transferService.transfer(senderId, receiverId,
                BigDecimal.valueOf(100), clientTxnId);

        assertThat(result.getStatus()).isEqualTo(TransactionStatus.FAILED);
        verify(walletClient).atomicTransfer(any(AtomicTransferRequest.class));
        verify(outboxRepo).save(any(OutboxEvent.class));
    }

    @DisplayName("Should persist FAILED status and outbox event when wallet service fails")
    @Test
    public void testTransferWalletServiceError() {
        UUID senderId = UUID.randomUUID();
        UUID receiverId = UUID.randomUUID();
        UUID clientTxnId = UUID.randomUUID();

        when(txnRepo.findByClientTransactionId(clientTxnId)).thenReturn(Optional.empty());
        when(walletClient.atomicTransfer(any(AtomicTransferRequest.class)))
                .thenThrow(new RuntimeException("Wallet service unavailable"));

        assertThatThrownBy(() -> transferService.transfer(senderId, receiverId,
                BigDecimal.valueOf(100), clientTxnId))
                .isInstanceOf(TransferFailedException.class)
                .isInstanceOf(RuntimeException.class);

        ArgumentCaptor<Transaction> txnCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(txnRepo, times(2)).save(txnCaptor.capture());
        assertThat(txnCaptor.getAllValues().get(1).getStatus()).isEqualTo(TransactionStatus.FAILED);
        verify(outboxRepo).save(any(OutboxEvent.class));
    }

    @DisplayName("Should handle concurrent duplicate clientTransactionId race cleanly")
    @Test
    public void testConcurrentDuplicateIdempotencyRace() {
        UUID senderId = UUID.randomUUID();
        UUID receiverId = UUID.randomUUID();
        UUID clientTxnId = UUID.randomUUID();
        UUID existingId = UUID.randomUUID();

        Transaction existing = new Transaction(senderId, receiverId, BigDecimal.TEN, clientTxnId);
        existing.setId(existingId);
        existing.setStatus(TransactionStatus.SUCCESS);

        when(txnRepo.findByClientTransactionId(clientTxnId))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(existing));
        when(txnRepo.save(any(Transaction.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        TransferResult result = transferService.transfer(senderId, receiverId, BigDecimal.TEN, clientTxnId);

        assertThat(result.getTransactionId()).isEqualTo(existingId);
        assertThat(result.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
        verify(walletClient, never()).atomicTransfer(any());
    }

    @DisplayName("Should compensate debit and persist single failure outbox event when saga credit fails")
    @Test
    public void testTransferWithSagaCompensationSuccess() {
        UUID senderId = UUID.randomUUID();
        UUID receiverId = UUID.randomUUID();
        UUID clientTxnId = UUID.randomUUID();
        BigDecimal amount = BigDecimal.valueOf(250);

        when(txnRepo.findByClientTransactionId(clientTxnId)).thenReturn(Optional.empty());
        when(walletClient.debit(any(WalletBalanceRequest.class))).thenReturn(true);
        doThrow(new RuntimeException("Credit failed"))
                .doNothing()
                .when(walletClient).credit(any(WalletBalanceRequest.class));

        assertThatThrownBy(() -> transferService.transferWithSaga(senderId, receiverId, amount, clientTxnId))
                .isInstanceOf(TransferFailedException.class)
                .hasMessageContaining("compensated")
                .hasMessageNotContaining("CRITICAL");

        verify(walletClient, times(2)).credit(any(WalletBalanceRequest.class));
        verify(outboxRepo, times(1)).save(any(OutboxEvent.class));
    }

    @DisplayName("Should throw critical error when saga compensation fails")
    @Test
    public void testTransferWithSagaCompensationFailure() {
        UUID senderId = UUID.randomUUID();
        UUID receiverId = UUID.randomUUID();
        UUID clientTxnId = UUID.randomUUID();
        BigDecimal amount = BigDecimal.valueOf(250);

        when(txnRepo.findByClientTransactionId(clientTxnId)).thenReturn(Optional.empty());
        when(walletClient.debit(any(WalletBalanceRequest.class))).thenReturn(true);
        doThrow(new RuntimeException("Credit failed"))
                .doThrow(new RuntimeException("Compensation failed"))
                .when(walletClient).credit(any(WalletBalanceRequest.class));

        assertThatThrownBy(() -> transferService.transferWithSaga(senderId, receiverId, amount, clientTxnId))
                .isInstanceOf(TransferFailedException.class)
                .hasMessageContaining("CRITICAL");

        verify(outboxRepo, times(1)).save(any(OutboxEvent.class));
    }

    @DisplayName("Should return existing transaction on duplicate request")
    @Test
    public void testIdempotencyReturnExisting() {
        UUID senderId = UUID.randomUUID();
        UUID receiverId = UUID.randomUUID();
        UUID clientTxnId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();

        Transaction existingTxn = new Transaction(senderId, receiverId, BigDecimal.valueOf(100),
                clientTxnId);
        existingTxn.setId(transactionId);
        existingTxn.setStatus(TransactionStatus.SUCCESS);

        when(txnRepo.findByClientTransactionId(clientTxnId)).thenReturn(Optional.of(existingTxn));

        TransferResult result1 = transferService.transfer(senderId, receiverId, BigDecimal.valueOf(100),
                clientTxnId);
        TransferResult result2 = transferService.transfer(senderId, receiverId, BigDecimal.valueOf(100),
                clientTxnId);

        assertThat(result1.getTransactionId()).isEqualTo(result2.getTransactionId());
        assertThat(result1.getStatus()).isEqualTo(result2.getStatus());
        verify(walletClient, never()).atomicTransfer(any());
    }

    @DisplayName("Should not call wallet service on duplicate request")
    @Test
    public void testIdempotencyNoDuplicateCharge() {
        UUID senderId = UUID.randomUUID();
        UUID receiverId = UUID.randomUUID();
        UUID clientTxnId = UUID.randomUUID();

        Transaction existingTxn = new Transaction(senderId, receiverId, BigDecimal.valueOf(500),
                clientTxnId);
        existingTxn.setStatus(TransactionStatus.SUCCESS);

        when(txnRepo.findByClientTransactionId(clientTxnId)).thenReturn(Optional.of(existingTxn));

        transferService.transfer(senderId, receiverId, BigDecimal.valueOf(500), clientTxnId);
        transferService.transfer(senderId, receiverId, BigDecimal.valueOf(500), clientTxnId);

        verify(walletClient, never()).atomicTransfer(any());
    }

    @DisplayName("Should return FAILED status for duplicate failed transaction")
    @Test
    public void testIdempotencyReturnFailedStatus() {
        UUID senderId = UUID.randomUUID();
        UUID receiverId = UUID.randomUUID();
        UUID clientTxnId = UUID.randomUUID();

        Transaction failedTxn = new Transaction(senderId, receiverId, BigDecimal.valueOf(100),
                clientTxnId);
        failedTxn.setStatus(TransactionStatus.FAILED);

        when(txnRepo.findByClientTransactionId(clientTxnId)).thenReturn(Optional.of(failedTxn));

        TransferResult result = transferService.transfer(senderId, receiverId, BigDecimal.valueOf(100),
                clientTxnId);

        assertThat(result.getStatus()).isEqualTo(TransactionStatus.FAILED);
    }

    @DisplayName("Should save transaction with correct data")
    @Test
    public void testTransactionDataIntegrity() {
        UUID senderId = UUID.randomUUID();
        UUID receiverId = UUID.randomUUID();
        UUID clientTxnId = UUID.randomUUID();
        BigDecimal amount = BigDecimal.valueOf(750);

        when(txnRepo.findByClientTransactionId(clientTxnId)).thenReturn(Optional.empty());
        when(walletClient.atomicTransfer(any(AtomicTransferRequest.class))).thenReturn(true);

        ArgumentCaptor<Transaction> txnCaptor = ArgumentCaptor.forClass(Transaction.class);

        transferService.transfer(senderId, receiverId, amount, clientTxnId);

        verify(txnRepo, times(2)).save(txnCaptor.capture());
        Transaction savedTxn = txnCaptor.getAllValues().get(1);

        assertThat(savedTxn.getSenderId()).isEqualTo(senderId);
        assertThat(savedTxn.getReceiverId()).isEqualTo(receiverId);
        assertThat(savedTxn.getAmount()).isEqualByComparingTo(amount);
        assertThat(savedTxn.getClientTransactionId()).isEqualTo(clientTxnId);
    }

    @DisplayName("Should verify correct AtomicTransferRequest parameters")
    @Test
    public void testCorrectTransferRequestSent() {
        UUID senderId = UUID.randomUUID();
        UUID receiverId = UUID.randomUUID();
        UUID clientTxnId = UUID.randomUUID();
        BigDecimal amount = BigDecimal.valueOf(500);

        when(txnRepo.findByClientTransactionId(clientTxnId)).thenReturn(Optional.empty());
        when(walletClient.atomicTransfer(any(AtomicTransferRequest.class))).thenReturn(true);

        ArgumentCaptor<AtomicTransferRequest> requestCaptor = ArgumentCaptor
                .forClass(AtomicTransferRequest.class);

        transferService.transfer(senderId, receiverId, amount, clientTxnId);

        verify(walletClient).atomicTransfer(requestCaptor.capture());
        AtomicTransferRequest request = requestCaptor.getValue();
        assertThat(request.getSenderId()).isEqualTo(senderId);
        assertThat(request.getReceiverId()).isEqualTo(receiverId);
        assertThat(request.getAmount()).isEqualByComparingTo(amount);
    }
}
