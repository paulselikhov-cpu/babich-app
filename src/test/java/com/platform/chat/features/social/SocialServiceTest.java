package com.platform.chat.features.social;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.engines.chatRoom.service.OnlineSessionService;
import com.platform.chat.engines.chatRoom.service.WorldRealtimeRevisions;
import com.platform.chat.features.worldTravel.SocialPositions;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SocialServiceTest {
    private final ChatUserService account = mock(ChatUserService.class);
    private final ChatUserRepository characters = mock(ChatUserRepository.class);
    private final SocialRepository relationships = mock(SocialRepository.class);
    private final SocialPositions positions = mock(SocialPositions.class);
    private final LocationService access = mock(LocationService.class);
    private final LocationVisitPolicy visits = mock(LocationVisitPolicy.class);
    private final OnlineSessionService presence = mock(OnlineSessionService.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final SocialService service = new SocialService(account, characters, relationships, positions,
            access, visits, presence, mock(SocialSignals.class), events);

    @Test
    void requestFromHigherIdPublishesCompactEventForBothPlayers() throws Exception {
        long firstId = Long.MAX_VALUE - 1;
        long secondId = Long.MAX_VALUE;
        var first = character(firstId, 1L);
        first.setUsername("kisska");
        var second = character(secondId, 1L);
        second.setUsername("joks");

        service.change("joks", secondId, firstId, SocialService.Action.REQUEST);

        var publication = ArgumentCaptor.forClass(SocialSignals.RelationshipChanged.class);
        verify(events).publishEvent(publication.capture());
        var mapper = new ObjectMapper();
        String json = mapper.writeValueAsString(publication.getValue());
        assertTrue(json.length() <= 255);
        var restored = mapper.readValue(json, SocialSignals.RelationshipChanged.class);
        assertEquals(new SocialSignals.RelationshipChanged(firstId, secondId), restored);

        var messaging = mock(SimpMessagingTemplate.class);
        var revisions = mock(WorldRealtimeRevisions.class);
        when(revisions.nextCommitted()).thenReturn(3L);
        when(characters.findAllById(List.of(firstId, secondId))).thenReturn(List.of(first, second));
        new SocialSignals(relationships, characters, messaging, revisions).relationshipChanged(restored);

        var change = new SocialSignals.Changed(3L, true);
        verify(messaging).convertAndSendToUser("kisska", "/exchange/amq.direct/social." + firstId, change);
        verify(messaging).convertAndSendToUser("joks", "/exchange/amq.direct/social." + secondId, change);
    }

    @Test
    void reciprocalRequestRemainsIncomingUntilTheRecipientAccepts() {
        var first = character(5L, 1L);
        var second = character(9L, 1L);
        var relationship = new Friendship(first, second, 5);
        when(relationships.findByFirstIdAndSecondId(5, 9)).thenReturn(Optional.of(relationship));

        service.change("second", 9, 5, SocialService.Action.REQUEST);
        assertEquals(SocialService.Relationship.INCOMING, service.state("second", 9, 5).relationship());
        assertThrows(AccessDeniedException.class, () -> service.change("first", 5, 9, SocialService.Action.ACCEPT));
        assertFalse(relationship.isAccepted());
        verifyNoInteractions(events);

        service.change("second", 9, 5, SocialService.Action.ACCEPT);
        service.change("second", 9, 5, SocialService.Action.ACCEPT);
        assertTrue(relationship.isAccepted());
        verify(events).publishEvent(new SocialSignals.RelationshipChanged(5, 9));
        verify(relationships, never()).save(any());
    }

    @Test
    void developmentFriendshipConfirmsAnExistingRequestOnlyOnce() {
        var kisska = character(5L, 1L);
        var joks = character(9L, 1L);
        var request = new Friendship(kisska, joks, 5);
        when(relationships.findByFirstIdAndSecondId(5, 9)).thenReturn(Optional.of(request));

        service.ensureDevelopmentFriendship(9, 5);
        service.ensureDevelopmentFriendship(9, 5);

        assertTrue(request.isAccepted());
        verify(relationships, never()).save(any());
        verify(events).publishEvent(new SocialSignals.RelationshipChanged(5, 9));
    }

    @Test
    void developmentFriendshipStartsAccepted() {
        var kisska = character(5L, 1L);
        var joks = character(9L, 1L);

        service.ensureDevelopmentFriendship(9, 5);

        var saved = ArgumentCaptor.forClass(Friendship.class);
        verify(relationships).save(saved.capture());
        assertEquals(kisska, saved.getValue().getFirst());
        assertEquals(joks, saved.getValue().getSecond());
        assertTrue(saved.getValue().isAccepted());
        verify(events).publishEvent(new SocialSignals.RelationshipChanged(5, 9));
    }

    @Test
    void addingToLocationRequiresAcceptedFriendshipAndCurrentVisit() {
        var friend = character(5L, 1L);
        var viewer = character(9L, 1L);
        var relationship = new Friendship(friend, viewer, 5);
        when(relationships.findByFirstIdAndSecondId(5, 9)).thenReturn(Optional.of(relationship));

        assertThrows(AccessDeniedException.class, () -> service.addFriendToLocation("viewer", 9, 20, 5));
        verifyNoInteractions(access);

        relationship.accept();
        doThrow(new AccessDeniedException("visit required")).when(visits).requireLocation(9L, 21L);
        assertThrows(AccessDeniedException.class, () -> service.addFriendToLocation("viewer", 9, 21, 5));
        verifyNoInteractions(access);

        service.addFriendToLocation("viewer", 9, 20, 5);
        verify(access).addMember(20L, 9L, friend);
    }

    @Test
    void deniesAnotherCityAndDoesNotAllowTheRecipientToCancel() {
        var first = character(5L, 1L);
        var second = character(9L, 2L);
        assertThrows(AccessDeniedException.class, () -> service.change("first", 5, 9, SocialService.Action.REQUEST));
        verifyNoInteractions(relationships);

        second.setCityId(1L);
        when(relationships.findByFirstIdAndSecondId(5, 9)).thenReturn(Optional.of(new Friendship(first, second, 5)));
        assertThrows(AccessDeniedException.class, () -> service.change("second", 9, 5, SocialService.Action.CANCEL));
        verify(relationships, never()).delete(any());
    }

    @Test
    void cursorUsesTheLastDisplayedIdWhenNamesMatchAndAnEmptyPageEndsSearch() {
        character(5L, 1L);
        var rows = LongStream.rangeClosed(10, 40).mapToObj(id -> {
            var row = mock(SocialRepository.PersonRow.class);
            when(row.getId()).thenReturn(id);
            when(row.getSortName()).thenReturn("лена");
            return row;
        }).toList();
        when(relationships.contacts(eq(5L), eq(true), eq("ЛЕН"), eq(""), eq(0L), any())).thenReturn(rows);
        when(relationships.contacts(eq(5L), eq(true), eq("ЛЕН"), eq("лена"), eq(39L), any())).thenReturn(List.of());

        var page = service.friends("viewer", 5, " ЛЕН ", null);
        assertEquals(30, page.entries().size());
        assertEquals("39:лена", page.nextCursor());
        var next = service.friends("viewer", 5, "ЛЕН", page.nextCursor());
        assertTrue(next.entries().isEmpty());
        assertNull(next.nextCursor());
    }

    @Test
    void doesNotReturnAddressForAClosedLocationOrAnOfflineFriend() {
        character(5L, 1L);
        var person = mock(SocialRepository.PersonRow.class);
        when(person.getId()).thenReturn(9L);
        when(person.getCharacterName()).thenReturn("Лена");
        when(relationships.contacts(eq(5L), eq(true), anyString(), anyString(), anyLong(), any()))
                .thenReturn(List.of(person));
        when(presence.onlineCharacters(eq(List.of(9L)), any(Instant.class))).thenReturn(Set.of(9L)).thenReturn(Set.of());
        when(positions.find(Set.of(9L))).thenReturn(Map.of(9L, new SocialPositions.Position(9L, 8L, null)));
        when(access.findAccessibleLocations(5L, List.of(8L))).thenReturn(List.of());

        var hidden = service.friends("viewer", 5, "", null).entries().getFirst();
        assertEquals(SocialService.Status.PRIVATE_LOCATION, hidden.status());
        assertNull(hidden.location());
        var offline = service.friends("viewer", 5, "", null).entries().getFirst();
        assertEquals(SocialService.Status.OFFLINE, offline.status());
        assertNull(offline.location());
    }

    @Test
    void filtersVisitorsBeforePagingAndKeepsLocationTotal() {
        var friend = mock(SocialRepository.PersonRow.class);
        when(friend.getId()).thenReturn(9L);
        when(friend.getRelated()).thenReturn(true);
        when(relationships.visitors(eq(8L), eq(5L), any(Instant.class), eq(true), eq("abc"),
                anyString(), anyLong(), any())).thenReturn(List.of(friend));
        when(presence.getOnlineCount(eq(8L), any(Instant.class))).thenReturn(4L);

        var result = service.visitors("viewer", 5, 8, "abc", null, true);
        assertEquals(4L, result.total());
        assertTrue(result.page().entries().getFirst().friend());
    }

    @Test
    void refusesVisitorLookupWithoutAnActiveVisit() {
        doThrow(new AccessDeniedException("Нужно войти в локацию")).when(visits).requireLocation(5L, 8L);
        assertThrows(AccessDeniedException.class, () -> service.visitors("viewer", 5, 8, "", null, false));
        verifyNoInteractions(relationships, presence);
    }

    private ChatUser character(Long id, Long city) {
        ChatUser character = new ChatUser();
        character.setId(id);
        character.setCityId(city);
        when(characters.findById(id)).thenReturn(Optional.of(character));
        when(characters.findByIdForUpdate(id)).thenReturn(Optional.of(character));
        return character;
    }
}
