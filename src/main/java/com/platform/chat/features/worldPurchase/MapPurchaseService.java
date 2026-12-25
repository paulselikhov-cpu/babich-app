package com.platform.chat.features.worldPurchase;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.city.service.CityMapChanges;
import com.platform.chat.domain.location.entity.LocationTemplate;
import com.platform.chat.domain.location.dto.BusinessPurchaseOffer;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.port.LocationPaymentPort;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationTemplateRepository;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.wallet.repository.WalletRepository;
import com.platform.chat.domain.worldMap.*;
import com.platform.chat.engines.application.dto.ApplicationSummary;
import com.platform.chat.engines.economy.service.EconomyCommands;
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
    enum Kind { USER, BUSINESS, BUILDING }
    record Offer(String id, Kind kind, Long templateId, String title, long price, String version, Integer units, List<OfferRoom> rooms) {}
    record OfferRoom(Long id, String name) {}
    record Offers(long balance, long constructionCost, List<Offer> offers, List<BusinessPermits.Permit> permits) {}
    record Result(long placeId, Long buildingId, Long locationId, String code, long balance) {}
    record Slot(long id, int number, boolean listed, boolean occupied) {}
    record Management(long id, String address, int floors, List<Slot> slots) {}

    private static final String BUSINESS_TEMPLATE = "BUSINESS_KIOSK";
    private static final int UNIT_COUNT = 6;
    private static final int BUILDING_PRICE_FACTOR = 2;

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
    private final CityMapChanges mapChanges;
    private final ObjectMapper json;
    private final BusinessPermits permits;
    private final EconomyCommands commands;

    @Transactional(readOnly = true)
    public Offers offers(Long characterId, Long placeId, Long unitId) {
        ChatUser character = characters.findById(characterId).orElseThrow(MapPurchaseService::missing);
        Place place = places.findByIdAndCityId(placeId, character.getCityId()).orElseThrow(MapPurchaseService::missing);
        Unit unit = unitId == null ? null : units.findByIdAndPlaceId(unitId, placeId).orElseThrow(MapPurchaseService::missing);
        return new Offers(character.getWallet().getBalance(), unit == null ? place.getConstructionCost() : 0, availableOffers(place, unit, character),
                permits.active(character, placeId, unitId));
    }

    @Transactional
    public ApplicationSummary submitBusinessApplication(Long characterId, MapPurchaseController.BusinessApplication request) {
        return commands.execute(characterId, request.requestId(), "business:application:" + request.placeId() + ":"
                        + request.unitId() + ":" + request.offerId() + ":" + request.priceVersion(),
                ApplicationSummary.class, character -> {
            var place = places.lockInCity(request.placeId(), character.getCityId()).orElseThrow(MapPurchaseService::missing);
            var unit = request.unitId() == null ? null
                    : units.lockInPlace(request.unitId(), place.getId()).orElseThrow(MapPurchaseService::missing);
            var offer = availableOffers(place, unit, character).stream()
                    .filter(candidate -> candidate.kind() == Kind.BUSINESS && candidate.id().equals(request.offerId())
                            && candidate.version().equals(request.priceVersion()))
                    .findFirst().orElseThrow(() -> conflict("Предложение изменилось"));
            return permits.submit(character, new BusinessPurchaseOffer(place.getId(), request.unitId(), offer.id(),
                    layout.plot(place.getLayoutKey()).address(), offer.price()));
        });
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
        Place place = places.lockInCity(request.placeId(), character.getCityId()).orElseThrow(MapPurchaseService::missing);
        Unit unit = request.unitId() == null ? null
                : units.lockInPlace(request.unitId(), place.getId()).orElseThrow(MapPurchaseService::missing);
        visits.requirePurchasePosition(characterId, place.getId());
        var offer = availableOffers(place, unit, character).stream().filter(candidate -> candidate.id().equals(request.offerId())
                        && candidate.version().equals(request.priceVersion()))
                .findFirst().orElseThrow(() -> conflict("Предложение изменилось"));
        long price = offer.kind() == Kind.BUSINESS
                ? permits.consume(character, request.permitId(), place.getId(), request.unitId(), offer.id())
                : offer.price();
        if (price != offer.price()) throw conflict("Стоимость изменилась, обновите предложение");
        var wallet = wallets.findByIdForUpdate(character.getWallet().getId()).orElseThrow();
        if (wallet.getBalance() < price) throw conflict("Недостаточно монет");

        Long buildingId;
        Long locationId = null;
        String code = null;
        if (offer.kind() == Kind.BUILDING) {
            var slots = buildingService.createDirectory(place, characterId, 9, UNIT_COUNT, false);
            buildingId = slots.getFirst().getBuilding().getId();
            payment.chargeBuildingPurchase(characterId, price, buildingId);
        } else {
            validateDraft(request);
            boolean publicLocation = !Boolean.FALSE.equals(request.isPublic());
            var type = offer.kind() == Kind.BUSINESS ? LocationType.BUSINESS : LocationType.DEFAULT;
            var location = locationService.createPurchasedLocation(offer.templateId(), characterId, place.getId(), unit,
                    request.code(), request.name().strip(), request.description(), publicLocation, type, request.roomCodes(), price);
            buildingId = location.getUnit().getBuilding().getId();
            locationId = location.getId();
            code = location.getCode();
        }
        if (unit == null) place.configure(place.access(layout.plot(place.getLayoutKey())), place.getConstructionCost(), null);
        var saved = receipts.save(new PurchaseReceipt(characterId, request.requestId(), fingerprint, place.getId(),
                buildingId, locationId, code, wallet.getBalance()));
        mapChanges.changed(place.getCity().getId());
        permits.invalidateOccupied(place.getCity().getId(), place.getId(), request.unitId());
        return result(saved);
    }

    @Transactional(readOnly = true)
    public Management building(Long characterId, Long placeId) {
        var building = ownedBuilding(characterId, placeId);
        var occupied = locations.findByPlaceId(placeId).stream().map(location -> location.getUnit().getId()).toList();
        var slots = units.findByBuildingIdOrderByNumber(building.getId()).stream().map(unit ->
                new Slot(unit.getId(), unit.getNumber(), unit.isListed(), occupied.contains(unit.getId())))
                .toList();
        return new Management(building.getId(), layout.plot(building.getPlace().getLayoutKey()).address(), building.getFloors(), slots);
    }

    @Transactional
    public Management listUnit(Long characterId, Long placeId, Long unitId, boolean listed) {
        var building = ownedBuilding(characterId, placeId);
        var place = building.getPlace();
        places.lockInCity(placeId, place.getCity().getId()).orElseThrow(MapPurchaseService::missing);
        var unit = units.lockInPlace(unitId, placeId).orElseThrow(MapPurchaseService::missing);
        if (locations.existsByUnitId(unitId)) throw conflict("Помещение занято");
        if (unit.isListed() != listed) {
            unit.listForPurchase(listed);
            mapChanges.changed(place.getCity().getId());
        }
        return building(characterId, placeId);
    }

    private List<Offer> availableOffers(Place place, Unit unit, ChatUser character) {
        var plot = layout.plot(place.getLayoutKey());
        if (plot.reservedForSystem() || layout.minimumLevel(place) > locations.cityHallLevel(place.getCity().getId())) return List.of();
        if (unit == null) {
            if (place.restricted(plot, character.getId()) && character.getCivicRole() != com.platform.chat.domain.chatUser.enums.CivicRole.MAYOR) return List.of();
            if (plot.building() != null || buildings.findByPlaceId(place.getId()).isPresent()
                    || locations.existsByPlaceId(place.getId())) return List.of();
        } else if (unit.getBuilding().getMode() != Building.Mode.DIRECTORY
                || !unit.isListed() || locations.existsByUnitId(unit.getId())) return List.of();

        var offers = new ArrayList<Offer>();
        for (var template : templates.findAll()) {
            if (BUSINESS_TEMPLATE.equals(template.getCode())) {
                offers.add(locationOffer(template, Kind.BUSINESS));
            } else {
                offers.add(locationOffer(template, Kind.USER));
                if (unit == null && "PRIVATE_HOUSE".equals(template.getCode())) {
                    long price = Math.multiplyExact(template.getPriceCoin(), BUILDING_PRICE_FACTOR);
                    offers.add(new Offer("BUILDING", Kind.BUILDING, null, "Многоэтажный дом", price,
                            Long.toString(price), UNIT_COUNT, List.of()));
                }
            }
        }
        if (unit != null || place.getConstructionCost() == 0) return offers;
        return offers.stream().map(offer -> {
            long total = Math.addExact(offer.price(), place.getConstructionCost());
            return new Offer(offer.id(), offer.kind(), offer.templateId(), offer.title(), total,
                    Long.toString(total), offer.units(), offer.rooms());
        }).toList();
    }

    private Offer locationOffer(LocationTemplate template, Kind kind) {
        long price = template.getPriceCoin();
        return new Offer(kind.name() + "-" + template.getId(), kind, template.getId(), template.getName(), price,
                Long.toString(price), null, kind == Kind.BUSINESS ? template.getTemplateRooms().stream()
                        .map(room -> new OfferRoom(room.getId(), room.getName())).toList() : List.of());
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
