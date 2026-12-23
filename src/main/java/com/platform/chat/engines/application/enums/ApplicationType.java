package com.platform.chat.engines.application.enums;

import org.springframework.modulith.NamedInterface;

/**
 * Тип гражданской заявки. Каждый тип обрабатывается своим
 * {@code ApplicationHandler} (стратегия) — см. пакет
 * {@code com.platform.chat.features.application.handler}.
 * Список открыт для расширения по мере роста платформы
 * (вступление в группировку, покупка бизнеса, назначение на роль и т.д.).
 *
 * <p>Живёт в ядре процесса заявки ({@code core.modules.application}), а не в
 * модуле исполнителей: это доменный словарь процесса, на который ссылается
 * поле {@code Application.type}. Иначе ядро зависело бы от модуля исполнителей
 * (направленный цикл core ↔ feature).</p>
 */
@NamedInterface("ApplicationType")
public enum ApplicationType {
    BUY_BUSINESS
}
