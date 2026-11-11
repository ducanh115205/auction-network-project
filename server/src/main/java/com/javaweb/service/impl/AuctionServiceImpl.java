package com.javaweb.service.impl;

import com.javaweb.customExceptions.DataNotFoundException;
import com.javaweb.customExceptions.ConflictException;
import com.javaweb.entity.Auction;
import com.javaweb.entity.Bid;
import com.javaweb.entity.Item;
import com.javaweb.entity.ItemImage;
import com.javaweb.entity.Notification;
import com.javaweb.entity.User;
import com.javaweb.enums.AuctionCommand;
import com.javaweb.enums.AuctionStatus;
import com.javaweb.model.request.AuctionCmdRequest;
import com.javaweb.model.request.AuctionRequest;
import com.javaweb.model.request.ItemRequest;
import com.javaweb.model.request.NotificationRequest;
import com.javaweb.model.response.AuctionResponse;
import com.javaweb.model.response.BidResponse;
import com.javaweb.model.response.ItemResponse;
import com.javaweb.model.response.NotificationResponse;
import com.javaweb.repository.AuctionRepository;
import com.javaweb.repository.BidRepository;
import com.javaweb.repository.ItemRepository;
import com.javaweb.repository.NotificationRepository;
import com.javaweb.repository.UserRepository;
import com.javaweb.security.SecurityContextCurrentUserProvider;
import com.javaweb.service.AuctionService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.modelmapper.ModelMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuctionServiceImpl implements AuctionService {
    private static final int MAX_PAGE_SIZE = 100;

    private final AuctionRepository auctionRepository;
    private final BidRepository bidRepository;
    private final ItemRepository itemRepository;
    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final SecurityContextCurrentUserProvider currentUserProvider;
    private final ModelMapper modelMapper;

    @Override
    @Transactional(readOnly = true)
    public List<AuctionResponse> getAuctions() {
        return auctionRepository.findAllByOrderByStartTimeDesc().stream()
                .map(this::toAuctionResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public AuctionResponse getAuctionById(Long id) {
        Auction auction = auctionRepository.findById(id)
                .orElseThrow(() -> new DataNotFoundException("Không tìm thấy phiên đấu giá"));
        return toAuctionResponse(auction);
    }

    @Override
    @Transactional
    public String createAuction(AuctionRequest request) {
        if (!request.getEndTime().isAfter(request.getStartTime())) {
            throw new IllegalArgumentException("Thời gian kết thúc phải sau thời gian bắt đầu");
        }

        Item item = itemRepository.findById(request.getItemId())
                .orElseThrow(() -> new DataNotFoundException("Không tìm thấy item"));
        if (auctionRepository.findByItemId(request.getItemId()).isPresent()) {
            throw new ConflictException("Item đã có phiên đấu giá");
        }

        Auction auction = modelMapper.map(request, Auction.class);
        auction.setId(null);
        auction.setItem(item);
        auction.setCurrentPrice(request.getStartingPrice());
        auction.setStatus(AuctionStatus.SCHEDULED);

        auctionRepository.saveAndFlush(auction);
        return "Tạo phiên đấu giá thành công";
    }

    @Override
    @Transactional
    public String startAution(Long id) {
        Auction auction = auctionRepository.findById(id)
                .orElseThrow(() -> new DataNotFoundException("Không tìm thấy phiên đấu giá"));
        auction.setStatus(AuctionStatus.ACTIVE);
        auctionRepository.saveAndFlush(auction);
        return "Bắt đầu phiên đấu giá thành công";
    }

    @Override
    @Transactional
    public String executeCommand(Long id, AuctionCmdRequest request) {
        if (request.getCommand() == null) {
            throw new IllegalArgumentException("Lệnh điều khiển không được để trống");
        }

        Auction auction = auctionRepository.findById(id)
                .orElseThrow(() -> new DataNotFoundException("Không tìm thấy phiên đấu giá"));
        LocalDateTime now = LocalDateTime.now();

        switch (request.getCommand()) {
            case PAUSE -> pauseAuction(auction, now);
            case RESUME -> resumeAuction(auction, now);
            case CANCEL -> cancelAuction(auction, request.getReason());
        }

        auctionRepository.saveAndFlush(auction);
        return "Thực hiện lệnh đấu giá thành công";
    }

    @Override
    @Transactional(readOnly = true)
    public Page<BidResponse> getMyBids(int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("Số trang không được âm");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Kích thước trang phải từ 1 đến 100");
        }

        PageRequest pageable = PageRequest.of(
                page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        return bidRepository.findByUserId(getCurrentUserId(), pageable)
                .map(this::toBidResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ItemResponse> getItems() {
        return itemRepository.findByOwnerId(getCurrentUserId()).stream()
                .map(this::toItemResponse)
                .toList();
    }

    @Override
    @Transactional
    public String createItem(ItemRequest request) {
        User owner = userRepository.findById(getCurrentUserId())
                .orElseThrow(() -> new DataNotFoundException("Không tìm thấy người tạo item"));

        Item item = new Item();
        item.setOwner(owner);
        item.setName(request.getName().trim());
        item.setQuantity(request.getQuantity());
        item.setDescription(normalizeNullable(request.getDescription()));

        if (request.getImages() != null) {
            request.getImages().forEach(imageSource -> addImage(item, imageSource.trim()));
        }

        itemRepository.saveAndFlush(item);
        return "Tạo item thành công";
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationResponse> getNotifications() {
        return notificationRepository
                .findByReceiverIdOrReceiverIsNullOrderByCreatedAtDesc(getCurrentUserId())
                .stream()
                .map(this::toNotificationResponse)
                .toList();
    }

    @Override
    @Transactional
    public String createNotification(NotificationRequest request, Long receiverId) {
        User sender = userRepository.findById(getCurrentUserId())
                .orElseThrow(() -> new DataNotFoundException("Không tìm thấy người gửi"));

        User receiver = null;
        if (receiverId != null) {
            if (receiverId <= 0) {
                throw new IllegalArgumentException("ID ngÆ°á»i nháº­n pháº£i lÃ  sá»‘ dÆ°Æ¡ng");
            }
            receiver = userRepository.findById(receiverId)
                    .orElseThrow(() -> new DataNotFoundException("Không tìm thấy người nhận"));
        }

        Notification notification = new Notification();
        notification.setSender(sender);
        notification.setReceiver(receiver);
        notification.setTitle(request.getTitle().trim());
        notification.setContent(request.getContent().trim());

        notificationRepository.saveAndFlush(notification);
        return "Tạo thông báo thành công";
    }

    private static void pauseAuction(Auction auction, LocalDateTime now) {
        requireStatus(auction, AuctionCommand.PAUSE, AuctionStatus.ACTIVE);
        auction.setStatus(AuctionStatus.PAUSED);
        auction.setPausedAt(now);
    }

    private static void resumeAuction(Auction auction, LocalDateTime now) {
        requireStatus(auction, AuctionCommand.RESUME, AuctionStatus.PAUSED);
        if (auction.getPausedAt() == null) {
            throw new ConflictException("Phiên đấu giá không có thời điểm tạm dừng");
        }

        Duration pausedDuration = Duration.between(auction.getPausedAt(), now);
        auction.setEndTime(auction.getEndTime().plus(pausedDuration));
        auction.setPausedAt(null);
        auction.setStatus(AuctionStatus.ACTIVE);
    }

    private static void cancelAuction(Auction auction, String reason) {
        if (auction.getStatus() == AuctionStatus.ENDED
                || auction.getStatus() == AuctionStatus.CANCELLED) {
            throw invalidTransition(AuctionCommand.CANCEL, auction.getStatus());
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Lý do hủy không được để trống");
        }

        auction.setStatus(AuctionStatus.CANCELLED);
        auction.setCancelReason(reason.trim());
        auction.setPausedAt(null);
        auction.setWinningUser(null);
    }

    private static void requireStatus(
            Auction auction, AuctionCommand command, AuctionStatus requiredStatus) {
        if (auction.getStatus() != requiredStatus) {
            throw invalidTransition(command, auction.getStatus());
        }
    }

    private static ConflictException invalidTransition(
            AuctionCommand command, AuctionStatus currentStatus) {
        return new ConflictException(
                "Không thể " + command + " phiên đấu giá ở trạng thái " + currentStatus);
    }

    private AuctionResponse toAuctionResponse(Auction auction) {
        AuctionResponse response = modelMapper.map(auction, AuctionResponse.class);
        response.setItem(toItemResponse(auction.getItem()));

        if (auction.getWinningUser() != null) {
            response.setWinningUserId(auction.getWinningUser().getId());
            response.setWinningUsername(auction.getWinningUser().getUsername());
        }

        return response;
    }

    private BidResponse toBidResponse(Bid bid) {
        BidResponse response = modelMapper.map(bid, BidResponse.class);
        response.setAuctionId(bid.getAuction().getId());
        response.setItemName(bid.getAuction().getItem().getName());
        return response;
    }

    private ItemResponse toItemResponse(Item item) {
        List<String> images = item.getImages().stream()
                .map(ItemImage::getImageSource)
                .toList();
        ItemResponse response = modelMapper.map(item, ItemResponse.class);
        response.setImages(images);
        return response;
    }

    private NotificationResponse toNotificationResponse(Notification notification) {
        NotificationResponse response = modelMapper.map(notification, NotificationResponse.class);
        response.setSenderId(notification.getSender().getId());
        response.setSenderUsername(notification.getSender().getUsername());
        return response;
    }

    private Long getCurrentUserId() {
        return currentUserProvider.getCurrentUserId()
                .orElseThrow(() -> new AccessDeniedException("forbidden"));
    }

    private static void addImage(Item item, String imageSource) {
        ItemImage image = new ItemImage();
        image.setItem(item);
        image.setImageSource(imageSource);
        item.getImages().add(image);
    }

    private static String normalizeNullable(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
