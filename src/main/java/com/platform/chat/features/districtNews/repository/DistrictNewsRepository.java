package com.platform.chat.features.districtNews.repository;

import com.platform.chat.features.districtNews.entity.DistrictNews;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DistrictNewsRepository extends JpaRepository<DistrictNews, Long> {

    List<DistrictNews> findTop50ByDistrictIdOrderByCreatedAtDescIdDesc(Long districtId);
}
