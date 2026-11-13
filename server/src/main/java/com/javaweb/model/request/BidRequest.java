package com.javaweb.model.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class BidRequest {
    @NotNull(message = "Số tiền đặt giá không được để trống")
    @Positive(message = "Số tiền đặt giá phải là số dương")
    private Long amount;

    // TCP command handler lấy từ requestId ở envelope, không tạo ID mới khi retry cùng bid.
    @NotNull(message = "Mã yêu cầu đặt giá không được để trống")
    private UUID requestId;
}
