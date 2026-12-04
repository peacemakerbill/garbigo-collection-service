package com.garbigo.collection.messaging;

import com.garbigo.collection.client.MessengerServiceClient;
import com.garbigo.collection.client.MessengerServiceClient.DirectChatRequest;
import com.garbigo.collection.model.UserSummary;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Opens a private chat between a client and the collector assigned to their pickup, so the two find each other in the
 * Messages tab straight away. It runs in the background and swallows every failure: the messenger being down, or its
 * key being unset, must never stop a pickup from being assigned. Turn it off with MESSENGER_CHAT_ON_ASSIGN=false.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PickupChatOpener {

    private final MessengerServiceClient messenger;

    @Value("${services.messenger.chat-on-assign:true}")
    private boolean enabled;

    @Async("mailTaskExecutor")
    public void open(UserSummary client, UserSummary collector) {
        if (!enabled || client == null || collector == null || client.getId() == null || collector.getId() == null) {
            return;
        }
        try {
            messenger.openDirectChat(new DirectChatRequest(client.getId(), client.getEmail(), collector.getId(), collector.getEmail()));
            log.info("Opened a chat between client {} and collector {}", client.getId(), collector.getId());
        } catch (RuntimeException e) {
            log.warn("Could not open a chat between client {} and collector {}: {}", client.getId(), collector.getId(), e.getMessage());
        }
    }
}
