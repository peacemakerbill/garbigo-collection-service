package com.garbigo.collection.service;

import com.garbigo.collection.client.WalletServiceClient;
import com.garbigo.collection.dto.WalletApiResponse;
import com.garbigo.collection.dto.WalletPaymentRequest;
import com.garbigo.collection.dto.WalletPaymentResult;
import com.garbigo.collection.dto.WalletTransferRequest;
import feign.FeignException;
import feign.RetryableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pays a collector from a client's wallet through garbigo-wallet-service.
 *
 * The wallet answers a refused payment (not enough money, frozen wallet,
 * unknown account) with an HTTP error and a JSON message. That is a normal
 * outcome here, so it comes back as a failed WalletPaymentResult carrying the
 * wallet's own words. A wallet that cannot be reached at all is different:
 * the RetryableException is rethrown so GlobalExceptionHandler answers 503.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WalletPaymentService {

    static final String INITIATED_BY = "COLLECTION_SERVICE";
    private static final Pattern MESSAGE = Pattern.compile("\"message\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    private final WalletServiceClient walletServiceClient;
    private final UserSummaryService userSummaryService;

    /**
     * @param description what the payment is for, shown in the wallet history
     * @param reference   unique per request; the wallet refuses a second payment with the same one
     */
    public WalletPaymentResult pay(WalletPaymentRequest request, String description, String reference) {
        String recipientAccount = userSummaryService.resolve(request.getPayeeId())
                .map(user -> user.getEmail())
                .filter(email -> !email.isBlank())
                .orElse(null);
        if (recipientAccount == null) {
            return failure("The collector has no wallet account on file yet");
        }

        WalletTransferRequest transfer = WalletTransferRequest.builder()
                .senderUserId(request.getPayerId())
                .recipientAccountNumber(recipientAccount)
                .amount(request.getAmount())
                .description(description)
                .reference(reference)
                .initiatedBy(INITIATED_BY)
                .build();

        try {
            WalletApiResponse<WalletPaymentResult> response = walletServiceClient.transfer(transfer);
            if (response == null) {
                return failure("The wallet service sent an empty answer");
            }
            WalletPaymentResult data = response.getData();
            if (response.isSuccess() && data != null) {
                return WalletPaymentResult.builder()
                        .success(data.isSuccess())
                        .transactionId(data.getTransactionId())
                        .message(data.getMessage() != null ? data.getMessage() : response.getMessage())
                        .build();
            }
            return failure(response.getMessage() != null ? response.getMessage() : "The wallet refused the payment");
        } catch (RetryableException e) {
            throw e;
        } catch (FeignException e) {
            String message = messageFrom(e);
            log.warn("Wallet refused payment {} (HTTP {}): {}", reference, e.status(), message);
            return failure(message);
        }
    }

    private static WalletPaymentResult failure(String message) {
        return WalletPaymentResult.builder().success(false).message(message).build();
    }

    /** Pulls the "message" out of the wallet's JSON error body, falling back to a plain sentence. */
    private static String messageFrom(FeignException e) {
        String body = e.contentUTF8();
        if (body != null) {
            Matcher matcher = MESSAGE.matcher(body);
            if (matcher.find()) {
                return matcher.group(1).replace("\\\"", "\"");
            }
        }
        return e.status() == 403 || e.status() == 401
                ? "The wallet service did not accept this service's internal API key"
                : "The wallet service could not complete the payment";
    }
}
