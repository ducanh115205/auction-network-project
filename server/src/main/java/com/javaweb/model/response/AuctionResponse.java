package com.javaweb.model.response;

import com.javaweb.enums.AuctionStatus;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AuctionResponse {
    private Long id;
    private ItemResponse item;
    private Long currentPrice;
    private Long step;
    private Long winningUserId;
    private String winningUsername;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private AuctionStatus status;
}
