package com.garbigo.collection.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Body of garbigo-wallet-service's POST /internal/transfer (its
 * InternalTransferRequest). The wallet identifies the sender by user id and
 * the recipient by account number, which for a Garbigo wallet is the owner's
 * email address.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WalletTransferRequest {

    private String senderUserId;
    private String recipientAccountNumber;
    private BigDecimal amount;
    private String description;
    private String reference;
    private String initiatedBy;
}
