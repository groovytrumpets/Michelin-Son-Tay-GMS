package com.g42.platform.gms.warehouse.infrastructure.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Phiếu điều chuyển nội bộ giữa hai kho (Liquibase 058).
 *
 * <p>Tạo ra là đã chuyển xong (status = COMPLETED): kho chuyển bị trừ tồn + trừ lô, kho nhận
 * được cộng tồn + lô mới nằm trong phiếu nhập {@link #targetEntryId} sinh tự động. Không dùng
 * lại bảng {@code stock_transfer} cũ (xem chú thích trong 058-warehouse-transfer.yaml).
 */
@Entity
@Table(name = "warehouse_transfer")
@Data
public class WarehouseTransferJpa {

    public static final String STATUS_COMPLETED = "COMPLETED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "transfer_id")
    private Integer transferId;

    @Column(name = "transfer_code", length = 30, nullable = false, unique = true)
    private String transferCode;

    @Column(name = "from_warehouse_id", nullable = false)
    private Integer fromWarehouseId;

    @Column(name = "to_warehouse_id", nullable = false)
    private Integer toWarehouseId;

    @Column(name = "status", length = 20, nullable = false)
    private String status = STATUS_COMPLETED;

    @Column(name = "transfer_date", nullable = false)
    private LocalDate transferDate;

    @Column(name = "deliverer_name")
    private String delivererName;

    @Column(name = "receiver_name")
    private String receiverName;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    /** Phiếu nhập CONFIRMED tự sinh ở kho nhận, chứa các lô mới. */
    @Column(name = "target_entry_id")
    private Integer targetEntryId;

    @Column(name = "created_by", nullable = false)
    private Integer createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        if (status == null) status = STATUS_COMPLETED;
    }
}
