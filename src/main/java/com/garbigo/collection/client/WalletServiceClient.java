package com.garbigo.collection.client;

import com.garbigo.collection.dto.WalletApiResponse;
import com.garbigo.collection.dto.WalletPaymentResult;
import com.garbigo.collection.dto.WalletTransferRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * garbigo-wallet-service's service-to-service API. Calls are authenticated by
 * the X-Internal-Api-Key header FeignConfig adds, which must match the
 * wallet's INTERNAL_API_KEY. Use WalletPaymentService rather than calling
 * this directly: it resolves the collector's wallet and turns the wallet's
 * error answers into a normal result.
 */
@FeignClient(name = "wallet-service", url = "${services.wallet.base-url}")
public interface WalletServiceClient {

    @PostMapping("/internal/transfer")
    WalletApiResponse<WalletPaymentResult> transfer(@RequestBody WalletTransferRequest request);
}
