package com.platform.chat.domain.location.port;

public interface LocationVisitPolicy {
    void requireLocation(Long characterId, Long locationId);
    long requireRoom(Long characterId, Long roomId);
    void requireRoom(Long characterId, Long roomId, Long expectedVersion);
    void leaveRoom(Long characterId, Long roomId, long expectedVersion);
    boolean canDeliverRoom(Long characterId, Long roomId, long visitVersion);
    boolean canDeliverLocation(Long characterId, Long locationId);
    VisitSnapshot currentVisit(Long characterId);
    void requirePurchasePosition(Long characterId, Long placeId);

    record LocationPrivatized(Long locationId) {}
    record RoomClosed(Long locationId, Long roomId) {}
    record AccessRevoked(Long locationId, Long characterId, boolean locationPrivatized) {
        public AccessRevoked(Long locationId, Long characterId) {
            this(locationId, characterId, false);
        }
    }
    record VisitChanged(Long characterId) {}
    record VisitSnapshot(Long locationId, Long roomId, long visitVersion) {}
}
