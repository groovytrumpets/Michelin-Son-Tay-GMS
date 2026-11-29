package com.g42.platform.gms.warehouse.app.service.returns;

import com.g42.platform.gms.common.util.Qty;
import com.g42.platform.gms.warehouse.domain.entity.StockEntry;
import com.g42.platform.gms.warehouse.domain.entity.StockEntryItem;
import com.g42.platform.gms.warehouse.domain.enums.StockEntryStatus;
import com.g42.platform.gms.warehouse.domain.repository.StockEntryRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Giữ lô khớp với tồn kho khi xác nhận phiếu hoàn.
 *
 * <p>Quy tắc của cả hệ thống: {@code inventory.quantity} của một (kho, mặt hàng) phải bằng tổng
 * {@code remaining_quantity} của các lô thuộc phiếu nhập CONFIRMED <b>trong chính kho đó</b>; giá vốn
 * và FIFO đều đọc từ lô. Trước đây {@code ReturnEntryService.confirm} làm lệch theo ba cách:
 * <ul>
 *   <li>hàng lỗi vào kho hàng lỗi nhưng lại cộng lô gốc ở kho cũ (kho cũ thừa lô, kho lỗi có tồn mà không có lô);</li>
 *   <li>trả nhà cung cấp trừ tồn nhưng lại CỘNG lô;</li>
 *   <li>hàng đổi cấp cho khách trừ tồn nhưng lại CỘNG lô.</li>
 * </ul>
 * Lớp này làm phần lô sao cho mọi lần cộng / trừ tồn đều có lần cộng / trừ lô tương ứng, cùng kho,
 * cùng chiều, cùng số lượng.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReturnLotSync {

    /** Nhà cung cấp quy ước của phiếu nhập sinh tự động khi hàng trả về kho không có lô gốc. */
    static final String RETURN_SUPPLIER = "Hàng khách trả lại";

    private final StockEntryRepo stockEntryRepo;

    /** Trạng thái dùng chung trong một lần xác nhận phiếu hoàn. */
    public static final class Session {
        final String returnCode;
        final Integer staffId;
        /** kho → phiếu nhập tự sinh để chứa lô hàng trả (một phiếu mỗi kho mỗi phiếu hoàn). */
        final Map<Integer, StockEntry> entryByWarehouse = new HashMap<>();
        /** lô → kho của lô (đọc một lần). */
        final Map<Integer, Integer> warehouseByLot = new HashMap<>();

        public Session(String returnCode, Integer staffId) {
            this.returnCode = returnCode;
            this.staffId = staffId;
        }
    }

    /**
     * Hàng về kho: cộng {@code quantity} vào một lô của {@code warehouseId}.
     *
     * <p>Lô gốc nằm đúng kho đó thì cộng thẳng vào lô gốc (giữ thứ tự FIFO và giá vốn). Ngược lại —
     * hàng lỗi về kho hàng lỗi, hoặc dòng hoàn không gắn lô — tạo lô mới trong kho đó, giá nhập
     * lấy theo lô gốc (hoặc lô gần nhất) để giá vốn không về 0.
     *
     * @param fallbackPriceWarehouseId kho để tìm giá nhập khi dòng không gắn lô gốc
     * @return lô đã được cộng
     */
    public Integer stockIn(Session session, Integer warehouseId, Integer itemId, Integer sourceLotId,
                           BigDecimal quantity, Integer fallbackPriceWarehouseId) {
        BigDecimal qty = Qty.nz(quantity);
        if (qty.signum() <= 0) return sourceLotId;

        Optional<StockEntryItem> sourceLot = sourceLotId != null ? stockEntryRepo.findItemById(sourceLotId) : Optional.empty();
        if (sourceLot.isPresent() && Objects.equals(warehouseOfLot(session, sourceLot.get()), warehouseId)) {
            stockEntryRepo.increaseRemainingQuantity(sourceLotId, qty);
            return sourceLotId;
        }

        StockEntryItem priceRef = sourceLot
                .or(() -> stockEntryRepo.findLatestLot(warehouseId, itemId))
                .or(() -> fallbackPriceWarehouseId != null
                        ? stockEntryRepo.findLatestLot(fallbackPriceWarehouseId, itemId) : Optional.empty())
                .orElse(null);

        StockEntry entry = returnEntryOf(session, warehouseId);
        StockEntryItem lot = new StockEntryItem();
        lot.setEntryId(entry.getEntryId());
        lot.setItemId(itemId);
        lot.setQuantity(qty);
        lot.setRemainingQuantity(qty);
        lot.setImportPrice(priceRef != null && priceRef.getImportPrice() != null ? priceRef.getImportPrice() : BigDecimal.ZERO);
        lot.setMarkupMultiplier(priceRef != null && priceRef.getMarkupMultiplier() != null ? priceRef.getMarkupMultiplier() : BigDecimal.ONE);
        lot.setMarkupMultiplierWholesale(priceRef != null ? priceRef.getMarkupMultiplierWholesale() : null);
        lot.setNotes(sourceLotId != null
                ? "Hàng trả lại của phiếu hoàn " + session.returnCode + ", lô gốc #" + sourceLotId
                : "Hàng trả lại của phiếu hoàn " + session.returnCode);
        return stockEntryRepo.saveItem(lot).getEntryItemId();
    }

    /**
     * Hàng ra khỏi kho: trừ {@code quantity} khỏi các lô của {@code warehouseId} — lô chỉ định trước
     * (nếu nằm đúng kho), rồi FIFO các lô còn lại. Lô không đủ (dữ liệu đã lệch từ trước) thì trừ
     * được bao nhiêu hay bấy nhiêu và ghi cảnh báo, không chặn nghiệp vụ.
     *
     * @return số lượng thực sự đã trừ khỏi lô
     */
    public BigDecimal stockOut(Session session, Integer warehouseId, Integer itemId, Integer preferredLotId,
                               BigDecimal quantity) {
        BigDecimal need = Qty.nz(quantity);
        if (need.signum() <= 0) return BigDecimal.ZERO;

        List<StockEntryItem> order = new ArrayList<>();
        if (preferredLotId != null) {
            stockEntryRepo.findItemById(preferredLotId)
                    .filter(lot -> Objects.equals(warehouseOfLot(session, lot), warehouseId))
                    .ifPresent(order::add);
        }
        for (StockEntryItem lot : stockEntryRepo.findFifoLots(warehouseId, itemId)) {
            if (!Objects.equals(lot.getEntryItemId(), preferredLotId)) order.add(lot);
        }

        BigDecimal removed = BigDecimal.ZERO;
        for (StockEntryItem lot : order) {
            BigDecimal left = need.subtract(removed);
            if (left.signum() <= 0) break;
            BigDecimal take = Qty.min(Qty.nz(lot.getRemainingQuantity()), left);
            if (take.signum() <= 0) continue;
            // UPDATE có điều kiện remaining >= take: bị phiên khác trừ mất trước thì bỏ qua lô này
            if (stockEntryRepo.decreaseRemainingQuantity(lot.getEntryItemId(), take) > 0) {
                removed = removed.add(take);
            }
        }
        if (Qty.lt(removed, need)) {
            log.warn("Phiếu hoàn {}: kho {} mặt hàng {} cần trừ {} khỏi lô nhưng lô chỉ còn {} — tồn kho và lô đã lệch từ trước",
                    session.returnCode, warehouseId, itemId, Qty.text(need), Qty.text(removed));
        }
        return removed;
    }

    private Integer warehouseOfLot(Session session, StockEntryItem lot) {
        if (lot.getEntryId() == null) return null;
        return session.warehouseByLot.computeIfAbsent(lot.getEntryItemId(), id -> stockEntryRepo
                .findEntryById(lot.getEntryId()).map(StockEntry::getWarehouseId).orElse(null));
    }

    /**
     * Phiếu nhập CONFIRMED chứa lô hàng trả của một kho. Phải CONFIRMED thì lô mới lọt vào truy vấn
     * FIFO (findFifoLots chỉ đọc phiếu CONFIRMED) — cùng cách làm với lô điều chỉnh ở CatalogItemService.
     */
    private StockEntry returnEntryOf(Session session, Integer warehouseId) {
        return session.entryByWarehouse.computeIfAbsent(warehouseId, wid -> {
            LocalDateTime now = LocalDateTime.now();
            StockEntry entry = new StockEntry();
            entry.setEntryCode(nextEntryCode(session.returnCode + "-K" + wid));
            entry.setWarehouseId(wid);
            entry.setSupplierName(RETURN_SUPPLIER);
            entry.setEntryDate(LocalDate.now());
            entry.setStatus(StockEntryStatus.CONFIRMED);
            entry.setNotes("Sinh tự động khi xác nhận phiếu hoàn " + session.returnCode
                    + " — hàng trả về kho này không có lô gốc trong kho");
            entry.setCreatedBy(session.staffId);
            entry.setConfirmedBy(session.staffId);
            entry.setConfirmedAt(now);
            entry.setCreatedAt(now);
            entry.setUpdatedAt(now);
            return stockEntryRepo.save(entry);
        });
    }

    private String nextEntryCode(String base) {
        String candidate = base;
        for (int n = 2; stockEntryRepo.existsByCode(candidate); n++) {
            candidate = base + "-" + n;
        }
        return candidate;
    }
}
