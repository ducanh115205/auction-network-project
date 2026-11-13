package com.javaweb.tcpserver.event;

import com.javaweb.enums.AuctionStatus;
import java.time.Instant;
import java.time.LocalDateTime;
import lombok.NonNull;
import lombok.Value;

/** An internal event to be delivered after the business transaction commits. */
@Value
public class AuctionEvent {
    @NonNull
    AuctionEventType eventType;
    @NonNull
    Long auctionId;
    @NonNull
    Data data;
    Instant occurredAt = Instant.now();

    /** Capture these values while processing the change, before releasing its database lock. */
    @Value
    public static class Data {
        @NonNull
        Long currentPrice;
        @NonNull
        AuctionStatus status;
        Long winningUserId;
        @NonNull
        LocalDateTime endTime;
        String cancelReason;
    }
}
