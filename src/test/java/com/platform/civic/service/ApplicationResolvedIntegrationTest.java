package com.platform.civic.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.engines.application.service.ApplicationService;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.engines.application.enums.ApplicationType;
import com.platform.chat.engines.domainEvent.events.ApplicationResolvedEvent;
import com.platform.chat.engines.notification.entity.Notification;
import com.platform.chat.engines.notification.repository.NotificationRepository;
import com.platform.chat.engines.application.entity.Application;
import com.platform.chat.engines.application.enums.ApplicationStatus;
import com.platform.chat.engines.domainEvent.events.CharacterUpdatedEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ApplicationResolvedIntegrationTest {

    @Autowired
    private ApplicationService applicationService;

    @Autowired
    private ChatUserRepository chatUserRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private CharacterUpdatedEventCaptor characterUpdatedCaptor;

    /** Стартовый баланс тестового персонажа. */
    private static final long START_BALANCE = 1000L;

    /** Внутренний id персонажа (ChatUser.id). */
    private Long characterId;

    /** Внешний id владельца (User.id) — заявка подаётся по нему (поле Application.userId). */
    private Long externalUserId;

    /**
     * Ожидает появления уведомлений персонажа с таймаутом.
     *
     * <p>Событие (ApplicationResolvedEvent) доставляется подписчику
     * асинхронно через outbox (event_publication), поэтому сразу после вызова
     * ApplicationService уведомление может ещё не появиться. Хелпер поллит с
     * интервалом 50 мс до 5 с — этого достаточно, чтобы подписчик успел
     * записать Notification.</p>
     */
    private List<Notification> awaitNotifications() {
        long deadline = System.currentTimeMillis() + 5_000;
        List<Notification> notifications = List.of();
        while (System.currentTimeMillis() < deadline) {
            notifications = notificationRepository
                    .findByRecipientCharacterIdOrderByCreatedAtDesc(characterId);
            if (!notifications.isEmpty()) {
                return notifications;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Прервано ожидание уведомления", e);
            }
        }
        return notifications;
    }

    @BeforeEach
    void setUp() {
        characterUpdatedCaptor.clear();

        // id владельца персонажа (User.id) — произвольный, связь с users не
        // смоделирована FK, но уникальность (user_id, city_id) в БД есть:
        // генерим уникальные значения на каждый прогон, т.к. тест не
        // транзакционный и данные коммитятся в dev-БД.
        long unique = System.nanoTime();
        Long userId = 90_000L + unique % 1_000_000L;
        String uniqueName = "AppResolvedTest_" + unique;

        ChatUser user = new ChatUser();
        user.setUserId(userId);
        user.setCharacterName(uniqueName);
        user.setUsername(uniqueName);
        user.setCityId(1L);
        user.setWallet(Wallet.userWallet(START_BALANCE));
        user.setXpUser(50L);
        ChatUser saved = chatUserRepository.save(user);
        characterId = saved.getId();
        externalUserId = userId;
    }

    @Test
    @DisplayName("ApplicationResolvedEvent сериализуется в границы event_publication.serialized_event (varchar(255))")
    void serializedApplicationResolvedEventFitsVarchar255() throws JsonProcessingException {
        ObjectMapper mapper = new ObjectMapper();
        // Проверяем сериализацию события по заявке с единственным игровым типом.
        ApplicationResolvedEvent event = new ApplicationResolvedEvent(
                1L, 2L, 3L, ApplicationType.BUY_BUSINESS.name(), "APPROVED");
        int length = mapper.writeValueAsString(event).length();
        assertThat(length).isLessThanOrEqualTo(255);
    }

    @Test
    @DisplayName("Одобрение запускает срок разрешения и уведомляет заявителя")
    void approvingBusinessPermitNotifiesApplicant() {
        Application application = applicationService.createPendingApplication(
                externalUserId, characterId, 1L, ApplicationType.BUY_BUSINESS, "{}");

        Application approved = applicationService.approveApplication(application.getId());

        // 1. Решение применено ядром: статус + текст результата
        assertThat(approved.getStatus()).isEqualTo(ApplicationStatus.APPROVED);
        assertThat(approved.getResultMessage()).contains("Разрешение на покупку");
        assertThat(approved.getProcessedAt()).isNotNull();

        assertThat(approved.getDeadline()).isAfter(java.time.Instant.now());

        // 3. ApplicationResolvedEvent → NotificationEventListener → уведомление заявителю
        List<Notification> notifications = awaitNotifications();
        assertThat(notifications).isNotEmpty();
        assertThat(notifications.get(0).getNotificationType()).isEqualTo("APPLICATION_RESULT");

        assertThat(characterUpdatedCaptor.getEvents()).isEmpty();
    }

    @TestConfiguration
    static class TestConfig {
        @Bean
        CharacterUpdatedEventCaptor characterUpdatedEventCaptor() {
            return new CharacterUpdatedEventCaptor();
        }
    }
}