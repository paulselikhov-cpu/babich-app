package com.platform.chat.engines.application.service;

import com.platform.chat.engines.application.entity.Application;
import com.platform.chat.engines.application.enums.ApplicationMessageKey;
import com.platform.chat.engines.application.enums.ApplicationType;
import com.platform.chat.engines.application.exception.ApplicationHandlerMissingException;
import com.platform.chat.engines.application.exception.DuplicateApplicationHandlerException;
import com.platform.chat.engines.application.model.ApplicationDecision;
import com.platform.chat.engines.application.model.ApplicationHandler;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Реестр стратегий обработки заявок (замена ленивой карты внутри
 * ApplicationService): карта строится один раз на старте, дубликат типа —
 * ошибка конфигурации, отсутствие стратегии — ApplicationHandlerMissingException.
 */
class ApplicationHandlerRegistryTest {

    private static ApplicationHandler handler(ApplicationType type) {
        return new ApplicationHandler() {
            @Override
            public ApplicationType getType() {
                return type;
            }

            @Override
            public ApplicationDecision resolve(Application application) {
                return ApplicationDecision.approved(ApplicationMessageKey.BUSINESS_PERMITTED);
            }
        };
    }

    @Test
    void buildsMapFromInjectedHandlers() {
        ApplicationHandlerRegistry registry = new ApplicationHandlerRegistry(
                List.of(handler(ApplicationType.BUY_BUSINESS)));

        registry.buildHandlerMap();

        assertThat(registry.supports(ApplicationType.BUY_BUSINESS)).isTrue();
        assertThat(registry.get(ApplicationType.BUY_BUSINESS).getType())
                .isEqualTo(ApplicationType.BUY_BUSINESS);
    }

    @Test
    void duplicateHandlerForSameTypeFailsFastOnStartup() {
        ApplicationHandlerRegistry registry = new ApplicationHandlerRegistry(
                List.of(handler(ApplicationType.BUY_BUSINESS),
                        handler(ApplicationType.BUY_BUSINESS)));

        assertThatThrownBy(registry::buildHandlerMap)
                .isInstanceOf(DuplicateApplicationHandlerException.class)
                .hasMessageContaining("BUY_BUSINESS");
    }

    @Test
    void missingHandlerForTypeIsReportedExplicitly() {
        ApplicationHandlerRegistry registry = new ApplicationHandlerRegistry(
                List.of());
        registry.buildHandlerMap();

        assertThatThrownBy(() -> registry.get(ApplicationType.BUY_BUSINESS))
                .isInstanceOf(ApplicationHandlerMissingException.class)
                .hasMessageContaining("BUY_BUSINESS");
    }
}
