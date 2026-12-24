package com.platform.chat.domain.city.dto;

import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.location.dto.LocationResponse;
import com.platform.chat.domain.location.enums.LocationType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.stream.Collectors;

/**
 * DTO для передачи информации о городе на frontend
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CityResponse {
    private Long id;
    private String code;
    private String name;
    private String description;
    private List<LocationResponse> systemLocations;

    public static CityResponse fromEntity(City city) {
        return fromEntity(city, null);
    }

    public static CityResponse fromEntity(City city, Long visibleCityId) {
        CityResponse response = new CityResponse();
        response.setId(city.getId());
        response.setCode(city.getCode());
        response.setName(city.getName());
        response.setDescription(city.getDescription());

        if (visibleCityId != null
                && visibleCityId.equals(city.getId())
                && city.getSystemLocations() != null) {
            response.setSystemLocations(
                city.getSystemLocations().stream()
                    .filter(location -> location.getType() == LocationType.SYSTEM && location.isOpen()
                            && !location.requiresMembership())
                    .map(LocationResponse::fromEntity)
                    .collect(Collectors.toList())
            );
        } else {
            response.setSystemLocations(List.of());
        }

        return response;
    }
}
