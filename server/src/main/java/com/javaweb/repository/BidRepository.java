package com.javaweb.repository;

import com.javaweb.entity.Bid;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BidRepository extends JpaRepository<Bid, Long> {
    Optional<Bid> findByRequestId(UUID requestId);

    List<Bid> findByAuctionIdOrderByCreatedAtDesc(Long auctionId);

    @EntityGraph(attributePaths = {"auction", "auction.item"})
    Page<Bid> findByUserId(Long userId, Pageable pageable);
}
