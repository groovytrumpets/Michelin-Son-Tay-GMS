package com.g42.platform.gms.warehouse.infrastructure.repository;

import com.g42.platform.gms.warehouse.infrastructure.entity.WarehouseTransferJpa;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface WarehouseTransferJpaRepo extends JpaRepository<WarehouseTransferJpa, Integer> {

    /** Mã phiếu trong ngày (CK-yyyyMMdd-%) — để đánh số tiếp theo từ DB, không đếm trong RAM. */
    @Query("SELECT t.transferCode FROM WarehouseTransferJpa t WHERE t.transferCode LIKE CONCAT(:prefix, '%')")
    List<String> findCodesByPrefix(@Param("prefix") String prefix);

    boolean existsByTransferCode(String transferCode);

    /**
     * Danh sách phiếu: lọc theo kho (chuyển HOẶC nhận), kho chuyển, kho nhận, khoảng ngày và mã /
     * ghi chú / người giao nhận. Tham số null = bỏ qua điều kiện đó.
     */
    @Query("""
            SELECT t FROM WarehouseTransferJpa t
            WHERE (:warehouseId IS NULL OR t.fromWarehouseId = :warehouseId OR t.toWarehouseId = :warehouseId)
              AND (:fromWarehouseId IS NULL OR t.fromWarehouseId = :fromWarehouseId)
              AND (:toWarehouseId IS NULL OR t.toWarehouseId = :toWarehouseId)
              AND (:fromDate IS NULL OR t.transferDate >= :fromDate)
              AND (:toDate IS NULL OR t.transferDate <= :toDate)
              AND (:search IS NULL
                   OR LOWER(t.transferCode) LIKE :search
                   OR LOWER(COALESCE(t.notes, '')) LIKE :search
                   OR LOWER(COALESCE(t.delivererName, '')) LIKE :search
                   OR LOWER(COALESCE(t.receiverName, '')) LIKE :search)
            """)
    Page<WarehouseTransferJpa> search(@Param("warehouseId") Integer warehouseId,
                                      @Param("fromWarehouseId") Integer fromWarehouseId,
                                      @Param("toWarehouseId") Integer toWarehouseId,
                                      @Param("fromDate") LocalDate fromDate,
                                      @Param("toDate") LocalDate toDate,
                                      @Param("search") String search,
                                      Pageable pageable);
}
