package com.example.api.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AtomicTransferRequest {
    private UUID senderId;
    private UUID receiverId;
    private BigDecimal amount;
}
