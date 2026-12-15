package com.platform.chat.engines.webSocket;

import com.platform.chat.domain.district.service.DistrictMapChanges.MapChanged;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
class DistrictMapPush {
    private final SimpMessagingTemplate messages;

    @TransactionalEventListener
    void mapChanged(MapChanged event) {
        messages.convertAndSend("/topic/district." + event.districtId() + ".map-updated", event);
    }
}
