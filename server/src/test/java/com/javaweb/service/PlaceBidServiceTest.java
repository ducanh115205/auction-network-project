package com.javaweb.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.javaweb.config.ModelMapperConfig;
import com.javaweb.customExceptions.ConflictException;
import com.javaweb.entity.*;
import com.javaweb.enums.*;
import com.javaweb.model.request.BidRequest;
import com.javaweb.repository.*;
import com.javaweb.security.SecurityContextCurrentUserProvider;
import com.javaweb.service.impl.AuctionServiceImpl;
import com.javaweb.tcpserver.event.AuctionEvent;
import com.javaweb.tcpserver.event.AuctionEventType;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;

class PlaceBidServiceTest {
    private final AuctionRepository auctions = mock(AuctionRepository.class);
    private final BidRepository bids = mock(BidRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final SecurityContextCurrentUserProvider actor = mock(SecurityContextCurrentUserProvider.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final AuctionServiceImpl service = new AuctionServiceImpl(auctions, bids,
            mock(ItemRepository.class), mock(NotificationRepository.class), users,
            actor, new ModelMapperConfig().modelMapper(), events);
    private final Auction auction = new Auction();
    private final User user = new User();
    private final UUID requestId = UUID.randomUUID();

    @BeforeEach
    void setup() {
        user.setId(25L);
        user.setRole(UserRole.user);
        user.setStatus(UserStatus.active);
        Item item = new Item();
        item.setName("Test lot");
        auction.setId(101L);
        auction.setItem(item);
        auction.setCurrentPrice(100L);
        auction.setStep(10L);
        auction.setStatus(AuctionStatus.ACTIVE);
        auction.setStartTime(LocalDateTime.now().minusHours(1));
        auction.setEndTime(LocalDateTime.now().plusHours(1));
        when(auctions.findByIdForUpdate(101L)).thenReturn(Optional.of(auction));
        when(users.findById(25L)).thenReturn(Optional.of(user));
        when(bids.findByRequestId(requestId)).thenReturn(Optional.empty());
        when(bids.saveAndFlush(any(Bid.class))).thenAnswer(call -> {
            Bid bid = call.getArgument(0);
            bid.setId(5L);
            bid.setCreatedAt(LocalDateTime.now());
            return bid;
        });
    }

    @Test
    void minimumAcceptedAndWinnerAndBidAreUpdated() {
        var response = service.placeBid(101L, 25L, new BidRequest(110L, requestId));
        assertEquals("Đặt giá thành công", response);
        ArgumentCaptor<Bid> saved = ArgumentCaptor.forClass(Bid.class);
        verify(bids).saveAndFlush(saved.capture());
        assertEquals(110L, saved.getValue().getAmount());
        assertEquals(BidStatus.SUCCESS, saved.getValue().getStatus());
        assertEquals(requestId, saved.getValue().getRequestId());
        assertSame(user, saved.getValue().getUser());
        assertEquals(110L, auction.getCurrentPrice());
        assertSame(user, auction.getWinningUser());
        verify(auctions).findByIdForUpdate(101L);
        verify(auctions).saveAndFlush(auction);
        verifyNoInteractions(actor);
        ArgumentCaptor<AuctionEvent> event = ArgumentCaptor.forClass(AuctionEvent.class);
        verify(events).publishEvent(event.capture());
        assertEquals(AuctionEventType.BID_ACCEPTED, event.getValue().getEventType());
        assertEquals(101L, event.getValue().getAuctionId());
        assertEquals(110L, event.getValue().getData().getCurrentPrice());
        assertEquals(25L, event.getValue().getData().getWinningUserId());
    }

    @Test
    void lowBidDoesNotWriteOrChangeWinner() {
        assertThrows(ConflictException.class, () -> service.placeBid(101L, 25L, new BidRequest(109L, requestId)));
        verify(bids, never()).saveAndFlush(any());
        verify(auctions, never()).saveAndFlush(any());
        assertEquals(100L, auction.getCurrentPrice());
        assertNull(auction.getWinningUser());
        verifyNoInteractions(events);
    }

    @Test
    void inactiveStatesRejectBid() {
        for (AuctionStatus status : AuctionStatus.values()) {
            if (status == AuctionStatus.ACTIVE) continue;
            auction.setStatus(status);
            assertThrows(ConflictException.class, () -> service.placeBid(101L, 25L, new BidRequest(110L, requestId)));
        }
        verify(bids, never()).saveAndFlush(any());
    }

    @Test
    void futureStartAndExpiredDeadlineRejectBid() {
        auction.setStartTime(LocalDateTime.now().plusHours(1));
        assertThrows(ConflictException.class, () -> service.placeBid(101L, 25L, new BidRequest(110L, requestId)));
        auction.setStartTime(LocalDateTime.now().minusHours(2));
        auction.setEndTime(LocalDateTime.now().minusSeconds(1));
        assertThrows(ConflictException.class, () -> service.placeBid(101L, 25L, new BidRequest(110L, requestId)));
        verify(bids, never()).saveAndFlush(any());
    }

    @Test
    void disabledUserAndAdminCannotPlaceBid() {
        user.setStatus(UserStatus.unactive);
        assertThrows(AccessDeniedException.class, () -> service.placeBid(101L, 25L, new BidRequest(110L, requestId)));
        user.setStatus(UserStatus.active);
        user.setRole(UserRole.admin);
        assertThrows(AccessDeniedException.class, () -> service.placeBid(101L, 25L, new BidRequest(110L, requestId)));
        verify(bids, never()).saveAndFlush(any());
    }

    @Test
    void retryReturnsOriginalBidEvenAfterPause() {
        Bid previous = new Bid();
        previous.setId(5L);
        previous.setUser(user);
        previous.setAuction(auction);
        previous.setAmount(110L);
        previous.setStatus(BidStatus.SUCCESS);
        previous.setRequestId(requestId);
        when(bids.findByRequestId(requestId)).thenReturn(Optional.of(previous));
        auction.setStatus(AuctionStatus.PAUSED);
        assertEquals("Đặt giá thành công", service.placeBid(101L, 25L, new BidRequest(110L, requestId)));
        verify(bids, never()).saveAndFlush(any());
        verify(auctions, never()).saveAndFlush(any());
        assertThrows(ConflictException.class, () -> service.placeBid(101L, 25L, new BidRequest(120L, requestId)));
        verifyNoInteractions(events);
    }

    @Test
    void invalidInputAndUnauthenticatedActorAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.placeBid(0L, 25L, new BidRequest(110L, requestId)));
        assertThrows(IllegalArgumentException.class, () -> service.placeBid(101L, 25L, null));
        assertThrows(IllegalArgumentException.class, () -> service.placeBid(101L, 25L, new BidRequest(0L, requestId)));
        assertThrows(IllegalArgumentException.class, () -> service.placeBid(101L, 25L, new BidRequest(110L, null)));
        assertThrows(AccessDeniedException.class, () -> service.placeBid(101L, null, new BidRequest(110L, requestId)));
        assertThrows(AccessDeniedException.class, () -> service.placeBid(101L, 0L, new BidRequest(110L, requestId)));
        verifyNoInteractions(actor);
        verifyNoInteractions(auctions);
    }

    @Test
    void minimumPriceCannotOverflowLong() {
        auction.setCurrentPrice(Long.MAX_VALUE);
        assertThrows(ConflictException.class, () -> service.placeBid(101L, 25L, new BidRequest(Long.MAX_VALUE, requestId)));
        verify(bids, never()).saveAndFlush(any());
    }
}
