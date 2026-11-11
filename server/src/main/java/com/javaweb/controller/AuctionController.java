package com.javaweb.controller;

import com.javaweb.model.request.AuctionCmdRequest;
import com.javaweb.model.request.AuctionRequest;
import com.javaweb.model.request.ItemRequest;
import com.javaweb.model.request.NotificationRequest;
import com.javaweb.model.response.AuctionResponse;
import com.javaweb.model.response.BidResponse;
import com.javaweb.model.response.ItemResponse;
import com.javaweb.model.response.NotificationResponse;
import com.javaweb.service.AuctionService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AuctionController {
    private final AuctionService auctionService;

    @GetMapping("/auctions")
    public ResponseEntity<List<AuctionResponse>> getAuctions() {
        return ResponseEntity.ok(auctionService.getAuctions());
    }

    @GetMapping("/auctions/{id}")
    public ResponseEntity<AuctionResponse> getAuctionById(@PathVariable Long id) {
        return ResponseEntity.ok(auctionService.getAuctionById(id));
    }

    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    @GetMapping("/me/bids")
    public ResponseEntity<Page<BidResponse>> getMyBids(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(auctionService.getMyBids(page, size));
    }

    @GetMapping("/me/inventory")
    public ResponseEntity<List<ItemResponse>> getItems() {
        return ResponseEntity.ok(auctionService.getItems());
    }

    @GetMapping("/me/notifications")
    public ResponseEntity<List<NotificationResponse>> getNotifications() {
        return ResponseEntity.ok(auctionService.getNotifications());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/admin/auctions")
    public ResponseEntity<String> createAuction(
            @RequestBody @Valid AuctionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(auctionService.createAuction(request));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/admin/auctions/{id}/start")
    public ResponseEntity<String> startAution(@PathVariable Long id) {
        return ResponseEntity.ok(auctionService.startAution(id));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/admin/auctions/{id}/command")
    public ResponseEntity<String> executeCommand(
            @PathVariable Long id,
            @RequestBody @Valid AuctionCmdRequest request) {
        return ResponseEntity.ok(auctionService.executeCommand(id, request));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/admin/items")
    public ResponseEntity<String> createItem(@RequestBody @Valid ItemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(auctionService.createItem(request));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/notifications")
    public ResponseEntity<String> createNotification(
            @RequestBody @Valid NotificationRequest request,
            @RequestParam(required = false) Long receiverId) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(auctionService.createNotification(request, receiverId));
    }
}
