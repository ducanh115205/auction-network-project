package com.javaweb.model.response;

import com.javaweb.enums.BidStatus;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class BidResponse {
    private Long id;
    private Long auctionId;
    private String itemName;
    private Long amount;
    private BidStatus status;
    private LocalDateTime createdAt;
    private UUID requestId;
}
