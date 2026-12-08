package com.platform.chat.engines.poll.service;

import com.platform.chat.engines.poll.PollCheckType;
import com.platform.chat.engines.poll.repository.PollCandidateRepository;
import com.platform.chat.engines.poll.repository.PollRepository;
import com.platform.chat.engines.poll.repository.PollVoteRepository;
import com.platform.chat.engines.poll.dto.PollSettingsDto;
import com.platform.chat.engines.poll.entity.Poll;
import com.platform.chat.engines.poll.entity.PollCandidate;
import com.platform.chat.engines.poll.entity.PollVote;
import com.platform.chat.engines.poll.enums.PollStatus;
import com.platform.chat.engines.poll.enums.PollType;
import com.platform.chat.engines.poll.enums.ScopeType;
import com.platform.chat.engines.poll.enums.WeightStrategy;

import com.platform.chat.engines.scheduledCheck.service.ScheduledCheckService;

import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.district.dto.DistrictSettingsDto;
import com.platform.chat.domain.district.repository.DistrictRepository;
import com.platform.chat.domain.district.service.DistrictSettingsService;


import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Сервис голосований — создание, голосование, закрытие.
 * Не содержит логики последствий — это ответственность Слоя 4 (Обработчики результатов).
 */
@Service
@RequiredArgsConstructor
public class PollService {

    private static final Logger log = LoggerFactory.getLogger(PollService.class);

    private final PollRepository pollRepository;
    private final PollCandidateRepository candidateRepository;
    private final PollVoteRepository voteRepository;
    private final DistrictRepository districtRepository;
    private final LocationRepository locationRepository;
    private final ChatUserRepository chatUserRepository;
    private final ScheduledCheckService scheduledCheckService;
    private final DistrictSettingsService districtSettingsService;

    // ===== Создание голосования =====

    /**
     * Создать выборы мэра для района.
     * Статус: PENDING. Начинается немедленно, заканчивается через 24 часа.
     */
    @Transactional
    public Poll createMayorElection(Long districtId, Long initiatorCharacterId) {
        // Проверить, что район существует
        districtRepository.findById(districtId)
                .orElseThrow(() -> new IllegalArgumentException("Район не найден: " + districtId));
        if (initiatorCharacterId != null) {
            requireCharacterInDistrict(initiatorCharacterId, districtId);
        }

        boolean hasMayor = !chatUserRepository
                .findByDistrictIdAndCivicRole(districtId, CivicRole.MAYOR).isEmpty();
        if (hasMayor) {
            throw new IllegalStateException("В районе уже есть мэр, выборы недоступны");
        }

        // Не запускаем параллельные выборы в одном районе.
        boolean hasActiveElection = pollRepository.findByScopeTypeAndScopeId(
                        ScopeType.DISTRICT, districtId).stream()
                .anyMatch(p -> p.getPollType() == PollType.ELECTION
                        && (p.getStatus() == PollStatus.ACTIVE || p.getStatus() == PollStatus.PENDING));
        if (hasActiveElection) {
            throw new IllegalStateException("В районе уже идут выборы мэра");
        }

        Location leninSquare = locationRepository
                .findByDistrictIdAndCode(districtId, SystemLocationCode.LENIN_SQUARE)
                .orElseThrow(() -> new IllegalStateException("Площадь Ленина не найдена в районе: " + districtId));

        // Настройки района (длительность, окно «живого», кворум, число слотов)
        DistrictSettingsDto districtSettings = districtSettingsService.getSettings(districtId);
        PollSettingsDto settings = new PollSettingsDto(
                districtSettings.electionDurationHours(),
                districtSettings.electionAliveWindowDays(),
                districtSettings.electionQuorumPercent(),
                districtSettings.electionMaxCandidates()
        );
        int maxCandidates = Math.max(1, settings.maxCandidates());

        // Кворум = X% от живых участников района (за последние N суток по настройкам)
        long aliveCount = chatUserRepository.countByDistrictIdAndLastSeenAfter(
                districtId, LocalDateTime.now().minusDays(settings.aliveWindowDays()));
        int quorumThreshold = Math.max(1, (int) Math.ceil(aliveCount * settings.quorumPercent() / 100.0));

        Instant now = Instant.now();
        Poll poll = new Poll();
        poll.setScopeType(ScopeType.DISTRICT);
        poll.setScopeId(districtId);
        poll.setLocationId(leninSquare.getId());
        poll.setPollType(PollType.ELECTION);
        poll.setHasCandidates(true);
        poll.setWeightStrategy(WeightStrategy.ONE_VOTE);
        poll.setStartsAt(now);
        poll.setEndsAt(now.plusSeconds(Duration.ofHours(settings.durationHours()).getSeconds()));
        poll.setQuorumThreshold(quorumThreshold);
        poll.setStatus(PollStatus.ACTIVE);
        poll.setSourceApplicationId(initiatorCharacterId);
        poll = pollRepository.save(poll);

        // Реестр отложенных проверок (Этап 5): закрытие выборов по истечении
        // endsAt идёт через ScheduledCheck, а не через полный скан таблицы polls.
        scheduledCheckService.schedule(
                PollCheckType.POLL_CLOSE,
                Poll.class.getSimpleName(),
                poll.getId(),
                poll.getEndsAt());
        log.info("Scheduled check registered for poll close: pollId={}, dueAt={}",
                poll.getId(), poll.getEndsAt());

        int firstOpenSlot = 1;
        if (initiatorCharacterId != null) {
            PollCandidate first = new PollCandidate();
            first.setPollId(poll.getId());
            first.setCharacterId(initiatorCharacterId);
            first.setSlotNumber(1);
            candidateRepository.save(first);
            firstOpenSlot = 2;
        }

        // Автоматические выборы начинаются без кандидата; все слоты доступны жителям.
        for (int i = firstOpenSlot; i <= maxCandidates; i++) {
            PollCandidate slot = new PollCandidate();
            slot.setPollId(poll.getId());
            slot.setCharacterId(null);
            slot.setSlotNumber(i);
            candidateRepository.save(slot);
        }

        log.info("Election created: pollId={}, districtId={}, initiator={}", poll.getId(), districtId, initiatorCharacterId);
        return poll;
    }

