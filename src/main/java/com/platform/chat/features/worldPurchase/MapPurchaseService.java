package com.platform.chat.features.worldPurchase;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.district.service.DistrictMapChanges;
import com.platform.chat.domain.location.entity.LocationTemplate;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.port.LocationPaymentPort;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationTemplateRepository;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.wallet.repository.WalletRepository;
import com.platform.chat.domain.worldMap.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
class MapPurchaseService {
    enum Kind { PRIVATE, PUBLIC, BUSINESS, BUILDING }
    record Offer(String id, Kind kind, Long templateId, String title, long price, String version, Integer entrances, Integer units) {}
    record Offers(long balance, List<Offer> offers) {}
    record Result(long placeId, Long buildingId, Long locationId, String code, long balance) {}
    record Slot(long id, int entrance, int number, boolean listed, boolean occupied) {}
    record Management(long id, String address, int floors, List<Slot> slots) {}

    private static final String BUSINESS_TEMPLATE = "BUSINESS_KIOSK";
    private static final int ENTRANCE_COUNT = 2;
    private static final int SLOTS_PER_ENTRANCE = 3;

    private final ChatUserRepository characters;
    private final PlaceRepository places;
    private final UnitRepository units;
    private final BuildingRepository buildings;
    private final BuildingService buildingService;
    private final LocationRepository locations;
    private final LocationTemplateRepository templates;
    private final LocationService locationService;
    private final WalletRepository wallets;
    private final LocationVisitPolicy visits;
    private final LocationPaymentPort payment;
    private final PurchaseReceiptRepository receipts;
    private final MapLayoutCatalog layout;
    private final DistrictMapChanges mapChanges;
    private final ObjectMapper json;

    @Transactional(readOnly = true)
    public Offers offers(Long characterId, Long placeId, Long unitId) {
        ChatUser character = characters.findById(characterId).orElseThrow(MapPurchaseService::missing);
        Place place = places.findByIdAndDistrictId(placeId, character.getDistrictId()).orElseThrow(MapPurchaseService::missing);
        Unit unit = unitId == null ? null : units.findByIdAndPlaceId(unitId, placeId).orElseThrow(MapPurchaseService::missing);
        return new Offers(character.getWallet().getBalance(), availableOffers(place, unit));
    }

    @Transactional
    public Result purchase(Long characterId, MapPurchaseController.Purchase request) {
        ChatUser character = characters.findByIdForUpdate(characterId).orElseThrow(MapPurchaseService::missing);
        String fingerprint = fingerprint(request);
        var previous = receipts.findByCharacterIdAndRequestId(characterId, request.requestId());
        if (previous.isPresent()) {
            var receipt = previous.get();
            if (!receipt.getFingerprint().equals(fingerprint)) throw conflict("Запрос уже использован");
            return result(receipt);
        }
        Place place = places.lockInDistrict(request.placeId(), character.getDistrictId()).orElseThrow(MapPurchaseService::missing);
        Unit unit = request.unitId() == null ? null
                : units.lockInPlace(request.unitId(), place.getId()).orElseThrow(MapPurchaseService::missing);
        visits.requirePurchasePosition(characterId, place.getId(), unit == null ? null : unit.getEntrance().getId());
        var offer = availableOffers(place, unit).stream().filter(candidate -> candidate.id().equals(request.offerId())
                        && candidate.version().equals(request.priceVersion()))
                .findFirst().orElseThrow(() -> conflict("Предложение изменилось"));
        var wallet = wallets.findByIdForUpdate(character.getWallet().getId()).orElseThrow();
        if (wallet.getBalance() < offer.price()) throw conflict("Недостаточно монет");

        Long buildingId;
        Long locationId = null;
        String code = null;
        if (offer.kind() == Kind.BUILDING) {
            var slots = buildingService.createDirectory(place, characterId, 9, ENTRANCE_COUNT, SLOTS_PER_ENTRANCE, false);
            buildingId = slots.getFirst().getEntrance().getBuilding().getId();
            payment.chargeBuildingPurchase(characterId, offer.price(), buildingId);
        } else {
            validateDraft(request);
            boolean publicLocation = offer.kind() == Kind.PUBLIC
                    || (offer.kind() == Kind.BUSINESS && Boolean.TRUE.equals(request.isPublic()));
            var type = offer.kind() == Kind.BUSINESS ? LocationType.BUSINESS : LocationType.DEFAULT;
            var location = locationService.createPurchasedLocation(offer.templateId(), characterId, place.getId(), unit,
                    request.code(), request.name().strip(), request.description(), publicLocation, type);
            buildingId = location.getUnit().getEntrance().getBuilding().getId();
            locationId = location.getId();
            code = location.getCode();
        }
        var saved = receipts.save(new PurchaseReceipt(characterId, request.requestId(), fingerprint, place.getId(),
                buildingId, locationId, code, wallet.getBalance()));
        mapChanges.changed(place.getDistrict().getId());
        return result(saved);
    }

