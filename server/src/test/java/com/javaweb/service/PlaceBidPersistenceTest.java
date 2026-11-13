package com.javaweb.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.javaweb.config.ModelMapperConfig;
import com.javaweb.customExceptions.ConflictException;
import com.javaweb.entity.*;
import com.javaweb.enums.AuctionStatus;
import com.javaweb.enums.AuctionCommand;
import com.javaweb.model.request.AuctionCmdRequest;
import com.javaweb.model.request.BidRequest;
import com.javaweb.repository.*;
import com.javaweb.security.SecurityContextCurrentUserProvider;
import com.javaweb.service.impl.AuctionServiceImpl;
import com.javaweb.tcpserver.broadcast.AuctionBroadcaster;
import com.javaweb.tcpserver.broadcast.AuctionEventListener;
import com.javaweb.tcpserver.event.AuctionEvent;
import com.javaweb.tcpserver.event.AuctionEventType;
import com.javaweb.tcpserver.protocol.MessageDecoder;
import com.javaweb.tcpserver.protocol.MessageEncoder;
import com.javaweb.tcpserver.room.AuctionRoomManager;
import com.javaweb.tcpserver.session.ClientSession;
import java.io.DataInputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@DataJpaTest(showSql = false, properties = {
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "logging.level.org.hibernate.SQL=OFF",
        "debug=false"
})
@Import({AuctionServiceImpl.class, ModelMapperConfig.class, AuctionEventListener.class,
        AuctionBroadcaster.class, AuctionRoomManager.class, MessageEncoder.class,
        PlaceBidPersistenceTest.EventJsonConfiguration.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PlaceBidPersistenceTest {
    @Autowired private AuctionService service;
    @Autowired private AuctionRepository auctions;
    @Autowired private BidRepository bids;
    @Autowired private UserRepository users;
    @Autowired private ItemRepository items;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AuctionRoomManager rooms;
    @MockitoBean private SecurityContextCurrentUserProvider actor;
    @MockitoSpyBean private AuctionBroadcaster broadcaster;
    private Long auctionId;
    private Long userId;

    @BeforeEach
    void setup() {
        User user = new User();
        user.setUsername("bid-test-" + UUID.randomUUID());
        user.setPassword("test-fixture-not-a-real-credential");
        user.setFullname("Bid Test User");
        user = users.saveAndFlush(user);
        userId = user.getId();

        Item item = new Item();
        item.setName("Test lot");
        item.setOwner(user);
        item.setQuantity(1);
        item = items.saveAndFlush(item);
        Auction auction = new Auction();
        auction.setItem(item);
        auction.setCurrentPrice(100L);
        auction.setStep(10L);
        auction.setStartTime(LocalDateTime.now().minusHours(1));
        auction.setEndTime(LocalDateTime.now().plusHours(1));
        auction.setStatus(AuctionStatus.ACTIVE);
        auctionId = auctions.saveAndFlush(auction).getId();
    }

    @Test
    void concurrentEqualBidsProduceOneWinner() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> attempt(start, UUID.randomUUID()));
            var second = executor.submit(() -> attempt(start, UUID.randomUUID()));
            start.countDown();
            assertEquals(1, first.get(5, TimeUnit.SECONDS) + second.get(5, TimeUnit.SECONDS));
        }
        assertEquals(1, bids.findByAuctionIdOrderByCreatedAtDesc(auctionId).size());
        assertEquals(110L, auctions.findById(auctionId).orElseThrow().getCurrentPrice());
        verify(broadcaster).broadcast(any(AuctionEvent.class));
    }

    @Test
    void concurrentRetryReturnsOneStoredBid() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        UUID requestId = UUID.randomUUID();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> {
                start.await();
                return service.placeBid(auctionId, userId, new BidRequest(110L, requestId));
            });
            var second = executor.submit(() -> {
                start.await();
                return service.placeBid(auctionId, userId, new BidRequest(110L, requestId));
            });
            start.countDown();
            assertEquals(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
        }
        assertEquals(1, bids.findByAuctionIdOrderByCreatedAtDesc(auctionId).size());
        verify(broadcaster).broadcast(any(AuctionEvent.class));
    }

    @Test
    void rollbackRemovesBidAndRestoresAuctionPrice() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        assertThrows(IllegalStateException.class, () -> transaction.executeWithoutResult(status -> {
            service.placeBid(auctionId, userId, new BidRequest(110L, UUID.randomUUID()));
            throw new IllegalStateException("Simulate transaction failure");
        }));
        assertTrue(bids.findByAuctionIdOrderByCreatedAtDesc(auctionId).isEmpty());
        Auction auction = auctions.findById(auctionId).orElseThrow();
        assertEquals(100L, auction.getCurrentPrice());
        assertNull(auction.getWinningUser());
        verifyNoInteractions(broadcaster);
    }

    private int attempt(CountDownLatch start, UUID requestId) throws InterruptedException {
        start.await();
        try {
            service.placeBid(auctionId, userId, new BidRequest(110L, requestId));
            return 1;
        } catch (ConflictException e) {
            return 0;
        }
    }

    @Test
    void expiredAuctionTransfersLotToWinnerAndClosesOnlyOnce() {
        User winner = users.saveAndFlush(testUser());
        Auction auction = auctions.findById(auctionId).orElseThrow();
        Long itemId = auction.getItem().getId();
        auction.setWinningUser(winner);
        auction.setEndTime(LocalDateTime.now().minusSeconds(1));
        auctions.saveAndFlush(auction);

        assertEquals("Đã kết thúc 1 phiên đấu giá", service.closeExpiredAuctions());
        assertEquals(AuctionStatus.ENDED, auctions.findById(auctionId).orElseThrow().getStatus());
        assertEquals(winner.getId(), items.findById(itemId).orElseThrow().getOwner().getId());
        assertEquals("Đã kết thúc 0 phiên đấu giá", service.closeExpiredAuctions());
        ArgumentCaptor<AuctionEvent> event = ArgumentCaptor.forClass(AuctionEvent.class);
        verify(broadcaster).broadcast(event.capture());
        assertEquals(AuctionEventType.AUCTION_ENDED, event.getValue().getEventType());
        assertEquals(winner.getId(), event.getValue().getData().getWinningUserId());
    }

    @Test
    void expiredAuctionWithoutWinnerKeepsOriginalOwner() {
        Auction auction = auctions.findById(auctionId).orElseThrow();
        Long itemId = auction.getItem().getId();
        Long ownerId = items.findById(itemId).orElseThrow().getOwner().getId();
        auction.setEndTime(LocalDateTime.now().minusSeconds(1));
        auctions.saveAndFlush(auction);
        service.closeExpiredAuctions();
        assertEquals(AuctionStatus.ENDED, auctions.findById(auctionId).orElseThrow().getStatus());
        assertEquals(ownerId, items.findById(itemId).orElseThrow().getOwner().getId());
    }

    @Test
    void pausedCancelledAndScheduledAuctionsAreNotClosed() {
        for (AuctionStatus state : new AuctionStatus[] {
                AuctionStatus.PAUSED, AuctionStatus.CANCELLED, AuctionStatus.SCHEDULED}) {
            Auction auction = auctions.findById(auctionId).orElseThrow();
            auction.setStatus(state);
            auction.setEndTime(LocalDateTime.now().minusSeconds(1));
            auctions.saveAndFlush(auction);
            service.closeExpiredAuctions();
            assertEquals(state, auctions.findById(auctionId).orElseThrow().getStatus());
        }
        verifyNoInteractions(broadcaster);
    }

    @Test
    void closeRollbackRestoresStatusAndOwnership() {
        User winner = users.saveAndFlush(testUser());
        Auction auction = auctions.findById(auctionId).orElseThrow();
        Long itemId = auction.getItem().getId();
        Long originalOwner = items.findById(itemId).orElseThrow().getOwner().getId();
        auction.setWinningUser(winner);
        auction.setEndTime(LocalDateTime.now().minusSeconds(1));
        auctions.saveAndFlush(auction);
        assertThrows(IllegalStateException.class, () -> new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> {
                    service.closeExpiredAuctions();
                    throw new IllegalStateException("Simulate close failure");
                }));
        assertEquals(AuctionStatus.ACTIVE, auctions.findById(auctionId).orElseThrow().getStatus());
        assertEquals(originalOwner, items.findById(itemId).orElseThrow().getOwner().getId());
        verifyNoInteractions(broadcaster);
        // Tránh để dữ liệu hết hạn của test rollback ảnh hưởng lượt quét của test khác.
        service.closeExpiredAuctions();
    }

    @Test
    void eventsWaitForOuterCommitAndKeepTheSnapshotOfEachChange() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            service.placeBid(auctionId, userId, new BidRequest(110L, UUID.randomUUID()));
            service.placeBid(auctionId, userId, new BidRequest(120L, UUID.randomUUID()));
            verifyNoInteractions(broadcaster);
        });

        ArgumentCaptor<AuctionEvent> events = ArgumentCaptor.forClass(AuctionEvent.class);
        verify(broadcaster, times(2)).broadcast(events.capture());
        assertEquals(List.of(110L, 120L), events.getAllValues().stream()
                .map(event -> event.getData().getCurrentPrice()).toList());
        for (AuctionEvent event : events.getAllValues()) {
            assertEquals(auctionId, event.getAuctionId());
            assertEquals(userId, event.getData().getWinningUserId());
            assertEquals(AuctionEventType.BID_ACCEPTED, event.getEventType());
        }
    }

    @Test
    void manualStartAndAdminCommandsPublishTheirResultingState() {
        Auction auction = auctions.findById(auctionId).orElseThrow();
        auction.setStatus(AuctionStatus.SCHEDULED);
        auctions.saveAndFlush(auction);

        service.startAution(auctionId);
        service.startAution(auctionId); // ACTIVE again makes no new state change.
        service.placeBid(auctionId, userId, new BidRequest(110L, UUID.randomUUID()));
        service.executeCommand(auctionId, new AuctionCmdRequest(AuctionCommand.PAUSE, null));
        service.executeCommand(auctionId, new AuctionCmdRequest(AuctionCommand.RESUME, null));
        service.executeCommand(auctionId,
                new AuctionCmdRequest(AuctionCommand.CANCEL, "  Admin requested cancellation  "));

        ArgumentCaptor<AuctionEvent> events = ArgumentCaptor.forClass(AuctionEvent.class);
        verify(broadcaster, times(5)).broadcast(events.capture());
        List<AuctionEvent> captured = events.getAllValues();
        assertEquals(List.of(AuctionEventType.AUCTION_STARTED, AuctionEventType.BID_ACCEPTED,
                AuctionEventType.AUCTION_PAUSED, AuctionEventType.AUCTION_RESUMED,
                AuctionEventType.AUCTION_CANCELLED), captured.stream().map(AuctionEvent::getEventType).toList());
        assertEquals(List.of(AuctionStatus.ACTIVE, AuctionStatus.ACTIVE, AuctionStatus.PAUSED,
                AuctionStatus.ACTIVE, AuctionStatus.CANCELLED),
                captured.stream().map(event -> event.getData().getStatus()).toList());
        assertEquals(100L, captured.getFirst().getData().getCurrentPrice());
        assertEquals(userId, captured.get(1).getData().getWinningUserId());
        assertFalse(captured.get(3).getData().getEndTime().isBefore(captured.get(2).getData().getEndTime()));
        assertNull(captured.getLast().getData().getWinningUserId());
        assertEquals("Admin requested cancellation", captured.getLast().getData().getCancelReason());
    }

    @Test
    void rejectedBidAndInvalidStateTransitionDoNotBroadcast() {
        assertThrows(ConflictException.class,
                () -> service.placeBid(auctionId, userId, new BidRequest(109L, UUID.randomUUID())));
        assertThrows(ConflictException.class, () -> service.executeCommand(auctionId,
                new AuctionCmdRequest(AuctionCommand.RESUME, null)));
        verifyNoInteractions(broadcaster);
    }

    @Test
    void eventPublishedOutsideTransactionDoesNotBroadcast() {
        eventPublisher.publishEvent(new AuctionEvent(AuctionEventType.BID_ACCEPTED, auctionId,
                new AuctionEvent.Data(110L, AuctionStatus.ACTIVE, userId, LocalDateTime.now().plusHours(1), null)));
        verifyNoInteractions(broadcaster);
    }

    @Test
    void notificationFailureDoesNotChangeTheCommittedBidResult() {
        doThrow(new IllegalStateException("Simulate notification failure"))
                .when(broadcaster).broadcast(any(AuctionEvent.class));
        assertEquals("Đặt giá thành công",
                service.placeBid(auctionId, userId, new BidRequest(110L, UUID.randomUUID())));
        assertEquals(110L, auctions.findById(auctionId).orElseThrow().getCurrentPrice());
        assertEquals(1, bids.findByAuctionIdOrderByCreatedAtDesc(auctionId).size());
    }

    @Test
    void committedBidReachesTcpRoomAndRolledBackBidDoesNot() throws Exception {
        try (ServerSocket listener = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
                Socket client = new Socket(InetAddress.getLoopbackAddress(), listener.getLocalPort());
                ClientSession observer = new ClientSession(listener.accept())) {
            client.setSoTimeout(200);
            observer.authenticate(userId, Set.of("ROLE_USER"), Instant.now().plusSeconds(300));
            rooms.joinRoom(auctionId, observer);
            DataInputStream input = new DataInputStream(client.getInputStream());
            MessageDecoder decoder = new MessageDecoder(objectMapper);
            try {
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    service.placeBid(auctionId, userId, new BidRequest(110L, UUID.randomUUID()));
                    assertThrows(SocketTimeoutException.class, () -> decoder.decode(input));
                });
                JsonNode message = decoder.decode(input);
                assertEquals("EVENT", message.path("type").asText());
                assertEquals("BID_ACCEPTED", message.path("eventType").asText());
                assertEquals(auctionId.longValue(), message.path("auctionId").asLong());
                assertEquals(110L, message.path("payload").path("currentPrice").asLong());

                assertThrows(IllegalStateException.class, () -> new TransactionTemplate(transactionManager)
                        .executeWithoutResult(status -> {
                            service.placeBid(auctionId, userId, new BidRequest(120L, UUID.randomUUID()));
                            throw new IllegalStateException("Simulate rollback");
                        }));
                assertThrows(SocketTimeoutException.class, () -> decoder.decode(input));
                assertEquals(110L, auctions.findById(auctionId).orElseThrow().getCurrentPrice());
            } finally {
                rooms.leaveAll(observer);
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class EventJsonConfiguration {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper().findAndRegisterModules()
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        }
    }

    private User testUser() {
        User user = new User();
        user.setUsername("winner-" + UUID.randomUUID());
        user.setPassword("test-fixture-not-a-real-credential");
        user.setFullname("Winner Test User");
        return user;
    }
}
