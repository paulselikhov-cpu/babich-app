package com.platform.chat.features.mayorElection.handler;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.location.service.SystemLocationOwnershipService;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.city.service.CityMayorActivityPolicy;

import com.platform.chat.engines.poll.entity.Poll;
import com.platform.chat.engines.poll.entity.PollCandidate;
import com.platform.chat.engines.poll.entity.PollVote;
import com.platform.chat.engines.poll.enums.PollStatus;
import com.platform.chat.engines.poll.enums.PollType;
import com.platform.chat.engines.poll.handler.PollResultHandler;
import com.platform.chat.engines.poll.repository.PollCandidateRepository;
import com.platform.chat.engines.poll.repository.PollRepository;
import com.platform.chat.engines.poll.repository.PollVoteRepository;
import com.platform.chat.engines.poll.service.PollResultDispatcher;
import com.platform.chat.engines.scheduledCheck.CityCheckType;
import com.platform.chat.engines.scheduledCheck.service.ScheduledCheckService;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.time.Instant;

/**
 * Обработчик результатов выборов мэра.
 * <p>
 * Подсчитывает голоса по кандидатам и назначает победителя на единоличную
 * civicRole MAYOR победителю. Зарегистрирован как
 * {@link PollResultHandler} для
 * {@link PollType#ELECTION} — {@link PollResultDispatcher} находит его по типу
 * голосования, {@code ElectionService} больше не знает про конкретного
 * обработчика.
 */
@Component
@RequiredArgsConstructor
public class ElectionResult implements PollResultHandler {

    private static final Set<PollType> SUPPORTED = EnumSet.of(PollType.ELECTION);

    private final PollRepository pollRepository;
    private final PollCandidateRepository pollCandidateRepository;
    private final PollVoteRepository pollVoteRepository;
    private final ChatUserRepository chatUserRepository;
    private final SystemLocationOwnershipService systemLocationOwnershipService;
    private final CityRepository cityRepository;
    private final ScheduledCheckService scheduledCheckService;

    @Override
    public Set<PollType> supportedTypes() {
        return SUPPORTED;
    }

    @Override
    @Transactional
    public void handle(Poll poll) {
        List<PollCandidate> candidates = pollCandidateRepository.findByPollId(poll.getId());
        List<PollVote> votes = pollVoteRepository.findByPollId(poll.getId());

        // Подсчёт голосов
        for (PollCandidate candidate : candidates) {
            long count = votes.stream()
                    .filter(v -> v.getCandidateId().equals(candidate.getId()))
                    .count();
            candidate.setVoteCount(count);
        }
        pollCandidateRepository.saveAll(candidates);

        // Победитель — кандидат с максимальным числом голосов
        PollCandidate winner = candidates.stream()
                .max((a, b) -> Long.compare(a.getVoteCount(), b.getVoteCount()))
                .orElse(null);

        if (winner != null && winner.getCharacterId() != null) {
            String scopeType = poll.getScopeType().name();
            Long scopeId = poll.getScopeId();

            ChatUser newMayor = chatUserRepository.findById(winner.getCharacterId()).orElse(null);
            if (newMayor != null && "CITY".equals(scopeType)
                    && scopeId.equals(newMayor.getCityId())) {
                City city = cityRepository.findByIdForUpdate(scopeId).orElse(null);
                if (city == null) {
                    throw new IllegalStateException("Город не найден для выборов: " + scopeId);
                }
                chatUserRepository.findByCityIdAndCivicRole(scopeId, CivicRole.MAYOR)
                        .forEach(mayor -> {
                            systemLocationOwnershipService.clearMayorOwnership(scopeId, mayor.getId());
                            mayor.setCivicRole(CivicRole.CITIZEN);
                        });
                newMayor.setCivicRole(CivicRole.MAYOR);
                systemLocationOwnershipService.assignMayorOwnership(scopeId, newMayor);
                Instant now = Instant.now();
                city.setMayorActivityPercent(CityMayorActivityPolicy.MAX_ACTIVITY_PERCENT);
                city.setMayorActivityUpdatedAt(now);
                cityRepository.save(city);
                scheduledCheckService.cancelPending(
                        CityCheckType.MAYOR_ACTIVITY_EXPIRED, City.class.getSimpleName(), scopeId);
                scheduledCheckService.schedule(
                        CityCheckType.MAYOR_ACTIVITY_EXPIRED,
                        City.class.getSimpleName(),
                        scopeId,
                        CityMayorActivityPolicy.expiresAt(
                                city.getMayorActivityPercent(), city.getMayorActivityUpdatedAt())
                );
            }
        }

        poll.setStatus(PollStatus.CLOSED);
        pollRepository.save(poll);
    }
}
