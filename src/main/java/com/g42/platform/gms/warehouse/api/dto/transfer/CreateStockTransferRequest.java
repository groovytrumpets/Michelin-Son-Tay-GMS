package com.g42.platform.gms.warehouse.api.dto.transfer;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Lập phiếu điều chuyển — xác nhận luôn, không có bước nháp. */
@Data
public class CreateStockTransferRequest {

    @NotNull(message = "Chưa chọn kho chuyển")
    private Integer fromWarehouseId;

    @NotNull(message = "Chưa chọn kho nhận")
    private Integer toWarehouseId;

    /** Ngày chuyển in trên phiếu — bỏ trống là hôm nay. */
    private LocalDate transferDate;

    @Size(max = 255)
    private String delivererName;

    @Size(max = 255)
    private String receiverName;

    @Size(max = 2000)
    private String notes;

    @NotEmpty(message = "Phiếu điều chuyển chưa có mặt hàng nào")
    @Valid
    private List<Line> items;

    @Data
    public static class Line {
        @NotNull(message = "Thiếu mặt hàng")
        private Integer itemId;

        /** Số lượng theo đơn vị tồn kho. Hàng theo dõi serial thì lấy theo số serial đã chọn. */
        private BigDecimal quantity;

        /** Serial cụ thể (item_serial.serial_id) — bắt buộc với hàng theo dõi serial. */
        private List<Integer> serialIds;

        @Size(max = 255)
        private String notes;
    }
}
