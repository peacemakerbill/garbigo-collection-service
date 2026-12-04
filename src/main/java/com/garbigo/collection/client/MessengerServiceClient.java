package com.garbigo.collection.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

/**
 * garbigo-messenger-service's service-to-service API. Calls are authenticated by the X-Internal-Api-Key header that
 * FeignConfig adds to every Feign call, which must match the messenger's INTERNAL_API_KEY. Use PickupChatOpener rather
 * than calling this directly: it never lets a chat problem break a pickup.
 */
@FeignClient(name = "messenger-service", url = "${services.messenger.base-url}")
public interface MessengerServiceClient {

    /** Makes sure a private chat exists between two people and answers {chatId, created}. */
    @PostMapping("/internal/chats/direct")
    Map<String, Object> openDirectChat(@RequestBody DirectChatRequest request);

    record DirectChatRequest(String userIdA, String emailA, String userIdB, String emailB) {
    }
}
