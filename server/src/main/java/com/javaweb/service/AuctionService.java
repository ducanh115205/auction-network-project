package com.javaweb.service;

import com.javaweb.model.request.AuctionCmdRequest;
import com.javaweb.model.request.AuctionRequest;
import com.javaweb.model.request.BidRequest;
import com.javaweb.model.request.ItemRequest;
import com.javaweb.model.request.NotificationRequest;
import com.javaweb.model.response.AuctionResponse;
import com.javaweb.model.response.BidResponse;
import com.javaweb.model.response.ItemResponse;
import com.javaweb.model.response.NotificationResponse;
import java.util.List;
import org.springframework.data.domain.Page;

public interface AuctionService {
    List<AuctionResponse> getAuctions();

    AuctionResponse getAuctionById(Long id);

    String createAuction(AuctionRequest request);

    String startAution(Long id);

    String executeCommand(Long id, AuctionCmdRequest request);

    String placeBid(Long auctionId, Long userId, BidRequest request);

    String closeExpiredAuctions();

    Page<BidResponse> getMyBids(int page, int size);

    List<ItemResponse> getItems();

    String createItem(ItemRequest request);

    List<NotificationResponse> getNotifications();

    String createNotification(NotificationRequest request, Long receiverId);
}
