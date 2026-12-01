package com.platform.chat.features.transactionAudit.service;

import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import com.platform.chat.features.transactionAudit.dto.DistrictTransactionItemResponse;
import com.platform.chat.features.transactionAudit.dto.DistrictTransactionsPageResponse;
import com.platform.chat.features.transactionAudit.repository.DistrictTransactionSearchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class DistrictTransactionService {
    private static final int MAX_PAGE_SIZE = 100;

    private final DistrictTransactionSearchRepository transactionRepository;

    @Transactional(readOnly = true)
    public DistrictTransactionsPageResponse search(
            Long districtId,
            LocalDate from,
            LocalDate to,
            String characterQuery,
            String resourceType,
            CoinUpdateReason reason,
            String direction,
            Long relatedEntityId,
            int page,
            int size
    ) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Дата начала не может быть позже даты окончания");
        }
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE || (long) page * size > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Недопустимый номер страницы или размер выборки");
        }
        if (relatedEntityId != null && relatedEntityId < 1) {
            throw new IllegalArgumentException("ID связанной сущности должен быть положительным");
        }

        String normalizedResource = normalize(resourceType);
        if (normalizedResource != null
                && !normalizedResource.equals("COIN")
                && !normalizedResource.equals("XP_USER")) {
            throw new IllegalArgumentException("Неизвестный тип ресурса");
        }

        String normalizedDirection = normalize(direction);
        if (normalizedDirection != null
                && !normalizedDirection.equals("INCOME")
                && !normalizedDirection.equals("EXPENSE")) {
            throw new IllegalArgumentException("Неизвестное направление транзакции");
        }

        LocalDateTime fromTime = from == null ? null : from.atStartOfDay();
        LocalDateTime untilTime = to == null ? null : to.plusDays(1).atStartOfDay();
        String normalizedQuery = StringUtils.hasText(characterQuery) ? characterQuery.trim() : "";
        Pageable pageable = PageRequest.of(page, size);
        Page<DistrictTransactionItemResponse> result = transactionRepository.search(
                districtId,
                fromTime,
                untilTime,
                normalizedQuery,
                normalizedResource,
                reason,
                normalizedDirection,
                relatedEntityId,
                pageable
        );

        return new DistrictTransactionsPageResponse(
                result.getContent(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    private String normalize(String value) {
        return StringUtils.hasText(value) ? value.trim().toUpperCase(Locale.ROOT) : null;
    }
}
