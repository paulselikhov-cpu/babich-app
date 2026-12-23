package com.platform.chat.domain.location.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.entity.LocationUser;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;

import com.platform.chat.domain.location.dto.LocationTeam;
import java.util.List;
import java.util.Optional;

import static com.platform.chat.domain.location.enums.LocationUserRole.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class LocationRolesTest {
    @Test
    void capsTheNumberOfEmployeesAtThePurchasedLevel() {
        var members = mock(LocationUserRepository.class);
        var roles = new LocationRoles(members, mock(LocationRepository.class), mock(ApplicationEventPublisher.class));
        var location = new Location();
        location.setId(3L);
        var worker = new ChatUser();
        worker.setId(2L);
        when(members.countByLocationIdAndRole(3L, EMPLOYEE)).thenReturn(1L);
        assertThatThrownBy(() -> roles.grant(location, worker, EMPLOYEE)).isInstanceOf(IllegalStateException.class);

        location.setLocationLevel(2);
        roles.grant(location, worker, EMPLOYEE);
        verify(members).save(argThat(row -> row.getCharacter() == worker && row.getRole() == EMPLOYEE));
    }

    @Test
    void teamEditsProtectOwnershipAndRestrictDelegation() {
        var members = mock(LocationUserRepository.class);
        var events = mock(ApplicationEventPublisher.class);
        var roles = new LocationRoles(members, mock(LocationRepository.class), events);
        var location = new Location();
        location.setId(3L);
        location.setType(LocationType.BUSINESS);
        var target = new ChatUser();
        target.setId(2L);
        var actor = new LocationUser();
        actor.setRole(DIRECTOR);
        when(members.findByLocationIdAndCharacterId(3L, 1L)).thenReturn(Optional.of(actor));
        var promote = new LocationTeam(List.of(new LocationTeam.Change(null, "Alex", null, LocationTeam.Assignment.DIRECTOR)));
        assertThatThrownBy(() -> roles.updateTeam(location, 1L, promote, name -> target))
                .isInstanceOf(AccessDeniedException.class);
        var add = new LocationTeam(List.of(new LocationTeam.Change(null, "Alex", null, LocationTeam.Assignment.EMPLOYEE)));
        roles.updateTeam(location, 1L, add, name -> target);
        var saved = org.mockito.ArgumentCaptor.forClass(LocationUser.class);
        verify(members).save(saved.capture());
        var row = saved.getValue();
        assertThat(row.getRole()).isEqualTo(EMPLOYEE);
        when(members.findByLocationIdAndCharacterId(3L, 2L)).thenReturn(Optional.of(row));
        assertThatThrownBy(() -> roles.updateTeam(location, 1L, add, name -> target))
                .isInstanceOf(IllegalArgumentException.class);
        var remove = new LocationTeam(List.of(new LocationTeam.Change(2L, "Alex", EMPLOYEE, LocationTeam.Assignment.REMOVE)));
        roles.updateTeam(location, 1L, remove, name -> target);
        verify(members).delete(row);
        verify(events).publishEvent(new com.platform.chat.domain.location.port.LocationVisitPolicy.AccessRevoked(3L, 2L));
        row.setRole(OWNER);
        var forbidden = new LocationTeam(List.of(new LocationTeam.Change(2L, "Alex", OWNER, LocationTeam.Assignment.REMOVE)));
        assertThatThrownBy(() -> roles.updateTeam(location, 1L, forbidden, name -> target))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void delegationPreservesOwnershipAndReturnsControlAfterDismissal() {
        var members = mock(LocationUserRepository.class);
        var roles = new LocationRoles(members, mock(LocationRepository.class), mock(ApplicationEventPublisher.class));
        var location = new Location();
        location.setId(3L);
        location.setType(LocationType.SYSTEM);
        var owner = new ChatUser();
        owner.setId(1L);
        location.setOwner(owner);
        var ownerRow = new LocationUser();
        ownerRow.setRole(OWNER);
        when(members.findByLocationIdAndCharacterId(3L, 1L)).thenReturn(Optional.of(ownerRow));
        var target = new ChatUser();
        target.setId(2L);
        assertThat(roles.isDirector(location, 1L)).isTrue();
        roles.delegateTo(location, 1L, target);
        var saved = org.mockito.ArgumentCaptor.forClass(LocationUser.class);
        verify(members).save(saved.capture());
        var delegate = saved.getValue();
        assertThat(delegate.getRole()).isEqualTo(DIRECTOR);
        assertThat(location.getOwner()).isSameAs(owner);
        when(members.findByLocationIdAndRole(3L, DIRECTOR)).thenReturn(Optional.of(delegate));
        when(members.findByLocationIdAndCharacterId(3L, 2L)).thenReturn(Optional.of(delegate));
        assertThat(roles.isDirector(location, 1L)).isFalse();
        assertThat(roles.isDirector(location, 2L)).isTrue();
        assertThatThrownBy(() -> roles.delegateTo(location, 2L, null)).isInstanceOf(AccessDeniedException.class);
        roles.delegateTo(location, 1L, null);
        verify(members).delete(delegate);
        when(members.findByLocationIdAndRole(3L, DIRECTOR)).thenReturn(Optional.empty());
        assertThat(roles.isDirector(location, 1L)).isTrue();
    }
}
