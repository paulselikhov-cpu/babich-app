package com.platform.chat.features.shop.repository;

import com.platform.chat.features.shop.entity.StockLot;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface StockLotRepository extends JpaRepository<StockLot, Long> {
    List<StockLot> findByItemIdOrderById(Long itemId);
}
