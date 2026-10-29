package com.javaweb.repository;

import com.javaweb.entity.Auction;
import com.javaweb.enums.AuctionStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuctionRepository extends JpaRepository<Auction, Long> {
    Optional<Auction> findByItemId(Long itemId);

    List<Auction> findByStatus(AuctionStatus status);
}
