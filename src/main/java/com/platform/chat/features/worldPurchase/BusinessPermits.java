package com.platform.chat.features.worldPurchase;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.location.dto.BusinessPurchaseOffer;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.service.SystemLocationOwnershipService.MayorOwnershipChanged;
import com.platform.chat.engines.application.dto.ApplicationSummary;
import com.platform.chat.engines.application.entity.Application;
import com.platform.chat.engines.application.enums.ApplicationStatus;
import com.platform.chat.engines.application.enums.ApplicationType;
import com.platform.chat.engines.application.repository.ApplicationRepository;
import com.platform.chat.engines.application.service.ApplicationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
class BusinessPermits {
    private static final int STORE_LIMIT = 3;
    private static final List<ApplicationStatus> ACTIVE = List.of(ApplicationStatus.PENDING, ApplicationStatus.APPROVED);
    private final ApplicationRepository applications;
    private final ApplicationService workflow;
    private final ChatUserRepository characters;
    private final CityRepository cities;
    private final LocationRepository locations;
    private final ObjectMapper json;

    record Permit(long id, String offerId, ApplicationStatus status, Instant deadline, long price) {}

    List<Permit> active(ChatUser character, long placeId, Long unitId) {
        return active(character).stream().filter(row -> subject(placeId, unitId).equals(row.getSubjectKey()))
                .map(row -> {
                    var offer = offer(row);
                    return new Permit(row.getId(), offer.offerId(), row.getStatus(), row.getDeadline(), offer.price());
                }).toList();
    }

    ApplicationSummary submit(ChatUser character, BusinessPurchaseOffer offer) {
        lockCity(character.getCityId());
        checkLimit(character);
        String subject = subject(offer.placeId(), offer.unitId());
        var existing = active(character).stream().filter(row -> subject.equals(row.getSubjectKey())
                && offer(row).offerId().equals(offer.offerId())).findFirst();
        if (existing.isPresent() && offer(existing.get()).price() != offer.price()) {
            existing.get().setStatus(ApplicationStatus.INVALIDATED);
            existing = java.util.Optional.empty();
        }
        Application application = existing.orElseGet(() -> {
            Application row = workflow.createPendingApplication(character.getUserId(), character.getId(),
                    character.getCityId(), ApplicationType.BUY_BUSINESS, json.writeValueAsString(offer));
            row.setSubjectKey(subject);
            return row;
        });
        if (application.getStatus() == ApplicationStatus.PENDING && autoApproves(character)) {
            application = workflow.approveApplication(application.getId());
        }
        return ApplicationSummary.from(application);
    }

    long consume(ChatUser character, Long permitId, long placeId, Long unitId, String offerId) {
        lockCity(character.getCityId());
        checkLimit(character);
        Application row = permitId == null ? null : applications.lockById(permitId).orElse(null);
        if (row == null || !character.getId().equals(row.getCharacterId())
                || !character.getCityId().equals(row.getCityId())
                || !subject(placeId, unitId).equals(row.getSubjectKey())) throw unavailable();
        if (row.effectiveStatus(Instant.now()) == ApplicationStatus.PENDING && autoApproves(character)) {
            row = workflow.approveApplication(row.getId());
        }
        var offer = offer(row);
        if (row.effectiveStatus(Instant.now()) != ApplicationStatus.APPROVED || !offerId.equals(offer.offerId())) {
            throw unavailable();
        }
        row.setStatus(ApplicationStatus.USED);
        return offer.price();
    }

    void invalidateOccupied(Long cityId, long placeId, Long unitId) {
        applications.findByCityIdAndSubjectKeyAndStatusInOrderById(cityId, subject(placeId, unitId), ACTIVE)
                .forEach(row -> row.setStatus(ApplicationStatus.INVALIDATED));
    }

    @ApplicationModuleListener
    public void reconsiderPending(MayorOwnershipChanged event) {
        Long cityId = event.cityId();
        lockCity(cityId);
        var mayors = characters.findByCityIdAndCivicRole(cityId, CivicRole.MAYOR);
        long cursor = 0;
        List<Application> batch;
        do {
            batch = applications.findByCityIdAndStatusAndDeadlineAfterAndIdGreaterThanOrderById(
                    cityId, ApplicationStatus.PENDING, Instant.now(), cursor, PageRequest.of(0, 50));
            for (Application row : batch) {
                cursor = row.getId();
                boolean auto = mayors.isEmpty() || mayors.stream().anyMatch(mayor -> mayor.getUserId().equals(row.getUserId()));
                if (auto && row.effectiveStatus(Instant.now()) == ApplicationStatus.PENDING
                        && locations.countByCityIdAndOwnerUserIdAndType(cityId, row.getUserId(), LocationType.BUSINESS) < STORE_LIMIT) {
                    workflow.approveApplication(row.getId());
                }
            }
        } while (batch.size() == 50);
    }

    private List<Application> active(ChatUser character) {
        return applications.findByCharacterIdAndStatusInAndDeadlineAfterOrderByIdDesc(
                character.getId(), ACTIVE, Instant.now());
    }

    private boolean autoApproves(ChatUser character) {
        var mayors = characters.findByCityIdAndCivicRole(character.getCityId(), CivicRole.MAYOR);
        return mayors.isEmpty() || mayors.stream().anyMatch(mayor -> Objects.equals(mayor.getUserId(), character.getUserId()));
    }

    private void lockCity(Long cityId) {
        cities.findByIdForUpdate(cityId).orElseThrow();
    }

    private void checkLimit(ChatUser character) {
        if (locations.countByCityIdAndOwnerUserIdAndType(character.getCityId(), character.getUserId(),
                LocationType.BUSINESS) >= STORE_LIMIT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Достигнут лимит в три магазина");
        }
    }

    private BusinessPurchaseOffer offer(Application row) {
        return json.readValue(row.getPayload(), BusinessPurchaseOffer.class);
    }

    private static String subject(long placeId, Long unitId) {
        return placeId + ":" + unitId;
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Нужно действующее разрешение на покупку");
    }
}
