package com.platform.chat.features.tax;

import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.location.enums.LocationType;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.time.Instant;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
class TaxController {
    private final ChatUserService characters;
    private final TaxService taxes;
    private final LocationRepository locations;
    private final LocationRoles roles;
    private final LocationService locationService;
    private final LocationVisitPolicy visits;

    record Removal(boolean available) {}
    record Done(boolean complete) {}

    @GetMapping("/api/cities/{cityId}/taxes")
    TaxService.Page city(@PathVariable Long cityId, @RequestParam Long characterId,
                        @RequestParam(required = false) Long locationId, @RequestParam(required = false) Instant period,
                        @RequestParam(defaultValue = "false") boolean overdue, @RequestParam(defaultValue = "0") int page,
                        Principal principal) {
        own(principal, characterId);
        return taxes.cityPage(cityId, characterId, locationId, period, overdue, page);
    }

    @GetMapping("/api/cities/{cityId}/taxes/locations")
    TaxService.Targets targets(@PathVariable Long cityId, @RequestParam Long characterId,
                               @RequestParam(defaultValue = "") String search, @RequestParam(defaultValue = "0") int page,
                               Principal principal) {
        own(principal, characterId);
        return taxes.targets(cityId, characterId, search.strip(), page);
    }

    @PostMapping("/api/cities/{cityId}/taxes/locations/{locationId}/rate")
    TaxService.Target rate(@PathVariable Long cityId, @PathVariable Long locationId, @RequestParam Long characterId,
                           @RequestParam int rate, Principal principal) {
        own(principal, characterId);
        return taxes.setRate(cityId, characterId, locationId, rate);
    }

    @PostMapping("/api/cities/{cityId}/taxes/{chargeId}/waive")
    Done waive(@PathVariable Long cityId, @PathVariable Long chargeId, @RequestParam Long characterId, Principal principal) {
        own(principal, characterId);
        taxes.waive(cityId, characterId, chargeId);
        return new Done(true);
    }

    @PostMapping("/api/cities/{cityId}/taxes/sweep")
    TaxService.Transfer sweep(@PathVariable Long cityId, @RequestParam Long characterId, @RequestParam UUID requestId,
                              Principal principal) {
        own(principal, characterId);
        return taxes.sweep(cityId, characterId, requestId);
    }

    @GetMapping("/api/locations/{locationId}/taxes")
    TaxService.Page location(@PathVariable Long locationId, @RequestParam Long characterId,
                             @RequestParam(defaultValue = "0") int page, Principal principal) {
        own(principal, characterId);
        visits.requireLocation(characterId, locationId);
        return taxes.locationPage(locationId, characterId, page);
    }

    @PostMapping("/api/locations/{locationId}/taxes/{chargeId}/pay")
    TaxService.Transfer pay(@PathVariable Long locationId, @PathVariable Long chargeId,
                            @RequestParam Long characterId, Principal principal) {
        own(principal, characterId);
        visits.requireLocation(characterId, locationId);
        return taxes.pay(locationId, characterId, chargeId);
    }

    @GetMapping("/api/locations/{locationId}/taxes/removal")
    Removal removal(@PathVariable Long locationId, @RequestParam Long characterId, Principal principal) {
        own(principal, characterId);
        var actor = characters.getChatUserById(characterId);
        boolean available = roles.managesCity(actor) && locations.findById(locationId)
                .filter(location -> location.getType() == LocationType.BUSINESS
                        && actor.getCityId().equals(location.getCity().getId()))
                .filter(location -> taxes.hasRemovalDebt(locationId)).isPresent();
        return new Removal(available);
    }

    @PostMapping("/api/locations/{locationId}/taxes/removal")
    Done remove(@PathVariable Long locationId, @RequestParam Long characterId, Principal principal) {
        own(principal, characterId);
        locationService.deleteBusinessForDebt(locationId, characterId);
        return new Done(true);
    }

    private void own(Principal principal, Long characterId) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
    }
}
