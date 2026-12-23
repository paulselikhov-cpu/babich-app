package com.platform.chat.domain.location.port;

import java.util.Set;
import java.util.Collection;

public interface LocationDebtPolicy {
    boolean hasRemovalDebt(Long locationId);
    Set<Long> removableLocations(Long cityId, Collection<Long> locationIds);
}
