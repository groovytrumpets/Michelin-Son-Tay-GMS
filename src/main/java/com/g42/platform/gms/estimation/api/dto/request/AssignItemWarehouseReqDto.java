package com.g42.platform.gms.estimation.api.dto.request;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Chốt kho xuất hàng cho một dòng báo giá đã lưu.
 *
 * <p>Báo giá được lập trên tồn kho toàn hệ thống, chưa cần biết hàng nằm ở kho nào; tới bước xác
 * nhận báo giá (hoặc giữ hàng ở màn bán linh kiện / đặt lịch) người dùng mới chọn kho cho từng
 * dòng. Mỗi kho sau đó thành một phiếu xuất riêng khi "Yêu cầu xuất kho".
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AssignItemWarehouseReqDto {
    private Integer estimateItemId;
    private Integer warehouseId;
    /** Lô chỉ định trong kho đó; để trống thì lúc xuất kho tự lấy theo FIFO. */
    private Integer entryItemId;
}
