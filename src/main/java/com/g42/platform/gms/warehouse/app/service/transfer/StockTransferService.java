package com.g42.platform.gms.warehouse.app.service.transfer;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g42.platform.gms.auth.entity.StaffProfile;
import com.g42.platform.gms.auth.repository.StaffProfileRepo;
import com.g42.platform.gms.common.enums.WarehouseTypeEnum;
import com.g42.platform.gms.common.util.Qty;
import com.g42.platform.gms.systemlog.service.AuditNote;
import com.g42.platform.gms.warehouse.api.dto.transfer.CreateStockTransferRequest;
import com.g42.platform.gms.warehouse.api.dto.transfer.StockTransferResponse;
import com.g42.platform.gms.warehouse.api.dto.transfer.TransferableStockDto;
import com.g42.platform.gms.warehouse.app.service.catalog.ItemQuantityPolicy;
import com.g42.platform.gms.warehouse.domain.entity.Inventory;
import com.g42.platform.gms.warehouse.domain.entity.InventoryTransaction;
import com.g42.platform.gms.warehouse.domain.entity.StockEntry;
import com.g42.platform.gms.warehouse.domain.entity.StockEntryItem;
import com.g42.platform.gms.warehouse.domain.entity.Warehouse;
import com.g42.platform.gms.warehouse.domain.enums.CatalogItemType;
import com.g42.platform.gms.warehouse.domain.enums.InventoryTransactionType;
import com.g42.platform.gms.warehouse.domain.enums.SerialStatus;
import com.g42.platform.gms.warehouse.domain.enums.StockEntryStatus;
import com.g42.platform.gms.warehouse.domain.repository.InventoryRepo;
import com.g42.platform.gms.warehouse.domain.repository.InventoryTransactionRepo;
import com.g42.platform.gms.warehouse.domain.repository.StockEntryRepo;
import com.g42.platform.gms.warehouse.domain.repository.WarehouseRepo;
import com.g42.platform.gms.warehouse.infrastructure.entity.CatalogItemJpa;
import com.g42.platform.gms.warehouse.infrastructure.entity.ItemSerialJpa;
import com.g42.platform.gms.warehouse.infrastructure.entity.WarehouseTransferItemJpa;
import com.g42.platform.gms.warehouse.infrastructure.entity.WarehouseTransferJpa;
import com.g42.platform.gms.warehouse.infrastructure.repository.CatalogItemJpaRepo;
import com.g42.platform.gms.warehouse.infrastructure.repository.ItemSerialJpaRepo;
import com.g42.platform.gms.warehouse.infrastructure.repository.StockAllocationJpaRepo;
import com.g42.platform.gms.warehouse.infrastructure.repository.WarehouseTransferItemJpaRepo;
import com.g42.platform.gms.warehouse.infrastructure.repository.WarehouseTransferJpaRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Phiếu điều chuyển nội bộ giữa hai kho — MỘT bước: xác nhận là trừ kho chuyển, cộng kho nhận ngay.
 *
 * <p>Giữ đúng quy tắc tồn kho khớp lô ({@code inventory.quantity} = tổng {@code remaining_quantity}
 * của các lô trong chính kho đó):
 * <ul>
 *   <li>kho chuyển: trừ tồn và trừ lô — hàng thường theo FIFO, hàng serial theo đúng lô của serial
 *       đã chọn. Phần lô đã ghim cho phiếu đang giữ hàng (stock_allocation RESERVED có entry_item_id)
 *       không bị lấy đi;</li>
 *   <li>kho nhận: cộng tồn và sinh lô mới cùng giá nhập / hệ số markup với lô gốc, tất cả nằm trong
 *       MỘT phiếu nhập CONFIRMED tự sinh, có {@code source_transfer_id} để báo cáo "Nhập trong kỳ"
 *       không tính hàng chuyển nội bộ thành hàng mua về;</li>
 *   <li>serial đã chọn chuyển sang kho nhận và trỏ về lô mới.</li>
 * </ul>
 * Chỉ chuyển được phần khả dụng (tồn − đang giữ): hàng đã giữ cho phiếu dịch vụ / bán hàng phải ở lại.
 * Chưa có huỷ phiếu — chuyển nhầm thì lập phiếu chuyển ngược lại.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockTransferService {

    /** reference_type của inventory_transaction sinh ra từ phiếu điều chuyển. */
    public static final String REFERENCE_TYPE = "warehouse_transfer";
    static final String CODE_PREFIX = "CK-";
    static final String TARGET_ENTRY_SUFFIX = "-NK";
    private static final DateTimeFormatter CODE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final int MAX_TRANSFERABLE_RESULTS = 100;
    /** Loại hàng có tồn kho thật — giống PartCatalogRepoImpl.STOCKED_TYPES. */
    private static final Set<CatalogItemType> STOCKED_TYPES =
            EnumSet.of(CatalogItemType.PART, CatalogItemType.EQUIPMENT, CatalogItemType.MACHINERY);

    private final WarehouseTransferJpaRepo transferRepo;
    private final WarehouseTransferItemJpaRepo transferItemRepo;
    private final WarehouseRepo warehouseRepo;
    private final InventoryRepo inventoryRepo;
    private final InventoryTransactionRepo transactionRepo;
    private final StockEntryRepo stockEntryRepo;
    private final StockAllocationJpaRepo allocationJpaRepo;
    private final ItemSerialJpaRepo serialRepo;
    private final CatalogItemJpaRepo catalogItemJpaRepo;
    private final ItemQuantityPolicy itemQuantityPolicy;
    private final StaffProfileRepo staffProfileRepo;
    private final ObjectMapper objectMapper = new ObjectMapper();

    // ─────────────────────────────────────────────────────────────────────────
    // TẠO + HOÀN TẤT
    // ─────────────────────────────────────────────────────────────────────────

    /** Một mặt hàng cần chuyển, đã gộp các dòng trùng và kiểm tra xong. */
    record Plan(CatalogItemJpa item, BigDecimal quantity, List<ItemSerialJpa> serials, String notes) {
        boolean bySerial() {
            return serials != null && !serials.isEmpty();
        }
    }

    /** Một phần của một lô gốc sẽ chuyển sang kho nhận. lot = null: phần không có lô gốc (lô đã lệch). */
    record Portion(StockEntryItem lot, BigDecimal quantity, List<ItemSerialJpa> serials) {
    }

    @Transactional
    public StockTransferResponse create(CreateStockTransferRequest request, Integer staffId) {
        Warehouse from = requireActiveWarehouse(request.getFromWarehouseId(), "Kho chuyển");
        Warehouse to = requireActiveWarehouse(request.getToWarehouseId(), "Kho nhận");
        if (Objects.equals(from.getWarehouseId(), to.getWarehouseId())) {
            throw unprocessable("Kho nhận phải khác kho chuyển");
        }
        LocalDate transferDate = request.getTransferDate() != null ? request.getTransferDate() : LocalDate.now();
        if (transferDate.isAfter(LocalDate.now())) {
            throw unprocessable("Ngày chuyển không được sau hôm nay");
        }

        List<Plan> plans = buildPlans(request, from);
        Map<String, Inventory> locked = lockInventories(from.getWarehouseId(), to.getWarehouseId(), plans);
        for (Plan plan : plans) {
            Inventory source = locked.get(key(from.getWarehouseId(), plan.item().getItemId()));
            requireAvailable(plan, source, from);
        }

        LocalDateTime now = LocalDateTime.now();
        WarehouseTransferJpa transfer = new WarehouseTransferJpa();
        transfer.setTransferCode(nextTransferCode(transferDate));
        transfer.setFromWarehouseId(from.getWarehouseId());
        transfer.setToWarehouseId(to.getWarehouseId());
        transfer.setStatus(WarehouseTransferJpa.STATUS_COMPLETED);
        transfer.setTransferDate(transferDate);
        transfer.setDelivererName(trimToNull(request.getDelivererName()));
        transfer.setReceiverName(trimToNull(request.getReceiverName()));
        transfer.setNotes(trimToNull(request.getNotes()));
        transfer.setCreatedBy(staffId);
        transfer.setCreatedAt(now);
        transfer = transferRepo.save(transfer);

        StockEntry targetEntry = createTargetEntry(transfer, from, to, staffId, now);
        transfer.setTargetEntryId(targetEntry.getEntryId());
        transfer = transferRepo.save(transfer);

        AuditNote.headline("Điều chuyển kho " + transfer.getTransferCode() + ": "
                + from.getWarehouseName() + " → " + to.getWarehouseName());

        List<WarehouseTransferItemJpa> savedItems = new ArrayList<>();
        for (Plan plan : plans) {
            savedItems.addAll(moveLine(transfer, plan, from, to, targetEntry, locked, staffId));
        }
        return toResponse(transfer, savedItems, true);
    }

    /** Gộp dòng trùng mặt hàng, kiểm tra số lượng / serial. Chưa đụng tồn kho. */
    List<Plan> buildPlans(CreateStockTransferRequest request, Warehouse from) {
        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw unprocessable("Phiếu điều chuyển chưa có mặt hàng nào");
        }
        Map<Integer, List<CreateStockTransferRequest.Line>> linesByItem = new LinkedHashMap<>();
        for (CreateStockTransferRequest.Line line : request.getItems()) {
            if (line == null || line.getItemId() == null) {
                throw unprocessable("Có dòng chưa chọn mặt hàng");
            }
            linesByItem.computeIfAbsent(line.getItemId(), k -> new ArrayList<>()).add(line);
        }

        List<Plan> plans = new ArrayList<>();
        for (Map.Entry<Integer, List<CreateStockTransferRequest.Line>> group : linesByItem.entrySet()) {
            CatalogItemJpa item = catalogItemJpaRepo.findById(group.getKey())
                    .orElseThrow(() -> unprocessable("Không tìm thấy mặt hàng #" + group.getKey()));
            String notes = group.getValue().stream()
                    .map(CreateStockTransferRequest.Line::getNotes)
                    .map(StockTransferService::trimToNull)
                    .filter(Objects::nonNull)
                    .collect(Collectors.joining("; "));

            if (ItemQuantityPolicy.tracksSerial(item)) {
                Set<Integer> serialIds = new LinkedHashSet<>();
                group.getValue().forEach(line -> {
                    if (line.getSerialIds() != null) line.getSerialIds().stream().filter(Objects::nonNull).forEach(serialIds::add);
                });
                if (serialIds.isEmpty()) {
                    throw unprocessable(label(item) + " theo dõi serial — hãy chọn đúng các serial cần chuyển");
                }
                List<ItemSerialJpa> serials = new ArrayList<>(serialRepo.lockByIds(serialIds));
                serials.sort(Comparator.comparing(ItemSerialJpa::getSerialId));
                if (serials.size() != serialIds.size()) {
                    throw unprocessable(label(item) + ": có serial không còn tồn tại, hãy tải lại danh sách serial");
                }
                for (ItemSerialJpa serial : serials) {
                    if (!Objects.equals(serial.getItemId(), item.getItemId())) {
                        throw unprocessable("Serial " + serial.getSerialCode() + " không thuộc " + label(item));
                    }
                    if (!Objects.equals(serial.getWarehouseId(), from.getWarehouseId())) {
                        throw unprocessable("Serial " + serial.getSerialCode() + " không nằm ở kho "
                                + from.getWarehouseName());
                    }
                    if (!isMovableSerial(serial, from)) {
                        throw unprocessable("Serial " + serial.getSerialCode()
                                + " đang được giữ / đã bán — chỉ chuyển được serial còn trong kho");
                    }
                }
                plans.add(new Plan(item, BigDecimal.valueOf(serials.size()), serials, notes));
            } else {
                BigDecimal quantity = Qty.normalize(Qty.sum(group.getValue(),
                        line -> line.getQuantity() == null ? BigDecimal.ZERO : line.getQuantity()));
                itemQuantityPolicy.validateStockQuantity(ItemQuantityPolicy.Rules.of(item), quantity, label(item));
                plans.add(new Plan(item, quantity, List.of(), notes));
            }
        }
        return plans;
    }

    /**
     * Khoá (SELECT ... FOR UPDATE) mọi dòng tồn sẽ đụng tới, theo thứ tự (kho, mặt hàng) cố định để
     * hai phiếu chuyển ngược chiều chạy cùng lúc không khoá chéo nhau.
     */
    Map<String, Inventory> lockInventories(Integer fromId, Integer toId, List<Plan> plans) {
        List<int[]> keys = new ArrayList<>();
        for (Plan plan : plans) {
            keys.add(new int[]{fromId, plan.item().getItemId()});
            keys.add(new int[]{toId, plan.item().getItemId()});
        }
        keys.sort(Comparator.<int[]>comparingInt(k -> k[0]).thenComparingInt(k -> k[1]));
        Map<String, Inventory> locked = new HashMap<>();
        for (int[] k : keys) {
            inventoryRepo.findByWarehouseAndItemWithLock(k[0], k[1])
                    .ifPresent(inv -> locked.put(key(k[0], k[1]), inv));
        }
        return locked;
    }

    private void requireAvailable(Plan plan, Inventory source, Warehouse from) {
        if (source == null) {
            throw unprocessable("Kho " + from.getWarehouseName() + " không có " + label(plan.item()));
        }
        BigDecimal available = source.getAvailableQuantity();
        if (Qty.gt(plan.quantity(), available)) {
            BigDecimal reserved = Qty.nz(source.getReservedQuantity());
            String unit = unitOf(plan.item());
            throw unprocessable(label(plan.item()) + ": kho " + from.getWarehouseName() + " chỉ còn "
                    + Qty.text(available) + unit + " khả dụng"
                    + (reserved.signum() > 0 ? " (" + Qty.text(reserved) + unit + " đang giữ cho phiếu)" : "")
                    + ", không chuyển được " + Qty.text(plan.quantity()) + unit);
        }
    }

    /** Chuyển một mặt hàng: trừ lô + tồn kho chuyển, sinh lô + cộng tồn kho nhận, dời serial. */
    private List<WarehouseTransferItemJpa> moveLine(WarehouseTransferJpa transfer, Plan plan, Warehouse from,
                                                    Warehouse to, StockEntry targetEntry,
                                                    Map<String, Inventory> locked, Integer staffId) {
        Integer itemId = plan.item().getItemId();
        List<Portion> portions = plan.bySerial()
                ? portionsBySerial(plan.serials())
                : portionsFifo(from.getWarehouseId(), itemId, plan.quantity());

        List<WarehouseTransferItemJpa> rows = new ArrayList<>();
        for (Portion portion : portions) {
            rows.add(movePortion(transfer, plan, portion, from, to, targetEntry));
        }

        // Tồn kho chuyển
        Inventory source = locked.get(key(from.getWarehouseId(), itemId));
        BigDecimal sourceBefore = Qty.nz(source.getQuantity());
        source.setQuantity(Qty.sub(sourceBefore, plan.quantity()));
        source.setLastUpdated(LocalDateTime.now());
        inventoryRepo.save(source);
        logTransaction(from.getWarehouseId(), itemId, InventoryTransactionType.TRANSFER_OUT, plan.quantity(),
                source.getQuantity(), transfer, "Điều chuyển " + transfer.getTransferCode() + " sang kho "
                        + to.getWarehouseName(), staffId);

        // Tồn kho nhận (chưa có dòng tồn thì tạo mới)
        Inventory target = locked.get(key(to.getWarehouseId(), itemId));
        if (target == null) {
            target = Inventory.builder()
                    .warehouseId(to.getWarehouseId())
                    .itemId(itemId)
                    .quantity(BigDecimal.ZERO)
                    .reservedQuantity(BigDecimal.ZERO)
                    .build();
        }
        BigDecimal targetBefore = Qty.nz(target.getQuantity());
        target.setQuantity(Qty.add(targetBefore, plan.quantity()));
        target.setLastUpdated(LocalDateTime.now());
        Inventory savedTarget = inventoryRepo.save(target);
        locked.put(key(to.getWarehouseId(), itemId), savedTarget != null ? savedTarget : target);
        logTransaction(to.getWarehouseId(), itemId, InventoryTransactionType.TRANSFER_IN, plan.quantity(),
                target.getQuantity(), transfer, "Điều chuyển " + transfer.getTransferCode() + " từ kho "
                        + from.getWarehouseName(), staffId);

        String unit = unitOf(plan.item());
        AuditNote.change(label(plan.item()) + ": " + Qty.text(plan.quantity()) + unit
                + " — " + from.getWarehouseName() + " " + Qty.text(sourceBefore) + " → " + Qty.text(source.getQuantity())
                + "; " + to.getWarehouseName() + " " + Qty.text(targetBefore) + " → " + Qty.text(target.getQuantity())
                + (plan.bySerial() ? " · serial: " + plan.serials().stream().map(ItemSerialJpa::getSerialCode)
                        .collect(Collectors.joining(", ")) : ""));
        return rows;
    }

    /** Hàng serial: mỗi lô của các serial đã chọn là một phần, đúng số serial của lô đó. */
    List<Portion> portionsBySerial(List<ItemSerialJpa> serials) {
        Map<Integer, List<ItemSerialJpa>> byLot = new LinkedHashMap<>();
        List<ItemSerialJpa> withoutLot = new ArrayList<>();
        for (ItemSerialJpa serial : serials) {
            if (serial.getEntryItemId() == null) withoutLot.add(serial);
            else byLot.computeIfAbsent(serial.getEntryItemId(), k -> new ArrayList<>()).add(serial);
        }
        List<Portion> portions = new ArrayList<>();
        for (Map.Entry<Integer, List<ItemSerialJpa>> e : byLot.entrySet()) {
            StockEntryItem lot = stockEntryRepo.findItemById(e.getKey()).orElse(null);
            portions.add(new Portion(lot, BigDecimal.valueOf(e.getValue().size()), e.getValue()));
        }
        if (!withoutLot.isEmpty()) {
            portions.add(new Portion(null, BigDecimal.valueOf(withoutLot.size()), withoutLot));
        }
        return portions;
    }

    /**
     * Hàng thường: lấy lô theo FIFO, bỏ phần lô đã ghim cho phiếu đang giữ hàng. Lô không đủ (tồn
     * và lô đã lệch từ trước) thì phần còn lại thành một phần không có lô gốc — kho nhận vẫn được
     * sinh lô đủ số, không chặn nghiệp vụ.
     */
    List<Portion> portionsFifo(Integer warehouseId, Integer itemId, BigDecimal quantity) {
        Map<Integer, BigDecimal> pinned = reservedByLot(warehouseId, itemId);
        List<Portion> portions = new ArrayList<>();
        BigDecimal left = Qty.nz(quantity);
        for (StockEntryItem lot : stockEntryRepo.findFifoLots(warehouseId, itemId)) {
            if (left.signum() <= 0) break;
            BigDecimal free = Qty.subFloorZero(lot.getRemainingQuantity(),
                    pinned.getOrDefault(lot.getEntryItemId(), BigDecimal.ZERO));
            BigDecimal take = Qty.min(free, left);
            if (take.signum() <= 0) continue;
            portions.add(new Portion(lot, take, List.of()));
            left = Qty.sub(left, take);
        }
        if (left.signum() > 0) {
            log.warn("Điều chuyển: kho {} mặt hàng {} cần {} nhưng lô chỉ còn đủ cho {} — tồn kho và lô đã lệch từ trước",
                    warehouseId, itemId, Qty.text(quantity), Qty.text(Qty.sub(quantity, left)));
            portions.add(new Portion(null, left, List.of()));
        }
        return portions;
    }

    private Map<Integer, BigDecimal> reservedByLot(Integer warehouseId, Integer itemId) {
        Map<Integer, BigDecimal> result = new HashMap<>();
        List<Object[]> rows = allocationJpaRepo.sumReservedByLot(warehouseId, itemId);
        if (rows == null) return result;
        for (Object[] row : rows) {
            if (row == null || row.length < 2 || row[0] == null) continue;
            result.put(((Number) row[0]).intValue(), toBigDecimal(row[1]));
        }
        return result;
    }

    private WarehouseTransferItemJpa movePortion(WarehouseTransferJpa transfer, Plan plan, Portion portion,
                                                 Warehouse from, Warehouse to, StockEntry targetEntry) {
        Integer itemId = plan.item().getItemId();
        StockEntryItem sourceLot = portion.lot();
        if (sourceLot != null) {
            BigDecimal removed = decreaseLot(sourceLot.getEntryItemId(), portion.quantity());
            if (Qty.lt(removed, portion.quantity())) {
                log.warn("Điều chuyển {}: lô #{} chỉ trừ được {} / {} — lô đã lệch tồn từ trước",
                        transfer.getTransferCode(), sourceLot.getEntryItemId(), Qty.text(removed),
                        Qty.text(portion.quantity()));
            }
        }

        StockEntryItem priceRef = sourceLot != null ? sourceLot
                : stockEntryRepo.findLatestLot(from.getWarehouseId(), itemId)
                        .or(() -> stockEntryRepo.findLatestLot(to.getWarehouseId(), itemId))
                        .orElse(null);

        List<String> serialCodes = portion.serials() == null ? List.of()
                : portion.serials().stream().map(ItemSerialJpa::getSerialCode).toList();

        StockEntryItem newLot = new StockEntryItem();
        newLot.setEntryId(targetEntry.getEntryId());
        newLot.setItemId(itemId);
        newLot.setQuantity(portion.quantity());
        newLot.setRemainingQuantity(portion.quantity());
        newLot.setImportPrice(priceRef != null && priceRef.getImportPrice() != null ? priceRef.getImportPrice() : BigDecimal.ZERO);
        newLot.setMarkupMultiplier(priceRef != null && priceRef.getMarkupMultiplier() != null
                ? priceRef.getMarkupMultiplier() : BigDecimal.ONE);
        newLot.setMarkupMultiplierWholesale(priceRef != null ? priceRef.getMarkupMultiplierWholesale() : null);
        newLot.setSerialCodes(serialCodes.isEmpty() ? null : toJson(serialCodes));
        newLot.setNotes("Điều chuyển " + transfer.getTransferCode() + " từ kho " + from.getWarehouseName()
                + (sourceLot != null ? ", lô gốc #" + sourceLot.getEntryItemId() : ""));
        newLot = stockEntryRepo.saveItem(newLot);

        if (portion.serials() != null) {
            // Vào kho hàng lỗi thì serial thành DEFECTIVE; từ kho hàng lỗi ra kho thường thì lại IN_STOCK.
            SerialStatus status = isDefectWarehouse(to) ? SerialStatus.DEFECTIVE : SerialStatus.IN_STOCK;
            for (ItemSerialJpa serial : portion.serials()) {
                serial.setWarehouseId(to.getWarehouseId());
                serial.setEntryItemId(newLot.getEntryItemId());
                serial.setStatus(status);
                serialRepo.save(serial);
            }
        }

        WarehouseTransferItemJpa row = new WarehouseTransferItemJpa();
        row.setTransferId(transfer.getTransferId());
        row.setItemId(itemId);
        row.setQuantity(portion.quantity());
        row.setSourceEntryItemId(sourceLot != null ? sourceLot.getEntryItemId() : null);
        row.setTargetEntryItemId(newLot.getEntryItemId());
        row.setImportPrice(newLot.getImportPrice());
        row.setSerialCodes(serialCodes.isEmpty() ? null : toJson(serialCodes));
        row.setNotes(plan.notes() == null || plan.notes().isBlank() ? null : truncate(plan.notes(), 255));
        return transferItemRepo.save(row);
    }

    /**
     * Trừ lô bằng UPDATE có điều kiện (remaining ≥ qty). Lô thiếu (đã lệch / bị phiên khác trừ trước)
     * thì trừ phần còn lại của lô, không chặn. Trả về số thực sự đã trừ.
     */
    private BigDecimal decreaseLot(Integer entryItemId, BigDecimal quantity) {
        if (stockEntryRepo.decreaseRemainingQuantity(entryItemId, quantity) > 0) {
            return quantity;
        }
        BigDecimal remaining = stockEntryRepo.findItemById(entryItemId)
                .map(StockEntryItem::getRemainingQuantity).map(Qty::nz).orElse(BigDecimal.ZERO);
        BigDecimal take = Qty.min(remaining, quantity);
        if (take.signum() > 0 && stockEntryRepo.decreaseRemainingQuantity(entryItemId, take) > 0) {
            return take;
        }
        return BigDecimal.ZERO;
    }

    /**
     * Phiếu nhập CONFIRMED ở kho nhận chứa các lô mới. Phải CONFIRMED thì lô mới vào FIFO
     * (findFifoLots chỉ đọc phiếu CONFIRMED). Không gọi stockEntryRepo.save lần hai sau khi đã
     * thêm lô: save() xoá các dòng không có trong danh sách items.
     */
    private StockEntry createTargetEntry(WarehouseTransferJpa transfer, Warehouse from, Warehouse to,
                                         Integer staffId, LocalDateTime now) {
        StockEntry entry = StockEntry.builder()
                .entryCode(nextEntryCode(transfer.getTransferCode() + TARGET_ENTRY_SUFFIX))
                .warehouseId(to.getWarehouseId())
                .supplierName(truncate("Điều chuyển từ kho " + from.getWarehouseName(), 255))
                .delivererName(transfer.getDelivererName())
                .entryDate(transfer.getTransferDate())
                .status(StockEntryStatus.CONFIRMED)
                .notes("Sinh tự động từ phiếu điều chuyển " + transfer.getTransferCode() + " ("
                        + from.getWarehouseName() + " → " + to.getWarehouseName() + ")"
                        + (transfer.getNotes() != null ? ". " + transfer.getNotes() : ""))
                .createdBy(staffId)
                .confirmedBy(staffId)
                .confirmedAt(now)
                .createdAt(now)
                .updatedAt(now)
                .sourceTransferId(transfer.getTransferId())
                .items(new ArrayList<>())
                .build();
        return stockEntryRepo.save(entry);
    }

    private void logTransaction(Integer warehouseId, Integer itemId, InventoryTransactionType type,
                                BigDecimal quantity, BigDecimal balanceAfter, WarehouseTransferJpa transfer,
                                String notes, Integer staffId) {
        InventoryTransaction tx = new InventoryTransaction();
        tx.setWarehouseId(warehouseId);
        tx.setItemId(itemId);
        tx.setTransactionType(type);
        tx.setQuantity(quantity);
        tx.setBalanceAfter(balanceAfter);
        tx.setReferenceType(REFERENCE_TYPE);
        tx.setReferenceId(transfer.getTransferId());
        tx.setNotes(notes);
        tx.setCreatedById(staffId);
        tx.setCreatedAt(Instant.now());
        transactionRepo.save(tx);
    }

    /** CK-yyyyMMdd-n, n đánh tiếp từ số lớn nhất trong DB của ngày đó (restart không đếm lại). */
    String nextTransferCode(LocalDate date) {
        String prefix = CODE_PREFIX + date.format(CODE_DATE) + "-";
        int max = 0;
        for (String code : transferRepo.findCodesByPrefix(prefix)) {
            if (code == null || !code.startsWith(prefix)) continue;
            try {
                max = Math.max(max, Integer.parseInt(code.substring(prefix.length())));
            } catch (NumberFormatException ignored) {
                // mã lạ (không phải số) thì bỏ qua
            }
        }
        String candidate = prefix + (max + 1);
        for (int n = max + 2; transferRepo.existsByTransferCode(candidate); n++) {
            candidate = prefix + n;
        }
        return candidate;
    }

    private String nextEntryCode(String base) {
        String candidate = base;
        for (int n = 2; stockEntryRepo.existsByCode(candidate); n++) {
            candidate = base + "-" + n;
        }
        return candidate;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ĐỌC
    // ─────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<StockTransferResponse> search(Integer warehouseId, Integer fromWarehouseId, Integer toWarehouseId,
                                              LocalDate fromDate, LocalDate toDate, String search,
                                              int page, int size) {
        String like = search == null || search.isBlank() ? null : "%" + search.trim().toLowerCase() + "%";
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200),
                Sort.by(Sort.Order.desc("transferDate"), Sort.Order.desc("transferId")));
        Page<WarehouseTransferJpa> rows = transferRepo.search(warehouseId, fromWarehouseId, toWarehouseId,
                fromDate, toDate, like, pageable);

        List<Integer> ids = rows.getContent().stream().map(WarehouseTransferJpa::getTransferId).toList();
        Map<Integer, List<WarehouseTransferItemJpa>> itemsByTransfer = ids.isEmpty() ? Map.of()
                : transferItemRepo.findByTransferIdIn(ids).stream()
                        .collect(Collectors.groupingBy(WarehouseTransferItemJpa::getTransferId));
        return rows.map(t -> toResponse(t, itemsByTransfer.getOrDefault(t.getTransferId(), List.of()), false));
    }

    @Transactional(readOnly = true)
    public StockTransferResponse getById(Integer transferId) {
        WarehouseTransferJpa transfer = transferRepo.findById(transferId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy phiếu điều chuyển"));
        return toResponse(transfer, transferItemRepo.findByTransferIdOrderByTransferItemIdAsc(transferId), true);
    }

    /** Mặt hàng còn hàng khả dụng ở một kho — cho ô tìm hàng của form điều chuyển. */
    @Transactional(readOnly = true)
    public List<TransferableStockDto> transferable(Integer warehouseId, String keyword) {
        List<Inventory> rows = inventoryRepo.findByWarehouse(warehouseId).stream()
                .filter(inv -> inv.getAvailableQuantity().signum() > 0)
                .toList();
        if (rows.isEmpty()) return List.of();
        Map<Integer, CatalogItemJpa> items = catalogItemJpaRepo.findAllById(
                        rows.stream().map(Inventory::getItemId).collect(Collectors.toSet())).stream()
                .filter(item -> item.getItemType() == null || STOCKED_TYPES.contains(item.getItemType()))
                .filter(item -> !Boolean.FALSE.equals(item.getIsActive()))
                .collect(Collectors.toMap(CatalogItemJpa::getItemId, Function.identity(), (a, b) -> a));

        String needle = fold(keyword);
        List<TransferableStockDto> result = new ArrayList<>();
        for (Inventory inv : rows) {
            CatalogItemJpa item = items.get(inv.getItemId());
            if (item == null) continue;
            if (!needle.isEmpty() && !fold(item.getItemName() + " " + Objects.toString(item.getSku(), "")).contains(needle)) {
                continue;
            }
            TransferableStockDto dto = new TransferableStockDto();
            dto.setItemId(item.getItemId());
            dto.setItemName(item.getItemName());
            dto.setSku(item.getSku());
            dto.setUnit(item.getUnit());
            dto.setItemType(item.getItemType() != null ? item.getItemType().name() : null);
            dto.setQuantity(Qty.nz(inv.getQuantity()));
            dto.setReservedQuantity(Qty.nz(inv.getReservedQuantity()));
            dto.setAvailableQuantity(inv.getAvailableQuantity());
            dto.setMeasurementType(item.getMeasurementType());
            dto.setDecimalScale(item.getDecimalScale());
            dto.setTracksSerial(Boolean.TRUE.equals(item.getTracksSerial()));
            result.add(dto);
        }
        result.sort(Comparator.comparing(dto -> Objects.toString(dto.getItemName(), ""), String.CASE_INSENSITIVE_ORDER));
        return result.size() > MAX_TRANSFERABLE_RESULTS ? result.subList(0, MAX_TRANSFERABLE_RESULTS) : result;
    }

    StockTransferResponse toResponse(WarehouseTransferJpa t, List<WarehouseTransferItemJpa> rows, boolean detail) {
        StockTransferResponse r = new StockTransferResponse();
        r.setTransferId(t.getTransferId());
        r.setTransferCode(t.getTransferCode());
        r.setStatus(t.getStatus());
        r.setTransferDate(t.getTransferDate());
        r.setDelivererName(t.getDelivererName());
        r.setReceiverName(t.getReceiverName());
        r.setNotes(t.getNotes());
        r.setTargetEntryId(t.getTargetEntryId());
        r.setCreatedBy(t.getCreatedBy());
        r.setCreatedAt(t.getCreatedAt());

        r.setFromWarehouseId(t.getFromWarehouseId());
        warehouseRepo.findById(t.getFromWarehouseId()).ifPresent(w -> {
            r.setFromWarehouseName(w.getWarehouseName());
            r.setFromWarehouseCode(w.getWarehouseCode());
            r.setFromWarehouseAddress(w.getAddress());
        });
        r.setToWarehouseId(t.getToWarehouseId());
        warehouseRepo.findById(t.getToWarehouseId()).ifPresent(w -> {
            r.setToWarehouseName(w.getWarehouseName());
            r.setToWarehouseCode(w.getWarehouseCode());
            r.setToWarehouseAddress(w.getAddress());
        });
        if (t.getCreatedBy() != null) {
            staffProfileRepo.findById(t.getCreatedBy()).map(StaffProfile::getFullName).ifPresent(r::setCreatedByName);
        }
        if (detail && t.getTargetEntryId() != null) {
            stockEntryRepo.findEntryById(t.getTargetEntryId()).map(StockEntry::getEntryCode).ifPresent(r::setTargetEntryCode);
        }

        Map<Integer, CatalogItemJpa> catalog = rows.isEmpty() ? Map.of()
                : catalogItemJpaRepo.findAllById(rows.stream().map(WarehouseTransferItemJpa::getItemId)
                        .collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(CatalogItemJpa::getItemId, Function.identity(), (a, b) -> a));

        Map<Integer, StockTransferResponse.Item> byItem = new LinkedHashMap<>();
        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal totalValue = BigDecimal.ZERO;
        for (WarehouseTransferItemJpa row : rows) {
            BigDecimal qty = Qty.nz(row.getQuantity());
            BigDecimal price = row.getImportPrice() != null ? row.getImportPrice() : BigDecimal.ZERO;
            BigDecimal amount = qty.multiply(price);
            totalQty = totalQty.add(qty);
            totalValue = totalValue.add(amount);

            StockTransferResponse.Item item = byItem.computeIfAbsent(row.getItemId(), id -> {
                StockTransferResponse.Item it = new StockTransferResponse.Item();
                it.setItemId(id);
                CatalogItemJpa c = catalog.get(id);
                if (c != null) {
                    it.setItemName(c.getItemName());
                    it.setSku(c.getSku());
                    it.setUnit(c.getUnit());
                }
                it.setQuantity(BigDecimal.ZERO);
                it.setAmount(BigDecimal.ZERO);
                it.setNotes(row.getNotes());
                return it;
            });
            item.setQuantity(item.getQuantity().add(qty));
            item.setAmount(item.getAmount().add(amount));
            item.getSerialCodes().addAll(parseCodes(row.getSerialCodes()));

            if (detail) {
                StockTransferResponse.Lot lot = new StockTransferResponse.Lot();
                lot.setSourceEntryItemId(row.getSourceEntryItemId());
                lot.setTargetEntryItemId(row.getTargetEntryItemId());
                lot.setQuantity(qty);
                lot.setImportPrice(price);
                if (row.getSourceEntryItemId() != null) {
                    stockEntryRepo.findItemById(row.getSourceEntryItemId())
                            .flatMap(src -> stockEntryRepo.findEntryById(src.getEntryId()))
                            .map(StockEntry::getEntryCode)
                            .ifPresent(lot::setSourceEntryCode);
                }
                item.getLots().add(lot);
            }
        }
        for (StockTransferResponse.Item item : byItem.values()) {
            item.setQuantity(Qty.normalize(item.getQuantity()));
            item.setImportPrice(item.getQuantity().signum() > 0
                    ? item.getAmount().divide(item.getQuantity(), 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO);
            item.setAmount(item.getAmount().setScale(2, RoundingMode.HALF_UP));
        }
        r.setItems(new ArrayList<>(byItem.values()));
        r.setItemCount(byItem.size());
        r.setTotalQuantity(Qty.normalize(totalQty));
        r.setTotalValue(totalValue.setScale(2, RoundingMode.HALF_UP));
        return r;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Tiện ích
    // ─────────────────────────────────────────────────────────────────────────

    private Warehouse requireActiveWarehouse(Integer warehouseId, String role) {
        if (warehouseId == null) throw unprocessable("Chưa chọn " + role.toLowerCase());
        Warehouse warehouse = warehouseRepo.findById(warehouseId)
                .orElseThrow(() -> unprocessable(role + " không tồn tại"));
        if (Boolean.FALSE.equals(warehouse.getIsActive())) {
            throw unprocessable(role + " \"" + warehouse.getWarehouseName() + "\" đã ngừng hoạt động");
        }
        return warehouse;
    }

    static boolean isDefectWarehouse(Warehouse warehouse) {
        return warehouse.getWarehouseType() == WarehouseTypeEnum.DEFECTIVE;
    }

    /** Serial còn nằm trong kho: IN_STOCK, hoặc DEFECTIVE nếu đang ở kho hàng lỗi. */
    static boolean isMovableSerial(ItemSerialJpa serial, Warehouse from) {
        return serial.getStatus() == SerialStatus.IN_STOCK
                || (serial.getStatus() == SerialStatus.DEFECTIVE && isDefectWarehouse(from));
    }

    private static String key(Integer warehouseId, Integer itemId) {
        return warehouseId + "|" + itemId;
    }

    private static String label(CatalogItemJpa item) {
        String name = item.getItemName() != null ? item.getItemName() : "Mặt hàng #" + item.getItemId();
        return item.getSku() != null && !item.getSku().isBlank() ? name + " (SKU " + item.getSku() + ")" : name;
    }

    private static String unitOf(CatalogItemJpa item) {
        return item.getUnit() != null && !item.getUnit().isBlank() ? " " + item.getUnit() : "";
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    private static BigDecimal toBigDecimal(Object value) {
        if (value == null) return BigDecimal.ZERO;
        if (value instanceof BigDecimal bd) return bd;
        if (value instanceof Number n) return new BigDecimal(n.toString());
        return new BigDecimal(value.toString());
    }

    /** Chữ thường, bỏ dấu tiếng Việt — để gõ "bugi" tìm ra "BUGI", "lop" ra "lốp". */
    static String fold(String text) {
        if (text == null) return "";
        String lower = text.trim().toLowerCase(Locale.ROOT).replace('đ', 'd');
        return Normalizer.normalize(lower, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    private String toJson(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values);
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> parseCodes(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (Exception e) {
            return List.of();
        }
    }

    private static ResponseStatusException unprocessable(String message) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, message);
    }
}