    @Transactional(readOnly = true)
    public Management building(Long characterId, Long placeId) {
        var building = ownedBuilding(characterId, placeId);
        var occupied = locations.findByPlaceId(placeId).stream().map(location -> location.getUnit().getId()).toList();
        var slots = units.findByEntranceBuildingIdOrderByNumber(building.getId()).stream().map(unit ->
                new Slot(unit.getId(), unit.getEntrance().getNumber(), unit.getNumber(), unit.isListed(), occupied.contains(unit.getId())))
                .toList();
        return new Management(building.getId(), layout.plot(building.getPlace().getLayoutKey()).address(), building.getFloors(), slots);
    }

    @Transactional
    public Management listUnit(Long characterId, Long placeId, Long unitId, boolean listed) {
        var building = ownedBuilding(characterId, placeId);
        var place = building.getPlace();
        places.lockInDistrict(placeId, place.getDistrict().getId()).orElseThrow(MapPurchaseService::missing);
        var unit = units.lockInPlace(unitId, placeId).orElseThrow(MapPurchaseService::missing);
        if (locations.existsByUnitId(unitId)) throw conflict("Помещение занято");
        if (unit.isListed() != listed) {
            unit.listForPurchase(listed);
            mapChanges.changed(place.getDistrict().getId());
        }
        return building(characterId, placeId);
    }

    private List<Offer> availableOffers(Place place, Unit unit) {
        var plot = layout.plot(place.getLayoutKey());
        if (plot.systemCode() != null || layout.minimumLevel(plot) > place.getDistrict().getDistrictLevel()) return List.of();
        if (unit == null) {
            if (plot.building() != null || buildings.findByPlaceId(place.getId()).isPresent()
                    || locations.existsByPlaceId(place.getId())) return List.of();
        } else if (unit.getEntrance().getBuilding().getMode() != Building.Mode.DIRECTORY
                || !unit.isListed() || locations.existsByUnitId(unit.getId())) return List.of();

        var offers = new ArrayList<Offer>();
        for (var template : templates.findAll()) {
            if (BUSINESS_TEMPLATE.equals(template.getCode())) {
                offers.add(locationOffer(template, Kind.BUSINESS));
            } else {
                offers.add(locationOffer(template, Kind.PRIVATE));
                offers.add(locationOffer(template, Kind.PUBLIC));
                if (unit == null && "PRIVATE_HOUSE".equals(template.getCode())) {
                    long price = Math.multiplyExact(template.getPriceCoin(), ENTRANCE_COUNT);
                    offers.add(new Offer("BUILDING", Kind.BUILDING, null, "Многоэтажный дом", price,
                            Long.toString(price), ENTRANCE_COUNT, ENTRANCE_COUNT * SLOTS_PER_ENTRANCE));
                }
            }
        }
        return offers;
    }

    private Offer locationOffer(LocationTemplate template, Kind kind) {
        long price = template.getPriceCoin();
        return new Offer(kind.name() + "-" + template.getId(), kind, template.getId(), template.getName(), price,
                Long.toString(price), null, null);
    }

    private Building ownedBuilding(Long characterId, Long placeId) {
        return buildings.findByPlaceId(placeId)
                .filter(building -> building.getMode() == Building.Mode.DIRECTORY && Objects.equals(characterId, building.getOwnerId()))
                .orElseThrow(MapPurchaseService::missing);
    }

    private void validateDraft(MapPurchaseController.Purchase request) {
        if (request.code() == null || !request.code().matches("[A-Za-z0-9_]{3,50}")
                || request.name() == null || request.name().strip().length() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Введите название и код локации");
        }
    }

    private String fingerprint(MapPurchaseController.Purchase request) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(request)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private Result result(PurchaseReceipt receipt) {
        return new Result(receipt.getPlaceId(), receipt.getBuildingId(), receipt.getLocationId(), receipt.getCode(), receipt.getBalance());
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Место не найдено");
    }
}
