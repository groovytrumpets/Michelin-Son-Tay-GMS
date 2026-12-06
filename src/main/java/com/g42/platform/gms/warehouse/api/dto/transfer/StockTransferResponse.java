package com.g42.platform.gms.warehouse.api.dto.transfer;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class StockTransferResponse {
    private Integer transferId;
    private String transferCode;
    private String status;
    private LocalDate transferDate;

    private Integer fromWarehouseId;
    private String fromWarehouseName;
    private String fromWarehouseCode;
    private String fromWarehouseAddress;

    private Integer toWarehouseId;
    private String toWarehouseName;
    private String toWarehouseCode;
    private String toWarehouseAddress;

    private String delivererName;
    private String receiverName;
    private String notes;

    /** Phiếu nhập tự sinh ở kho nhận (chứa các lô mới). */
    private Integer targetEntryId;
    private String targetEntryCode;

    private Integer createdBy;
    private String createdByName;
    private LocalDateTime createdAt;

    /** Số mặt hàng và tổng số lượng — cho danh sách. */
    private int itemCount;
    private BigDecimal totalQuantity;
    /** Tổng giá trị theo giá nhập của lô gốc. */
    private BigDecimal totalValue;

    /** Gộp theo mặt hàng (đã cộng các lô). */
    private List<Item> items = new ArrayList<>();

    @Data
    public static class Item {
        private Integer itemId;
        private String itemName;
        private String sku;
        private String unit;
        private BigDecimal quantity;
        /** Giá nhập bình quân của phần đã chuyển (theo lô gốc). */
        private BigDecimal importPrice;
        private BigDecimal amount;
        private List<String> serialCodes = new ArrayList<>();
        private String notes;
        private List<Lot> lots = new ArrayList<>();
    }

    @Data
    public static class Lot {
        private Integer sourceEntryItemId;
        private String sourceEntryCode;
        private Integer targetEntryItemId;
        private BigDecimal quantity;
        private BigDecimal importPrice;
    }
}
