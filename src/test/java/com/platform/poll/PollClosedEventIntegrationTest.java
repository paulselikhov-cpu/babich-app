package com.platform.poll;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.engines.domainEvent.EventType;
import com.platform.chat.engines.domainEvent.events.PollClosedEvent;
import com.platform.chat.engines.poll.entity.Poll;
import com.platform.chat.engines.poll.enums.PollType;
import com.platform.chat.features.mayorElection.service.ElectionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * DoD test for Stage 6 (PollResultDispatcher).
 *
 * Full path: ElectionService.closeElection -> PollResultDispatcher
 * (implementation selected by PollType) -> ElectionResultHandlerAdapter ->
 * PollClosedEvent published.
 *
 * Dispatcher and handlers are synchronous part of closeElection, so the event
 * is captured with plain @EventListener (no polling): facade does not publish
 * PollClosedEvent by itself, publication is only possible from a handler
 * selected by the dispatcher via poll.getPollType(). The test fails if the
 * dispatcher picked the wrong implementation or the handler did not publish.
 */
@SpringBootTest
class PollClosedEventIntegrationTest {

    @Autowired
    private ElectionService electionService;
    @Autowired
    private ChatUserRepository chatUserRepository;
    @Autowired
    private PollClosedEventCaptor eventCaptor;
    private Long initiatorId;

    @BeforeEach
    void setUp() {
        eventCaptor.clear();
        List<ChatUser> mayors = chatUserRepository.findByDistrictIdAndCivicRole(1L, CivicRole.MAYOR);
        mayors.forEach(mayor -> mayor.setCivicRole(CivicRole.CITIZEN));
        chatUserRepository.saveAll(mayors);
        ChatUser user = new ChatUser();
        long unique = System.nanoTime();
        user.setUserId(90_000L + unique % 1_000_000L);
        user.setCharacterName("PollClosedTest_" + unique);
        user.setUsername("PollClosedTest_" + unique);
        user.setDistrictId(1L);
        user.setWallet(Wallet.userWallet(1000L));
        user.setXpUser(50L);
        initiatorId = chatUserRepository.save(user).getId();
    }

    @Test
    @DisplayName("Scenario: closeElection публикует PollClosedEvent через диспетчер (по PollType)")
    void closeElection_publishesPollClosedEvent_viaDispatcher() {
        // 1. Initiate mayor election - PollType ELECTION
        Poll poll = electionService.initiateElection(1L, initiatorId);
        Long pollId = poll.getId();

        // 2. Close election - dispatcher picks ElectionResultHandlerAdapter
        electionService.closeElection(pollId);

        // 3. Event published by the handler (facade does not publish PollClosedEvent)
        List<PollClosedEvent> events = eventCaptor.getEvents();
        assertThat(events).hasSize(1);
        PollClosedEvent event = events.get(0);

        // 4. Correct payload: event type and pollId
        assertThat(event.getType()).isEqualTo(EventType.POLL_CLOSED);
        assertThat(event.getPollId()).isEqualTo(pollId);

        // 5. pollType matches the poll created by initiateElection:
        // dispatcher passes the exact type through; handler for ELECTION exists
        assertThat(event.getPollType()).isEqualTo(PollType.ELECTION.name());

        // 6. Poll is closed - result processing ran
        assertThat(electionService.getStatus(pollId).getStatus().name()).isEqualTo("CLOSED");
        assertThat(chatUserRepository.findById(initiatorId).orElseThrow().getCivicRole())
                .isEqualTo(CivicRole.MAYOR);
    }

    @TestConfiguration
    static class TestConfig {
        @Bean
        PollClosedEventCaptor pollClosedEventCaptor() {
            return new PollClosedEventCaptor();
        }
    }
}