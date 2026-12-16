package com.platform.chat.features.direct;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
class DirectSignals {
    enum Kind { MESSAGE, DELETED, READ }
    record Recipient(String username, long characterId) {}
    record Change(Kind kind, long conversationId, long cursor) {}
    record Changed(Change change, Recipient... recipients) {}

    private final SimpMessagingTemplate messaging;

    @TransactionalEventListener
    public void publish(Changed event) {
        for (Recipient recipient : event.recipients()) {
            messaging.convertAndSendToUser(recipient.username(), "/exchange/amq.direct/direct." + recipient.characterId(), event.change());
        }
    }
}
