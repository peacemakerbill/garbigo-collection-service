package com.garbigo.collection.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * What a request service asks WalletPaymentService to move: the client pays
 * the collector. WalletPaymentService turns it into the wallet's transfer
 * call. The reference is sent to the wallet as its idempotency key, so the
 * same request can never be charged twice.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WalletPaymentRequest {

    private String payerId;
    private String payeeId;
    private String referenceId;
    private BigDecimal amount;
    private String currency;
}
