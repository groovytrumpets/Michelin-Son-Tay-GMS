package com.g42.platform.gms.warehouse.api.dto.response;

import com.g42.platform.gms.warehouse.domain.enums.StockEntryStatus;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class StockEntryResponse {
    private Integer entryId;
    private String entryCode;
    private Integer warehouseId;
    private String warehouseCode;
    private String warehouseName;
    private String supplierName;
    private LocalDate entryDate;
    private StockEntryStatus status;
    private String notes;

    private String delivererName;
    private String delivererPhone;
    private String licensePlate;

    private List<StockEntryItemResponse> items;
    private List<String> attachments; // danh sách URL ảnh chứng từ
    private Integer confirmedBy;
    private String confirmedByName;
    private LocalDateTime confirmedAt;
    private Integer createdBy;
    private String createdByName;
    private LocalDateTime createdAt;

    private Integer cancelledBy;
    private String cancelledByName;
    private LocalDateTime cancelledAt;
    private String cancelReason;
    /** Khác null: phiếu nhập sinh tự động từ phiếu điều chuyển nội bộ này (không phải hàng mua về). */
    private Integer sourceTransferId;
}
