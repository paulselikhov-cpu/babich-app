package com.platform.chat.features.social;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.location.port.LocationVisitPolicy.AccessRevoked;
import com.platform.chat.engines.chatRoom.service.OnlineSessionService.AppOnlineChanged;
import com.platform.chat.features.worldTravel.WorldPositionChanged;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.concurrent.atomic.AtomicLong;

@Component
@RequiredArgsConstructor
class SocialSignals {
    record Changed(long version, boolean relationshipChanged) {}

    private final SocialRepository friendships;
    private final ChatUserRepository characters;
    private final SimpMessagingTemplate messaging;
    private final AtomicLong revision = new AtomicLong();

    long version() {
        return revision.get();
    }

    record RelationshipChanged(ChatUser first, ChatUser second) {}

    @TransactionalEventListener
    public void relationshipChanged(RelationshipChanged event) {
        var change = new Changed(revision.incrementAndGet(), true);
        notify(event.first(), change);
        notify(event.second(), change);
    }

    @TransactionalEventListener
    public void appOnlineChanged(AppOnlineChanged event) {
        notifyContacts(event.characterId());
    }

    @TransactionalEventListener
    public void positionChanged(WorldPositionChanged event) {
        notifyContacts(event.characterId());
    }

    @TransactionalEventListener
    public void accessRevoked(AccessRevoked event) {
        if (event.characterId() == null) return;
        var change = new Changed(revision.incrementAndGet(), false);
        characters.findById(event.characterId()).ifPresent(character -> notify(character, change));
    }

    private void notifyContacts(long characterId) {
        var change = new Changed(revision.incrementAndGet(), false);
        friendships.acceptedContacts(characterId).forEach(character -> notify(character, change));
    }

    private void notify(ChatUser character, Changed change) {
        messaging.convertAndSendToUser(character.getUsername(), "/queue/social." + character.getId(), change);
    }
}