    // ===== Кандидаты =====

    /**
     * Занять свободный слот кандидата.
     */
    @Transactional
    public PollCandidate occupySlot(Long pollId, Long characterId) {
        Poll poll = pollRepository.findById(pollId)
                .orElseThrow(() -> new IllegalArgumentException("Голосование не найдено: " + pollId));
        if (poll.getStatus() != PollStatus.ACTIVE) {
            throw new IllegalStateException("Голосование не активно");
        }
        requireElectionCharacterInDistrict(poll, characterId);
        if (!poll.isHasCandidates()) {
            throw new IllegalStateException("В этом голосовании нет кандидатов");
        }

        // Проверить, не участвует ли уже
        boolean alreadyIn = candidateRepository.findByPollId(pollId).stream()
                .anyMatch(c -> characterId.equals(c.getCharacterId()));
        if (alreadyIn) {
            throw new IllegalStateException("Персонаж уже является кандидатом");
        }

        // Найти первый свободный слот
        PollCandidate freeSlot = candidateRepository.findByPollId(pollId).stream()
                .filter(c -> c.getCharacterId() == null)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Нет свободных слотов"));

        freeSlot.setCharacterId(characterId);
        candidateRepository.save(freeSlot);
        log.info("Candidate occupied slot: pollId={}, characterId={}, slot={}", pollId, characterId, freeSlot.getSlotNumber());
        return freeSlot;
    }

    // ===== Голосование =====

