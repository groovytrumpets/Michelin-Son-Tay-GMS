package com.g42.platform.gms.warehouse.app.service.transfer;

import com.g42.platform.gms.auth.repository.StaffProfileRepo;
import com.g42.platform.gms.common.enums.WarehouseTypeEnum;
import com.g42.platform.gms.warehouse.api.dto.transfer.CreateStockTransferRequest;
import com.g42.platform.gms.warehouse.api.dto.transfer.StockTransferResponse;
import com.g42.platform.gms.warehouse.app.service.catalog.ItemQuantityPolicy;
import com.g42.platform.gms.warehouse.domain.entity.Inventory;
import com.g42.platform.gms.warehouse.domain.entity.InventoryTransaction;
import com.g42.platform.gms.warehouse.domain.entity.StockEntry;
import com.g42.platform.gms.warehouse.domain.entity.StockEntryItem;
import com.g42.platform.gms.warehouse.domain.entity.Warehouse;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StockTransferServiceTest {

    private static final int FROM = 1;
    private static final int TO = 2;
    private static final int DEFECT = 3;
    private static final int ITEM = 50;
    private static final int SERIAL_ITEM = 60;
    private static final int STAFF = 9;

    @Mock private WarehouseTransferJpaRepo transferRepo;
    @Mock private WarehouseTransferItemJpaRepo transferItemRepo;
    @Mock private WarehouseRepo warehouseRepo;
    @Mock private InventoryRepo inventoryRepo;
    @Mock private InventoryTransactionRepo transactionRepo;
    @Mock private StockEntryRepo stockEntryRepo;
    @Mock private StockAllocationJpaRepo allocationJpaRepo;
    @Mock private ItemSerialJpaRepo serialRepo;
    @Mock private CatalogItemJpaRepo catalogItemJpaRepo;
    @Mock private StaffProfileRepo staffProfileRepo;

    private StockTransferService service;
    private final AtomicInteger lotIds = new AtomicInteger(900);
    private final List<StockEntryItem> createdLots = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new StockTransferService(transferRepo, transferItemRepo, warehouseRepo, inventoryRepo,
                transactionRepo, stockEntryRepo, allocationJpaRepo, serialRepo, catalogItemJpaRepo,
                new ItemQuantityPolicy(catalogItemJpaRepo), staffProfileRepo);

        lenient().when(warehouseRepo.findById(FROM)).thenReturn(Optional.of(warehouse(FROM, "Kho tổng", WarehouseTypeEnum.MASTER)));
        lenient().when(warehouseRepo.findById(TO)).thenReturn(Optional.of(warehouse(TO, "Kho chi nhánh", WarehouseTypeEnum.BRANCH)));
        lenient().when(warehouseRepo.findById(DEFECT)).thenReturn(Optional.of(warehouse(DEFECT, "Kho lỗi", WarehouseTypeEnum.DEFECTIVE)));
        lenient().when(catalogItemJpaRepo.findById(ITEM)).thenReturn(Optional.of(item(ITEM, "Lốp", false)));
        lenient().when(catalogItemJpaRepo.findById(SERIAL_ITEM)).thenReturn(Optional.of(item(SERIAL_ITEM, "Ắc quy", true)));

        lenient().when(transferRepo.findCodesByPrefix(anyString())).thenReturn(List.of());
        lenient().when(transferRepo.save(any(WarehouseTransferJpa.class))).thenAnswer(inv -> {
            WarehouseTransferJpa t = inv.getArgument(0);
            if (t.getTransferId() == null) t.setTransferId(77);
            return t;
        });
        lenient().when(transferItemRepo.save(any(WarehouseTransferItemJpa.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(stockEntryRepo.existsByCode(anyString())).thenReturn(false);
        lenient().when(stockEntryRepo.save(any(StockEntry.class))).thenAnswer(inv -> {
            StockEntry e = inv.getArgument(0);
            e.setEntryId(500);
            return e;
        });
        lenient().when(stockEntryRepo.saveItem(any(StockEntryItem.class))).thenAnswer(inv -> {
            StockEntryItem i = inv.getArgument(0);
            i.setEntryItemId(lotIds.incrementAndGet());
            createdLots.add(i);
            return i;
        });
        lenient().when(inventoryRepo.save(any(Inventory.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(allocationJpaRepo.sumReservedByLot(anyInt(), anyInt())).thenReturn(List.of());
    }

    // ───────────────────────────── hàng thường ─────────────────────────────

    @Test
    void fifoSkipsPinnedLotQuantityAndCopiesPriceToNewTargetLots() {
        Inventory source = inventory(FROM, ITEM, "10", "3");
        Inventory target = inventory(TO, ITEM, "1", "0");
        when(inventoryRepo.findByWarehouseAndItemWithLock(FROM, ITEM)).thenReturn(Optional.of(source));
        when(inventoryRepo.findByWarehouseAndItemWithLock(TO, ITEM)).thenReturn(Optional.of(target));
        // Lô 101 còn 4 nhưng 3 đã ghim cho phiếu giữ hàng → chỉ lấy 1; lô 102 lấy phần còn lại
        when(stockEntryRepo.findFifoLots(FROM, ITEM)).thenReturn(List.of(
                lot(101, "4", "100000", "1.3"), lot(102, "6", "120000", "1.5")));
        when(allocationJpaRepo.sumReservedByLot(FROM, ITEM)).thenReturn(List.<Object[]>of(new Object[]{101, new BigDecimal("3")}));
        when(stockEntryRepo.decreaseRemainingQuantity(anyInt(), any())).thenReturn(1);

        StockTransferResponse res = service.create(request(FROM, TO, line(ITEM, "5")), STAFF);

        verify(stockEntryRepo).decreaseRemainingQuantity(eq(101), qty("1"));
        verify(stockEntryRepo).decreaseRemainingQuantity(eq(102), qty("4"));

        assertThat(createdLots).hasSize(2);
        assertThat(createdLots.get(0).getEntryId()).isEqualTo(500);
        assertThat(createdLots.get(0).getQuantity()).isEqualByComparingTo("1");
        assertThat(createdLots.get(0).getRemainingQuantity()).isEqualByComparingTo("1");
        assertThat(createdLots.get(0).getImportPrice()).isEqualByComparingTo("100000");
        assertThat(createdLots.get(0).getMarkupMultiplier()).isEqualByComparingTo("1.3");
        assertThat(createdLots.get(1).getQuantity()).isEqualByComparingTo("4");
        assertThat(createdLots.get(1).getImportPrice()).isEqualByComparingTo("120000");
        assertThat(createdLots.get(1).getMarkupMultiplier()).isEqualByComparingTo("1.5");

        assertThat(source.getQuantity()).isEqualByComparingTo("5");
        assertThat(source.getReservedQuantity()).isEqualByComparingTo("3");
        assertThat(target.getQuantity()).isEqualByComparingTo("6");

        ArgumentCaptor<InventoryTransaction> tx = ArgumentCaptor.forClass(InventoryTransaction.class);
        verify(transactionRepo, atLeastOnce()).save(tx.capture());
        assertThat(tx.getAllValues()).extracting(InventoryTransaction::getTransactionType)
                .containsExactly(InventoryTransactionType.TRANSFER_OUT, InventoryTransactionType.TRANSFER_IN);
        assertThat(tx.getAllValues()).allMatch(t -> StockTransferService.REFERENCE_TYPE.equals(t.getReferenceType())
                && Integer.valueOf(77).equals(t.getReferenceId()));

        assertThat(res.getTransferCode()).isEqualTo("CK-" + LocalDate.now().format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE) + "-1");
        assertThat(res.getTotalQuantity()).isEqualByComparingTo("5");
        assertThat(res.getTotalValue()).isEqualByComparingTo("580000");
    }

    @Test
    void targetEntryIsConfirmedAndMarkedWithSourceTransfer() {
        when(inventoryRepo.findByWarehouseAndItemWithLock(FROM, ITEM)).thenReturn(Optional.of(inventory(FROM, ITEM, "5", "0")));
        when(inventoryRepo.findByWarehouseAndItemWithLock(TO, ITEM)).thenReturn(Optional.empty());
        when(stockEntryRepo.findFifoLots(FROM, ITEM)).thenReturn(List.of(lot(101, "5", "90000", "1.2")));
        when(stockEntryRepo.decreaseRemainingQuantity(anyInt(), any())).thenReturn(1);

        service.create(request(FROM, TO, line(ITEM, "2")), STAFF);

        ArgumentCaptor<StockEntry> entry = ArgumentCaptor.forClass(StockEntry.class);
        verify(stockEntryRepo).save(entry.capture());
        assertThat(entry.getValue().getStatus()).isEqualTo(StockEntryStatus.CONFIRMED);
        assertThat(entry.getValue().getWarehouseId()).isEqualTo(TO);
        assertThat(entry.getValue().getSourceTransferId()).isEqualTo(77);
        assertThat(entry.getValue().getEntryCode()).endsWith("-1-NK").hasSizeLessThanOrEqualTo(30);

        // Kho nhận chưa có dòng tồn → tạo mới với đúng số chuyển
        ArgumentCaptor<Inventory> saved = ArgumentCaptor.forClass(Inventory.class);
        verify(inventoryRepo, atLeastOnce()).save(saved.capture());
        Inventory created = saved.getAllValues().stream().filter(i -> i.getWarehouseId() == TO).findFirst().orElseThrow();
        assertThat(created.getQuantity()).isEqualByComparingTo("2");
        assertThat(created.getItemId()).isEqualTo(ITEM);
    }

    @Test
    void rejectsMoreThanAvailableQuantity() {
        when(inventoryRepo.findByWarehouseAndItemWithLock(FROM, ITEM)).thenReturn(Optional.of(inventory(FROM, ITEM, "10", "7")));

        assertThatThrownBy(() -> service.create(request(FROM, TO, line(ITEM, "4")), STAFF))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("chỉ còn 3")
                .hasMessageContaining("đang giữ");
        verify(transferRepo, never()).save(any());
        verify(stockEntryRepo, never()).decreaseRemainingQuantity(anyInt(), any());
    }

    @Test
    void mergesDuplicateLinesOfSameItemBeforeCheckingAvailability() {
        when(inventoryRepo.findByWarehouseAndItemWithLock(FROM, ITEM)).thenReturn(Optional.of(inventory(FROM, ITEM, "5", "0")));

        assertThatThrownBy(() -> service.create(request(FROM, TO, line(ITEM, "3"), line(ITEM, "3")), STAFF))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("không chuyển được 6");
    }

    @Test
    void rejectsSameWarehouseAndFractionalQuantityForCountItems() {
        assertThatThrownBy(() -> service.create(request(FROM, FROM, line(ITEM, "1")), STAFF))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Kho nhận phải khác kho chuyển");

        assertThatThrownBy(() -> service.create(request(FROM, TO, line(ITEM, "1.5")), STAFF))
                .hasMessageContaining("số nguyên");
    }

    @Test
    void driftedLotsStillCreateFullTargetLot() {
        when(inventoryRepo.findByWarehouseAndItemWithLock(FROM, ITEM)).thenReturn(Optional.of(inventory(FROM, ITEM, "5", "0")));
        when(inventoryRepo.findByWarehouseAndItemWithLock(TO, ITEM)).thenReturn(Optional.empty());
        when(stockEntryRepo.findFifoLots(FROM, ITEM)).thenReturn(List.of(lot(101, "2", "90000", "1.2")));
        when(stockEntryRepo.decreaseRemainingQuantity(anyInt(), any())).thenReturn(1);
        when(stockEntryRepo.findLatestLot(FROM, ITEM)).thenReturn(Optional.of(lot(101, "0", "90000", "1.2")));

        service.create(request(FROM, TO, line(ITEM, "5")), STAFF);

        assertThat(createdLots).extracting(StockEntryItem::getQuantity)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("2"), new BigDecimal("3"));
        assertThat(createdLots.get(1).getImportPrice()).isEqualByComparingTo("90000");
    }

    // ───────────────────────────── hàng serial ─────────────────────────────

    @Test
    void serialsMoveToTargetWarehouseAndPointAtNewLot() {
        ItemSerialJpa s1 = serial(1, "SN-1", FROM, 201, SerialStatus.IN_STOCK);
        ItemSerialJpa s2 = serial(2, "SN-2", FROM, 201, SerialStatus.IN_STOCK);
        ItemSerialJpa s3 = serial(3, "SN-3", FROM, 202, SerialStatus.IN_STOCK);
        when(serialRepo.lockByIds(any())).thenReturn(List.of(s3, s1, s2));
        when(inventoryRepo.findByWarehouseAndItemWithLock(FROM, SERIAL_ITEM)).thenReturn(Optional.of(inventory(FROM, SERIAL_ITEM, "5", "0")));
        when(inventoryRepo.findByWarehouseAndItemWithLock(TO, SERIAL_ITEM)).thenReturn(Optional.empty());
        when(stockEntryRepo.findItemById(201)).thenReturn(Optional.of(lot(201, "4", "1500000", "1.2")));
        when(stockEntryRepo.findItemById(202)).thenReturn(Optional.of(lot(202, "1", "1600000", "1.2")));
        when(stockEntryRepo.decreaseRemainingQuantity(anyInt(), any())).thenReturn(1);

        CreateStockTransferRequest.Line line = new CreateStockTransferRequest.Line();
        line.setItemId(SERIAL_ITEM);
        line.setSerialIds(List.of(1, 2, 3));
        service.create(request(FROM, TO, line), STAFF);

        verify(stockEntryRepo).decreaseRemainingQuantity(eq(201), qty("2"));
        verify(stockEntryRepo).decreaseRemainingQuantity(eq(202), qty("1"));
        verify(stockEntryRepo, never()).findFifoLots(anyInt(), anyInt());
        assertThat(createdLots).hasSize(2);
        Integer lotFor201 = createdLots.get(0).getEntryItemId();
        Integer lotFor202 = createdLots.get(1).getEntryItemId();
        assertThat(createdLots.get(0).getSerialCodes()).contains("SN-1").contains("SN-2");
        assertThat(createdLots.get(1).getImportPrice()).isEqualByComparingTo("1600000");

        assertThat(List.of(s1, s2, s3)).allMatch(s -> s.getWarehouseId() == TO && s.getStatus() == SerialStatus.IN_STOCK);
        assertThat(s1.getEntryItemId()).isEqualTo(lotFor201);
        assertThat(s2.getEntryItemId()).isEqualTo(lotFor201);
        assertThat(s3.getEntryItemId()).isEqualTo(lotFor202);
    }

    @Test
    void rejectsReservedSerialAndSerialFromOtherWarehouse() {
        when(serialRepo.lockByIds(any())).thenReturn(List.of(serial(1, "SN-1", FROM, 201, SerialStatus.RESERVED)));
        CreateStockTransferRequest.Line line = new CreateStockTransferRequest.Line();
        line.setItemId(SERIAL_ITEM);
        line.setSerialIds(List.of(1));
        assertThatThrownBy(() -> service.create(request(FROM, TO, line), STAFF))
                .hasMessageContaining("SN-1");

        when(serialRepo.lockByIds(any())).thenReturn(List.of(serial(1, "SN-1", TO, 201, SerialStatus.IN_STOCK)));
        assertThatThrownBy(() -> service.create(request(FROM, TO, line), STAFF))
                .hasMessageContaining("không nằm ở kho");
    }

    @Test
    void serialIntoDefectWarehouseBecomesDefectiveAndBackOutBecomesInStock() {
        ItemSerialJpa s = serial(1, "SN-1", FROM, 201, SerialStatus.IN_STOCK);
        when(serialRepo.lockByIds(any())).thenReturn(List.of(s));
        when(inventoryRepo.findByWarehouseAndItemWithLock(anyInt(), eq(SERIAL_ITEM)))
                .thenAnswer(inv -> Optional.of(inventory(inv.getArgument(0), SERIAL_ITEM, "1", "0")));
        when(stockEntryRepo.findItemById(anyInt())).thenAnswer(inv -> Optional.of(lot(inv.getArgument(0), "1", "1500000", "1.2")));
        when(stockEntryRepo.decreaseRemainingQuantity(anyInt(), any())).thenReturn(1);
        CreateStockTransferRequest.Line line = new CreateStockTransferRequest.Line();
        line.setItemId(SERIAL_ITEM);
        line.setSerialIds(List.of(1));

        service.create(request(FROM, DEFECT, line), STAFF);
        assertThat(s.getWarehouseId()).isEqualTo(DEFECT);
        assertThat(s.getStatus()).isEqualTo(SerialStatus.DEFECTIVE);

        // DEFECTIVE chỉ chuyển được khi đang nằm ở kho hàng lỗi
        service.create(request(DEFECT, TO, line), STAFF);
        assertThat(s.getWarehouseId()).isEqualTo(TO);
        assertThat(s.getStatus()).isEqualTo(SerialStatus.IN_STOCK);
    }

    // ───────────────────────────── mã phiếu ─────────────────────────────

    @Test
    void transferCodeContinuesFromLargestNumberOfTheDay() {
        LocalDate day = LocalDate.of(2026, 12, 6);
        when(transferRepo.findCodesByPrefix("CK-20261206-"))
                .thenReturn(List.of("CK-20261206-2", "CK-20261206-10", "CK-20261206-x"));
        when(transferRepo.existsByTransferCode("CK-20261206-11")).thenReturn(true);
        when(transferRepo.existsByTransferCode("CK-20261206-12")).thenReturn(false);

        assertThat(service.nextTransferCode(day)).isEqualTo("CK-20261206-12");
    }

    @Test
    void foldIgnoresVietnameseAccents() {
        assertThat(StockTransferService.fold("Lốp ĐẶC biệt")).isEqualTo("lop dac biet");
    }

    // ───────────────────────────── helpers ─────────────────────────────

    /** So sánh số lượng bỏ qua scale (4 == 4.000). */
    private static BigDecimal qty(String value) {
        BigDecimal expected = new BigDecimal(value);
        return argThat(q -> q != null && q.compareTo(expected) == 0);
    }

    private static Warehouse warehouse(int id, String name, WarehouseTypeEnum type) {
        Warehouse w = new Warehouse();
        w.setWarehouseId(id);
        w.setWarehouseName(name);
        w.setWarehouseType(type);
        w.setIsActive(true);
        return w;
    }

    private static CatalogItemJpa item(int id, String name, boolean serial) {
        CatalogItemJpa item = new CatalogItemJpa();
        item.setItemId(id);
        item.setItemName(name);
        item.setUnit("chiếc");
        item.setTracksSerial(serial);
        return item;
    }

    private static Inventory inventory(int warehouseId, int itemId, String qty, String reserved) {
        return Inventory.builder()
                .warehouseId(warehouseId)
                .itemId(itemId)
                .quantity(new BigDecimal(qty))
                .reservedQuantity(new BigDecimal(reserved))
                .build();
    }

    private static StockEntryItem lot(int id, String remaining, String price, String markup) {
        StockEntryItem lot = new StockEntryItem();
        lot.setEntryItemId(id);
        lot.setEntryId(10);
        lot.setItemId(ITEM);
        lot.setQuantity(new BigDecimal(remaining));
        lot.setRemainingQuantity(new BigDecimal(remaining));
        lot.setImportPrice(new BigDecimal(price));
        lot.setMarkupMultiplier(new BigDecimal(markup));
        return lot;
    }

    private static ItemSerialJpa serial(int id, String code, int warehouseId, int lotId, SerialStatus status) {
        ItemSerialJpa s = new ItemSerialJpa();
        s.setSerialId(id);
        s.setSerialCode(code);
        s.setItemId(SERIAL_ITEM);
        s.setWarehouseId(warehouseId);
        s.setEntryItemId(lotId);
        s.setStatus(status);
        return s;
    }

    private static CreateStockTransferRequest.Line line(int itemId, String qty) {
        CreateStockTransferRequest.Line line = new CreateStockTransferRequest.Line();
        line.setItemId(itemId);
        line.setQuantity(new BigDecimal(qty));
        return line;
    }

    private static CreateStockTransferRequest request(int from, int to, CreateStockTransferRequest.Line... lines) {
        CreateStockTransferRequest req = new CreateStockTransferRequest();
        req.setFromWarehouseId(from);
        req.setToWarehouseId(to);
        req.setTransferDate(LocalDate.now());
        req.setItems(new ArrayList<>(List.of(lines)));
        return req;
    }
}
