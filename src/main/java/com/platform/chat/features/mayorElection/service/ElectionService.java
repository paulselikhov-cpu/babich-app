package com.platform.chat.features.mayorElection.service;

import com.platform.chat.engines.poll.entity.Poll;
import com.platform.chat.engines.poll.service.PollService;
import com.platform.chat.engines.poll.dto.CityElectionView;
import com.platform.chat.engines.poll.entity.PollCandidate;
import com.platform.chat.engines.poll.entity.PollVote;
import com.platform.chat.engines.poll.enums.PollStatus;
import com.platform.chat.engines.poll.enums.PollType;
import com.platform.chat.engines.poll.enums.ScopeType;
import com.platform.chat.engines.poll.service.PollResultDispatcher;
import com.platform.chat.engines.domainEvent.service.DomainEventPublisher;

import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.service.SystemLocationOwnershipService;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.city.service.MayorActivity;
import com.platform.chat.engines.scheduledCheck.CityCheckType;
import com.platform.chat.engines.scheduledCheck.service.ScheduledCheckService;
import com.platform.chat.domain.city.service.CitySettingsService;

import com.platform.chat.engines.domainEvent.events.ElectionClosedEvent;
import com.platform.chat.engines.domainEvent.events.ElectionStartedEvent;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * ElectionService — оркестратор выборов мэра.
 * Собирает шаги сценария «Выборы мэра» в один вызов, понятный клиенту.
 * Не содержит бизнес-логики — делегирует в PollService.
 * После закрытия голосования результат обрабатывает PollResultDispatcher
 * (выбирает реализацию по PollType) и публикует ElectionClosedEvent —
 * уведомления жителям города и WS-пуш делает независимый подписчик,
 * а не этот фасад напрямую.
 */
@Service
@RequiredArgsConstructor
public class ElectionService {

    private static final Logger log = LoggerFactory.getLogger(ElectionService.class);

    private final PollService pollService;
    private final PollResultDispatcher pollResultDispatcher;
    private final DomainEventPublisher eventPublisher;
    private final ChatUserService chatUserService;
    private final CitySettingsService citySettingsService;
    private final ChatUserRepository chatUserRepository;
    private final CityRepository cityRepository;
    private final SystemLocationOwnershipService systemLocationOwnershipService;
    private final MayorActivity mayorActivity;
    private final ScheduledCheckService scheduledChecks;
    private final LocationRepository locations;

    /**
     * Шаг 1: Инициировать выборы.
     * Персонаж initiatorCharacterId начинает выборы мэра в городе.
     * Он автоматически становится первым кандидатом (слот 1).
     * Остальные 4 слота пустые — ждут кандидатов.
     *
     * <p>Публикует ElectionStartedEvent — жителей города уведомляет
     * NotificationEventListener через Notification + WS-пуш.</p>
     */
    @Transactional
    public Poll initiateElection(Long cityId, Long initiatorCharacterId) {
        log.info("===== Election initiated: cityId={}, initiator={} =====", cityId, initiatorCharacterId);
        Poll poll = pollService.createMayorElection(cityId, initiatorCharacterId);
        eventPublisher.publish(new ElectionStartedEvent(cityId, poll.getId(), initiatorCharacterId));
        return poll;
    }

    /**
     * Снять бездействующего мэра и открыть новые выборы без кандидата-инициатора.
     * Слот первого кандидата остаётся свободным для жителей города.
     */
    @Transactional
    public void startInactivityElection(Long cityId, Instant expectedExpiry) {
        List<ChatUser> mayors = chatUserRepository.lockCityMayors(cityId);
        City city = cityRepository.findByIdForUpdate(cityId)
                .orElseThrow(() -> new IllegalArgumentException("Город не найден: " + cityId));
        Instant actualExpiry = city.getMayorActivityCheckAt();
        if (actualExpiry == null || !actualExpiry.equals(expectedExpiry) || expectedExpiry.isAfter(Instant.now())) {
            return;
        }

        if (mayors.isEmpty()) {
            return;
        }
        locations.findByCityIdAndCode(cityId, SystemLocationCode.CITY_HALL)
                .flatMap(hall -> locations.lockById(hall.getId())).orElseThrow();
        if (mayorActivity.snapshot(city, expectedExpiry).met()) {
            Instant nextCheck = expectedExpiry.plus(1, ChronoUnit.DAYS);
            city.setMayorActivityCheckAt(nextCheck);
            scheduledChecks.schedule(CityCheckType.MAYOR_ACTIVITY_EXPIRED, City.class.getSimpleName(), cityId, nextCheck);
            return;
        }

        mayors.forEach(mayor -> {
            systemLocationOwnershipService.clearMayorOwnership(cityId, mayor.getId());
            mayor.setCivicRole(CivicRole.CITIZEN);
        });
        chatUserRepository.saveAll(mayors);
        city.setMayorActivityUpdatedAt(null);
        city.setMayorActivityCheckAt(null);
        cityRepository.save(city);

        Poll poll = pollService.createMayorElection(cityId, null);
        eventPublisher.publish(new ElectionStartedEvent(cityId, poll.getId(), null));
    }

    /**
     * Шаг 2: Кандидат занимает свободный слот.
     */
    public PollCandidate joinAsCandidate(Long pollId, Long characterId) {
        log.info("Character joins election: pollId={}, characterId={}", pollId, characterId);
        requireCityElection(pollId);
        return pollService.occupySlot(pollId, characterId);
    }

    /**
     * Шаг 3: Персонаж голосует за кандидата.
     */
    public PollVote castVote(Long pollId, Long characterId, Long candidateId) {
        log.info("Character votes: pollId={}, characterId={}, candidateId={}", pollId, characterId, candidateId);
        requireCityElection(pollId);
        return pollService.castVote(pollId, characterId, candidateId);
    }

