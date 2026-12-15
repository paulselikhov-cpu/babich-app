package com.platform.chat.features.social;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.engines.chatRoom.service.OnlineSessionService;
import com.platform.chat.features.worldTravel.SocialPositions;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;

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
        verify(events).publishEvent(new SocialSignals.RelationshipChanged(first, second));
        verify(relationships, never()).save(any());
    }

    @Test
    void deniesAnotherCityAndDoesNotAllowTheRecipientToCancel() {
        var first = character(5L, 1L);
        var second = character(9L, 2L);
        assertThrows(AccessDeniedException.class, () -> service.change("first", 5, 9, SocialService.Action.REQUEST));
        verifyNoInteractions(relationships);

        second.setDistrictId(1L);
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
        when(positions.find(Set.of(9L))).thenReturn(Map.of(9L, new SocialPositions.Position(9L, 8L, null, null)));
        when(access.findAccessibleLocations(5L, List.of(8L))).thenReturn(List.of());

        var hidden = service.friends("viewer", 5, "", null).entries().getFirst();
        assertEquals(SocialService.Status.PRIVATE_LOCATION, hidden.status());
        assertNull(hidden.location());
        var offline = service.friends("viewer", 5, "", null).entries().getFirst();
        assertEquals(SocialService.Status.OFFLINE, offline.status());
        assertNull(offline.location());
    }

    @Test
    void refusesVisitorLookupWithoutAnActiveVisit() {
        doThrow(new AccessDeniedException("Нужно войти в локацию")).when(visits).requireLocation(5L, 8L);
        assertThrows(AccessDeniedException.class, () -> service.visitors("viewer", 5, 8, "", null));
        verifyNoInteractions(relationships, presence);
    }

    private ChatUser character(Long id, Long district) {
        ChatUser character = new ChatUser();
        character.setId(id);
        character.setDistrictId(district);
        when(characters.findById(id)).thenReturn(Optional.of(character));
        when(characters.findByIdForUpdate(id)).thenReturn(Optional.of(character));
        return character;
    }
}
