package com.javaweb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

import com.javaweb.config.ModelMapperConfig;
import com.javaweb.customExceptions.ConflictException;
import com.javaweb.customExceptions.DataNotFoundException;
import com.javaweb.entity.Auction;
import com.javaweb.entity.Item;
import com.javaweb.entity.ItemImage;
import com.javaweb.entity.User;
import com.javaweb.enums.AuctionCommand;
import com.javaweb.enums.AuctionStatus;
import com.javaweb.model.request.AuctionCmdRequest;
import com.javaweb.model.request.AuctionRequest;
import com.javaweb.repository.AuctionRepository;
import com.javaweb.repository.BidRepository;
import com.javaweb.repository.ItemRepository;
import com.javaweb.repository.NotificationRepository;
import com.javaweb.repository.UserRepository;
import com.javaweb.security.SecurityContextCurrentUserProvider;
import com.javaweb.service.impl.AuctionServiceImpl;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class AuctionServiceImplTest {
    private final AuctionRepository auctionRepository = mock(AuctionRepository.class);
    private final BidRepository bidRepository = mock(BidRepository.class);
    private final ItemRepository itemRepository = mock(ItemRepository.class);
    private final NotificationRepository notificationRepository = mock(NotificationRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final SecurityContextCurrentUserProvider currentUserProvider =
            mock(SecurityContextCurrentUserProvider.class);
    private final AuctionServiceImpl auctionService = new AuctionServiceImpl(
            auctionRepository,
            bidRepository,
            itemRepository,
            notificationRepository,
            userRepository,
            currentUserProvider,
            new ModelMapperConfig().modelMapper(), mock(ApplicationEventPublisher.class));

    @Test
    void getAuctionsReturnsSnapshotsFromRepository() {
        Item item = new Item();
        item.setId(10L);
        item.setName("Mechanical keyboard");
        item.setQuantity(3);
        item.setDescription("New, sealed");
        ItemImage image = new ItemImage();
        image.setImageSource("https://example.test/keyboard.jpg");
        item.setImages(List.of(image));

        User winningUser = new User();
        winningUser.setId(7L);
        winningUser.setUsername("alice");

        Auction auction = new Auction();
        auction.setId(20L);
        auction.setItem(item);
        auction.setCurrentPrice(1_500_000L);
        auction.setStep(100_000L);
        auction.setWinningUser(winningUser);
        auction.setStartTime(LocalDateTime.of(2026, 11, 3, 9, 0));
        auction.setEndTime(LocalDateTime.of(2026, 11, 3, 10, 0));
        auction.setStatus(AuctionStatus.ACTIVE);

        when(auctionRepository.findAllByOrderByStartTimeDesc()).thenReturn(List.of(auction));

        var result = auctionService.getAuctions();

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().getId()).isEqualTo(20L);
        assertThat(result.getFirst().getItem().getName()).isEqualTo("Mechanical keyboard");
        assertThat(result.getFirst().getItem().getImages())
                .containsExactly("https://example.test/keyboard.jpg");
        assertThat(result.getFirst().getCurrentPrice()).isEqualTo(1_500_000L);
        assertThat(result.getFirst().getWinningUserId()).isEqualTo(7L);
        assertThat(result.getFirst().getWinningUsername()).isEqualTo("alice");
        assertThat(result.getFirst().getStatus()).isEqualTo(AuctionStatus.ACTIVE);
        verify(auctionRepository).findAllByOrderByStartTimeDesc();
    }

    @Test
    void getAuctionsReturnsNullWinnerWhenNoBidExists() {
        Item item = new Item();
        item.setId(10L);
        item.setName("Mechanical keyboard");

        Auction auction = new Auction();
        auction.setId(20L);
        auction.setItem(item);
        auction.setStatus(AuctionStatus.SCHEDULED);

        when(auctionRepository.findAllByOrderByStartTimeDesc()).thenReturn(List.of(auction));

        var response = auctionService.getAuctions().getFirst();

        assertThat(response.getWinningUserId()).isNull();
        assertThat(response.getWinningUsername()).isNull();
    }

    @Test
    void getAuctionsReturnsEmptyListWhenNoAuctionExists() {
        when(auctionRepository.findAllByOrderByStartTimeDesc()).thenReturn(List.of());

        assertThat(auctionService.getAuctions()).isEmpty();
        verify(auctionRepository).findAllByOrderByStartTimeDesc();
    }

    @Test
    void getAuctionByIdReturnsInitialSnapshot() {
        Item item = new Item();
        item.setId(10L);
        item.setName("Mechanical keyboard");
        item.setQuantity(1);

        Auction auction = new Auction();
        auction.setId(20L);
        auction.setItem(item);
        auction.setCurrentPrice(1_500_000L);
        auction.setStep(100_000L);
        auction.setStatus(AuctionStatus.ACTIVE);

        when(auctionRepository.findById(20L)).thenReturn(Optional.of(auction));

        var response = auctionService.getAuctionById(20L);

        assertThat(response.getId()).isEqualTo(20L);
        assertThat(response.getItem().getId()).isEqualTo(10L);
        assertThat(response.getCurrentPrice()).isEqualTo(1_500_000L);
        assertThat(response.getStep()).isEqualTo(100_000L);
        assertThat(response.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
        verify(auctionRepository).findById(20L);
    }

    @Test
    void getAuctionByIdRejectsUnknownAuction() {
        when(auctionRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> auctionService.getAuctionById(999L))
                .isInstanceOf(DataNotFoundException.class)
                .hasMessage("Không tìm thấy phiên đấu giá");
        verify(auctionRepository).findById(999L);
    }

    @Test
    void createAuctionCreatesScheduledAuction() {
        Item item = new Item();
        item.setId(10L);
        item.setName("Mechanical keyboard");
        item.setQuantity(1);
        LocalDateTime startTime = LocalDateTime.now().plusDays(1);
        LocalDateTime endTime = startTime.plusHours(2);
        AuctionRequest request = new AuctionRequest(
                10L, 1_000_000L, 100_000L, startTime, endTime);

        when(itemRepository.findById(10L)).thenReturn(Optional.of(item));
        when(auctionRepository.findByItemId(10L)).thenReturn(Optional.empty());
        when(auctionRepository.saveAndFlush(any(Auction.class))).thenAnswer(invocation -> {
            Auction saved = invocation.getArgument(0);
            assertThat(saved.getId()).isNull();
            saved.setId(20L);
            return saved;
        });

        var response = auctionService.createAuction(request);

        ArgumentCaptor<Auction> captor = ArgumentCaptor.forClass(Auction.class);
        verify(auctionRepository).saveAndFlush(captor.capture());
        Auction saved = captor.getValue();
        assertThat(saved.getItem()).isSameAs(item);
        assertThat(saved.getCurrentPrice()).isEqualTo(1_000_000L);
        assertThat(saved.getStep()).isEqualTo(100_000L);
        assertThat(saved.getStartTime()).isEqualTo(startTime);
        assertThat(saved.getEndTime()).isEqualTo(endTime);
        assertThat(saved.getStatus()).isEqualTo(AuctionStatus.SCHEDULED);
        assertThat(response).isEqualTo("Tạo phiên đấu giá thành công");
    }

    @Test
    void createAuctionRejectsEndTimeBeforeStartTime() {
        LocalDateTime startTime = LocalDateTime.now().plusDays(2);
        AuctionRequest request = new AuctionRequest(
                10L, 1_000_000L, 100_000L, startTime, startTime.minusHours(1));

        assertThatThrownBy(() -> auctionService.createAuction(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Thời gian kết thúc phải sau thời gian bắt đầu");
    }

    @Test
    void createAuctionRejectsUnknownItem() {
        LocalDateTime startTime = LocalDateTime.now().plusDays(1);
        AuctionRequest request = new AuctionRequest(
                999L, 1_000_000L, 100_000L, startTime, startTime.plusHours(2));
        when(itemRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> auctionService.createAuction(request))
                .isInstanceOf(DataNotFoundException.class)
                .hasMessage("Không tìm thấy item");
    }

    @Test
    void createAuctionRejectsItemAlreadyInAuction() {
        Item item = new Item();
        item.setId(10L);
        Auction existingAuction = new Auction();
        LocalDateTime startTime = LocalDateTime.now().plusDays(1);
        AuctionRequest request = new AuctionRequest(
                10L, 1_000_000L, 100_000L, startTime, startTime.plusHours(2));

        when(itemRepository.findById(10L)).thenReturn(Optional.of(item));
        when(auctionRepository.findByItemId(10L)).thenReturn(Optional.of(existingAuction));

        assertThatThrownBy(() -> auctionService.createAuction(request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Item đã có phiên đấu giá");
    }

    @Test
    void executePauseCommandPausesActiveAuction() {
        Auction auction = auctionWithStatus(AuctionStatus.ACTIVE);
        when(auctionRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(auction));
        when(auctionRepository.saveAndFlush(auction)).thenReturn(auction);

        var response = auctionService.executeCommand(
                20L, new AuctionCmdRequest(AuctionCommand.PAUSE, null));

        assertThat(auction.getStatus()).isEqualTo(AuctionStatus.PAUSED);
        assertThat(auction.getPausedAt()).isNotNull();
        assertThat(response).isEqualTo("Thực hiện lệnh đấu giá thành công");
        verify(auctionRepository).saveAndFlush(auction);
    }

    @Test
    void executeResumeCommandExtendsEndTimeByPausedDuration() {
        Auction auction = auctionWithStatus(AuctionStatus.PAUSED);
        LocalDateTime oldEndTime = LocalDateTime.now().plusHours(1);
        auction.setEndTime(oldEndTime);
        auction.setPausedAt(LocalDateTime.now().minusMinutes(30));
        when(auctionRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(auction));
        when(auctionRepository.saveAndFlush(auction)).thenReturn(auction);

        var response = auctionService.executeCommand(
                20L, new AuctionCmdRequest(AuctionCommand.RESUME, null));

        assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
        assertThat(auction.getPausedAt()).isNull();
        assertThat(auction.getEndTime()).isAfter(oldEndTime.plusMinutes(29));
        assertThat(response).isEqualTo("Thực hiện lệnh đấu giá thành công");
    }

    @Test
    void executeCancelCommandCancelsAuctionAndClearsWinner() {
        Auction auction = auctionWithStatus(AuctionStatus.ACTIVE);
        User winner = new User();
        winner.setId(7L);
        auction.setWinningUser(winner);
        when(auctionRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(auction));
        when(auctionRepository.saveAndFlush(auction)).thenReturn(auction);

        var response = auctionService.executeCommand(
                20L, new AuctionCmdRequest(AuctionCommand.CANCEL, "  Sai thông tin item  "));

        assertThat(auction.getStatus()).isEqualTo(AuctionStatus.CANCELLED);
        assertThat(auction.getCancelReason()).isEqualTo("Sai thông tin item");
        assertThat(auction.getWinningUser()).isNull();
        assertThat(response).isEqualTo("Thực hiện lệnh đấu giá thành công");
    }

    @Test
    void executeCommandRejectsInvalidTransition() {
        Auction auction = auctionWithStatus(AuctionStatus.SCHEDULED);
        when(auctionRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(auction));

        assertThatThrownBy(() -> auctionService.executeCommand(
                20L, new AuctionCmdRequest(AuctionCommand.PAUSE, null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("PAUSE")
                .hasMessageContaining("SCHEDULED");
    }

    @Test
    void executeCancelCommandRequiresReason() {
        Auction auction = auctionWithStatus(AuctionStatus.ACTIVE);
        when(auctionRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(auction));

        assertThatThrownBy(() -> auctionService.executeCommand(
                20L, new AuctionCmdRequest(AuctionCommand.CANCEL, " ")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Lý do hủy không được để trống");
    }

    private static Auction auctionWithStatus(AuctionStatus status) {
        Item item = new Item();
        item.setId(10L);
        item.setName("Mechanical keyboard");
        item.setQuantity(1);

        Auction auction = new Auction();
        auction.setId(20L);
        auction.setItem(item);
        auction.setCurrentPrice(1_000_000L);
        auction.setStep(100_000L);
        auction.setStartTime(LocalDateTime.now().minusHours(1));
        auction.setEndTime(LocalDateTime.now().plusHours(1));
        auction.setStatus(status);
        return auction;
    }
}
