package com.g42.platform.gms.warehouse.app.service.issue;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Số xuất được = phần chưa ai giữ + phần phiếu này giữ, nhưng không vượt tồn thật.
 * Ca thật 18/12/2026: BLK_Y4BB42 giữ 1 can "Dung dịch tẩy Lazang UNIFOAM" mà kho còn 0
 * (hàng đã xuất ở phiếu làm lại BLK_SBWC2Q) — trước đây vẫn tính xuất được 1 → tồn âm.
 */
class StockIssueIssuableQuantityTest {

    private static BigDecimal q(String v) {
        return new BigDecimal(v);
    }

    private static void assertQty(String expected, BigDecimal actual) {
        assertEquals(0, q(expected).compareTo(actual), "expected " + expected + " but was " + actual);
    }

    @Test
    void heldStockThatIsPhysicallyGoneCannotBeIssued() {
        // tồn 0, kho ghi giữ 1 (đúng) → chưa ai giữ = 0, phiếu này giữ 1
        assertQty("0", StockIssueService.issuableQuantity(q("0"), q("0"), q("1")));
    }

    @Test
    void driftedReservedCounterDoesNotInflateAvailability() {
        // tồn 0, số giữ bị đè về 0, phiếu vẫn giữ 1 → trước đây 0 + 1 = 1
        assertQty("0", StockIssueService.issuableQuantity(q("0"), q("0"), q("1")));
        // tồn 4, số giữ bị đè về 0 (free = 4), phiếu giữ 4 → trước đây 8
        assertQty("4", StockIssueService.issuableQuantity(q("4"), q("4"), q("4")));
    }

    @Test
    void normalHoldIsFullyIssuable() {
        // tồn 368, kho giữ 40 (20 của phiếu này + 20 phiếu khác) → free 328, phiếu giữ 20
        assertQty("348", StockIssueService.issuableQuantity(q("368"), q("328"), q("20")));
    }

    @Test
    void issueWithoutHoldUsesFreeStockOnly() {
        assertQty("3", StockIssueService.issuableQuantity(q("10"), q("3"), BigDecimal.ZERO));
    }

    @Test
    void negativeStockCountsAsZero() {
        assertQty("0", StockIssueService.issuableQuantity(q("-2"), q("0"), q("5")));
        assertQty("0", StockIssueService.issuableQuantity(null, null, null));
    }
}
