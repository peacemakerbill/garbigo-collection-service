package com.garbigo.collection.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Outcome of a payment. The same three fields garbigo-wallet-service returns
 * as the data of a transfer (its PaymentResponse), so it can be read straight
 * from that response; a failed call is turned into one of these by
 * WalletPaymentService with the wallet's own message.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WalletPaymentResult {

    private boolean success;
    private String transactionId;
    private String message;
}
