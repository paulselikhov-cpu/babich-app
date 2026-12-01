package com.platform.chat.engines.domainEvent;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.platform.chat.engines.domainEvent.enums.ScopeType;
import com.platform.chat.engines.domainEvent.events.*;
import lombok.Getter;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Абстрактный базовый класс доменного события — «конверт» для событийной шины.
 * Живёт в ядре событий: реестр подтипов ({@code @JsonSubTypes}) перечисляет
 * факты самого ядра, поэтому ядро не зависит от фич-слайса подписчиков.
 * Не хранится в БД как бизнес-сущность — это транспортный объект.
 *
 * <p>Сериализация для персистентного event registry Modulith: событие пишется
 * в event_publication в той же транзакции, что и бизнес-изменение, и
 * десериализуется обратно при replay после рестарта. В проекте Modulith берёт
 * Jackson-сериализатор ({@code JacksonEventSerializer} над Spring
 * {@code ObjectMapper}), поэтому подтип восстанавливается по логическому имени из
 * {@code @JsonTypeInfo}/{@code @JsonSubTypes} (не по FQCN), а собственный
 * {@code @JsonCreator} у каждого факта обязателен — Jackson не наследует
 * creator базового класса. {@code Serializable} оставлен запасным путём
 * (JDK serialization).</p>
 *
 * <p>{@code eventId} и {@code occurredAt} помечены {@code @JsonIgnore} и не
 * сериализуются: это технические поля транспорта, при десериализации они
 * пересоздаются заново, бизнес-данным не являются.</p>
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "eventType")
@JsonSubTypes({
        @JsonSubTypes.Type(value = ElectionStartedEvent.class, name = "ElectionStartedEvent"),
        @JsonSubTypes.Type(value = ElectionClosedEvent.class, name = "ElectionClosedEvent"),
        @JsonSubTypes.Type(value = CoinsChangedEvent.class, name = "CoinsChangedEvent"),
        @JsonSubTypes.Type(value = XpChangedEvent.class, name = "XpChangedEvent"),
        @JsonSubTypes.Type(value = ApplicationResolvedEvent.class, name = "ApplicationResolvedEvent"),
        @JsonSubTypes.Type(value = PollClosedEvent.class, name = "PollClosedEvent"),
        @JsonSubTypes.Type(value = CharacterUpdatedEvent.class, name = "CharacterUpdatedEvent"),
        @JsonSubTypes.Type(value = ItemPurchasedEvent.class, name = "ItemPurchasedEvent")
})
public abstract class DomainEvent implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Уникальный идентификатор события (генерируется при создании). */
    private final UUID eventId;

    /** Момент времени, когда событие произошло (UTC, выставляется при создании). */
    private final Instant occurredAt;

    /** Тип доменного события — определяет, какое именно действие произошло. */
    @Getter
    private final EventType type;

    /**
     * Идентификатор актора — сущности (ChatUser), которая инициировала событие.
     * Может быть null для системных событий.
     */
    @Getter
    private final Long actorId;

    /**
     * Идентификатор цели — сущности, над которой выполнено действие.
     * Например, для уведомления о конце выборов — кандидат, получивший должность.
     */
    @Getter
    private final Long targetId;

    /** Тип скоупа — область действия события (район, локация, персонаж и т.п.). */
    @Getter
    private final ScopeType scopeType;

    /** Идентификатор скоупа — конкретного района/локации/персонажа, к которому относится событие. */
    @Getter
    private final Long scopeId;

    /** Произвольные дополнительные данные события в формате ключ-значение (опционально). */
    @Getter
    private final Map<String, Object> payload;

    @JsonCreator
    protected DomainEvent(@JsonProperty("type") EventType type,
                          @JsonProperty("actorId") Long actorId,
                          @JsonProperty("targetId") Long targetId,
                          @JsonProperty("scopeType") ScopeType scopeType,
                          @JsonProperty("scopeId") Long scopeId,
                          @JsonProperty("payload") Map<String, Object> payload) {
        this.eventId = UUID.randomUUID();
        this.occurredAt = Instant.now();
        this.type = type;
        this.actorId = actorId;
        this.targetId = targetId;
        this.scopeType = scopeType;
        this.scopeId = scopeId;
        this.payload = payload;
    }

    protected DomainEvent(EventType type, Long actorId, Long targetId,
                          ScopeType scopeType, Long scopeId) {
        this(type, actorId, targetId, scopeType, scopeId, null);
    }

    @JsonIgnore
    public UUID getEventId() { return eventId; }

    /**
     * Числовое поле payload в едином типе {@code Long}.
     *
     * <p>Нужно из-за replay: Modulith сериализует событие в JSON
     * ({@code JacksonEventSerializer}), а Jackson восстанавливает
     * {@code Map<String, Object>} без типовой информации — целые приходят
     * обратно как {@code Integer}. Прямой каст {@code (Long) payload.get(...)}
     * на переигранном событии падал бы с {@code ClassCastException}. Политика
     * «любое число в payload читаем как Long» живёт здесь, в конверте, а не
     * дублируется в каждом событии.</p>
     */
    protected Long longPayload(String key) {
        Object value = payload == null ? null : payload.get(key);
        return value instanceof Number number ? number.longValue() : null;
    }
}