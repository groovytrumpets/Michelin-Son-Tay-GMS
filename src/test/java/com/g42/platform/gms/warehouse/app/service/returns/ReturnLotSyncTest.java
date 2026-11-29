package com.g42.platform.gms.warehouse.app.service.returns;

import com.g42.platform.gms.warehouse.domain.entity.StockEntry;
import com.g42.platform.gms.warehouse.domain.entity.StockEntryItem;
import com.g42.platform.gms.warehouse.domain.enums.StockEntryStatus;
import com.g42.platform.gms.warehouse.domain.repository.StockEntryRepo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReturnLotSyncTest {

    private static final int MAIN = 1;
    private static final int DEFECTIVE = 2;
    private static final int ITEM = 50;
    private static final int SOURCE_LOT = 700;
    private static final int SOURCE_ENTRY = 70;

    @Mock
    private StockEntryRepo repo;

    private ReturnLotSync sync;
    private ReturnLotSync.Session session;

    @BeforeEach
    void setUp() {
        sync = new ReturnLotSync(repo);
        session = new ReturnLotSync.Session("TH-20261129-1", 9);
        StockEntryItem sourceLot = lot(SOURCE_LOT, SOURCE_ENTRY, "5", "120000");
        lenient().when(repo.findItemById(SOURCE_LOT)).thenReturn(Optional.of(sourceLot));
        lenient().when(repo.findEntryById(SOURCE_ENTRY)).thenReturn(Optional.of(entry(SOURCE_ENTRY, MAIN)));
    }

    @Test
    void returnToSameWarehouseAddsBackToSourceLot() {
        Integer lotId = sync.stockIn(session, MAIN, ITEM, SOURCE_LOT, new BigDecimal("2"), MAIN);

        assertThat(lotId).isEqualTo(SOURCE_LOT);
        verify(repo).increaseRemainingQuantity(SOURCE_LOT, new BigDecimal("2"));
        verify(repo, never()).saveItem(any());
    }

    @Test
    void defectiveReturnCreatesLotInDefectiveWarehouseWithSourcePrice() {
        when(repo.existsByCode(anyString())).thenReturn(false);
        when(repo.save(any(StockEntry.class))).thenAnswer(inv -> {
            StockEntry e = inv.getArgument(0);
            e.setEntryId(99);
            return e;
        });
        when(repo.saveItem(any(StockEntryItem.class))).thenAnswer(inv -> {
            StockEntryItem i = inv.getArgument(0);
            i.setEntryItemId(901);
            return i;
        });

        Integer lotId = sync.stockIn(session, DEFECTIVE, ITEM, SOURCE_LOT, new BigDecimal("2"), MAIN);

        assertThat(lotId).isEqualTo(901);
        // Không được cộng lô gốc ở kho cũ nữa — đó chính là lỗi cũ
        verify(repo, never()).increaseRemainingQuantity(anyInt(), any());

        ArgumentCaptor<StockEntry> entry = ArgumentCaptor.forClass(StockEntry.class);
        verify(repo).save(entry.capture());
        assertThat(entry.getValue().getWarehouseId()).isEqualTo(DEFECTIVE);
        assertThat(entry.getValue().getStatus()).isEqualTo(StockEntryStatus.CONFIRMED);
        assertThat(entry.getValue().getEntryCode()).isEqualTo("TH-20261129-1-K" + DEFECTIVE);

        ArgumentCaptor<StockEntryItem> lot = ArgumentCaptor.forClass(StockEntryItem.class);
        verify(repo).saveItem(lot.capture());
        assertThat(lot.getValue().getEntryId()).isEqualTo(99);
        assertThat(lot.getValue().getQuantity()).isEqualByComparingTo("2");
        assertThat(lot.getValue().getRemainingQuantity()).isEqualByComparingTo("2");
        assertThat(lot.getValue().getImportPrice()).isEqualByComparingTo("120000");
    }

    @Test
    void secondLineOfSameReturnReusesTheSameAutoEntry() {
        when(repo.existsByCode(anyString())).thenReturn(false);
        when(repo.save(any(StockEntry.class))).thenAnswer(inv -> {
            StockEntry e = inv.getArgument(0);
            e.setEntryId(99);
            return e;
        });
        when(repo.saveItem(any(StockEntryItem.class))).thenAnswer(inv -> inv.getArgument(0));

        sync.stockIn(session, DEFECTIVE, ITEM, SOURCE_LOT, BigDecimal.ONE, MAIN);
        sync.stockIn(session, DEFECTIVE, ITEM, SOURCE_LOT, BigDecimal.ONE, MAIN);

        verify(repo, times(1)).save(any(StockEntry.class));
        verify(repo, times(2)).saveItem(any(StockEntryItem.class));
    }

    @Test
    void stockOutTakesPreferredLotFirstThenFifo() {
        StockEntryItem older = lot(600, SOURCE_ENTRY, "10", "100000");
        when(repo.findFifoLots(MAIN, ITEM)).thenReturn(List.of(older, lot(SOURCE_LOT, SOURCE_ENTRY, "5", "120000")));
        when(repo.decreaseRemainingQuantity(anyInt(), any())).thenReturn(1);

        BigDecimal removed = sync.stockOut(session, MAIN, ITEM, SOURCE_LOT, new BigDecimal("7"));

        assertThat(removed).isEqualByComparingTo("7");
        verify(repo).decreaseRemainingQuantity(eq(SOURCE_LOT), eq(new BigDecimal("5")));
        verify(repo).decreaseRemainingQuantity(eq(600), eq(new BigDecimal("2")));
    }

    @Test
    void stockOutNeverTouchesLotOfAnotherWarehouse() {
        when(repo.findFifoLots(DEFECTIVE, ITEM)).thenReturn(List.of());

        BigDecimal removed = sync.stockOut(session, DEFECTIVE, ITEM, SOURCE_LOT, new BigDecimal("3"));

        assertThat(removed).isEqualByComparingTo("0");
        verify(repo, never()).decreaseRemainingQuantity(anyInt(), any());
    }

    @Test
    void stockOutWithNothingToRemoveIsNoop() {
        assertThat(sync.stockOut(session, MAIN, ITEM, SOURCE_LOT, BigDecimal.ZERO)).isEqualByComparingTo("0");
        verify(repo, never()).findFifoLots(anyInt(), anyInt());
    }

    private static StockEntryItem lot(int id, int entryId, String remaining, String importPrice) {
        StockEntryItem lot = new StockEntryItem();
        lot.setEntryItemId(id);
        lot.setEntryId(entryId);
        lot.setItemId(ITEM);
        lot.setRemainingQuantity(new BigDecimal(remaining));
        lot.setImportPrice(new BigDecimal(importPrice));
        lot.setMarkupMultiplier(new BigDecimal("1.3"));
        return lot;
    }

    private static StockEntry entry(int id, int warehouseId) {
        StockEntry entry = new StockEntry();
        entry.setEntryId(id);
        entry.setWarehouseId(warehouseId);
        return entry;
    }
}
