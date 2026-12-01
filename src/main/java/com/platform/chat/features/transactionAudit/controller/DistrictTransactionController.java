package com.platform.chat.features.transactionAudit.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.ChatRole;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import com.platform.chat.features.transactionAudit.dto.DistrictTransactionsPageResponse;
import com.platform.chat.features.transactionAudit.service.DistrictTransactionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.format.annotation.DateTimeFormat;

import java.security.Principal;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/districts")
@RequiredArgsConstructor
public class DistrictTransactionController {
    private final DistrictTransactionService transactionService;
    private final ChatUserRepository chatUserRepository;
    private final ChatUserService chatUserService;

    @GetMapping("/{districtId}/transactions")
    public DistrictTransactionsPageResponse getTransactions(
            @PathVariable Long districtId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String characterQuery,
            @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) CoinUpdateReason reason,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) Long relatedEntityId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam Long characterId,
            Principal principal
    ) {
        assertStaff(principal, characterId);
        return transactionService.search(
                districtId,
                from,
                to,
                characterQuery,
                resourceType,
                reason,
                direction,
                relatedEntityId,
                page,
                size
        );
    }

    private void assertStaff(Principal principal, Long characterId) {
        if (principal == null) {
            throw new AccessDeniedException("Требуется авторизация");
        }
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        ChatUser character = chatUserRepository.findById(characterId)
                .orElseThrow(() -> new AccessDeniedException("Персонаж не найден"));
        if (character.getRole() != ChatRole.ADMIN && character.getRole() != ChatRole.MODERATOR) {
            throw new AccessDeniedException("Недостаточно прав для просмотра транзакций");
        }
    }
}
