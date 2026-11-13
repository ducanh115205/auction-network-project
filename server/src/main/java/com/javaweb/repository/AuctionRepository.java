package com.javaweb.repository;

import com.javaweb.entity.Auction;
import com.javaweb.enums.AuctionStatus;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuctionRepository extends JpaRepository<Auction, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Auction a where a.id = :id")
    Optional<Auction> findByIdForUpdate(@Param("id") Long id);

    @Query("select a.id from Auction a where a.status = :status and a.endTime <= :now order by a.id")
    List<Long> findExpiredAuctionIds(@Param("status") AuctionStatus status, @Param("now") LocalDateTime now);

    Optional<Auction> findByItemId(Long itemId);

    List<Auction> findByStatus(AuctionStatus status);

    @EntityGraph(attributePaths = {"item", "item.images", "winningUser"})
    List<Auction> findAllByOrderByStartTimeDesc();

    @Override
    @EntityGraph(attributePaths = {"item", "item.images", "winningUser"})
    Optional<Auction> findById(Long id);
}
