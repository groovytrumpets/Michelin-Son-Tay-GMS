package com.g42.platform.gms.estimation.app.service;

import com.g42.platform.gms.estimation.domain.entity.EstimateItem;
import com.g42.platform.gms.estimation.domain.entity.StockAllocation;
import com.g42.platform.gms.estimation.domain.repository.EstimateItemRepository;
import com.g42.platform.gms.estimation.domain.repository.StockAllocationRepository;
import com.g42.platform.gms.marketing.service_combo.infrastructure.repository.ComboItemRepoJpa;
import com.g42.platform.gms.warehouse.app.service.inventory.InventoryService;
import com.g42.platform.gms.warehouse.app.service.serial.ItemSerialService;
import com.g42.platform.gms.warehouse.infrastructure.repository.CatalogItemJpaRepo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EstimateHoldSyncServiceTest {

    private static final int ESTIMATE_ID = 1194;

    @Mock EstimateItemRepository estimateItemRepository;
    @Mock StockAllocationRepository stockAllocationRepository;
    @Mock InventoryService inventoryService;
    @Mock ComboItemRepoJpa comboItemRepoJpa;
    @Mock CatalogItemJpaRepo catalogItemJpaRepo;
    @Mock ItemSerialService itemSerialService;
    @InjectMocks EstimateHoldSyncService service;

    private static EstimateItem line(int id, String quantity) {
        EstimateItem line = new EstimateItem();
        line.setId(id);
        line.setEstimateId(ESTIMATE_ID);
        line.setItemId(246);
        line.setWarehouseId(8);
        line.setQuantity(new BigDecimal(quantity));
        line.setIsChecked(true);
        line.setIsRemoved(false);
        return line;
    }

    private static StockAllocation hold(int lineId, String quantity, String status) {
        StockAllocation hold = new StockAllocation();
        hold.setAllocationId(lineId * 10);
        hold.setEstimateItemId(lineId);
        hold.setItemId(246);
        hold.setWarehouseId(8);
        hold.setQuantity(new BigDecimal(quantity));
        hold.setStatus(status);
        return hold;
    }

    private void given(EstimateItem line, StockAllocation hold) {
        when(estimateItemRepository.findByEstimateId(ESTIMATE_ID)).thenReturn(List.of(line));
        when(stockAllocationRepository.findByEstimateId(ESTIMATE_ID)).thenReturn(List.of(hold));
    }

    /** ST-BH-0019: xoá dòng sau khi giữ hàng thì hàng phải về kho ngay. */
    @Test
    void removedLineReleasesItsHold() {
        EstimateItem removed = line(4548, "1");
        removed.setIsRemoved(true);
        StockAllocation hold = hold(4548, "1.000", "RESERVED");
        given(removed, hold);

        assertEquals(1, service.releaseRemovedLines(ESTIMATE_ID));

        assertEquals("RELEASED", hold.getStatus());
        verify(stockAllocationRepository).save(hold);
        verify(inventoryService).decreaseReservedQuantity(246, 8, new BigDecimal("1.000"));
    }

    @Test
    void savingWithoutRemovalKeepsHolds() {
        given(line(1, "2"), hold(1, "1.000", "RESERVED"));
        assertEquals(0, service.releaseRemovedLines(ESTIMATE_ID));
        verifyNoInteractions(inventoryService);
    }

    /** BLK_5BMUSK: giữ 1 rồi sửa thành 2 — bỏ lượt giữ cũ để giữ lại đúng 2. */
    @Test
    void changedQuantityDropsOldHold() {
        StockAllocation hold = hold(3841, "1.000", "RESERVED");
        given(line(3841, "2"), hold);

        assertEquals(1, service.dropOutdatedHolds(ESTIMATE_ID));

        verify(inventoryService).decreaseReservedQuantity(246, 8, new BigDecimal("1.000"));
        verify(stockAllocationRepository).delete(hold);
        verify(stockAllocationRepository, never()).save(any());
    }

    @Test
    void changedWarehouseDropsOldHold() {
        EstimateItem moved = line(5, "1");
        moved.setWarehouseId(7);
        given(moved, hold(5, "1.000", "RESERVED"));
        assertEquals(1, service.dropOutdatedHolds(ESTIMATE_ID));
    }

    @Test
    void unchangedLineIsLeftAlone() {
        given(line(1, "2"), hold(1, "2.000", "RESERVED"));
        assertEquals(0, service.dropOutdatedHolds(ESTIMATE_ID));
        verifyNoInteractions(inventoryService);
    }

    @Test
    void issuedOrAttachedHoldsAreNeverTouched() {
        EstimateItem removed = line(1, "2");
        removed.setIsRemoved(true);
        given(removed, hold(1, "1.000", "COMMITTED"));
        assertEquals(0, service.releaseRemovedLines(ESTIMATE_ID));
        assertEquals(0, service.dropOutdatedHolds(ESTIMATE_ID));

        StockAllocation attached = hold(1, "1.000", "RESERVED");
        attached.setIssueId(896);
        given(removed, attached);
        assertEquals(0, service.releaseRemovedLines(ESTIMATE_ID));
        assertEquals(0, service.dropOutdatedHolds(ESTIMATE_ID));
        verifyNoInteractions(inventoryService);
    }
}
