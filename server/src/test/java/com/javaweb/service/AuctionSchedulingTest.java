package com.javaweb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.javaweb.config.ModelMapperConfig;
import com.javaweb.config.SchedulingConfig;
import com.javaweb.entity.Auction;
import com.javaweb.entity.Item;
import com.javaweb.entity.User;
import com.javaweb.enums.AuctionStatus;
import com.javaweb.repository.AuctionRepository;
import com.javaweb.repository.ItemRepository;
import com.javaweb.repository.UserRepository;
import com.javaweb.security.SecurityContextCurrentUserProvider;
import com.javaweb.service.impl.AuctionServiceImpl;
import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest(showSql = false, properties = {
    "spring.config.import=", "debug=false",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({SchedulingConfig.class, AuctionServiceImpl.class, ModelMapperConfig.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AuctionSchedulingTest {
    @Autowired AuctionRepository auctions;
    @Autowired ItemRepository items;
    @Autowired UserRepository users;
    @MockitoBean SecurityContextCurrentUserProvider actor;

    @Test
    void automaticallyEndsExpiredActiveAuctionAndTransfersOwnershipOnlyForThatAuction() {
        User seller = user("scheduler-seller");
        User winner = user("scheduler-winner");
        Auction expired = auction(seller, winner, AuctionStatus.ACTIVE, true);
        Auction paused = auction(seller, winner, AuctionStatus.PAUSED, true);
        Auction scheduled = auction(seller, winner, AuctionStatus.SCHEDULED, true);
        Auction cancelled = auction(seller, winner, AuctionStatus.CANCELLED, true);
        Auction future = auction(seller, winner, AuctionStatus.ACTIVE, false);

        // No direct service call: Spring's scheduler must perform and commit the update.
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(auctions.findById(expired.getId()).orElseThrow().getStatus())
                .isEqualTo(AuctionStatus.ENDED);
            assertThat(items.findById(expired.getItem().getId()).orElseThrow().getOwner().getId())
                .isEqualTo(winner.getId());
        });
        for (Auction untouched : new Auction[] {paused, scheduled, cancelled, future}) {
            assertThat(auctions.findById(untouched.getId()).orElseThrow().getStatus())
                .isEqualTo(untouched.getStatus());
            assertThat(items.findById(untouched.getItem().getId()).orElseThrow().getOwner().getId())
                .isEqualTo(seller.getId());
        }
    }

    private User user(String username) {
        User user = new User();
        user.setUsername(username);
        user.setFullname("Scheduler Test");
        user.setPassword("test-fixture-only");
        return users.saveAndFlush(user);
    }

    private Auction auction(User seller, User winner, AuctionStatus status, boolean expired) {
        Item item = new Item();
        item.setName("Scheduler test item");
        item.setOwner(seller);
        item = items.saveAndFlush(item);
        Auction auction = new Auction();
        auction.setItem(item);
        auction.setCurrentPrice(100L);
        auction.setStep(10L);
        auction.setStartTime(LocalDateTime.now().minusHours(2));
        auction.setEndTime(expired ? LocalDateTime.now().minusHours(1) : LocalDateTime.now().plusHours(1));
        auction.setStatus(status);
        auction.setWinningUser(winner);
        return auctions.saveAndFlush(auction);
    }
}
