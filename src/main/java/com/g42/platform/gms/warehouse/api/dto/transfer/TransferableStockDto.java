package com.g42.platform.gms.warehouse.api.dto.transfer;

import lombok.Data;

import java.math.BigDecimal;

/** Một mặt hàng còn hàng khả dụng ở kho chuyển — nguồn cho ô tìm hàng của form điều chuyển. */
@Data
public class TransferableStockDto {
    private Integer itemId;
    private String itemName;
    private String sku;
    private String unit;
    private String itemType;
    private BigDecimal quantity;
    private BigDecimal reservedQuantity;
    /** quantity − reservedQuantity: phần được phép chuyển. */
    private BigDecimal availableQuantity;
    private String measurementType;
    private Integer decimalScale;
    private Boolean tracksSerial;
}
