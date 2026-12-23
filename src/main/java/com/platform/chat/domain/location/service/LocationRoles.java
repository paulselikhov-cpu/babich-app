package com.platform.chat.domain.location.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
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
import org.springframework.transaction.annotation.Transactional;

import com.platform.chat.domain.location.dto.LocationTeam;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Optional;
import java.util.function.Function;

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

    @Transactional(readOnly = true)
    public boolean managesCity(ChatUser actor) {
        if (actor.getCivicRole() != CivicRole.MAYOR) return false;
        return locations.findByCityIdAndCode(actor.getCityId(), SystemLocationCode.CITY_HALL)
                .filter(l -> l.getType() == LocationType.SYSTEM && l.isOpen())
                .filter(l -> isDirector(l, actor.getId())).isPresent();
    }

    // Владелец исполняет обязанности директора до назначения отдельного директора.
    public boolean isDirector(Location location, Long id) {
        if (location.getType() == LocationType.DEFAULT) return false;
        if (isCityHall(location)) {
            ChatUser owner = location.getOwner();
            return owner != null && owner.getId().equals(id) && owner.getCivicRole() == CivicRole.MAYOR;
        }
        var role = role(location, id);
        return role == DIRECTOR || (role == OWNER && delegate(location).isEmpty());
    }

    public Optional<LocationUser> delegate(Location location) {
        return members.findByLocationIdAndRole(location.getId(), DIRECTOR);
    }

    private boolean isCityHall(Location location) {
        return location.getType() == LocationType.SYSTEM && SystemLocationCode.CITY_HALL.equals(location.getCode());
    }

    void grant(Location location, ChatUser target, LocationUserRole role) {
        var member = members.findByLocationIdAndCharacterId(location.getId(), target.getId())
                .orElseGet(LocationUser::new);
        if (role == EMPLOYEE && member.getRole() != EMPLOYEE
                && members.countByLocationIdAndRole(location.getId(), EMPLOYEE) >= location.getLocationLevel()) {
            throw new IllegalStateException("Для дополнительного сотрудника повысьте уровень локации");
        }
        member.setLocation(location);
        member.setCharacter(target);
        if (member.getRole() != role) {
            member.setWorkstation(null);
            member.setSalaryPercent(5);
        }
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

    void updateTeam(Location location, Long actorId, LocationTeam team, Function<String, ChatUser> resolve) {
        boolean owner = role(location, actorId) == OWNER;
        boolean acting = isDirector(location, actorId);
        if (!owner && !acting) throw new AccessDeniedException("Только для руководства локации");

        var seen = new HashSet<Long>();
        ChatUser promoted = null;
        // Resolve names in a consistent lock order. Apply promotions after freeing the unique director slot.
        for (var change : team.changes().stream().sorted(Comparator.comparing(c -> c.name().strip())).toList()) {
            var target = resolve.apply(change.name());
            if (!seen.add(target.getId())) throw new IllegalArgumentException("Персонаж указан дважды");
            var row = members.findByLocationIdAndCharacterId(location.getId(), target.getId());
            var before = row.map(LocationUser::getRole).orElse(null);
            if (before != change.expected() || (before == null ? change.id() != null : !target.getId().equals(change.id()))) {
                throw new IllegalArgumentException("Состав изменился. Откройте таблицу заново");
            }
            if (before == OWNER || before == ROOMMATE || actorId.equals(target.getId())) {
                throw new AccessDeniedException("Эту должность нельзя изменить");
            }
            if (before == DIRECTOR || change.assignment() == LocationTeam.Assignment.DIRECTOR) {
                if (isCityHall(location)) throw new AccessDeniedException("Мэр руководит мэрией по должности");
                if (!owner) throw new AccessDeniedException("Только владелец назначает директора");
            } else if (!acting) {
                throw new AccessDeniedException("Только действующий директор меняет состав сотрудников");
            }
            switch (change.assignment()) {
                case DIRECTOR -> {
                    if (promoted != null) throw new IllegalArgumentException("Выберите одного директора");
                    promoted = target;
                }
                case EMPLOYEE -> grant(location, target, EMPLOYEE);
                case REMOVE -> revoke(location, row.orElseThrow(() -> new IllegalArgumentException("Участник не найден")));
            }
        }
        if (promoted != null) {
            members.flush();
            if (delegate(location).isPresent()) {
                throw new IllegalArgumentException("Сначала измените должность текущего директора или удалите его");
            }
            grant(location, promoted, DIRECTOR);
        }
    }

    public void delegateTo(Location location, Long actorId, ChatUser target) {
        if (isCityHall(location) || location.getType() == LocationType.DEFAULT || role(location, actorId) != OWNER) {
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
