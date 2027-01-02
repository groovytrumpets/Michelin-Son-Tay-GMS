package com.g42.platform.gms.estimation.app.service;

import com.g42.platform.gms.common.util.Qty;
import com.g42.platform.gms.estimation.domain.entity.EstimateItem;
import com.g42.platform.gms.estimation.domain.entity.StockAllocation;
import com.g42.platform.gms.estimation.domain.repository.EstimateItemRepository;
import com.g42.platform.gms.estimation.domain.repository.StockAllocationRepository;
import com.g42.platform.gms.marketing.service_combo.infrastructure.entity.ComboItemJpa;
import com.g42.platform.gms.marketing.service_combo.infrastructure.repository.ComboItemRepoJpa;
import com.g42.platform.gms.warehouse.app.service.inventory.InventoryService;
import com.g42.platform.gms.warehouse.app.service.serial.ItemSerialService;
import com.g42.platform.gms.warehouse.domain.enums.CatalogItemType;
import com.g42.platform.gms.warehouse.infrastructure.entity.CatalogItemJpa;
import com.g42.platform.gms.warehouse.infrastructure.repository.CatalogItemJpaRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Giữ cho lượt giữ hàng (stock_allocation RESERVED) khớp với dòng báo giá đang có.
 *
 * <p>Xuất kho đi theo lượt giữ hàng, tính tiền đi theo dòng báo giá. Sửa báo giá sau khi đã giữ
 * hàng mà lượt giữ không đổi theo thì hai bên lệch nhau: phiếu ST-BH-0019 xoá dòng ắc quy rồi vẫn
 * xuất ắc quy với giá 0đ (phiếu trống trơn), BLK_5BMUSK bán 2 cái mà kho chỉ trừ 1.
 *
 * <p>Chỉ đụng tới lượt giữ còn RESERVED và chưa nằm trong phiếu xuất nào.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EstimateHoldSyncService {

    private static final String RESERVED = "RESERVED";
    private static final String COMMITTED = "COMMITTED";
    private static final String RELEASED = "RELEASED";

    private final EstimateItemRepository estimateItemRepository;
    private final StockAllocationRepository stockAllocationRepository;
    private final InventoryService inventoryService;
    private final ComboItemRepoJpa comboItemRepoJpa;
    private final CatalogItemJpaRepo catalogItemJpaRepo;
    private final ItemSerialService itemSerialService;

    /** Một lượt giữ hàng cần có cho dòng báo giá. */
    public record PlannedHold(Integer itemId, Integer warehouseId, Integer entryItemId, BigDecimal quantity) {
    }

    /**
     * Hàng phải giữ cho một dòng báo giá: combo thì giữ từng món con (bỏ dịch vụ), dòng thường thì
     * giữ chính nó. Dòng không có kho (dịch vụ, hàng gõ tay) không giữ gì.
     */
    public List<PlannedHold> planHolds(EstimateItem line) {
        List<ComboItemJpa> comboItems = line.getItemId() == null
                ? null : comboItemRepoJpa.findAllByComboId(line.getItemId());
        if (comboItems == null || comboItems.isEmpty()) {
            return line.getWarehouseId() == null ? List.of() : List.of(new PlannedHold(
                    line.getItemId(), line.getWarehouseId(), line.getEntryItemId(), line.getQuantity()));
        }

        Integer warehouseId = line.getWarehouseId() != null ? line.getWarehouseId() : 1;
        BigDecimal comboQuantity = line.getQuantity() != null ? line.getQuantity() : BigDecimal.ONE;
        List<PlannedHold> holds = new ArrayList<>();
        for (ComboItemJpa sub : comboItems) {
            if (sub.getIncludedItemId() == null) continue;
            CatalogItemJpa catalogItem = catalogItemJpaRepo.findById(sub.getIncludedItemId()).orElse(null);
            if (catalogItem != null && catalogItem.getItemType() == CatalogItemType.SERVICE) continue;
            holds.add(new PlannedHold(
                    sub.getIncludedItemId(),
                    warehouseId,
                    sub.getEntryItemId() != null ? sub.getEntryItemId() : line.getEntryItemId(),
                    comboQuantity.multiply(BigDecimal.valueOf(sub.getQuantity() != null ? sub.getQuantity() : 1))));
        }
        return holds;
    }

    /**
     * Nhả hàng của các dòng đã bị xoá khỏi báo giá. Gọi ngay sau khi lưu báo giá để hàng về kho
     * luôn, không đợi tới lúc chốt phiếu.
     *
     * @return số lượt giữ đã nhả
     */
    @Transactional
    public int releaseRemovedLines(Integer estimateId) {
        Map<Integer, EstimateItem> lines = linesById(estimateId);
        int released = 0;
        for (Map.Entry<Integer, List<StockAllocation>> entry : openHoldsByLine(estimateId).entrySet()) {
            EstimateItem line = lines.get(entry.getKey());
            if (line != null && Boolean.TRUE.equals(line.getIsRemoved())) {
                released += release(entry.getKey(), entry.getValue());
            }
        }
        return released;
    }

    /**
     * Bỏ các lượt giữ không còn đúng với báo giá, để bước giữ hàng ngay sau đó giữ lại theo dòng
     * hiện tại: dòng đã xoá / bỏ tick thì nhả hẳn; dòng đổi sản phẩm, số lượng, kho hoặc lô thì xoá
     * lượt giữ cũ (giống updateStockAllocation — để lại bản RELEASED thì dòng đang giữ hàng lại
     * hiện thành "Trả hàng").
     *
     * @return số lượt giữ đã bỏ
     */
    @Transactional
    public int dropOutdatedHolds(Integer estimateId) {
        Map<Integer, EstimateItem> lines = linesById(estimateId);
        int dropped = 0;
        for (Map.Entry<Integer, List<StockAllocation>> entry : openHoldsByLine(estimateId).entrySet()) {
            EstimateItem line = lines.get(entry.getKey());
            List<StockAllocation> holds = entry.getValue();
            if (line == null) continue;
            if (Boolean.TRUE.equals(line.getIsRemoved()) || Boolean.FALSE.equals(line.getIsChecked())) {
                dropped += release(entry.getKey(), holds);
            } else if (!matches(planHolds(line), holds)) {
                for (StockAllocation hold : holds) {
                    inventoryService.decreaseReservedQuantity(hold.getItemId(), hold.getWarehouseId(), hold.getQuantity());
                    stockAllocationRepository.delete(hold);
                }
                dropped += holds.size();
                log.info("Báo giá {}: dòng {} đã đổi sau khi giữ hàng, giữ lại theo dòng mới", estimateId, line.getId());
            }
        }
        return dropped;
    }

    /** Các lượt giữ đang có có đúng bằng những gì dòng báo giá cần không (không kể thứ tự). */
    static boolean matches(List<PlannedHold> planned, List<StockAllocation> held) {
        List<String> wanted = planned.stream()
                .map(p -> holdKey(p.itemId(), p.warehouseId(), p.entryItemId(), p.quantity()))
                .sorted().toList();
        List<String> actual = held.stream()
                .map(h -> holdKey(h.getItemId(), h.getWarehouseId(), h.getEntryItemId(), h.getQuantity()))
                .sorted().toList();
        return wanted.equals(actual);
    }

    private static String holdKey(Integer itemId, Integer warehouseId, Integer entryItemId, BigDecimal quantity) {
        return itemId + "|" + warehouseId + "|" + entryItemId + "|" + Qty.nz(quantity).stripTrailingZeros().toPlainString();
    }

    private Map<Integer, EstimateItem> linesById(Integer estimateId) {
        return estimateItemRepository.findByEstimateId(estimateId).stream()
                .filter(line -> line.getId() != null)
                .collect(Collectors.toMap(EstimateItem::getId, line -> line, (a, b) -> a));
    }

    /** Lượt giữ còn sửa được, gom theo dòng báo giá. Dòng đã xuất / đang nằm trong phiếu xuất thì bỏ qua cả dòng. */
    private Map<Integer, List<StockAllocation>> openHoldsByLine(Integer estimateId) {
        List<StockAllocation> allocations = stockAllocationRepository.findByEstimateId(estimateId);
        Map<Integer, List<StockAllocation>> byLine = (allocations == null ? List.<StockAllocation>of() : allocations).stream()
                .filter(a -> a.getEstimateItemId() != null)
                .filter(a -> RESERVED.equals(a.getStatus()) || COMMITTED.equals(a.getStatus()))
                .collect(Collectors.groupingBy(StockAllocation::getEstimateItemId, LinkedHashMap::new, Collectors.toList()));
        byLine.values().removeIf(holds -> holds.stream()
                .anyMatch(h -> COMMITTED.equals(h.getStatus()) || h.getIssueId() != null));
        return byLine;
    }

    private int release(Integer estimateItemId, List<StockAllocation> holds) {
        for (StockAllocation hold : holds) {
            inventoryService.decreaseReservedQuantity(hold.getItemId(), hold.getWarehouseId(), hold.getQuantity());
            hold.setStatus(RELEASED);
            stockAllocationRepository.save(hold);
        }
        itemSerialService.releaseByEstimateItems(List.of(estimateItemId));
        log.info("Dòng báo giá {} đã bỏ, nhả {} lượt giữ hàng", estimateItemId, holds.size());
        return holds.size();
    }
}