    private void requireCityElection(Long pollId) {
        Poll poll = getStatus(pollId);
        if (poll.getPollType() != PollType.ELECTION
                || poll.getScopeType() != ScopeType.CITY) {
            throw new IllegalArgumentException("Голосование не является выборами города");
        }
    }

    /**
     * Шаг 4: Закрыть выборы и обработать результат.
     * Может быть вызвано вручную (администратором) или по таймеру (когда истёк endsAt).
     *
     * @return Poll со статусом CLOSED
     */
    @Transactional
    public Poll closeElection(Long pollId) {
        log.info("===== Closing election: pollId={} =====", pollId);

        // Закрыть голосование
        Poll closed = pollService.closePoll(pollId);

        // Подсчитать голоса
        Map<Long, Integer> votes = pollService.countVotes(pollId);
        log.info("Vote results for poll {}: {}", pollId, votes);

        // Обработать результат через диспетчер: назначает должности,
        // каскад голосований и публикует PollClosedEvent.
        pollResultDispatcher.dispatch(closed);

        // Опубликовать доменное событие — подписчики (уведомления/WS) реагируют сами
        publishElectionClosed(closed);

        log.info("===== Election closed and mayor appointed: pollId={} =====", pollId);
        return closed;
    }

    /**
     * Публикует ElectionClosedEvent после закрытия выборов.
     * Подписчик (NotificationEventListener) разошлёт уведомления жителям города
     * и сделает WS-пуш — фасад больше не знает про.
     */
    private void publishElectionClosed(Poll closed) { //TODO: есть PollClosedEvent - нужен ли нам ElectionClosedEvent?
        String winnerName = resolveWinnerName(closed.getId());
        eventPublisher.publish(new ElectionClosedEvent(closed.getScopeId(), closed.getId(), winnerName));
    }

    private String resolveWinnerName(Long pollId) {
        PollCandidate winner = pollService.getCandidates(pollId).stream()
                .filter(c -> c.getCharacterId() != null)
                .max((a, b) -> Long.compare(a.getVoteCount(), b.getVoteCount()))
                .orElse(null);
        if (winner == null) {
            return "не определён";
        }
        return chatUserService.findCharacterNameById(winner.getCharacterId())
                .orElse("неизвестный");
    }

    // ===== Статусы и чтение =====

    public Poll getStatus(Long pollId) {
        return pollService.findById(pollId)
                .orElseThrow(() -> new IllegalArgumentException("Голосование не найдено: " + pollId));
    }

    public List<PollCandidate> getCandidates(Long pollId) {
        return pollService.getCandidates(pollId);
    }

    public List<Poll> getElectionsInCity(Long cityId) {
        return pollService.findByCity(cityId);
    }

    public Map<Long, Integer> getResults(Long pollId) {
        return pollService.countVotes(pollId);
    }

    /**
     * Собрать состояние выборов города для фронтовой мини-таблицы.
     * Выбирает релевантное голосование: активное (ACTIVE/PENDING), иначе —
     * последнее завершённое (для показа результата). Пусто, если выборов не было.
     *
     * @param cityId  город
     * @param characterId текущий персонаж (внутренний ChatUser.id) или null
     */
    public CityElectionView getCityOverview(Long cityId, Long characterId) {
        List<Poll> elections = pollService.findByCity(cityId).stream()
                .filter(p -> p.getPollType() == PollType.ELECTION)
                .sorted(Comparator.comparing(Poll::getCreatedAt,
                        Comparator.nullsLast(Comparator.naturalOrder())).reversed())
                .toList();

        Poll relevant = elections.stream()
                .filter(p -> p.getStatus() == PollStatus.ACTIVE || p.getStatus() == PollStatus.PENDING)
                .findFirst()
                .orElseGet(() -> elections.stream()
                        .filter(p -> p.getStatus() == PollStatus.CLOSED)
                        .findFirst()
                        .orElse(null));

        if (relevant == null) {
            return CityElectionView.EMPTY;
        }

        Map<Long, Integer> votes = pollService.countVotes(relevant.getId());
        List<PollCandidate> candidates = pollService.getCandidates(relevant.getId()).stream()
                .sorted(Comparator.comparingInt(PollCandidate::getSlotNumber))
                .toList();

        List<CityElectionView.CandidateView> views = candidates.stream().map(c -> {
            Long charId = c.getCharacterId();
            String name = charId == null ? null
                    : chatUserService.findCharacterNameById(charId).orElse(null);
            long count = charId == null ? 0L : (long) votes.getOrDefault(c.getId(), 0);
            return new CityElectionView.CandidateView(c.getSlotNumber(), c.getId(), charId, name, count);
        }).toList();

        int totalVoted = pollService.totalVoteCount(relevant.getId());
        int aliveWindowDays = citySettingsService.getSettings(cityId).electionAliveWindowDays();
        long alive = chatUserService.countSeenInCityAfter(
                cityId, LocalDateTime.now().minusDays(aliveWindowDays));
        int quorum = relevant.getQuorumThreshold();
        String winnerName = relevant.getStatus() == PollStatus.CLOSED ? resolveWinnerName(relevant.getId()) : null;

        return new CityElectionView(
                true,
                relevant.getId(),
                relevant.getStatus().name(),
                relevant.getEndsAt() != null ? relevant.getEndsAt().toEpochMilli() : null,
                totalVoted,
                (int) alive,
                quorum,
                totalVoted >= quorum,
                characterId != null && pollService.hasVoted(relevant.getId(), characterId),
                characterId != null && candidates.stream().anyMatch(c -> characterId.equals(c.getCharacterId())),
                winnerName,
                views
        );
    }
}