    /**
     * Проголосовать за кандидата. Вес голоса = 1 (пока OneVote).
     * Повторное голосование тем же персонажем запрещено.
     */
    @Transactional
    public PollVote castVote(Long pollId, Long characterId, Long candidateId) {
        // Проверить poll
        Poll poll = pollRepository.findById(pollId)
                .orElseThrow(() -> new IllegalArgumentException("Голосование не найдено: " + pollId));
        if (poll.getStatus() != PollStatus.ACTIVE) {
            throw new IllegalStateException("Голосование не активно");
        }
        requireElectionCharacterInDistrict(poll, characterId);

        // Проверить кандидата
        PollCandidate candidate = candidateRepository.findById(candidateId)
                .orElseThrow(() -> new IllegalArgumentException("Кандидат не найден: " + candidateId));
        if (!candidate.getPollId().equals(pollId)) {
            throw new IllegalArgumentException("Кандидат не относится к этому голосованию");
        }
        if (candidate.getCharacterId() == null) {
            throw new IllegalStateException("Нельзя голосовать за пустой слот");
        }
        if (candidate.getCharacterId().equals(characterId)) {
            throw new IllegalStateException("Нельзя голосовать за себя");
        }

        // Проверить повторное голосование
        Optional<PollVote> existing = voteRepository.findByPollIdAndCharacterId(pollId, characterId);
        if (existing.isPresent()) {
            throw new IllegalStateException("Персонаж уже проголосовал в этом голосовании");
        }

        int weight = 1; // WeightStrategy.ONE_VOTE — пока без XP-множителя

        PollVote vote = new PollVote();
        vote.setPollId(pollId);
        vote.setCharacterId(characterId);
        vote.setCandidateId(candidateId);
        vote.setWeight(weight);
        vote = voteRepository.save(vote);

        log.info("Vote cast: pollId={}, characterId={}, candidateId={}, weight={}", pollId, characterId, candidateId, weight);
        return vote;
    }

    // ===== Закрытие и результаты =====

    /**
     * Подсчитать результаты голосования.
     * Возвращает Map: candidateId → голоса.
     */
    public Map<Long, Integer> countVotes(Long pollId) {
        List<Object[]> rows = voteRepository.countVotesPerCandidate(pollId);
        Map<Long, Integer> result = new LinkedHashMap<>();
        for (Object[] row : rows) {
            result.put((Long) row[0], ((Number) row[1]).intValue());
        }
        return result;
    }

    /**
     * Закрыть голосование вручную (администратор/владелец).
     */
    @Transactional
    public Poll closePoll(Long pollId) {
        Poll poll = pollRepository.findById(pollId)
                .orElseThrow(() -> new IllegalArgumentException("Голосование не найдено: " + pollId));
        if (poll.getStatus() != PollStatus.ACTIVE) {
            throw new IllegalStateException("Голосование не активно");
        }
        poll.setStatus(PollStatus.CLOSED);
        poll = pollRepository.save(poll);

        // Отложенная проверка закрытия больше не нужна — Poll уже закрыт вручную.
        scheduledCheckService.cancelPending(
                PollCheckType.POLL_CLOSE,
                Poll.class.getSimpleName(),
                pollId);

        log.info("Poll closed manually: pollId={}", pollId);
        return poll;
    }

    // ===== Получить данные =====

    public Optional<Poll> findById(Long pollId) {
        return pollRepository.findById(pollId);
    }

    public List<PollCandidate> getCandidates(Long pollId) {
        return candidateRepository.findByPollId(pollId);
    }

    public List<Poll> findByDistrict(Long districtId) {
        return pollRepository.findByScopeTypeAndScopeId(ScopeType.DISTRICT, districtId);
    }

    public boolean hasVoted(Long pollId, Long characterId) {
        return voteRepository.findByPollIdAndCharacterId(pollId, characterId).isPresent();
    }

    public int totalVoteCount(Long pollId) {
        return voteRepository.sumVoteWeightByPollId(pollId);
    }

    private void requireCharacterInDistrict(Long characterId, Long districtId) {
        ChatUser character = chatUserRepository.findById(characterId)
                .orElseThrow(() -> new IllegalArgumentException("Персонаж не найден: " + characterId));
        if (!districtId.equals(character.getDistrictId())) {
            throw new IllegalArgumentException("Персонаж не состоит в районе этого голосования");
        }
    }

    private void requireElectionCharacterInDistrict(Poll poll, Long characterId) {
        if (poll.getPollType() == PollType.ELECTION && poll.getScopeType() == ScopeType.DISTRICT) {
            requireCharacterInDistrict(characterId, poll.getScopeId());
        }
    }
}