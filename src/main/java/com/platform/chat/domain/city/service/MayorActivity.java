package com.platform.chat.domain.city.service;

import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.city.entity.MayorActivityEntry;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MayorActivity {
    private final EntityManager entityManager;

    public record Contribution(MayorActivityEntry.Kind kind, long count, double percent) {}
    public record Snapshot(List<Contribution> contributions, double percent, boolean met, Instant endsAt) {}
    private record Aggregate(MayorActivityEntry.Kind kind, Long count, Long halfPoints) {}

    public static Instant dayEnd(Instant time) {
        return time.truncatedTo(ChronoUnit.DAYS).plus(1, ChronoUnit.DAYS);
    }

    public void record(City city, MayorActivityEntry.Kind kind, Instant now) {
        Instant start = city.getMayorActivityUpdatedAt();
        if (start != null && !now.isBefore(start)) {
            entityManager.persist(new MayorActivityEntry(city.getId(), start, now, kind));
        }
    }

    public Snapshot snapshot(City city, Instant endsAt) {
        var byKind = new EnumMap<MayorActivityEntry.Kind, Aggregate>(MayorActivityEntry.Kind.class);
        if (city.getMayorActivityUpdatedAt() != null) {
            entityManager.createQuery("""
                    select new com.platform.chat.domain.city.service.MayorActivity$Aggregate(
                        e.kind, count(e), sum(e.halfPoints))
                    from MayorActivityEntry e
                    where e.cityId = :city and e.termStart = :term
                      and e.occurredAt >= :day and e.occurredAt < :end
                    group by e.kind
                    """, Aggregate.class)
                    .setParameter("city", city.getId())
                    .setParameter("term", city.getMayorActivityUpdatedAt())
                    .setParameter("day", endsAt.minus(1, ChronoUnit.DAYS))
                    .setParameter("end", endsAt)
                    .getResultList().forEach(row -> byKind.put(row.kind(), row));
        }
        var rows = Arrays.stream(MayorActivityEntry.Kind.values()).map(kind -> {
            var row = byKind.get(kind);
            return row == null ? new Contribution(kind, 0, 0)
                    : new Contribution(kind, row.count(), row.halfPoints() / 2.0);
        }).toList();
        double percent = Math.min(100, rows.stream().mapToDouble(Contribution::percent).sum());
        return new Snapshot(rows, percent, percent >= 50, endsAt);
    }
}
