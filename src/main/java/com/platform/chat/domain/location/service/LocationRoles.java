package com.platform.chat.domain.location.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.entity.LocationUser;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.LocationUserRole;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.Optional;

import static com.platform.chat.domain.location.enums.LocationUserRole.*;

@Service
@RequiredArgsConstructor
public class LocationRoles {
    private final LocationUserRepository members;
    private final LocationRepository locations;
    private final ApplicationEventPublisher events;

    public LocationUserRole role(Location location, Long id) {
        return members.findByLocationIdAndCharacterId(location.getId(), id)
                .map(LocationUser::getRole).orElse(null);
    }

    public boolean managesCity(ChatUser actor) {
        return locations.findByCityIdAndCode(actor.getCityId(), SystemLocationCode.CITY_HALL)
                .filter(l -> l.getType() == LocationType.SYSTEM && l.isOpen())
                .filter(l -> isDirector(l, actor.getId())).isPresent();
    }

    // Владелец исполняет обязанности директора до назначения отдельного директора.
    public boolean isDirector(Location location, Long id) {
        if (location.getType() == LocationType.DEFAULT) return false;
        var role = role(location, id);
        return role == DIRECTOR || (role == OWNER && delegate(location).isEmpty());
    }

    public Optional<LocationUser> delegate(Location location) {
        return members.findByLocationIdAndRole(location.getId(), DIRECTOR);
    }

    void grant(Location location, ChatUser target, LocationUserRole role) {
        var member = members.findByLocationIdAndCharacterId(location.getId(), target.getId())
                .orElseGet(LocationUser::new);
        member.setLocation(location);
        member.setCharacter(target);
        member.setRole(role);
        members.save(member);
    }

    void revoke(Location location, LocationUser member) {
        members.delete(member);
        events.publishEvent(new LocationVisitPolicy.AccessRevoked(location.getId(), member.getCharacter().getId()));
    }

    public void assignOwner(Location location, ChatUser owner) {
        members.findByLocationIdAndRole(location.getId(), OWNER)
                .filter(m -> !m.getCharacter().getId().equals(owner.getId()))
                .ifPresent(m -> revoke(location, m));
        members.flush();
        location.setOwner(owner);
        grant(location, owner, OWNER);
    }

    public void delegateTo(Location location, Long actorId, ChatUser target) {
        if (location.getType() == LocationType.DEFAULT || role(location, actorId) != OWNER) {
            throw new AccessDeniedException("Назначить директора может только владелец");
        }
        var current = delegate(location);
        if (current.isPresent() && target != null && current.get().getCharacter().getId().equals(target.getId())) return;
        current.ifPresent(m -> revoke(location, m));
        if (target != null && !actorId.equals(target.getId())) {
            members.flush();
            grant(location, target, DIRECTOR);
        }
    }
}
