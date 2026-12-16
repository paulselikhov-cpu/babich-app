package com.platform.chat.engines.webSocket;

import com.platform.chat.domain.city.service.CityMapChanges.MapChanged;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
class CityMapPush {
    private final SimpMessagingTemplate messages;

    @TransactionalEventListener
    void mapChanged(MapChanged event) {
        messages.convertAndSend("/topic/city." + event.cityId() + ".map-updated", event);
    }
}
