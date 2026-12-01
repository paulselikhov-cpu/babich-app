package com.platform.chat.features.transactionAudit.repository;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.engines.transactionLog.entity.TransactionLog;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import com.platform.chat.features.transactionAudit.dto.DistrictTransactionItemResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Repository
@RequiredArgsConstructor
public class DistrictTransactionSearchRepository {
    private final EntityManager entityManager;

    public Page<DistrictTransactionItemResponse> search(
            Long districtId,
            LocalDateTime fromTime,
            LocalDateTime untilTime,
            String characterQuery,
            String resourceType,
            CoinUpdateReason reason,
            String direction,
            Long relatedEntityId,
            Pageable pageable
    ) {
        CriteriaBuilder criteriaBuilder = entityManager.getCriteriaBuilder();

        CriteriaQuery<DistrictTransactionItemResponse> itemQuery =
                criteriaBuilder.createQuery(DistrictTransactionItemResponse.class);
        Root<TransactionLog> transaction = itemQuery.from(TransactionLog.class);
        Root<ChatUser> character = itemQuery.from(ChatUser.class);
        itemQuery
                .select(criteriaBuilder.construct(
                        DistrictTransactionItemResponse.class,
                        transaction.<Long>get("id"),
                        transaction.<LocalDateTime>get("createdAt"),
                        character.<Long>get("id"),
                        character.<String>get("characterName"),
                        character.<String>get("username"),
                        transaction.<String>get("resourceType"),
                        transaction.<Long>get("amount"),
                        transaction.<CoinUpdateReason>get("reason"),
                        transaction.<Long>get("relatedEntityId")
                ))
                .where(predicates(
                        criteriaBuilder,
                        transaction,
                        character,
                        districtId,
                        fromTime,
                        untilTime,
                        characterQuery,
                        resourceType,
                        reason,
                        direction,
                        relatedEntityId
                ).toArray(new Predicate[0]))
                .orderBy(
                        criteriaBuilder.desc(transaction.<LocalDateTime>get("createdAt")),
                        criteriaBuilder.desc(transaction.<Long>get("id"))
                );

        TypedQuery<DistrictTransactionItemResponse> resultQuery = entityManager.createQuery(itemQuery);
        resultQuery.setFirstResult(Math.toIntExact(pageable.getOffset()));
        resultQuery.setMaxResults(pageable.getPageSize());
        List<DistrictTransactionItemResponse> items = resultQuery.getResultList();

        CriteriaQuery<Long> countQuery = criteriaBuilder.createQuery(Long.class);
        Root<TransactionLog> countTransaction = countQuery.from(TransactionLog.class);
        Root<ChatUser> countCharacter = countQuery.from(ChatUser.class);
        countQuery
                .select(criteriaBuilder.count(countTransaction))
                .where(predicates(
                        criteriaBuilder,
                        countTransaction,
                        countCharacter,
                        districtId,
                        fromTime,
                        untilTime,
                        characterQuery,
                        resourceType,
                        reason,
                        direction,
                        relatedEntityId
                ).toArray(new Predicate[0]));

        long total = entityManager.createQuery(countQuery).getSingleResult();
        return new PageImpl<>(items, pageable, total);
    }

    private List<Predicate> predicates(
            CriteriaBuilder criteriaBuilder,
            Root<TransactionLog> transaction,
            Root<ChatUser> character,
            Long districtId,
            LocalDateTime fromTime,
            LocalDateTime untilTime,
            String characterQuery,
            String resourceType,
            CoinUpdateReason reason,
            String direction,
            Long relatedEntityId
    ) {
        List<Predicate> predicates = new ArrayList<>();
        predicates.add(criteriaBuilder.equal(
                character.<Long>get("id"),
                transaction.<Long>get("userId")
        ));
        predicates.add(criteriaBuilder.equal(character.<Long>get("districtId"), districtId));

        if (fromTime != null) {
            predicates.add(criteriaBuilder.greaterThanOrEqualTo(
                    transaction.<LocalDateTime>get("createdAt"),
                    fromTime
            ));
        }
        if (untilTime != null) {
            predicates.add(criteriaBuilder.lessThan(
                    transaction.<LocalDateTime>get("createdAt"),
                    untilTime
            ));
        }
        if (characterQuery != null && !characterQuery.isBlank()) {
            String pattern = "%" + characterQuery.trim().toLowerCase(Locale.ROOT) + "%";
            predicates.add(criteriaBuilder.or(
                    criteriaBuilder.like(
                            criteriaBuilder.lower(character.<String>get("characterName")),
                            pattern
                    ),
                    criteriaBuilder.like(
                            criteriaBuilder.lower(character.<String>get("username")),
                            pattern
                    )
            ));
        }
        if (resourceType != null) {
            predicates.add(criteriaBuilder.equal(
                    transaction.<String>get("resourceType"),
                    resourceType
            ));
        }
        if (reason != null) {
            predicates.add(criteriaBuilder.equal(transaction.<CoinUpdateReason>get("reason"), reason));
        }
        if ("INCOME".equals(direction)) {
            predicates.add(criteriaBuilder.greaterThan(transaction.<Long>get("amount"), 0L));
        } else if ("EXPENSE".equals(direction)) {
            predicates.add(criteriaBuilder.lessThan(transaction.<Long>get("amount"), 0L));
        }
        if (relatedEntityId != null) {
            predicates.add(criteriaBuilder.equal(
                    transaction.<Long>get("relatedEntityId"),
                    relatedEntityId
            ));
        }

        return predicates;
    }
}
