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

import java.util.Optional;

import static com.platform.chat.domain.location.enums.LocationUserRole.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class LocationRolesTest {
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
