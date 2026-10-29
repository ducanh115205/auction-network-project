package com.javaweb.repository;

import com.javaweb.entity.Bid;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BidRepository extends JpaRepository<Bid, Long> {
    Optional<Bid> findByRequestId(UUID requestId);

    List<Bid> findByAuctionIdOrderByCreatedAtDesc(Long auctionId);
}
