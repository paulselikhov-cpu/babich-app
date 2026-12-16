package com.platform.chat.features.cityNews.repository;

import com.platform.chat.features.cityNews.entity.CityNews;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CityNewsRepository extends JpaRepository<CityNews, Long> {

    List<CityNews> findTop50ByCityIdOrderByCreatedAtDescIdDesc(Long cityId);
}
