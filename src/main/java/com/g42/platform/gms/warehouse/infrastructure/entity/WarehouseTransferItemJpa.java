package com.g42.platform.gms.warehouse.infrastructure.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;

/**
 * Một dòng của phiếu điều chuyển: một phần của MỘT lô gốc ở kho chuyển đã sang MỘT lô mới ở kho
 * nhận. Một mặt hàng lấy từ nhiều lô (FIFO) thì có nhiều dòng; màn hình / bản in gộp theo mặt hàng.
 */
@Entity
@Table(name = "warehouse_transfer_item")
@Data
public class WarehouseTransferItemJpa {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "transfer_item_id")
    private Integer transferItemId;

    @Column(name = "transfer_id", nullable = false)
    private Integer transferId;

    @Column(name = "item_id", nullable = false)
    private Integer itemId;

    @Column(name = "quantity", nullable = false)
    private BigDecimal quantity;

    /** Lô gốc ở kho chuyển; null khi lô đã lệch tồn từ trước nên phần này không có lô để trừ. */
    @Column(name = "source_entry_item_id")
    private Integer sourceEntryItemId;

    /** Lô mới ở kho nhận. */
    @Column(name = "target_entry_item_id")
    private Integer targetEntryItemId;

    @Column(name = "import_price", precision = 12, scale = 2)
    private BigDecimal importPrice;

    /** Mảng JSON số serial đã chuyển cùng dòng này. */
    @Column(name = "serial_codes", columnDefinition = "TEXT")
    private String serialCodes;

    @Column(name = "notes")
    private String notes;
}
