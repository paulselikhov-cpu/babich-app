package com.platform.chat.domain.location.service;

import com.platform.chat.domain.location.dto.LocationUserProjection;
import com.platform.chat.domain.location.dto.LocationUserResponse;
import com.platform.chat.domain.location.dto.LocationUsersPagedResponse;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
public class LocationUsersService {

    private final LocationUserRepository locationUserRepository;

    public LocationUsersPagedResponse<LocationUserResponse> getLocationUsers(
            Long locationId, String query, String filter, int page, int size
    ) {
        Boolean onlineFilter = switch (filter == null ? "all" : filter) {
            case "online" -> true;
            case "offline" -> false;
            default -> null;
        };

        String normalizedQuery = StringUtils.hasText(query) ? query.trim() : null;
        Pageable pageable = PageRequest.of(page, size);

        Page<LocationUserProjection> result = locationUserRepository.search(
                locationId, normalizedQuery, onlineFilter, pageable
        );

        List<LocationUserResponse> items = result.getContent().stream()
                .map(LocationUserResponse::fromProjection)
                .toList();

        return new LocationUsersPagedResponse<>(items, result.hasNext());
    }

}