package com.platform.chat.engines.domainEvent.events;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.platform.chat.engines.domainEvent.DomainEvent;
import com.platform.chat.engines.domainEvent.EventType;
import com.platform.chat.engines.domainEvent.enums.ScopeType;

import java.util.Map;

public class ItemPurchasedEvent extends DomainEvent {
    public ItemPurchasedEvent(Long characterId, Long districtId, Long locationId, Long totalAmount, Long itemCount) {
        super(
                EventType.ITEM_PURCHASED,
                characterId,
                characterId,
                ScopeType.DISTRICT,
                districtId,
                Map.of("locationId", locationId, "totalAmount", totalAmount, "itemCount", itemCount)
        );
    }

    @JsonCreator
    protected ItemPurchasedEvent(@JsonProperty("type") EventType type,
                                 @JsonProperty("actorId") Long actorId,
                                 @JsonProperty("targetId") Long targetId,
                                 @JsonProperty("scopeType") ScopeType scopeType,
                                 @JsonProperty("scopeId") Long scopeId,
                                 @JsonProperty("payload") Map<String, Object> payload) {
        super(type, actorId, targetId, scopeType, scopeId, payload);
    }

    @JsonIgnore
    public Long getCharacterId() {
        return getActorId();
    }

    @JsonIgnore
    public Long getLocationId() {
        return longPayload("locationId");
    }

    @JsonIgnore
    public Long getTotalAmount() {
        return longPayload("totalAmount");
    }

    @JsonIgnore
    public Long getItemCount() {
        return longPayload("itemCount");
    }
}
