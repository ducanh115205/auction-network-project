package com.javaweb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.javaweb.config.ModelMapperConfig;
import com.javaweb.entity.Auction;
import com.javaweb.entity.Bid;
import com.javaweb.entity.Item;
import com.javaweb.enums.BidStatus;
import com.javaweb.repository.BidRepository;
import com.javaweb.repository.AuctionRepository;
import com.javaweb.repository.ItemRepository;
import com.javaweb.repository.NotificationRepository;
import com.javaweb.repository.UserRepository;
import com.javaweb.security.SecurityContextCurrentUserProvider;
import com.javaweb.service.impl.AuctionServiceImpl;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;

class BidServiceImplTest {
    private final BidRepository bidRepository = mock(BidRepository.class);
    private final SecurityContextCurrentUserProvider currentUserProvider =
            mock(SecurityContextCurrentUserProvider.class);
    private final AuctionServiceImpl bidService = new AuctionServiceImpl(
            mock(AuctionRepository.class), bidRepository, mock(ItemRepository.class),
            mock(NotificationRepository.class), mock(UserRepository.class), currentUserProvider,
            new ModelMapperConfig().modelMapper(), mock(ApplicationEventPublisher.class));

    @Test
    void getMyBidsReturnsCurrentUserBidsNewestFirst() {
        Item item = new Item();
        item.setId(10L);
        item.setName("Mechanical keyboard");
        Auction auction = new Auction();
        auction.setId(20L);
        auction.setItem(item);
        Bid bid = new Bid();
        bid.setId(30L);
        bid.setAuction(auction);
        bid.setAmount(1_500_000L);
        bid.setStatus(BidStatus.SUCCESS);
        bid.setCreatedAt(LocalDateTime.of(2026, 11, 3, 10, 0));
        bid.setRequestId(UUID.fromString("29dc825f-7f91-48b0-b62f-28a25da75a07"));

        when(currentUserProvider.getCurrentUserId()).thenReturn(Optional.of(7L));
        when(bidRepository.findByUserId(
                org.mockito.ArgumentMatchers.eq(7L),
                org.mockito.ArgumentMatchers.any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(bid)));

        var result = bidService.getMyBids(0, 20);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().getFirst().getAuctionId()).isEqualTo(20L);
        assertThat(result.getContent().getFirst().getItemName())
                .isEqualTo("Mechanical keyboard");
        assertThat(result.getContent().getFirst().getAmount()).isEqualTo(1_500_000L);
        assertThat(result.getContent().getFirst().getStatus()).isEqualTo(BidStatus.SUCCESS);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(bidRepository).findByUserId(org.mockito.ArgumentMatchers.eq(7L), captor.capture());
        assertThat(captor.getValue().getPageNumber()).isZero();
        assertThat(captor.getValue().getPageSize()).isEqualTo(20);
        assertThat(captor.getValue().getSort().getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void getMyBidsRejectsInvalidPagination() {
        assertThatThrownBy(() -> bidService.getMyBids(-1, 20))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Số trang không được âm");
        assertThatThrownBy(() -> bidService.getMyBids(0, 101))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Kích thước trang phải từ 1 đến 100");
    }

    @Test
    void getMyBidsRequiresCurrentUser() {
        when(currentUserProvider.getCurrentUserId()).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bidService.getMyBids(0, 20))
                .isInstanceOf(AccessDeniedException.class);
    }
}
