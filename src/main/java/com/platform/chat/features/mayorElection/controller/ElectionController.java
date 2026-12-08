package com.platform.chat.features.mayorElection.controller;
import com.platform.chat.features.mayorElection.service.ElectionService;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.PersonLevel;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.chatUser.service.PersonLevelService;

import com.platform.chat.engines.poll.dto.DistrictElectionView;
import com.platform.chat.engines.poll.entity.Poll;
import com.platform.chat.engines.poll.entity.PollCandidate;
import com.platform.chat.engines.poll.entity.PollVote;
import com.platform.chat.engines.poll.enums.PollType;
import com.platform.chat.engines.poll.enums.ScopeType;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;
import java.util.Map;

/**
 * REST-контроллер выборов мэра.
 * Принимает запросы от клиента (Angular), делегирует в ElectionService.
 */
@RestController
@RequestMapping("/api/elections")
@RequiredArgsConstructor
public class ElectionController {

    private final ElectionService electionService;
    private final ChatUserService chatUserService;
    private final PersonLevelService personLevelService;

    /**
     * Шаг 1: Инициировать выборы в районе.
     * Инициатор автоматически становится первым кандидатом.
     */
    @PostMapping("/initiate")
    public ResponseEntity<?> initiate(
            @RequestParam Long districtId,
            Principal principal) {
        ChatUser user = requireDistrictCharacter(districtId, principal);
        // Гейт 3-го уровня: только персонажи с LV3+ могут инициировать выборы
        if (!personLevelService.hasMinLevel(user, PersonLevel.LEVEL_3)) {
            return ResponseEntity.badRequest().body(Map.of("message", "Требуется 3-й уровень персонажа"));
        }
        try {
            Poll poll = electionService.initiateElection(districtId, user.getId());
            return ResponseEntity.ok(poll);
        } catch (IllegalStateException | IllegalArgumentException e) {
            // Гейт-условие сценария №2: нет мэра / нет параллельных выборов
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }
    /**
     * Шаг 2: Присоединиться к выборам как кандидат.
     */
    @PostMapping("/{pollId}/join")
    public ResponseEntity<?> join(
            @PathVariable Long pollId,
            Principal principal) {
        try {
            ChatUser user = requireElectionCharacter(pollId, principal);
            PollCandidate candidate = electionService.joinAsCandidate(pollId, user.getId());
            return ResponseEntity.ok(candidate);
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    /**
     * Шаг 3: Проголосовать за кандидата.
     */
    @PostMapping("/{pollId}/vote")
    public ResponseEntity<?> vote(
            @PathVariable Long pollId,
            @RequestParam Long candidateId,
            Principal principal) {
        try {
            ChatUser user = requireElectionCharacter(pollId, principal);
            PollVote vote = electionService.castVote(pollId, user.getId(), candidateId);
            return ResponseEntity.ok(vote);
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    /**
     * Шаг 4: Закрыть выборы и обработать результат (вручную).
     *
     * <p>Только ADMIN: закрытие подводит итог и назначает мэра
     * ({@code PollResultDispatcher}), поэтому кнопку «досрочно завершить»
     * не должен дёргать любой игрок. Таймерная ветка (истёк {@code endsAt})
     * идёт мимо контроллера — через чек {@code ElectionClose}, и в проверке
     * роли не нуждается.</p>
     */
    @PostMapping("/{pollId}/close")
    public ResponseEntity<?> close(@PathVariable Long pollId, Principal principal) {
        if (principal == null || !chatUserService.isAdmin(principal.getName())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Закрытие выборов доступно только администратору"));
        }
        try {
            Poll closed = electionService.closeElection(pollId);
            return ResponseEntity.ok(closed);
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    /**
     * Получить статус голосования.
     */
    @GetMapping("/{pollId}")
    public ResponseEntity<Poll> getStatus(@PathVariable Long pollId, Principal principal) {
        try {
            Poll poll = requireDistrictElection(pollId);
            requireDistrictCharacter(poll.getScopeId(), principal);
            return ResponseEntity.ok(poll);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * Получить список кандидатов.
     */
    @GetMapping("/{pollId}/candidates")
    public ResponseEntity<List<PollCandidate>> getCandidates(
            @PathVariable Long pollId, Principal principal) {
        Poll poll = requireDistrictElection(pollId);
        requireDistrictCharacter(poll.getScopeId(), principal);
        return ResponseEntity.ok(electionService.getCandidates(pollId));
    }

    /**
     * Получить результаты голосования.
     */
    @GetMapping("/{pollId}/results")
    public ResponseEntity<Map<Long, Integer>> getResults(
            @PathVariable Long pollId, Principal principal) {
        Poll poll = requireDistrictElection(pollId);
        requireDistrictCharacter(poll.getScopeId(), principal);
        return ResponseEntity.ok(electionService.getResults(pollId));
    }

    /**
     * Получить все выборы в районе.
     */
    @GetMapping("/district/{districtId}")
    public ResponseEntity<List<Poll>> getByDistrict(
            @PathVariable Long districtId, Principal principal) {
        requireDistrictCharacter(districtId, principal);
        return ResponseEntity.ok(electionService.getElectionsInDistrict(districtId));
    }

    /**
     * Состояние выборов района для мини-таблицы на Площади Ленина
     * (активное голосование либо результат последнего).
     */
    @GetMapping("/district/{districtId}/overview")
    public ResponseEntity<DistrictElectionView> getOverview(
            @PathVariable Long districtId,
            Principal principal) {
        ChatUser character = requireDistrictCharacter(districtId, principal);
        return ResponseEntity.ok(electionService.getDistrictOverview(districtId, character.getId()));
    }

    private ChatUser requireElectionCharacter(Long pollId, Principal principal) {
        Poll poll = requireDistrictElection(pollId);
        return requireDistrictCharacter(poll.getScopeId(), principal);
    }

    private Poll requireDistrictElection(Long pollId) {
        Poll poll = electionService.getStatus(pollId);
        if (poll.getPollType() != PollType.ELECTION
                || poll.getScopeType() != ScopeType.DISTRICT) {
            throw new IllegalArgumentException("Голосование не является выборами района");
        }
        return poll;
    }

    private ChatUser requireDistrictCharacter(Long districtId, Principal principal) {
        if (principal == null) {
            throw new AccessDeniedException("Выборы доступны только жителям своего района");
        }
        return chatUserService.getChatUserByUserNameAndDistrict(principal.getName(), districtId);
    }

    /** Единый ответ 400 для гейтов и недопустимых состояний. */
    @ExceptionHandler({IllegalStateException.class, IllegalArgumentException.class})
    public ResponseEntity<Map<String, String>> handleBadState(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("message", e.getMessage()));
    }
}