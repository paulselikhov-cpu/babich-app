package com.platform.chat.features.social;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.location.port.LocationVisitPolicy.AccessRevoked;
import com.platform.chat.engines.chatRoom.service.OnlineSessionService.AppOnlineChanged;
import com.platform.chat.engines.chatRoom.service.WorldRealtimeRevisions;
import com.platform.chat.features.worldTravel.WorldPositionChanged;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

@Component
@RequiredArgsConstructor
class SocialSignals {
    record Changed(long version, boolean relationshipChanged, Long privateLocationId) {
        Changed(long version, boolean relationshipChanged) {
            this(version, relationshipChanged, null);
        }
    }

    private final SocialRepository friendships;
    private final ChatUserRepository characters;
    private final SimpMessagingTemplate messaging;
    private final WorldRealtimeRevisions revisions;

    long version() {
        return revisions.current();
    }

    record RelationshipChanged(long firstId, long secondId) {}

    @TransactionalEventListener
    public void relationshipChanged(RelationshipChanged event) {
        var change = new Changed(revisions.nextCommitted(), true);
        characters.findAllById(List.of(event.firstId(), event.secondId()))
                .forEach(character -> notify(character, change));
    }

    @TransactionalEventListener
    public void appOnlineChanged(AppOnlineChanged event) {
        notifyContacts(event.characterId());
    }

    @TransactionalEventListener
    public void positionChanged(WorldPositionChanged event) {
        notifyContacts(event.characterId());
        if (event.privateLocationId() != null) {
            var change = new Changed(revisions.nextCommitted(), false, event.privateLocationId());
            characters.findById(event.characterId()).ifPresent(character -> notify(character, change));
        }
    }

    @TransactionalEventListener
    public void accessRevoked(AccessRevoked event) {
        if (event.characterId() == null || event.locationPrivatized()) return;
        var change = new Changed(revisions.nextCommitted(), false);
        characters.findById(event.characterId()).ifPresent(character -> notify(character, change));
    }

    private void notifyContacts(long characterId) {
        var contacts = friendships.acceptedContacts(characterId);
        if (contacts.isEmpty()) return;
        var change = new Changed(revisions.nextCommitted(), false);
        contacts.forEach(character -> notify(character, change));
    }

    private void notify(ChatUser character, Changed change) {
        messaging.convertAndSendToUser(character.getUsername(), "/exchange/amq.direct/social." + character.getId(), change);
    }
}
