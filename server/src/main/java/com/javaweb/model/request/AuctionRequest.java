package com.javaweb.model.request;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AuctionRequest {
    @NotNull(message = "ID item không được để trống")
    @Positive(message = "ID item phải là số dương")
    private Long itemId;

    @NotNull(message = "Giá khởi điểm không được để trống")
    @Positive(message = "Giá khởi điểm phải là số dương")
    private Long startingPrice;

    @NotNull(message = "Bước giá không được để trống")
    @Positive(message = "Bước giá phải là số dương")
    private Long step;

    @NotNull(message = "Thời gian bắt đầu không được để trống")
    @Future(message = "Thời gian bắt đầu phải ở tương lai")
    private LocalDateTime startTime;

    @NotNull(message = "Thời gian kết thúc không được để trống")
    @Future(message = "Thời gian kết thúc phải ở tương lai")
    private LocalDateTime endTime;
}
