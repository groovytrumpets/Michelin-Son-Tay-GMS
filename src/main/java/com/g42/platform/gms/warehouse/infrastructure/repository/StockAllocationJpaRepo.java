package com.g42.platform.gms.warehouse.infrastructure.repository;

import com.g42.platform.gms.warehouse.domain.enums.AllocationStatus;
import com.g42.platform.gms.warehouse.infrastructure.entity.StockAllocationJpa;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface StockAllocationJpaRepo extends JpaRepository<StockAllocationJpa, Integer> {

    List<StockAllocationJpa> findByServiceTicketIdAndStatus(Integer serviceTicketId, AllocationStatus status);

    List<StockAllocationJpa> findByServiceTicketId(Integer serviceTicketId);

    List<StockAllocationJpa> findByServiceTicketIdAndWarehouseIdAndStatus(Integer serviceTicketId, Integer warehouseId, AllocationStatus status);

    List<StockAllocationJpa> findByIssueIdAndStatus(Integer issueId, AllocationStatus status);

    List<StockAllocationJpa> findByEstimateItemId(Integer estimateItemId);

    @Query("SELECT SUM(a.quantity) FROM StockAllocationJpa a WHERE a.warehouseId = :warehouseId AND a.itemId = :itemId AND a.status = 'RESERVED'")
    Integer sumReservedQuantity(@Param("warehouseId") Integer warehouseId, @Param("itemId") Integer itemId);

    /**
     * Phần đang giữ hàng (RESERVED) đã ghim vào từng lô của một mặt hàng trong một kho:
     * mỗi dòng là {entryItemId, tổng số lượng giữ}. Điều chuyển kho không lấy phần này của lô
     * đi, để lúc xuất cho phiếu đang giữ, lô đã ghim vẫn còn hàng.
     */
    @Query("SELECT a.entryItemId, SUM(a.quantity) FROM StockAllocationJpa a "
            + "WHERE a.warehouseId = :warehouseId AND a.itemId = :itemId AND a.status = 'RESERVED' "
            + "AND a.entryItemId IS NOT NULL GROUP BY a.entryItemId")
    List<Object[]> sumReservedByLot(@Param("warehouseId") Integer warehouseId, @Param("itemId") Integer itemId);
}
